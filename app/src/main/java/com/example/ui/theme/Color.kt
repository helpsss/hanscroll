package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Brand & Ink Palette — Warm Literary Rice Paper + Cinnabar Seal + Pine Jade
val CinnabarPrimary = Color(0xFFB43B2E)
val CinnabarContainer = Color(0xFFFBE6E3)
val OnCinnabarContainer = Color(0xFF5C150E)

val PineJadeSecondary = Color(0xFF2B665D)
val PineJadeContainer = Color(0xFFD9EAE6)
val OnPineJadeContainer = Color(0xFF0E322D)

val OchreTertiary = Color(0xFFA76D1B)
val OchreContainer = Color(0xFFF7EBD4)
val OnOchreContainer = Color(0xFF472B00)

// Light Surface System (Rice Paper)
val RicePaperBg = Color(0xFFFBF7F0)
val WarmParchmentSurface = Color(0xFFF3EDE2)
val ParchmentContainerHigh = Color(0xFFECE4D6)
val InkCharcoal = Color(0xFF1E1B18)
val InkMuted = Color(0xFF625B52)
val HairlineLight = Color(0xFFDCD3C5)

// Dark Surface System (Sumi Ink)
val SumiDarkBg = Color(0xFF141716)
val SumiSurface = Color(0xFF1C2120)
val SumiContainerHigh = Color(0xFF252C2A)
val WarmIvoryText = Color(0xFFF0EAE0)
val WarmIvoryMuted = Color(0xFFA59F95)
val HairlineDark = Color(0xFF343C3A)

// Dark Accents
val CinnabarDark = Color(0xFFF08A7D)
val CinnabarDarkContainer = Color(0xFF5F1E16)
val PineJadeDark = Color(0xFF83C7BB)
val PineJadeDarkContainer = Color(0xFF163D37)
val OchreDark = Color(0xFFE9BA6E)
val OchreDarkContainer = Color(0xFF4A3107)

// Tone Colors for Mandarin Pinyin — standard Pleco Red / Green / Blue / Purple / Gray
val Tone1Light = Color(0xFFE51C23) // 1st tone (ā) — Red
val Tone2Light = Color(0xFF008000) // 2nd tone (á) — Green
val Tone3Light = Color(0xFF0044CC) // 3rd tone (ǎ) — Blue
val Tone4Light = Color(0xFF800080) // 4th tone (à) — Purple
val Tone5Light = Color(0xFF808080) // 5th tone (a) — Gray

val Tone1Dark = Color(0xFFFF5252) // 1st tone (ā) — Red (dark contrast)
val Tone2Dark = Color(0xFF5CD65C) // 2nd tone (á) — Green (dark contrast)
val Tone3Dark = Color(0xFF5C9DFF) // 3rd tone (ǎ) — Blue (dark contrast)
val Tone4Dark = Color(0xFFC77DFF) // 4th tone (à) — Purple (dark contrast)
val Tone5Dark = Color(0xFF9E9E9E) // 5th tone (a) — Gray (dark contrast)

// HSK 3.0 Level & SUBTLEX-CH Frequency Indicator Colors
val Hsk1Color = Color(0xFF2E7D6B)
val Hsk2Color = Color(0xFF3F8A5B)
val Hsk3Color = Color(0xFF2B608A)
val Hsk4Color = Color(0xFF9C6B16)
val Hsk5Color = Color(0xFFC45B2C)
val Hsk6Color = Color(0xFF9E2F3A)
val Hsk7Color = Color(0xFF6B4C9A)       // HSK 3.0 Band 7–9
val FreqCommonColor = Color(0xFF5A7870) // SUBTLEX-CH Common+ (non-HSK high-frequency)

// Dedicated Reader Canvas Themes
data class ReaderPalette(
    val id: String,
    val label: String,
    val background: Color,
    val surface: Color,
    val text: Color,
    val secondaryText: Color,
    val highlightBg: Color,
    val activeSentenceBg: Color,
    val isDark: Boolean
)

val PaperReaderPalette = ReaderPalette(
    id = "PAPER",
    label = "Paper",
    background = Color(0xFFFAF5EA),
    surface = Color(0xFFF1E9DA),
    text = Color(0xFF211C17),
    secondaryText = Color(0xFF6E655A),
    highlightBg = Color(0x28B43B2E),
    activeSentenceBg = Color(0x1EA76D1B),
    isDark = false
)

val PureReaderPalette = ReaderPalette(
    id = "PURE",
    label = "Pure",
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFF4F3F0),
    text = Color(0xFF1A1A1A),
    secondaryText = Color(0xFF6B6B6B),
    highlightBg = Color(0x222B665D),
    activeSentenceBg = Color(0x182B665D),
    isDark = false
)

val JadeReaderPalette = ReaderPalette(
    id = "JADE",
    label = "Jade",
    background = Color(0xFFECF2EC),
    surface = Color(0xFFDFE8DF),
    text = Color(0xFF1C2721),
    secondaryText = Color(0xFF56685E),
    highlightBg = Color(0x262B665D),
    activeSentenceBg = Color(0x1C2B665D),
    isDark = false
)

val InkReaderPalette = ReaderPalette(
    id = "INK",
    label = "Dark Ink",
    background = Color(0xFF161817),
    surface = Color(0xFF212624),
    text = Color(0xFFEDE7DC),
    secondaryText = Color(0xFF9C968B),
    highlightBg = Color(0x38F08A7D),
    activeSentenceBg = Color(0x2CE9BA6E),
    isDark = true
)

val OledReaderPalette = ReaderPalette(
    id = "OLED",
    label = "OLED Black",
    background = Color(0xFF000000),
    surface = Color(0xFF141618),
    text = Color(0xFFE2DDD5),
    secondaryText = Color(0xFF969188),
    highlightBg = Color(0x40F08A7D),
    activeSentenceBg = Color(0x30E9BA6E),
    isDark = true
)

fun readerPaletteFor(themeId: String, isAppDark: Boolean = false): ReaderPalette = when (themeId) {
    "FOLLOW_APP" -> if (isAppDark) InkReaderPalette else PaperReaderPalette
    "PURE" -> PureReaderPalette
    "JADE" -> JadeReaderPalette
    "INK" -> InkReaderPalette
    "OLED" -> OledReaderPalette
    else -> PaperReaderPalette
}

fun hskBadgeColor(level: Int): Color = when (level) {
    1 -> Hsk1Color
    2 -> Hsk2Color
    3 -> Hsk3Color
    4 -> Hsk4Color
    5 -> Hsk5Color
    6 -> Hsk6Color
    7 -> Hsk7Color
    else -> InkMuted
}
