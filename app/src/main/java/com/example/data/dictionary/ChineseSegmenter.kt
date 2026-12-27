package com.example.data.dictionary

import android.content.Context
import android.icu.text.Transliterator
import android.os.Build
import com.example.data.local.SavedWordEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Offline Chinese dictionary and word segmenter powered by:
 *  - Unified CC-CEDICT + HSK 3.0 (Levels 1–6 & Band 7–9) + SUBTLEX-CH dataset (~121,890 entries)
 *  - HanLP Portable 1.8.5 (Apache 2.0): bigram Viterbi shortest-path segmentation & HMM NER
 *
 * Emits [readyVersion] immediately once the 121k+ dictionary loads (~200 ms), without blocking
 * behind HanLP warm-up.
 */
object ChineseDictionary {

    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _readyVersion = MutableStateFlow(0)
    val readyVersion: StateFlow<Int> = _readyVersion.asStateFlow()

    @Volatile
    private var initStarted = false

    private val icuPinyinCache = ConcurrentHashMap<String, String>()

    private val hanToPinyin: Transliterator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                Transliterator.getInstance("Han-Latin")
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
    }

    /** Bump whenever segmentation rules change to auto-refresh persisted story caches. */
    const val SEGMENTER_VERSION = 4

    /**
     * Compact table of everyday primary readings for high-frequency polyphonic characters
     * strictly aligned with Official HSK 3.0 primary readings.
     */
    private val polyphonicPinyinOverrides: Map<String, String> = mapOf(
        "的" to "de",
        "了" to "le",
        "着" to "zhe",
        "得" to "de",
        "地" to "de",
        "吧" to "ba",
        "重" to "zhòng",
        "和" to "hé",
        "为" to "wèi",
        "行" to "xíng",
        "长" to "cháng",
        "绿" to "lǜ",
        "乐" to "lè",
        "还" to "hái",
        "都" to "dōu",
        "好" to "hǎo",
        "少" to "shǎo",
        "发" to "fā",
        "会" to "huì",
        "分" to "fēn",
        "看" to "kàn",
        "说" to "shuō",
        "没" to "méi",
        "那" to "nà",
        "哪" to "nǎ",
        "要" to "yào",
        "中" to "zhōng",
        "大" to "dà",
        "觉" to "jué",
        "难" to "nán",
        "干" to "gàn",
        "空" to "kōng",
        "当" to "dāng",
        "应" to "yīng",
        "数" to "shù",
        "相" to "xiāng",
        "量" to "liàng",
        "便" to "biàn",
        "传" to "chuán",
        "转" to "zhuǎn",
        "倒" to "dào",
        "结" to "jié",
        "朝" to "cháo",
        "调" to "diào",
        "参" to "cān",
        "落" to "luò",
        "省" to "shěng",
        "角" to "jiǎo",
        "解" to "jiě",
        "曾" to "céng",
        "单" to "dān",
        "给" to "gěi",
        "将" to "jiāng",
        "称" to "chēng",
        "藏" to "cáng"
    )

    private val compositionalLocatives = setOf(
        '里', '上', '下', '中', '外', '内', '前', '后', '旁', '边'
    )

    val isDictionaryLoaded: Boolean
        get() = CcCedictStore.isLoaded

    val totalEntryCount: Int
        get() = CcCedictStore.size

    /**
     * Asynchronously loads the 121k+ unified dictionary asset first and notifies UI immediately,
     * then warms up HanLP on a background thread.
     */
    fun initAsync(context: Context) {
        if (initStarted) return
        initStarted = true
        val appContext = context.applicationContext
        initScope.launch {
            val cedictOk = CcCedictStore.ensureLoaded(appContext)
            if (cedictOk) {
                _readyVersion.value += 1
            }
            TatoebaStore.ensureLoaded(appContext)
            val hanLpOk = HanLpEngine.ensureInitialized()
            if (hanLpOk) {
                _readyVersion.value += 1
            }
        }
    }

    fun entriesByHsk(level: Int): List<DictionaryEntry> =
        CcCedictStore.entriesByHsk(level).map { applyPolyphonicOverride(it) }

    fun hskCounts(): Map<Int, Int> = CcCedictStore.hskCounts()

    fun hasEntry(hanzi: String): Boolean = CcCedictStore.contains(hanzi)

    /**
     * Detects character names across full chapter text using HanLP's HMM role-tagging
     * person-name recognizers (Chinese `nr`, translated foreign `nrf`, Japanese `nrj`),
     * supplemented by middle-dot and web-novel title/dialogue heuristics for fantasy names.
     */
    fun detectCharacterNames(fullText: String): Set<String> {
        if (fullText.length < 4) return emptySet()
        val names = LinkedHashSet<String>()
        val hanLpTokens = HanLpEngine.segment(fullText).orEmpty()
        for (tok in hanLpTokens) {
            if (tok.isPersonName && tok.word.length in 2..6 &&
                tok.word.all { PinyinUtils.isCjkChar(it) }
            ) {
                val isForeign = tok.nature == "nrf" || tok.nature == "nrj"
                if (!isCommonNonNamePronounOrWord(tok.word, isForeign = isForeign)) {
                    names.add(tok.word)
                }
            }
        }
        val heuristicNames = ChineseNameDetector.detectNames(fullText) { word ->
            hasEntry(word)
        }
        names.addAll(heuristicNames)
        return names
    }

    private fun isCommonNonNamePronounOrWord(word: String, isForeign: Boolean = false): Boolean {
        if (word.length < 2) return true
        val entry = CcCedictStore.lookup(word)
        if (entry != null) {
            // Transliterated foreign names like 奥黛丽 (Audrey) exist in CC-CEDICT as proper-name entries;
            // allow them when HanLP tagged them as foreign person names (`nrf`/`nrj`).
            val isForeignNameEntry = isForeign && (
                entry.definition.contains("(name)", ignoreCase = true) ||
                    entry.definition.contains("given name", ignoreCase = true) ||
                    entry.definition.contains("surname", ignoreCase = true) ||
                    entry.definition.firstOrNull()?.isUpperCase() == true
                )
            if (!isForeignNameEntry) return true
        }
        val hsk = CcCedictStore.hskLevelOf(word)
        if (hsk in 1..7) return true
        return !ChineseNameDetector.isPlausiblePersonName(word, isForeign = isForeign)
    }

    private fun applyPolyphonicOverride(entry: DictionaryEntry): DictionaryEntry {
        val preferred = polyphonicPinyinOverrides[entry.hanzi] ?: return entry
        return if (entry.pinyin != preferred) entry.copy(pinyin = preferred) else entry
    }

    /** Direct dictionary lookup ignoring saved flashcard overrides (preserves full `| Also:` readings). */
    fun lookupBase(hanzi: String): DictionaryEntry? =
        CcCedictStore.lookup(hanzi)?.let { applyPolyphonicOverride(it) }

    fun lookup(hanzi: String, savedWords: Map<String, SavedWordEntity> = emptyMap()): DictionaryEntry? {
        savedWords[hanzi]?.let { saved ->
            val base = CcCedictStore.lookup(hanzi)
            return DictionaryEntry(
                hanzi = saved.hanzi,
                pinyin = saved.pinyin,
                definition = saved.definition,
                hskLevel = if (saved.hskLevel > 0) saved.hskLevel else (base?.hskLevel ?: 0),
                frequencyTier = base?.frequencyTier ?: 0
            )
        }
        return CcCedictStore.lookup(hanzi)?.let { applyPolyphonicOverride(it) }
    }

    private val quantifierPrefixChars = setOf(
        '一', '二', '两', '三', '四', '五', '六', '七', '八', '九', '十',
        '百', '千', '万', '几', '这', '那', '每', '半', '单', '多', '双', '数', '哪', '某', '另', '整', '零', '余', '来'
    )
    private val zhiBareClassifierNouns = setOf(
        '猫', '狗', '鸟', '鸡', '鸭', '鹅', '兔', '鼠', '虎', '狼', '熊', '羊', '牛', '马', '猪', '猴', '鹿',
        '鹤', '鹰', '鸦', '雀', '蝶', '蜂', '蚁', '虫', '蛙', '龟', '蟹', '虾', '狐', '猿', '雁', '鸽',
        '手', '脚', '眼', '耳', '鞋', '袜', '碗', '杯', '船', '箱', '盒', '袋', '瓶'
    )
    private val weiVerbPrefixChars = setOf('成', '作', '化', '称', '视', '认', '以', '名', '号', '变', '转', '沦', '修')
    private val diNounPrefixChars = setOf('大', '天', '土', '草', '山', '雪', '各', '本', '当', '外', '原', '实', '落', '倒', '跪', '坐', '在', '满', '遍')
    private val huanVerbNextChars = setOf('给', '回', '钱', '债', '礼', '手', '击', '清', '款', '原')
    private val chongNextChars = setOf('新', '复', '来', '现', '逢', '建', '生', '申', '演', '合', '叠', '聚', '回', '写')
    private val zhangNextChars = setOf('大', '高', '成', '出', '着', '了', '得', '满', '老', '辈', '子', '女', '孙')
    private val jiangGeneralPrefixChars = setOf('大', '老', '名', '猛', '主', '副', '上', '中', '少', '神', '天', '战', '武', '败', '降', '残')
    private val deiNextChars = setOf('去', '做', '等', '看', '说', '找', '先', '把', '有', '给', '走', '来', '用', '靠', '花', '要')
    private val deiPrevChars = setOf('你', '我', '他', '她', '就', '总', '也', '还', '只', '都', '才', '，', '。', '“', ' ')
    private val daoFallPrevChars = setOf('吹', '摔', '跌', '晕', '病', '卧', '击', '打', '拉', '绝', '碰', '推', '撞', '压', '垮', '倾', '躺', '扑', '跪', '栽', '扳', '斩', '劈')
    private val daoFallNextChars = setOf('下', '塌', '闭', '地', '在')

    /**
     * Context-aware polyphonic disambiguation for Reader text and popovers.
     * Uses exact token position ([charIndex]) and optional HanLP POS tag ([posTag])
     * so sentences containing both readings (e.g. "我只有一只小猫。") resolve each occurrence accurately.
     */
    fun resolveContextualReadingAt(
        hanzi: String,
        text: String,
        charIndex: Int,
        baseEntry: DictionaryEntry,
        posTag: String? = null
    ): DictionaryEntry {
        if (hanzi.length != 1 || text.isBlank() || charIndex !in text.indices) return baseEntry
        val prev = if (charIndex > 0) text[charIndex - 1] else null
        val prev2 = if (charIndex > 1) text[charIndex - 2] else null
        val next = if (charIndex + 1 < text.length) text[charIndex + 1] else null

        return when (hanzi) {
            "只" -> {
                val isReduplicatedMw = prev == '只' && prev2 != null && (prev2 in quantifierPrefixChars || prev2.isDigit())
                val isQuantifierPrev = prev != null && (prev in quantifierPrefixChars || prev.isDigit()) &&
                    !(prev == '来' && (prev2 == null || (!prev2.isDigit() && prev2 !in quantifierPrefixChars))) &&
                    !(prev == '余' && (prev2 == null || (!prev2.isDigit() && prev2 !in quantifierPrefixChars)))
                // Colloquial omitted-"一" classifier (e.g. 养只猫, 买只鸡, 伸只手, 睁只眼)
                val isBareClassifierNounNext = next != null && next in zhiBareClassifierNouns
                val isMeasureWord = isQuantifierPrev || isReduplicatedMw || isBareClassifierNounNext
                if (isMeasureWord) {
                    baseEntry.copy(
                        pinyin = "zhī",
                        definition = "measure word for birds, animals, or one of a pair | Also: [zhǐ] only; merely; just; but"
                    )
                } else {
                    baseEntry.copy(
                        pinyin = "zhǐ",
                        definition = "only; merely; just; but | Also: [zhī] measure word for birds, animals, or one of a pair"
                    )
                }
            }
            "为" -> if (posTag == "v" || (prev != null && prev in weiVerbPrefixChars)) {
                baseEntry.copy(
                    pinyin = "wéi",
                    definition = "to become; to be; to act as; to do | Also: [wèi] for; for the sake of; because of"
                )
            } else baseEntry
            "地" -> if (posTag == "n" || (prev != null && prev in diNounPrefixChars)) {
                baseEntry.copy(
                    pinyin = "dì",
                    definition = "earth; ground; field; place | Also: [de] adverbial particle"
                )
            } else baseEntry
            "还" -> if ((posTag == "v" && next != null && next != '是') || (next != null && next in huanVerbNextChars)) {
                baseEntry.copy(
                    pinyin = "huán",
                    definition = "to return; to give back; to repay | Also: [hái] still; also; yet"
                )
            } else baseEntry
            "重" -> if (next != null && next in chongNextChars) {
                baseEntry.copy(
                    pinyin = "chóng",
                    definition = "again; anew; to repeat; layer | Also: [zhòng] heavy; serious; important"
                )
            } else baseEntry
            "长" -> if (posTag == "v" || (next != null && next in zhangNextChars)) {
                baseEntry.copy(
                    pinyin = "zhǎng",
                    definition = "to grow; elder; chief; head | Also: [cháng] long; lasting"
                )
            } else baseEntry
            "将" -> if (posTag == "n" || (prev != null && prev in jiangGeneralPrefixChars)) {
                baseEntry.copy(
                    pinyin = "jiàng",
                    definition = "general; military commander | Also: [jiāng] will; about to; disposal marker"
                )
            } else baseEntry
            "得" -> if (next != null && next in deiNextChars && (prev == null || prev in deiPrevChars)) {
                baseEntry.copy(
                    pinyin = "děi",
                    definition = "must; have to; need to | Also: [de] complement particle; [dé] to get; to obtain"
                )
            } else baseEntry
            "倒" -> if ((prev != null && prev in daoFallPrevChars) || (next != null && next in daoFallNextChars)) {
                baseEntry.copy(
                    pinyin = "dǎo",
                    definition = "to fall; to collapse; to topple | Also: [dào] to pour; inverted; on the contrary"
                )
            } else baseEntry
            else -> baseEntry
        }
    }

    fun resolveContextualReading(
        hanzi: String,
        contextSentence: String,
        baseEntry: DictionaryEntry
    ): DictionaryEntry {
        if (hanzi.length != 1 || contextSentence.isBlank()) return baseEntry
        val idx = contextSentence.indexOf(hanzi)
        if (idx < 0) return baseEntry
        return resolveContextualReadingAt(hanzi, contextSentence, idx, baseEntry, posTag = null)
    }

    fun search(query: String, hskFilter: Int? = null): List<DictionaryEntry> {
        return CcCedictStore.search(
            query = query,
            hskFilter = hskFilter,
            limit = 80,
            overrideEntry = ::applyPolyphonicOverride
        )
    }

    /**
     * Segments a Chinese paragraph into clickable tokens using HanLP's bigram Viterbi
     * shortest-path + HMM NER models (with CC-CEDICT compound merging), falling back
     * cleanly to Bidirectional Maximum Matching if HanLP is unavailable.
     */
    fun segmentParagraph(
        paragraph: String,
        savedWords: Map<String, SavedWordEntity> = emptyMap(),
        sentenceOffset: Int = 0,
        detectedNames: Set<String> = emptySet()
    ): Pair<List<TextToken>, Int> {
        val tokens = mutableListOf<TextToken>()
        var i = 0
        var sentenceIdx = sentenceOffset
        val n = paragraph.length

        while (i < n) {
            val ch = paragraph[i]
            if (!PinyinUtils.isCjkChar(ch)) {
                val sb = StringBuilder()
                while (i < n && !PinyinUtils.isCjkChar(paragraph[i])) {
                    val cur = paragraph[i]
                    sb.append(cur)
                    i++
                    if (PinyinUtils.isSentenceEnd(cur)) {
                        tokens.add(TextToken(sb.toString(), isCjk = false, sentenceIndex = sentenceIdx))
                        sb.clear()
                        sentenceIdx++
                    }
                }
                if (sb.isNotEmpty()) {
                    tokens.add(TextToken(sb.toString(), isCjk = false, sentenceIndex = sentenceIdx))
                }
                continue
            }

            val runStart = i
            while (i < n && PinyinUtils.isCjkChar(paragraph[i])) i++
            val run = paragraph.substring(runStart, i)

            val hanLpTokens = HanLpEngine.segment(run)
            val resolved: List<SegmentedPiece> = if (hanLpTokens != null && hanLpTokens.isNotEmpty()) {
                refineHanLpTokens(hanLpTokens, savedWords, detectedNames)
            } else {
                segmentCjkRunBmm(run, savedWords, detectedNames, maxWordLen = 6).map { piece ->
                    val isName = !hasEntry(piece) && piece.length >= 2 && detectedNames.contains(piece)
                    SegmentedPiece(piece, isName, null)
                }
            }

            var offsetInRun = 0
            for (seg in resolved) {
                val piece = seg.word
                val charIdxInParagraph = runStart + offsetInRun
                offsetInRun += piece.length
                val isSaved = savedWords.containsKey(piece)
                val baseDict = lookupBase(piece)
                val dictEntry = when {
                    baseDict != null && piece.length == 1 ->
                        resolveContextualReadingAt(piece, paragraph, charIdxInParagraph, baseDict, seg.posTag)
                    else -> lookup(piece, savedWords)
                }
                val isNameMatch = !isSaved && dictEntry == null &&
                    piece.length >= 2 && (seg.isNerName || detectedNames.contains(piece))
                tokens.add(
                    TextToken(
                        text = piece,
                        isCjk = true,
                        sentenceIndex = sentenceIdx,
                        entry = if (isNameMatch) null else dictEntry,
                        isSaved = isSaved,
                        isDetectedName = isNameMatch
                    )
                )
            }
        }

        val endsWithPunct = paragraph.lastOrNull()?.let { PinyinUtils.isSentenceEnd(it) } == true
        val nextOffset = if (endsWithPunct) sentenceIdx else sentenceIdx + 1
        return tokens to nextOffset
    }

    private data class SegmentedPiece(
        val word: String,
        val isNerName: Boolean,
        val posTag: String?
    )

    private val nonMergeFunctionChars = setOf(
        '的', '了', '着', '过', '地', '得', '在', '是', '有', '没', '不', '也', '都',
        '很', '太', '又', '还', '就', '只', '和', '与', '把', '被', '让', '给', '向',
        '对', '我', '你', '他', '她', '它', '这', '那', '吗', '呢', '吧', '啊', '呀',
        '一', '二', '三', '四', '五', '六', '七', '八', '九', '十', '个', '里', '上', '下'
    )

    private fun refineHanLpTokens(
        rawTokens: List<HanLpToken>,
        savedWords: Map<String, SavedWordEntity>,
        detectedNames: Set<String>
    ): List<SegmentedPiece> {
        val result = ArrayList<SegmentedPiece>(rawTokens.size)
        var i = 0
        val count = rawTokens.size

        while (i < count) {
            val cur = rawTokens[i]
            val curIsForeign = cur.nature == "nrf" || cur.nature == "nrj"
            val curIsName = cur.isPersonName && !isCommonNonNamePronounOrWord(cur.word, isForeign = curIsForeign)

            var merged = false
            val maxSpan = minOf(4, count - i)
            for (span in maxSpan downTo 2) {
                val sb = StringBuilder()
                var containsNerPerson = false
                for (k in 0 until span) {
                    val t = rawTokens[i + k]
                    sb.append(t.word)
                    val tForeign = t.nature == "nrf" || t.nature == "nrj"
                    if (t.isPersonName && !isCommonNonNamePronounOrWord(t.word, isForeign = tForeign)) {
                        containsNerPerson = true
                    }
                }
                val combined = sb.toString()
                if (combined.length > 6) continue

                val isSaved = savedWords.containsKey(combined)
                val isGlobalName = combined.length in 2..4 && detectedNames.contains(combined) &&
                    !isCommonNonNamePronounOrWord(combined)
                val isIdiomOrCompound = !containsNerPerson &&
                    combined.length in 3..4 &&
                    hasEntry(combined)

                if (isSaved || isGlobalName || isIdiomOrCompound) {
                    result.add(SegmentedPiece(combined, isGlobalName && !hasEntry(combined), null))
                    i += span
                    merged = true
                    break
                }
            }

            if (!merged) {
                val word = cur.word
                val isCompositionalPlaceFalsePositive = cur.isPlaceName &&
                    word.length == 2 &&
                    word.last() in compositionalLocatives
                val shouldSplitNonDictionary = CcCedictStore.isLoaded &&
                    word.length >= 2 &&
                    !curIsName &&
                    !cur.isOrgName &&
                    (!cur.isPlaceName || isCompositionalPlaceFalsePositive) &&
                    !savedWords.containsKey(word) &&
                    !detectedNames.contains(word) &&
                    !hasEntry(word)

                if (shouldSplitNonDictionary) {
                    val parts = segmentCjkRunBmm(
                        run = word,
                        savedWords = savedWords,
                        detectedNames = detectedNames,
                        maxWordLen = word.length - 1
                    )
                    if (parts.size > 1) {
                        for (part in parts) {
                            result.add(SegmentedPiece(part, false, null))
                        }
                    } else {
                        result.add(SegmentedPiece(word, curIsName, cur.nature))
                    }
                } else {
                    result.add(SegmentedPiece(word, curIsName, cur.nature))
                }
                i++
            }
        }

        // Post-pass: re-merge adjacent single-character tokens that form a real dictionary compound
        // (e.g. 太 + 阴 -> 太阴, 吐 + 纳 -> 吐纳, 修 + 为 -> 修为 after splitting bogus HanLP tokens like 阴吐)
        if (result.size < 2 || !CcCedictStore.isLoaded) return result
        val mergedOut = ArrayList<SegmentedPiece>(result.size)
        var k = 0
        while (k < result.size) {
            if (k + 1 < result.size &&
                result[k].word.length == 1 && !result[k].isNerName &&
                result[k + 1].word.length == 1 && !result[k + 1].isNerName
            ) {
                val c1 = result[k].word[0]
                val c2 = result[k + 1].word[0]
                val pair = result[k].word + result[k + 1].word
                val skipParticleMerge = (c1 in nonMergeFunctionChars && c1 != '太') || c2 in nonMergeFunctionChars
                if (!skipParticleMerge && (hasEntry(pair) || savedWords.containsKey(pair))) {
                    mergedOut.add(SegmentedPiece(pair, false, null))
                    k += 2
                    continue
                }
            }
            mergedOut.add(result[k])
            k++
        }
        return mergedOut
    }

    private fun isKnownToken(
        candidate: String,
        savedWords: Map<String, SavedWordEntity>,
        detectedNames: Set<String>
    ): Boolean {
        if (savedWords.containsKey(candidate) || hasEntry(candidate)) return true
        if (candidate.length >= 2 && detectedNames.contains(candidate)) return true
        return false
    }

    private fun segmentCjkRunBmm(
        run: String,
        savedWords: Map<String, SavedWordEntity>,
        detectedNames: Set<String>,
        maxWordLen: Int
    ): List<String> {
        val len = run.length
        if (len <= 1) return if (len == 1) listOf(run) else emptyList()

        val fwd = ArrayList<String>(len)
        var i = 0
        while (i < len) {
            var matchedLen = 1
            val limit = minOf(maxWordLen, len - i)
            for (l in limit downTo 2) {
                val cand = run.substring(i, i + l)
                if (isKnownToken(cand, savedWords, detectedNames)) {
                    matchedLen = l
                    break
                }
            }
            fwd.add(run.substring(i, i + matchedLen))
            i += matchedLen
        }

        val bwdRev = ArrayList<String>(len)
        var j = len
        while (j > 0) {
            var matchedLen = 1
            val limit = minOf(maxWordLen, j)
            for (l in limit downTo 2) {
                val cand = run.substring(j - l, j)
                if (isKnownToken(cand, savedWords, detectedNames)) {
                    matchedLen = l
                    break
                }
            }
            bwdRev.add(run.substring(j - matchedLen, j))
            j -= matchedLen
        }
        val bwd = bwdRev.asReversed()

        if (fwd == bwd) return fwd

        val fwdSingles = fwd.count { it.length == 1 }
        val bwdSingles = bwd.count { it.length == 1 }
        val fwdDictMulti = fwd.count { it.length >= 2 && (savedWords.containsKey(it) || hasEntry(it)) }
        val bwdDictMulti = bwd.count { it.length >= 2 && (savedWords.containsKey(it) || hasEntry(it)) }

        return when {
            fwd.size < bwd.size -> fwd
            bwd.size < fwd.size -> bwd
            fwdSingles < bwdSingles -> fwd
            bwdSingles < fwdSingles -> bwd
            fwdDictMulti > bwdDictMulti -> fwd
            else -> bwd
        }
    }

    fun fallbackPinyin(hanzi: String): String {
        if (hanzi.isEmpty()) return ""
        lookup(hanzi)?.pinyin?.takeIf { it.isNotBlank() }?.let { return it }
        HanLpEngine.pinyinFor(hanzi)?.let { return it }
        return hanzi.map { ch ->
            val key = ch.toString()
            lookup(key)?.pinyin?.split(' ')?.firstOrNull()
                ?: icuPinyinCache.getOrPut(key) {
                    val t = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) hanToPinyin else null
                    val converted = try {
                        t?.transliterate(key)?.trim()
                    } catch (_: Throwable) {
                        null
                    }
                    if (!converted.isNullOrBlank()) converted else key
                }
        }.joinToString(" ")
    }

    fun characterBreakdown(
        hanzi: String,
        savedWords: Map<String, SavedWordEntity> = emptyMap()
    ): String {
        if (hanzi.length < 2) return ""
        val parts = hanzi.mapNotNull { ch ->
            val key = ch.toString()
            val entry = lookup(key, savedWords) ?: return@mapNotNull null
            val shortDef = entry.definition.substringBefore(';').substringBefore(',').trim()
            "$key (${entry.pinyin}: $shortDef)"
        }
        return if (parts.size >= 2 || (parts.isNotEmpty() && parts.size == hanzi.length)) {
            parts.joinToString(" · ")
        } else {
            ""
        }
    }
}
