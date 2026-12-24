package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.dictionary.PinyinUtils
import com.example.ui.theme.Tone1Dark
import com.example.ui.theme.Tone1Light
import com.example.ui.theme.Tone2Dark
import com.example.ui.theme.Tone2Light
import com.example.ui.theme.Tone3Dark
import com.example.ui.theme.Tone3Light
import com.example.ui.theme.Tone4Dark
import com.example.ui.theme.Tone4Light
import com.example.ui.theme.Tone5Dark
import com.example.ui.theme.Tone5Light
import com.example.ui.theme.hskBadgeColor

fun coverDrawableFor(coverKey: String): Int = when (coverKey) {
    "tea" -> R.drawable.img_cover_tea_1798126622309
    "lantern" -> R.drawable.img_cover_lantern_1798126622386
    "starlight" -> R.drawable.img_cover_starlight_1798126623128
    else -> R.drawable.img_cover_scholar_1798126623838
}

@Composable
fun StoryCoverImage(
    coverKey: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp
) {
    val resId = coverDrawableFor(coverKey)
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(resId)
    } else {
        null
    }
    AsyncImage(
        model = resId,
        contentDescription = contentDescription,
        placeholder = previewPainter,
        error = previewPainter,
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
    if (level !in 1..6) return
    val baseColor = hskBadgeColor(level)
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
            text = "HSK $level",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = baseColor
        )
    }
}

fun toneColorFor(tone: Int, isDark: Boolean): Color = if (isDark) {
    when (tone) {
        1 -> Tone1Dark
        2 -> Tone2Dark
        3 -> Tone3Dark
        4 -> Tone4Dark
        else -> Tone5Dark
    }
} else {
    when (tone) {
        1 -> Tone1Light
        2 -> Tone2Light
        3 -> Tone3Light
        4 -> Tone4Light
        else -> Tone5Light
    }
}

fun buildToneColoredPinyin(
    pinyin: String,
    useToneColors: Boolean,
    isDark: Boolean,
    fallbackColor: Color
): AnnotatedString {
    if (!useToneColors) return AnnotatedString(pinyin)
    val trimmed = pinyin.trim()
    if (trimmed.isEmpty()) return AnnotatedString("")
    return buildAnnotatedString {
        var i = 0
        val n = trimmed.length
        var first = true
        while (i < n) {
            while (i < n && trimmed[i].isWhitespace()) i++
            val start = i
            while (i < n && !trimmed[i].isWhitespace()) i++
            if (i > start) {
                if (!first) append(' ')
                first = false
                val syllable = trimmed.substring(start, i)
                val tone = PinyinUtils.toneOfSyllable(syllable)
                val color = if (tone in 1..4) toneColorFor(tone, isDark) else fallbackColor
                withStyle(SpanStyle(color = color)) {
                    append(syllable)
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
    Text(
        text = buildToneColoredPinyin(pinyin, useToneColors, isDark, fallbackColor),
        style = style,
        color = fallbackColor,
        maxLines = maxLines,
        modifier = modifier
    )
}
