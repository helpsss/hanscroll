package com.example.data.dictionary

import androidx.compose.runtime.Immutable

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
