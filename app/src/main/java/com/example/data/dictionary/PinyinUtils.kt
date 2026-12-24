package com.example.data.dictionary

object PinyinUtils {

    private val toneMap = mapOf(
        'ā' to ('a' to 1), 'á' to ('a' to 2), 'ǎ' to ('a' to 3), 'à' to ('a' to 4),
        'ē' to ('e' to 1), 'é' to ('e' to 2), 'ě' to ('e' to 3), 'è' to ('e' to 4),
        'ī' to ('i' to 1), 'í' to ('i' to 2), 'ǐ' to ('i' to 3), 'ì' to ('i' to 4),
        'ō' to ('o' to 1), 'ó' to ('o' to 2), 'ǒ' to ('o' to 3), 'ò' to ('o' to 4),
        'ū' to ('u' to 1), 'ú' to ('u' to 2), 'ǔ' to ('u' to 3), 'ù' to ('u' to 4),
        'ǖ' to ('v' to 1), 'ǘ' to ('v' to 2), 'ǚ' to ('v' to 3), 'ǜ' to ('v' to 4),
        'ü' to ('v' to 5),
        'Ā' to ('A' to 1), 'Á' to ('A' to 2), 'Ǎ' to ('A' to 3), 'À' to ('A' to 4),
        'Ē' to ('E' to 1), 'É' to ('E' to 2), 'Ě' to ('E' to 3), 'È' to ('E' to 4),
        'Ī' to ('I' to 1), 'Í' to ('I' to 2), 'Ǐ' to ('I' to 3), 'Ì' to ('I' to 4),
        'Ō' to ('O' to 1), 'Ó' to ('O' to 2), 'Ǒ' to ('O' to 3), 'Ò' to ('O' to 4),
        'Ū' to ('U' to 1), 'Ú' to ('U' to 2), 'Ǔ' to ('U' to 3), 'Ù' to ('U' to 4)
    )

    fun stripTones(pinyin: String): String {
        val sb = StringBuilder(pinyin.length)
        for (c in pinyin) {
            val mapped = toneMap[c]
            if (mapped != null) {
                sb.append(mapped.first.lowercaseChar())
            } else if (!c.isWhitespace()) {
                sb.append(c.lowercaseChar())
            }
        }
        return sb.toString()
    }

    fun toneOfSyllable(syllable: String): Int {
        for (c in syllable) {
            val tone = toneMap[c]?.second
            if (tone != null && tone in 1..4) return tone
        }
        return 5
    }

    fun primaryTone(pinyin: String): Int {
        val first = pinyin.trim().split(' ').firstOrNull() ?: return 5
        return toneOfSyllable(first)
    }

    fun isCjkChar(c: Char): Boolean {
        val code = c.code
        return (code in 0x4E00..0x9FFF) || (code in 0x3400..0x4DBF)
    }

    fun isSentenceEnd(c: Char): Boolean {
        return c == '。' || c == '！' || c == '？' || c == '!' || c == '?' || c == '；' || c == ';'
    }

    fun countCjkChars(text: String): Int = text.count { isCjkChar(it) }

    fun estimateReadingMinutes(cjkCount: Int): Int {
        return ((cjkCount / 90f) + 0.5f).toInt().coerceAtLeast(1)
    }

    fun splitParagraphs(text: String): List<String> {
        return text
            .replace("\r\n", "\n")
            .split(Regex("\n+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun splitSentences(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (c in text) {
            current.append(c)
            if (isSentenceEnd(c) || c == '\n') {
                val sentence = current.toString().trim()
                if (sentence.isNotEmpty()) {
                    result.add(sentence)
                }
                current.clear()
            }
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) result.add(tail)
        return result
    }
}
