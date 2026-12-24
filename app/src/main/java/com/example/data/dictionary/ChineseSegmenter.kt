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
 *  - HanLP Portable 1.8.5 (Apache 2.0): bigram Viterbi shortest-path segmentation
 *    and HMM role-tagging NER for Chinese person names (nr), translated foreign names (nrf),
 *    Japanese names (nrj), places (ns), and organizations (nt).
 *  - CC-CEDICT (CC BY-SA 4.0): 121,863 Simplified Chinese headwords with tone-marked Pinyin
 *    and full English definitions.
 *
 * Gracefully falls back to the built-in curated lexicon and Bidirectional Maximum Matching
 * (BMM) if assets or HanLP resources are not yet loaded.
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

    // Curated lexicon: preserves HSK levels and human-verified primary readings for polyphonic chars
    private val entryMap: Map<String, DictionaryEntry> by lazy {
        val map = LinkedHashMap<String, DictionaryEntry>(8000)
        for (entry in ChineseLexiconCore.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        for (entry in ChineseLexiconExtended.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        for (entry in ChineseLexiconCommon.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        for (entry in ChineseLexiconWebNovel.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        for (entry in ChineseLexiconCompoundsCore.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        for (entry in ChineseLexiconCompoundsHsk.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        for (entry in ChineseLexiconCompoundsPhrases.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        for (entry in ChineseLexiconChars.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        for (entry in ChineseLexiconCharsMore.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        for (entry in ChineseLexiconCharsExtended.entries) {
            map.putIfAbsent(entry.hanzi, entry)
        }
        map
    }

    val allEntries: List<DictionaryEntry> by lazy {
        entryMap.values.toList()
    }

    val totalEntryCount: Int
        get() = if (CcCedictStore.isLoaded) maxOf(CcCedictStore.size, entryMap.size) else entryMap.size

    private val entriesByHskCache: Map<Int, List<DictionaryEntry>> by lazy {
        (1..6).associateWith { level ->
            allEntries
                .filter { it.hskLevel == level }
                .sortedWith(compareBy({ it.hanzi.length }, { it.pinyinPlain }))
        }
    }

    /**
     * Asynchronously loads CC-CEDICT (3.3 MB gzipped asset) and warms up HanLP off the main thread.
     */
    fun initAsync(context: Context) {
        if (initStarted) return
        initStarted = true
        val appContext = context.applicationContext
        initScope.launch {
            val cedictOk = CcCedictStore.ensureLoaded(appContext)
            val hanLpOk = HanLpEngine.ensureInitialized()
            if (cedictOk || hanLpOk) {
                _readyVersion.value += 1
            }
        }
    }

    fun entriesByHsk(level: Int): List<DictionaryEntry> = entriesByHskCache[level].orEmpty()

    fun hskCounts(): Map<Int, Int> = entriesByHskCache.mapValues { it.value.size }

    fun hasEntry(hanzi: String): Boolean =
        entryMap.containsKey(hanzi) || CcCedictStore.contains(hanzi)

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
        // Never mis-tag ultra-common dictionary compounds/pronouns as names
        val curated = entryMap[word]
        if (curated != null && curated.hskLevel in 1..4) return true
        return false
    }

    fun lookup(hanzi: String, savedWords: Map<String, SavedWordEntity> = emptyMap()): DictionaryEntry? {
        savedWords[hanzi]?.let { saved ->
            return DictionaryEntry(
                hanzi = saved.hanzi,
                pinyin = saved.pinyin,
                definition = saved.definition,
                hskLevel = saved.hskLevel
            )
        }
        val curated = entryMap[hanzi]
        val cedict = CcCedictStore.lookup(hanzi, curated?.hskLevel ?: 0)
        return when {
            curated != null && cedict != null -> {
                // Keep curated primary reading & HSK level so polyphonic chars like 行(xíng) and 绿(lǜ)
                // always display their everyday reading first; prefer CC-CEDICT's fuller gloss for compounds.
                val def = if (hanzi.length >= 2 && cedict.definition.length > curated.definition.length) {
                    cedict.definition
                } else {
                    curated.definition
                }
                curated.copy(definition = def)
            }
            curated != null -> curated
            else -> cedict
        }
    }

    fun search(query: String, hskFilter: Int? = null): List<DictionaryEntry> {
        val trimmed = query.trim().lowercase()
        val plainQuery = PinyinUtils.stripTones(trimmed)

        if (hskFilter != null && hskFilter in 1..6) {
            return searchCurated(trimmed, plainQuery, hskFilter, limit = 120)
        }
        if (trimmed.isEmpty()) {
            return allEntries
                .sortedWith(compareBy({ if (it.hskLevel == 0) 99 else it.hskLevel }, { it.hanzi.length }, { it.pinyinPlain }))
                .take(120)
        }

        val curatedHits = searchCurated(trimmed, plainQuery, null, limit = 40)
        if (!CcCedictStore.isLoaded) return curatedHits

        val cedictHits = CcCedictStore.search(trimmed, limit = 80) { word ->
            entryMap[word]?.hskLevel ?: 0
        }

        // Merge: exact Hanzi match first, then curated HSK hits, then remaining CC-CEDICT matches
        val merged = LinkedHashMap<String, DictionaryEntry>(100)
        val exactCurated = curatedHits.firstOrNull { it.hanzi == trimmed }
        if (exactCurated != null) merged[exactCurated.hanzi] = exactCurated
        val exactCedict = cedictHits.firstOrNull { it.hanzi == trimmed }
        if (exactCedict != null && !merged.containsKey(exactCedict.hanzi)) {
            merged[exactCedict.hanzi] = exactCedict
        }
        for (c in curatedHits) {
            merged.putIfAbsent(c.hanzi, c)
        }
        for (d in cedictHits) {
            merged.putIfAbsent(d.hanzi, d)
            if (merged.size >= 80) break
        }
        return merged.values.take(80)
    }

    private fun searchCurated(
        trimmed: String,
        plainQuery: String,
        hskFilter: Int?,
        limit: Int
    ): List<DictionaryEntry> {
        val filtered = allEntries.filter { entry ->
            if (hskFilter != null && hskFilter in 1..6 && entry.hskLevel != hskFilter) {
                return@filter false
            }
            if (trimmed.isEmpty()) return@filter true
            entry.hanzi.contains(trimmed) ||
                entry.pinyin.lowercase().contains(trimmed) ||
                (plainQuery.isNotEmpty() && entry.pinyinPlain.contains(plainQuery)) ||
                entry.definition.lowercase().contains(trimmed)
        }

        if (trimmed.isEmpty()) {
            return filtered.sortedWith(
                compareBy({ if (it.hskLevel == 0) 99 else it.hskLevel }, { it.hanzi.length }, { it.pinyinPlain })
            ).take(limit)
        }

        return filtered.sortedBy { entry ->
            when {
                entry.hanzi == trimmed -> 0
                entry.pinyinPlain == plainQuery -> 1
                entry.hanzi.startsWith(trimmed) -> 2
                entry.pinyinPlain.startsWith(plainQuery) -> 3
                entry.definition.lowercase().startsWith(trimmed) -> 4
                else -> 5
            }
        }.take(limit)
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

            // Collect contiguous CJK run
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
                val isNameMatch = isSaved.not() && dictEntry == null &&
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

    /**
     * Preserves HanLP's Viterbi/NER boundaries while ensuring:
     *  - Saved user words and cross-paragraph detected names are never split across tokens.
     *  - Known 3-4 character idioms/compounds in CC-CEDICT (e.g., 不知不觉, 一举两得) stay grouped
     *    when none of the constituent tokens is a detected person name.
     */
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

            // Try merging up to 4 adjacent tokens if they form a saved word, detected name, or CC-CEDICT idiom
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
                // Only merge dictionary compounds if we won't swallow an already-identified person name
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
                result.add(cur.word to curIsName)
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

    /**
     * Synthesizes a best-effort tone-marked Pinyin string using curated entries,
     * CC-CEDICT, HanLP's contextual pinyin dictionary, and ICU Han-Latin as final fallback.
     */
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

    /**
     * Builds an instant offline character-by-character breakdown for multi-character words.
     */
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
