package com.example.data.dictionary

import com.example.data.local.SavedWordEntity

/**
 * Resolves offline example sentences for any dictionary entry or flashcard.
 * Priority:
 * 1. Saved context sentence from the user's own reading (with stored pinyin/translation)
 * 2. Curated offline sentence bank (exact key match)
 * 3. Real sentence from the user's downloaded library containing the word
 * 4. Real sentence from the offline corpus containing the word/character
 * 5. Clean natural usage frame fallback (clearly labeled)
 */
object ExampleSentenceProvider {

    fun examplesFor(
        entry: DictionaryEntry,
        libraryBodies: List<String> = emptyList(),
        maxResults: Int = 3
    ): List<ExampleSentence> {
        val result = mutableListOf<ExampleSentence>()
        val seen = HashSet<String>()

        // 1. Direct curated sentences
        ChineseExampleSentences.directMap[entry.hanzi]?.forEach { ex ->
            if (seen.add(ex.chinese) && result.size < maxResults) {
                result.add(ex)
            }
        }

        // 2. Sentences pulled from the user's own library/chapters
        if (result.size < maxResults && libraryBodies.isNotEmpty() && entry.hanzi.isNotBlank()) {
            val fromLib = findInLibrary(entry.hanzi, libraryBodies, maxResults - result.size)
            for (s in fromLib) {
                if (seen.add(s.chinese) && result.size < maxResults) {
                    result.add(s)
                }
            }
        }

        // 3. Substring match across the curated sentence corpus
        if (result.size < maxResults && entry.hanzi.isNotBlank()) {
            for (ex in ChineseExampleSentences.allSentences) {
                if (ex.chinese.contains(entry.hanzi) && seen.add(ex.chinese)) {
                    result.add(ex)
                    if (result.size >= maxResults) break
                }
            }
        }

        // 4. Clean single-character/compound compositional usage fallback if nothing else exists
        if (result.isEmpty()) {
            result.add(buildUsageExample(entry))
        }

        return result
    }

    fun primaryExampleFor(
        hanzi: String,
        pinyin: String,
        definition: String,
        hskLevel: Int = 0,
        libraryBodies: List<String> = emptyList()
    ): ExampleSentence {
        val entry = DictionaryEntry(hanzi, pinyin, definition, hskLevel)
        return examplesFor(entry, libraryBodies, maxResults = 1).first()
    }

    fun exampleForCard(card: SavedWordEntity): ExampleSentence? {
        if (card.contextSentence.isNotBlank()) {
            return ExampleSentence(
                chinese = card.contextSentence,
                pinyin = card.examplePinyin.ifBlank { ChineseDictionary.fallbackPinyin(card.contextSentence) },
                english = card.exampleTranslation,
                sourceLabel = if (card.sourceArticleTitle.isNotBlank()) card.sourceArticleTitle else "Context"
            )
        }
        val direct = ChineseExampleSentences.directMap[card.hanzi]?.firstOrNull()
        if (direct != null) return direct
        val corpus = ChineseExampleSentences.allSentences.firstOrNull { it.chinese.contains(card.hanzi) }
        return corpus
    }

    /**
     * Replaces occurrences of [target] in [sentence] with blanks for Anki-style cloze prompts.
     */
    fun maskWord(sentence: String, target: String): String {
        if (target.isBlank() || !sentence.contains(target)) return sentence
        val blank = "＿".repeat(target.length.coerceIn(1, 4))
        return sentence.replace(target, blank)
    }

    private fun findInLibrary(target: String, bodies: List<String>, limit: Int): List<ExampleSentence> {
        val found = mutableListOf<ExampleSentence>()
        val delims = charArrayOf('。', '！', '？', '\n')
        for (body in bodies) {
            if (!body.contains(target)) continue
            var start = 0
            for (idx in body.indices) {
                val ch = body[idx]
                if (ch in delims) {
                    val raw = body.substring(start, (idx + 1).coerceAtMost(body.length)).trim()
                    if (raw.contains(target) && raw.length in 6..46 && PinyinUtils.countCjkChars(raw) >= 4) {
                        val cleaned = raw.trimStart('“', '”', '"', '「', '『', ' ')
                        if (found.none { it.chinese == cleaned }) {
                            found.add(
                                ExampleSentence(
                                    chinese = cleaned,
                                    pinyin = ChineseDictionary.fallbackPinyin(cleaned),
                                    english = "",
                                    sourceLabel = "From your library"
                                )
                            )
                            if (found.size >= limit) return found
                        }
                    }
                    start = idx + 1
                }
            }
        }
        return found
    }

    private fun buildUsageExample(entry: DictionaryEntry): ExampleSentence {
        val shortDef = entry.definition.substringBefore(';').substringBefore(',').trim()
        val isVerb = shortDef.startsWith("to ", ignoreCase = true)
        return if (isVerb) {
            val bareVerb = shortDef.removePrefix("to ").removePrefix("To ").trim()
            val zh = "他经常${entry.hanzi}。"
            ExampleSentence(
                chinese = zh,
                pinyin = "Tā jīngcháng ${entry.pinyin}.",
                english = "He often $bareVerb.",
                sourceLabel = "Usage pattern"
            )
        } else {
            val zh = "这个句子里有「${entry.hanzi}」。"
            ExampleSentence(
                chinese = zh,
                pinyin = "Zhège jùzi lǐ yǒu \"${entry.pinyin}\".",
                english = "This sentence uses \"${shortDef.ifBlank { entry.hanzi }}\".",
                sourceLabel = "Usage pattern"
            )
        }
    }
}
