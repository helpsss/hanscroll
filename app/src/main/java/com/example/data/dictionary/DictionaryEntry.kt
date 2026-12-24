package com.example.data.dictionary

data class DictionaryEntry(
    val hanzi: String,
    val pinyin: String,
    val definition: String,
    val hskLevel: Int = 0
) {
    val pinyinPlain: String
        get() = PinyinUtils.stripTones(pinyin)
}

data class TextToken(
    val text: String,
    val isCjk: Boolean,
    val sentenceIndex: Int,
    val entry: DictionaryEntry? = null,
    val isSaved: Boolean = false,
    val isDetectedName: Boolean = false
)
