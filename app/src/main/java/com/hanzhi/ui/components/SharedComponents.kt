package com.hanzhi.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.hanzhi.R
import com.hanzhi.data.dictionary.PinyinUtils
import com.hanzhi.data.local.PinyinColorConfig
import com.hanzhi.ui.theme.FreqCommonColor
import com.hanzhi.ui.theme.PinyinFontFamily
import com.hanzhi.ui.theme.Tone1Universal
import com.hanzhi.ui.theme.Tone2Universal
import com.hanzhi.ui.theme.Tone3Universal
import com.hanzhi.ui.theme.Tone4Universal
import com.hanzhi.ui.theme.Tone5Universal
import com.hanzhi.ui.theme.hskBadgeColor

fun coverDrawableFor(coverKey: String): Int = when (coverKey) {
    "coffee" -> R.drawable.img_cover_coffee_1798162892138
    "rabbit" -> R.drawable.img_cover_rabbit_1798162893255
    "raincat" -> R.drawable.img_cover_raincat
    "tea" -> R.drawable.img_cover_tea_1798126622309
    "fox" -> R.drawable.img_cover_fox_1798162892116
    "snake" -> R.drawable.img_cover_snake
    "lantern" -> R.drawable.img_cover_lantern_1798126622386
    "horse" -> R.drawable.img_cover_horse_1798162894767
    "mountains" -> R.drawable.img_cover_mountains
    "springrain" -> R.drawable.img_cover_springrain
    "starlight" -> R.drawable.img_cover_starlight_1798126623128
    "guqin" -> R.drawable.img_cover_guqin
    "bookshop" -> R.drawable.img_cover_bookshop_1798162895764
    "stonebridge" -> R.drawable.img_cover_stonebridge
    else -> R.drawable.img_cover_scholar_1798126623838
}

@Composable
fun StoryCoverImage(
    coverKey: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp
) {
    val isRemoteUrl = coverKey.startsWith("http://", ignoreCase = true) ||
        coverKey.startsWith("https://", ignoreCase = true)
    val fallbackResId = coverDrawableFor(if (isRemoteUrl) "scholar" else coverKey)
    val fallbackPainter = if (isRemoteUrl || LocalInspectionMode.current) {
        painterResource(fallbackResId)
    } else {
        null
    }
    AsyncImage(
        model = if (isRemoteUrl) coverKey else fallbackResId,
        contentDescription = contentDescription,
        placeholder = fallbackPainter,
        error = fallbackPainter,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(cornerRadius))
    )
}

