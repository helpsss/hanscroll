package com.example.data.dictionary

import com.example.data.local.SavedWordEntity

/**
 * Provides genuine, natural Chinese example sentences with Pinyin and English translations
 * for any dictionary entry or flashcard.
 *
 * Priority order (zero synthetic/fabricated placeholder templates):
 *  1. Real sentences from the user's own reading library (contextual immersion)
 *  2. Official HSK 3.0 syllabus example (10,896 direct word-matched sentences, CC BY 4.0)
 *  3. Bundled Tatoeba Mandarin–English corpus (22,505 native pairs, CC BY 2.0 FR)
 *  4. Curated HSK example list fallback
 *
 * If no genuine sentence exists for a rare/specialized word, returns an empty list / null
 * so the UI cleanly omits the example block rather than showing filler text.
 */
object ExampleSentenceProvider {

    fun isLegacyPlaceholder(chinese: String, english: String = ""): Boolean {
        val zh = chinese.trim()
        val en = english.trim()
        if (zh.startsWith("这个句子里有「")) return true
        if (en.startsWith("This sentence uses \"")) return true
        if (zh.startsWith("他经常") && zh.endsWith("。") && en.startsWith("He often ")) return true
        return false
    }

    fun examplesFor(
        entry: DictionaryEntry,
        libraryBodies: List<String> = emptyList(),
        maxResults: Int = 3
    ): List<ExampleSentence> {
        val hanzi = entry.hanzi.trim()
        if (hanzi.isEmpty()) return emptyList()

        val results = ArrayList<ExampleSentence>(maxResults)
        val seen = HashSet<String>()

        fun addUnique(ex: ExampleSentence) {
            if (results.size < maxResults && seen.add(ex.chinese)) {
                results.add(ex)
            }
        }

        // 1. Official HSK 3.0 direct word-matched example (exact sense & verified pinyin + English)
        TatoebaStore.directExampleFor(hanzi)?.let { addUnique(it) }

        // 2. Real sentences from the user's own reading library
        if (results.size < maxResults && libraryBodies.isNotEmpty() && hanzi.length >= 2) {
            for (body in libraryBodies) {
                if (results.size >= maxResults) break
                if (!body.contains(hanzi)) continue
                for (sentence in PinyinUtils.splitSentences(body)) {
                    val clean = sentence.trim()
                    if (clean.contains(hanzi) && clean.length in 6..42 && !seen.contains(clean)) {
                        addUnique(
                            ExampleSentence(
                                chinese = clean,
                                pinyin = buildSentencePinyin(clean),
                                english = "",
                                sourceLabel = "From your library"
                            )
                        )
                        if (results.size >= maxResults) break
                    }
                }
            }
        }

        // 3. Genuine Tatoeba Mandarin–English pairs
        if (results.size < maxResults) {
            val tatMatches = TatoebaStore.searchTatoeba(
                hanzi = hanzi,
                maxResults = maxResults - results.size,
                excludeChinese = seen
            )
            for (match in tatMatches) {
                val withPinyin = if (match.pinyin.isBlank()) {
                    match.copy(pinyin = buildSentencePinyin(match.chinese))
                } else match
                addUnique(withPinyin)
            }
        }

        // 4. Curated hand-written fallback map
        if (results.size < maxResults) {
            ChineseExampleSentences.directMap[hanzi]?.forEach { addUnique(it) }
        }
        if (results.size < maxResults && hanzi.length >= 2) {
            for (s in ChineseExampleSentences.allSentences) {
                if (s.chinese.contains(hanzi)) {
                    addUnique(s)
                    if (results.size >= maxResults) break
                }
            }
        }

        return results.take(maxResults)
    }

    /**
     * Quick single-sentence lookup for dictionary list previews (zero-allocation when direct match).
     */
    fun quickSnippetFor(hanzi: String): ExampleSentence? {
        if (hanzi.isEmpty()) return null
        return TatoebaStore.directExampleFor(hanzi)
            ?: ChineseExampleSentences.directMap[hanzi]?.firstOrNull()
    }

    /**
     * Returns the best genuine example sentence for saving onto a flashcard,
     * or null if no authentic sentence exists (never fabricates placeholder text).
     */
    fun primaryExampleFor(
        hanzi: String,
        pinyin: String,
        definition: String,
        hskLevel: Int = 0,
        libraryBodies: List<String> = emptyList()
    ): ExampleSentence? {
        val entry = DictionaryEntry(hanzi = hanzi, pinyin = pinyin, definition = definition, hskLevel = hskLevel)
        return examplesFor(entry, libraryBodies, maxResults = 1).firstOrNull()
    }

    /**
     * Resolves a genuine example sentence for a flashcard, automatically ignoring any legacy
     * placeholder sentence and falling back to official HSK 3.0 / Tatoeba examples.
     */
    fun exampleForCard(card: SavedWordEntity): ExampleSentence? {
        val savedZh = card.contextSentence.trim()
        val savedEn = card.exampleTranslation.trim()
        if (savedZh.isNotEmpty() && !isLegacyPlaceholder(savedZh, savedEn)) {
            val py = card.examplePinyin.trim().ifBlank { buildSentencePinyin(savedZh) }
            return ExampleSentence(
                chinese = savedZh,
                pinyin = py,
                english = savedEn,
                sourceLabel = if (card.sourceArticleTitle.isNotBlank()) card.sourceArticleTitle else "Example"
            )
        }
        return primaryExampleFor(
            hanzi = card.hanzi,
            pinyin = card.pinyin,
            definition = card.definition,
            hskLevel = card.hskLevel
        )
    }

    /**
     * Masks the target vocabulary word in a sentence for front-face cloze / recall prompts.
     */
    fun maskWord(sentence: String, word: String): String {
        val cleanWord = word.trim()
        if (sentence.isBlank() || cleanWord.isBlank()) return sentence
        val blank = "＿".repeat(cleanWord.length.coerceIn(2, 4))
        return sentence.replace(cleanWord, blank)
    }

    fun buildSentencePinyin(sentence: String): String {
        val (tokens, _) = ChineseDictionary.segmentParagraph(sentence, emptyMap(), 0)
        val sb = StringBuilder()
        var needSpace = false
        for (tok in tokens) {
            if (tok.isCjk) {
                if (needSpace) sb.append(' ')
                val py = tok.entry?.pinyin?.takeIf { it.isNotBlank() }
                    ?: ChineseDictionary.fallbackPinyin(tok.text)
                sb.append(py)
                needSpace = true
            } else {
                val mapped = tok.text
                    .replace('，', ',')
                    .replace('。', '.')
                    .replace('？', '?')
                    .replace('！', '!')
                    .replace('、', ',')
                    .replace('：', ':')
                    .replace('；', ';')
                sb.append(mapped)
                if (mapped.any { it in ",.?!:;" }) {
                    needSpace = true
                }
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }
}
