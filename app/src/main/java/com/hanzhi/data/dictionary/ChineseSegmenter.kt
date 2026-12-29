package com.hanzhi.data.dictionary

import android.content.Context
import android.icu.text.Transliterator
import android.os.Build
import com.hanzhi.data.local.SavedWordEntity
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

    /** Bump whenever segmentation or polyphone disambiguation rules change to auto-refresh persisted caches. */
    const val SEGMENTER_VERSION = 1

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
        val promoted = entry.withPreferredReading(preferred)
        return if (promoted.pinyin == preferred) {
            promoted
        } else if (entry.pinyin != preferred) {
            entry.copy(pinyin = preferred)
        } else {
            entry
        }
    }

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

    private fun pinyinFromPosTag(
        hanzi: String,
        posTag: String?,
        prevPosTag: String?,
        nextPosTag: String?,
        hanLpPinyin: String?
    ): String? {
        val tag = posTag.orEmpty()
        val prev = prevPosTag.orEmpty()
        val next = nextPosTag.orEmpty()
        return when (hanzi) {
            "只" -> when {
                prev == "m" || prev == "mq" -> "zhī"
                (prev == "r" || prev == "rz" || prev == "rzv" || prev == "ry") && next.startsWith("n") -> "zhī"
                tag.startsWith("q") && (prev == "r" || prev == "rz" || prev == "rzv" || next.startsWith("n")) -> "zhī"
                hanLpPinyin == "zhī" -> "zhī"
                else -> "zhǐ"
            }
            "的" -> if (tag == "uj" || tag == "u" || tag == "ude1") "de" else null
            "地" -> when {
                tag == "uv" || tag == "u" || tag == "ude2" -> "de"
                tag.startsWith("n") || tag == "s" || tag == "f" -> "dì"
                else -> null
            }
            "得" -> when {
                tag == "ud" || tag == "u" || tag == "ude3" -> {
                    if ((prev.startsWith("r") || prev == "d" || prev.isEmpty()) && next.startsWith("v")) {
                        "děi"
                    } else {
                        "de"
                    }
                }
                else -> null
            }
            "了" -> when {
                tag == "ul" || tag == "u" || tag == "ule" || tag == "y" -> "le"
                tag.startsWith("v") -> "liǎo"
                else -> null
            }
            "着" -> if (tag == "uz" || tag == "u" || tag == "uzhe") "zhe" else null
            "为" -> when {
                tag == "p" -> "wèi"
                tag.startsWith("v") -> "wéi"
                else -> null
            }
            "还" -> when {
                tag == "d" -> "hái"
                tag.startsWith("v") -> "huán"
                else -> null
            }
            "长" -> when {
                tag.startsWith("a") -> "cháng"
                tag.startsWith("v") -> "zhǎng"
                else -> null
            }
            "将" -> when {
                tag == "d" || tag == "p" -> "jiāng"
                tag.startsWith("n") -> "jiàng"
                else -> null
            }
            "行" -> when {
                tag.startsWith("v") || tag.startsWith("a") -> "xíng"
                tag.startsWith("n") || tag.startsWith("q") -> "háng"
                else -> null
            }
            "乐" -> when {
                tag.startsWith("a") || tag.startsWith("v") -> "lè"
                tag.startsWith("n") -> "yuè"
                else -> null
            }
            "好" -> when {
                tag.startsWith("a") || tag == "d" -> "hǎo"
                tag.startsWith("v") -> "hào"
                else -> null
            }
            "都" -> when {
                tag == "d" -> "dōu"
                tag.startsWith("n") -> "dū"
                else -> null
            }
            "干" -> when {
                tag.startsWith("v") -> "gàn"
                tag.startsWith("a") -> "gān"
                else -> null
            }
            "数" -> when {
                tag.startsWith("n") || tag == "m" -> "shù"
                tag.startsWith("v") -> "shǔ"
                else -> null
            }
            "重" -> when {
                tag.startsWith("a") -> "zhòng"
                tag == "d" || tag.startsWith("q") -> "chóng"
                else -> null
            }
            "空" -> when {
                tag.startsWith("a") -> "kōng"
                tag.startsWith("n") -> "kòng"
                else -> null
            }
            "传" -> when {
                tag.startsWith("v") -> "chuán"
                tag.startsWith("n") -> "zhuàn"
                else -> null
            }
            "藏" -> when {
                tag.startsWith("v") -> "cáng"
                tag.startsWith("n") -> "zàng"
                else -> null
            }
            "量" -> when {
                tag.startsWith("v") -> "liáng"
                tag.startsWith("n") -> "liàng"
                else -> null
            }
            "相" -> when {
                tag == "d" -> "xiāng"
                tag.startsWith("n") -> "xiàng"
                else -> null
            }
            "称" -> when {
                tag.startsWith("v") -> "chēng"
                tag.startsWith("a") -> "chèn"
                else -> null
            }
            "倒" -> if (tag == "d") "dào" else null
            else -> null
        }
    }

    internal fun resolvePolyphoneFromHanLp(
        hanzi: String,
        baseEntry: DictionaryEntry,
        posTag: String?,
        prevPosTag: String?,
        nextPosTag: String?,
        hanLpPinyin: String?
    ): DictionaryEntry {
        if (hanzi.length != 1 || !baseEntry.hasAlternateReadings) return baseEntry
        if (!hanLpPinyin.isNullOrBlank()) {
            val singleDefault = HanLpEngine.defaultSingleCharPinyin(hanzi)
            if (singleDefault != null && !hanLpPinyin.equals(singleDefault, ignoreCase = true)) {
                return baseEntry.withPreferredReading(hanLpPinyin)
            }
        }
        val posTarget = pinyinFromPosTag(hanzi, posTag, prevPosTag, nextPosTag, hanLpPinyin)
        if (posTarget != null) {
            return baseEntry.withPreferredReading(posTarget)
        }
        if (!hanLpPinyin.isNullOrBlank()) {
            return baseEntry.withPreferredReading(hanLpPinyin)
        }
        return baseEntry
    }

    fun resolveContextualReading(
        hanzi: String,
        contextSentence: String,
        baseEntry: DictionaryEntry
    ): DictionaryEntry {
        if (hanzi.length != 1 || contextSentence.isBlank() || !baseEntry.hasAlternateReadings) {
            return baseEntry
        }
        val idx = contextSentence.indexOf(hanzi)
        if (idx < 0) return baseEntry
        val hanLpTokens = HanLpEngine.segment(contextSentence)
        val pinyinChars = HanLpEngine.pinyinPerChar(contextSentence)
        var posTag: String? = null
        var prevPosTag: String? = null
        var nextPosTag: String? = null
        if (hanLpTokens != null) {
            var cursor = 0
            for (i in hanLpTokens.indices) {
                val tok = hanLpTokens[i]
                val end = cursor + tok.word.length
                if (idx in cursor until end) {
                    posTag = tok.nature
                    prevPosTag = hanLpTokens.getOrNull(i - 1)?.nature
                    nextPosTag = hanLpTokens.getOrNull(i + 1)?.nature
                    break
                }
                cursor = end
            }
        }
        return resolvePolyphoneFromHanLp(
            hanzi = hanzi,
            baseEntry = baseEntry,
            posTag = posTag,
            prevPosTag = prevPosTag,
            nextPosTag = nextPosTag,
            hanLpPinyin = pinyinChars?.getOrNull(idx)
        )
    }

    fun search(query: String, hskFilter: Int? = null): List<DictionaryEntry> {
        return CcCedictStore.search(
            query = query,
            hskFilter = hskFilter,
            limit = 80,
            overrideEntry = ::applyPolyphonicOverride
        )
    }

    fun segmentParagraph(
        paragraph: String,
        savedWords: Map<String, SavedWordEntity> = emptyMap(),
        sentenceOffset: Int = 0,
        detectedNames: Set<String> = emptySet(),
        customNames: Set<String> = emptySet(),
        excludedNames: Set<String> = emptySet()
    ): Pair<List<TextToken>, Int> {
        val tokens = mutableListOf<TextToken>()
        var i = 0
        var sentenceIdx = sentenceOffset
        val n = paragraph.length
        val cleanCustomNames = customNames
            .filter { it.length in 2..6 && it.all { ch -> PinyinUtils.isCjkChar(ch) } }
            .sortedByDescending { it.length }
        val effectiveAutoNames = if (excludedNames.isEmpty()) detectedNames else (detectedNames - excludedNames)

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
            val fullRun = paragraph.substring(runStart, i)

            val subChunks = splitRunAroundCustomNames(fullRun, cleanCustomNames)
            for ((chunkText, isForcedCustomName) in subChunks) {
                if (isForcedCustomName) {
                    tokens.add(
                        TextToken(
                            text = chunkText,
                            isCjk = true,
                            sentenceIndex = sentenceIdx,
                            entry = null,
                            isSaved = savedWords.containsKey(chunkText),
                            isDetectedName = true
                        )
                    )
                    continue
                }

                val hanLpTokens = HanLpEngine.segment(chunkText)
                val hanLpPinyinPerChar = if (hanLpTokens != null) HanLpEngine.pinyinPerChar(chunkText) else null
                val resolved: List<SegmentedPiece> = if (hanLpTokens != null && hanLpTokens.isNotEmpty()) {
                    refineHanLpTokens(hanLpTokens, savedWords, effectiveAutoNames, excludedNames)
                } else {
                    segmentCjkRunBmm(chunkText, savedWords, effectiveAutoNames, maxWordLen = 6).map { piece ->
                        val isName = !excludedNames.contains(piece) &&
                            !hasEntry(piece) &&
                            piece.length >= 2 &&
                            effectiveAutoNames.contains(piece)
                        SegmentedPiece(piece, isName, null)
                    }
                }

                var offsetInRun = 0
                for (segIdx in resolved.indices) {
                    val seg = resolved[segIdx]
                    val piece = seg.word
                    val charIdxInRun = offsetInRun
                    offsetInRun += piece.length
                    val isSaved = savedWords.containsKey(piece)
                    val baseDict = lookupBase(piece)
                    val dictEntry = when {
                        baseDict != null && piece.length == 1 && baseDict.hasAlternateReadings ->
                            resolvePolyphoneFromHanLp(
                                hanzi = piece,
                                baseEntry = baseDict,
                                posTag = seg.posTag,
                                prevPosTag = resolved.getOrNull(segIdx - 1)?.posTag,
                                nextPosTag = resolved.getOrNull(segIdx + 1)?.posTag,
                                hanLpPinyin = hanLpPinyinPerChar?.getOrNull(charIdxInRun)
                            )
                        else -> lookup(piece, savedWords)
                    }
                    val isNameMatch = !isSaved && dictEntry == null &&
                        !excludedNames.contains(piece) &&
                        piece.length >= 2 && (seg.isNerName || effectiveAutoNames.contains(piece))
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
        }

        val endsWithPunct = paragraph.lastOrNull()?.let { PinyinUtils.isSentenceEnd(it) } == true
        val nextOffset = if (endsWithPunct) sentenceIdx else sentenceIdx + 1
        return tokens to nextOffset
    }

    private fun splitRunAroundCustomNames(
        run: String,
        sortedCustomNames: List<String>
    ): List<Pair<String, Boolean>> {
        if (sortedCustomNames.isEmpty() || run.length < 2) return listOf(run to false)
        val out = ArrayList<Pair<String, Boolean>>()
        val buffer = StringBuilder()
        var idx = 0
        while (idx < run.length) {
            var matched: String? = null
            for (name in sortedCustomNames) {
                if (run.startsWith(name, idx)) {
                    matched = name
                    break
                }
            }
            if (matched != null) {
                if (buffer.isNotEmpty()) {
                    out.add(buffer.toString() to false)
                    buffer.clear()
                }
                out.add(matched to true)
                idx += matched.length
            } else {
                buffer.append(run[idx])
                idx++
            }
        }
        if (buffer.isNotEmpty()) {
            out.add(buffer.toString() to false)
        }
        return out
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
        detectedNames: Set<String>,
        excludedNames: Set<String> = emptySet()
    ): List<SegmentedPiece> {
        val result = ArrayList<SegmentedPiece>(rawTokens.size)
        var i = 0
        val count = rawTokens.size

        while (i < count) {
            val cur = rawTokens[i]
            val curIsForeign = cur.nature == "nrf" || cur.nature == "nrj"
            val curIsName = cur.isPersonName &&
                !excludedNames.contains(cur.word) &&
                !isCommonNonNamePronounOrWord(cur.word, isForeign = curIsForeign)

            var merged = false
            val maxSpan = minOf(4, count - i)
            for (span in maxSpan downTo 2) {
                val sb = StringBuilder()
                var containsNerPerson = false
                for (k in 0 until span) {
                    val t = rawTokens[i + k]
                    sb.append(t.word)
                    val tForeign = t.nature == "nrf" || t.nature == "nrj"
                    if (t.isPersonName &&
                        !excludedNames.contains(t.word) &&
                        !isCommonNonNamePronounOrWord(t.word, isForeign = tForeign)
                    ) {
                        containsNerPerson = true
                    }
                }
                val combined = sb.toString()
                if (combined.length > 6) continue

                val isSaved = savedWords.containsKey(combined)
                val isGlobalName = combined.length in 2..4 &&
                    !excludedNames.contains(combined) &&
                    detectedNames.contains(combined) &&
                    !isCommonNonNamePronounOrWord(combined)
                val isIdiomOrCompound = !containsNerPerson &&
                    combined.length in 3..4 &&
                    hasEntry(combined)

                if (isSaved || isGlobalName || isIdiomOrCompound) {
                    result.add(
                        SegmentedPiece(
                            word = combined,
                            isNerName = isGlobalName && !hasEntry(combined),
                            posTag = if (isGlobalName) "nr" else HanLpEngine.primaryNature(combined)
                        )
                    )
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
                            result.add(SegmentedPiece(part, false, HanLpEngine.primaryNature(part)))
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
