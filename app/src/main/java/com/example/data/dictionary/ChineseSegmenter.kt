package com.example.data.dictionary

import android.icu.text.Transliterator
import android.os.Build
import com.example.data.local.SavedWordEntity
import java.util.concurrent.ConcurrentHashMap

/**
 * Offline dictionary lookup and forward maximum-matching Chinese word segmenter.
 */
object ChineseDictionary {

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

    private val entryMap: Map<String, DictionaryEntry> by lazy {
        val map = LinkedHashMap<String, DictionaryEntry>(5500)
        // Prefer earlier/more complete entries if duplicates appear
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

    private val entriesByHskCache: Map<Int, List<DictionaryEntry>> by lazy {
        (1..6).associateWith { level ->
            allEntries
                .filter { it.hskLevel == level }
                .sortedWith(compareBy({ it.hanzi.length }, { it.pinyinPlain }))
        }
    }

    fun entriesByHsk(level: Int): List<DictionaryEntry> = entriesByHskCache[level].orEmpty()

    fun hskCounts(): Map<Int, Int> = entriesByHskCache.mapValues { it.value.size }

    fun hasEntry(hanzi: String): Boolean = entryMap.containsKey(hanzi)

    fun detectCharacterNames(fullText: String): Set<String> {
        return ChineseNameDetector.detectNames(fullText) { word ->
            entryMap.containsKey(word)
        }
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
        return entryMap[hanzi]
    }

    fun search(query: String, hskFilter: Int? = null): List<DictionaryEntry> {
        val trimmed = query.trim().lowercase()
        val plainQuery = PinyinUtils.stripTones(trimmed)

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
            return filtered.sortedWith(compareBy({ if (it.hskLevel == 0) 99 else it.hskLevel }, { it.hanzi.length }, { it.pinyinPlain }))
                .take(120)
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
        }.take(80)
    }

    /**
     * Segments a Chinese paragraph into clickable tokens using forward maximum matching
     * over the built-in lexicon merged with the user's saved custom words.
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
        val maxWordLen = 4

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

            var matched: String? = null
            var isNameMatch = false
            val limit = minOf(maxWordLen, n - i)
            for (len in limit downTo 1) {
                val candidate = paragraph.substring(i, i + len)
                if (candidate.all { PinyinUtils.isCjkChar(it) }) {
                    if (savedWords.containsKey(candidate) || entryMap.containsKey(candidate)) {
                        matched = candidate
                        break
                    } else if (len >= 2 && detectedNames.contains(candidate)) {
                        matched = candidate
                        isNameMatch = true
                        break
                    }
                }
            }

            if (matched != null) {
                val entry = if (isNameMatch) null else lookup(matched, savedWords)
                tokens.add(
                    TextToken(
                        text = matched,
                        isCjk = true,
                        sentenceIndex = sentenceIdx,
                        entry = entry,
                        isSaved = savedWords.containsKey(matched),
                        isDetectedName = isNameMatch
                    )
                )
                i += matched.length
            } else {
                val single = ch.toString()
                tokens.add(
                    TextToken(
                        text = single,
                        isCjk = true,
                        sentenceIndex = sentenceIdx,
                        entry = lookup(single, savedWords),
                        isSaved = savedWords.containsKey(single),
                        isDetectedName = false
                    )
                )
                i += 1
            }
        }

        val endsWithPunct = paragraph.lastOrNull()?.let { PinyinUtils.isSentenceEnd(it) } == true
        val nextOffset = if (endsWithPunct) sentenceIdx else sentenceIdx + 1
        return tokens to nextOffset
    }

    /**
     * Synthesizes a best-effort tone-marked Pinyin string for unknown words or characters,
     * using built-in entries first and Android ICU Han-Latin transliteration (API 29+) for
     * every remaining CJK character.
     */
    fun fallbackPinyin(hanzi: String): String {
        if (hanzi.isEmpty()) return ""
        return hanzi.map { ch ->
            val key = ch.toString()
            entryMap[key]?.pinyin?.split(' ')?.firstOrNull()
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
     * Builds an instant offline character-by-character breakdown for unknown multi-character words.
     */
    fun characterBreakdown(
        hanzi: String,
        savedWords: Map<String, SavedWordEntity> = emptyMap()
    ): String {
        if (hanzi.length < 2) return ""
        val parts = hanzi.mapNotNull { ch ->
            val key = ch.toString()
            val entry = savedWords[key]?.let {
                DictionaryEntry(it.hanzi, it.pinyin, it.definition, it.hskLevel)
            } ?: entryMap[key] ?: return@mapNotNull null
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