@Composable
fun HskBadge(
    level: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    if (level !in 1..7) return
    val baseColor = hskBadgeColor(level)
    val label = if (level == 7) "HSK 7–9" else "HSK $level"
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(baseColor.copy(alpha = 0.14f))
            .border(0.75.dp, baseColor.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 2.dp else 3.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = baseColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun HskRangeBadge(
    label: String,
    level: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val baseColor = hskBadgeColor(level.coerceIn(1, 7))
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(baseColor.copy(alpha = 0.14f))
            .border(0.75.dp, baseColor.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 2.dp else 3.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = baseColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

private val HSK_UNDERLINE_LEVELS = listOf(1, 2, 3, 4, 5, 6, 7)

@Composable
fun HskUnderlineLevelSelector(
    selectedLevels: Set<Int>,
    onToggleLevel: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HSK_UNDERLINE_LEVELS.forEach { level ->
            val selected = level in selectedLevels
            val accent = hskBadgeColor(level)
            val label = if (level == 7) "HSK 7–9" else "HSK $level"
            FilterChip(
                selected = selected,
                onClick = { onToggleLevel(level) },
                label = {
                    Text(
                        text = label,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (selected) accent else accent.copy(alpha = 0.45f))
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = accent.copy(alpha = 0.16f),
                    selectedLabelColor = MaterialTheme.colorScheme.onSurface
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    selectedBorderColor = accent.copy(alpha = 0.65f),
                    selectedBorderWidth = 1.25.dp
                ),
                shape = RoundedCornerShape(10.dp)
            )
        }
    }
}

@Composable
fun FrequencyBadge(
    tier: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    if (tier !in 1..3) return
    val label = when (tier) {
        1 -> "Top 3k"
        2 -> "Top 8k"
        else -> "Common+"
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(FreqCommonColor.copy(alpha = 0.13f))
            .border(0.75.dp, FreqCommonColor.copy(alpha = 0.34f), RoundedCornerShape(6.dp))
            .padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 2.dp else 3.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = FreqCommonColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

val LocalPinyinColors = compositionLocalOf { PinyinColorConfig() }

@Suppress("UNUSED_PARAMETER")
fun defaultToneColorFor(tone: Int, isDark: Boolean = false): Color = when (tone) {
    1 -> Tone1Universal
    2 -> Tone2Universal
    3 -> Tone3Universal
    4 -> Tone4Universal
    else -> Tone5Universal
}

fun toneColorFor(
    tone: Int,
    isDark: Boolean = false,
    config: PinyinColorConfig = PinyinColorConfig()
): Color {
    val custom = config.customToneArgb(tone)
    return if (custom != 0L) Color(custom.toInt()) else defaultToneColorFor(tone, isDark)
}

fun resolvedSolidPinyinColor(
    config: PinyinColorConfig,
    fallbackColor: Color
): Color = if (config.solidColorArgb != 0L) Color(config.solidColorArgb.toInt()) else fallbackColor

fun buildToneColoredPinyin(
    pinyin: String,
    useToneColors: Boolean,
    isDark: Boolean,
    fallbackColor: Color,
    config: PinyinColorConfig = PinyinColorConfig()
): AnnotatedString {
    val syllables = PinyinUtils.splitSyllables(pinyin)
    if (syllables.isEmpty()) return AnnotatedString("")
    if (!useToneColors) {
        val solid = resolvedSolidPinyinColor(config, fallbackColor)
        return buildAnnotatedString {
            withStyle(SpanStyle(color = solid)) {
                append(syllables.joinToString(" "))
            }
        }
    }
    return buildAnnotatedString {
        syllables.forEachIndexed { idx, syllable ->
            if (idx > 0) append(' ')
            val tone = PinyinUtils.toneOfSyllable(syllable)
            val color = toneColorFor(tone, isDark, config)
            withStyle(SpanStyle(color = color)) {
                append(syllable)
            }
        }
    }
}

/**
 * Colors each Hanzi character with the exact same color as its matching pinyin syllable
 * (or the user's custom solid pinyin color when tone coloring is off).
 */
fun buildToneColoredHanzi(
    hanzi: String,
    pinyin: String,
    useToneColors: Boolean,
    isDark: Boolean,
    fallbackColor: Color,
    config: PinyinColorConfig = PinyinColorConfig()
): AnnotatedString {
    if (hanzi.isEmpty()) return AnnotatedString("")
    if (!useToneColors) {
        val solid = resolvedSolidPinyinColor(config, fallbackColor)
        return buildAnnotatedString {
            withStyle(SpanStyle(color = solid)) {
                append(hanzi)
            }
        }
    }
    val syllables = PinyinUtils.splitSyllables(pinyin)
    return buildAnnotatedString {
        var sylIdx = 0
        for (ch in hanzi) {
            if (PinyinUtils.isCjkChar(ch)) {
                val syl = syllables.getOrNull(sylIdx) ?: syllables.lastOrNull()
                if (syl != null) {
                    val tone = PinyinUtils.toneOfSyllable(syl)
                    val color = toneColorFor(tone, isDark, config)
                    withStyle(SpanStyle(color = color)) {
                        append(ch)
                    }
                } else {
                    withStyle(SpanStyle(color = fallbackColor)) {
                        append(ch)
                    }
                }
                sylIdx++
            } else {
                withStyle(SpanStyle(color = fallbackColor)) {
                    append(ch)
                }
            }
        }
    }
}

@Composable
fun ToneColoredPinyinText(
    pinyin: String,
    style: TextStyle,
    useToneColors: Boolean,
    isDark: Boolean,
    fallbackColor: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 2
) {
    val config = LocalPinyinColors.current
    val resolvedColor = if (useToneColors) fallbackColor else resolvedSolidPinyinColor(config, fallbackColor)
    val annotated = remember(pinyin, useToneColors, isDark, fallbackColor, config) {
        buildToneColoredPinyin(pinyin, useToneColors, isDark, fallbackColor, config)
    }
    Text(
        text = annotated,
        style = style.copy(fontFamily = PinyinFontFamily),
        color = resolvedColor,
        maxLines = maxLines,
        modifier = modifier
    )
}

@Composable
fun ToneColoredHanziText(
    hanzi: String,
    pinyin: String,
    style: TextStyle,
    useToneColors: Boolean,
    isDark: Boolean,
    fallbackColor: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
    textAlign: TextAlign? = null
) {
    val config = LocalPinyinColors.current
    val resolvedColor = if (useToneColors) fallbackColor else resolvedSolidPinyinColor(config, fallbackColor)
    val annotated = remember(hanzi, pinyin, useToneColors, isDark, fallbackColor, config) {
        buildToneColoredHanzi(hanzi, pinyin, useToneColors, isDark, fallbackColor, config)
    }
    Text(
        text = annotated,
        style = style,
        color = resolvedColor,
        maxLines = maxLines,
        textAlign = textAlign,
        modifier = modifier
    )
}
