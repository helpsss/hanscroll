package com.example.data.dictionary

import androidx.compose.runtime.Immutable

@Immutable
data class DictionaryReading(
    val pinyin: String,
    val definition: String
)

@Immutable
data class DictionaryEntry(
    val hanzi: String,
    val pinyin: String,
    val definition: String,
    /** Official HSK 3.0 level: 1..6 = HSK 1-6, 7 = HSK Band 7-9, 0 = outside HSK 3.0. */
    val hskLevel: Int = 0,
    /** SUBTLEX-CH frequency tier: 1 = Top 3k, 2 = Top 8k, 3 = Top 20k, 0 = unranked. */
    val frequencyTier: Int = 0
) {
    val pinyinPlain: String
        get() = PinyinUtils.stripTones(pinyin)

    /**
     * Clean primary sense without trailing ` | Also: [...]` alternate readings,
     * ideal for beginner-friendly HSK flashcards.
     */
    val primaryDefinition: String
        get() = definition.substringBefore(" | Also:").trim()

    val hasAlternateReadings: Boolean
        get() = definition.contains(" | Also:")

    /**
     * Parses the primary reading and all `[pinyin] gloss` alternate readings
     * directly from the CC-CEDICT entry without hardcoding definitions.
     */
    fun allReadings(): List<DictionaryReading> {
        val primaryDef = primaryDefinition
        val result = ArrayList<DictionaryReading>(4)
        result.add(DictionaryReading(pinyin = pinyin.trim(), definition = primaryDef))
        val altPart = definition.substringAfter(" | Also:", "").trim()
        if (altPart.isEmpty()) return result

        for (match in ALT_READING_REGEX.findAll(altPart)) {
            val altPy = match.groupValues[1].trim()
            val altDef = match.groupValues[2].trim().trimEnd(';').trim()
            if (altPy.isNotEmpty() && altDef.isNotEmpty()) {
                result.add(DictionaryReading(pinyin = altPy, definition = altDef))
            }
        }
        return result
    }

    /**
     * Promotes the reading matching [targetPinyin] (exact tone match) from CC-CEDICT's
     * alternate readings to the primary reading while preserving all other readings under `| Also:`.
     */
    fun withPreferredReading(targetPinyin: String): DictionaryEntry {
        val normalizedTarget = normalizeTonePinyin(targetPinyin)
        if (normalizedTarget.isEmpty()) return this
        if (normalizeTonePinyin(pinyin) == normalizedTarget) return this

        val readings = allReadings()
        if (readings.size <= 1) return this
        val matchIdx = readings.indexOfFirst { normalizeTonePinyin(it.pinyin) == normalizedTarget }
        if (matchIdx <= 0) return this

        val chosen = readings[matchIdx]
        val remaining = buildList(readings.size - 1) {
            for (i in readings.indices) {
                if (i != matchIdx) add(readings[i])
            }
        }
        val rebuiltDef = if (remaining.isEmpty()) {
            chosen.definition
        } else {
            val also = remaining.joinToString("; ") { "[${it.pinyin}] ${it.definition}" }
            "${chosen.definition} | Also: $also"
        }
        return copy(pinyin = chosen.pinyin, definition = rebuiltDef)
    }

    val hskBadgeLabel: String
        get() = when {
            hskLevel in 1..6 -> "HSK $hskLevel"
            hskLevel == 7 -> "HSK 7–9"
            else -> ""
        }

    val frequencyBadgeLabel: String
        get() = when (frequencyTier) {
            1 -> "Top 3k"
            2 -> "Top 8k"
            3 -> "Common+"
            else -> ""
        }

    companion object {
        private val ALT_READING_REGEX = Regex("""\[([^\]]+)]\s*([^\[]+)""")

        internal fun normalizeTonePinyin(raw: String): String =
            raw.trim().lowercase().replace("u:", "ü").replace('v', 'ü')
    }
}

@Immutable
data class TextToken(
    val text: String,
    val isCjk: Boolean,
    val sentenceIndex: Int,
    val entry: DictionaryEntry? = null,
    val isSaved: Boolean = false,
    val isDetectedName: Boolean = false
)
