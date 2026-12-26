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
    const val SEGMENTER_VERSION = 2

    /**
     * Compact table of everyday primary readings for high-frequency polyphonic characters
     * aligned with Official HSK 3.0 primary readings.
     */
    private val polyphonicPinyinOverrides: Map<String, String> = mapOf(
        "的" to "de",
        "了" to "le",
        "着" to "zhe",
        "得" to "de",
        "地" to "de",
        "吧" to "ba",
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
        "教" to "jiào",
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
        "处" to "chù",
        "背" to "bèi",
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
        val hanLpNames = HanLpEngine.detectPersonNames(fullText)
        for (n in hanLpNames) {
            if (!isCommonNonNamePronounOrWord(n)) {
                names.add(n)
            }
        }
        val heuristicNames = ChineseNameDetector.detectNames(fullText) { word ->
            hasEntry(word)
        }
        names.addAll(heuristicNames)
        return names
    }

    private fun isCommonNonNamePronounOrWord(word: String): Boolean {
        if (word.length < 2) return true
        val hsk = CcCedictStore.hskLevelOf(word)
        return hsk in 1..4
    }

    private fun applyPolyphonicOverride(entry: DictionaryEntry): DictionaryEntry {
        val preferred = polyphonicPinyinOverrides[entry.hanzi] ?: return entry
        return if (entry.pinyin != preferred) entry.copy(pinyin = preferred) else entry
    }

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
            val resolved: List<Pair<String, Boolean>> = if (hanLpTokens != null && hanLpTokens.isNotEmpty()) {
                refineHanLpTokens(hanLpTokens, savedWords, detectedNames)
            } else {
                segmentCjkRunBmm(run, savedWords, detectedNames, maxWordLen = 6).map { piece ->
                    val isName = !hasEntry(piece) && piece.length >= 2 && detectedNames.contains(piece)
                    piece to isName
                }
            }

            for ((piece, isNerName) in resolved) {
                val isSaved = savedWords.containsKey(piece)
                val dictEntry = lookup(piece, savedWords)
                val isNameMatch = !isSaved && dictEntry == null &&
                    piece.length >= 2 && (isNerName || detectedNames.contains(piece))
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

    private fun refineHanLpTokens(
        rawTokens: List<HanLpToken>,
        savedWords: Map<String, SavedWordEntity>,
        detectedNames: Set<String>
    ): List<Pair<String, Boolean>> {
        val result = ArrayList<Pair<String, Boolean>>(rawTokens.size)
        var i = 0
        val count = rawTokens.size

        while (i < count) {
            val cur = rawTokens[i]
            val curIsName = cur.isPersonName && !isCommonNonNamePronounOrWord(cur.word)

            var merged = false
            val maxSpan = minOf(4, count - i)
            for (span in maxSpan downTo 2) {
                val sb = StringBuilder()
                var containsNerPerson = false
                for (k in 0 until span) {
                    val t = rawTokens[i + k]
                    sb.append(t.word)
                    if (t.isPersonName && !isCommonNonNamePronounOrWord(t.word)) {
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
                    result.add(combined to (isGlobalName && !hasEntry(combined)))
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
                            result.add(part to false)
                        }
                    } else {
                        result.add(word to curIsName)
                    }
                } else {
                    result.add(word to curIsName)
                }
                i++
            }
        }
        return result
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
