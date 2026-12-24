package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PinyinColorConfig

private val PinyinColorSwatches = listOf(
    0xFFE51C23L, // Tone 1 Red (Pleco Light)
    0xFF008000L, // Tone 2 Green (Pleco Light)
    0xFF0044CCL, // Tone 3 Blue (Pleco Light)
    0xFF800080L, // Tone 4 Purple (Pleco Light)
    0xFF808080L, // Neutral Gray
    0xFFFF5252L, // Tone 1 Red (Dark)
    0xFF5CD65CL, // Tone 2 Green (Dark)
    0xFF5C9DFFL, // Tone 3 Blue (Dark)
    0xFFC77DFFL, // Tone 4 Purple (Dark)
    0xFFD97706L, // Amber
    0xFF246A5EL, // Pine Jade
    0xFF00897BL, // Teal
    0xFF1E88E5L, // Cobalt Blue
    0xFFC2185BL, // Rose Magenta
    0xFFEDC072L, // Warm Gold
    0xFFF4F0E8L  // Warm Ivory
)

private val ToneLabels = listOf(
    1 to "T1 ā",
    2 to "T2 á",
    3 to "T3 ǎ",
    4 to "T4 à",
    5 to "T5 a"
)

@Composable
fun PinyinColorPickerSection(
    useToneColors: Boolean,
    colors: PinyinColorConfig,
    isDark: Boolean,
    onToggleToneColors: (Boolean) -> Unit,
    onSelectSolidColor: (Long) -> Unit,
    onSelectToneColor: (Int, Long) -> Unit,
    onResetColors: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTone by remember { mutableIntStateOf(1) }
    var hexInput by remember(selectedTone, useToneColors, colors) {
        val currentArgb = if (useToneColors) {
            toneColorFor(selectedTone, isDark, colors).toArgb()
        } else {
            resolvedSolidPinyinColor(colors, if (isDark) Color(0xFFA59F95) else Color(0xFF625B52)).toArgb()
        }
        mutableStateOf(String.format("#%06X", currentArgb and 0xFFFFFF))
    }
    var hexError by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Pinyin Colour",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (colors.hasAnyCustomColor) {
                TextButton(
                    onClick = onResetColors,
                    modifier = Modifier.testTag("reset_pinyin_colors_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
            }
        }

        // Mode toggle: By Tone vs Single Colour
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = useToneColors,
                onClick = { onToggleToneColors(true) },
                label = { Text("By Tone") },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("pinyin_mode_tones")
            )
            FilterChip(
                selected = !useToneColors,
                onClick = { onToggleToneColors(false) },
                label = { Text("Single Colour") },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("pinyin_mode_solid")
            )
        }

        // Live preview — showcases all 5 Mandarin tones (T1 ā, T2 á, T3 ǎ, T4 à, T5 a) with matching Hanzi!
        val fallback = MaterialTheme.colorScheme.onSurfaceVariant
        val toneExamples = listOf(
            Triple("shū", "书", "T1"),
            Triple("xué", "学", "T2"),
            Triple("hǎo", "好", "T3"),
            Triple("dù", "度", "T4"),
            Triple("ma", "吗", "T5")
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                toneExamples.forEach { (py, hz, tag) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ToneColoredPinyinText(
                            pinyin = py,
                            style = MaterialTheme.typography.labelLarge,
                            useToneColors = useToneColors,
                            isDark = isDark,
                            fallbackColor = fallback,
                            maxLines = 1
                        )
                        ToneColoredHanziText(
                            hanzi = hz,
                            pinyin = py,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
                            useToneColors = useToneColors,
                            isDark = isDark,
                            fallbackColor = fallback,
                            maxLines = 1
                        )
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = fallback.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }

        // Tone selector when in By Tone mode — all 5 tones visible together
        if (useToneColors) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                ToneLabels.forEach { (tone, label) ->
                    val swatchColor = toneColorFor(tone, isDark, colors)
                    val isSelected = selectedTone == tone
                    Surface(
                        onClick = { selectedTone = tone },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("select_tone_$tone")
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                            )
                            Text(
                                text = label,
                                maxLines = 1,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        val activeArgb = if (useToneColors) {
            (toneColorFor(selectedTone, isDark, colors).toArgb().toLong()) and 0xFFFFFFFFL
        } else {
            (resolvedSolidPinyinColor(colors, fallback).toArgb().toLong()) and 0xFFFFFFFFL
        }

        // Color swatches row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(PinyinColorSwatches, key = { it }) { swatchArgb ->
                val isSelected = (activeArgb and 0xFFFFFFL) == (swatchArgb and 0xFFFFFFL)
                val swatchColor = Color(swatchArgb.toInt())
                val luminance = (0.299f * swatchColor.red + 0.587f * swatchColor.green + 0.114f * swatchColor.blue)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            hexError = false
                            if (useToneColors) {
                                onSelectToneColor(selectedTone, swatchArgb)
                            } else {
                                onSelectSolidColor(swatchArgb)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onBackground
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Selected color",
                                tint = if (luminance > 0.55f) Color.Black else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Custom Hex input row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = hexInput,
                onValueChange = { raw ->
                    val cleaned = raw.uppercase().take(7)
                    hexInput = cleaned
                    hexError = false
                },
                label = {
                    Text(if (useToneColors) "Custom hex for T$selectedTone" else "Custom hex colour")
                },
                placeholder = { Text("#2B665D") },
                isError = hexError,
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("pinyin_hex_input")
            )
            OutlinedButton(
                onClick = {
                    val parsed = parseHexColor(hexInput)
                    if (parsed != null) {
                        hexError = false
                        if (useToneColors) {
                            onSelectToneColor(selectedTone, parsed)
                        } else {
                            onSelectSolidColor(parsed)
                        }
                    } else {
                        hexError = true
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("apply_pinyin_hex_button")
            ) {
                Text("Apply")
            }
        }
    }
}

private fun parseHexColor(raw: String): Long? {
    val hex = raw.trim().removePrefix("#")
    if (hex.length != 6 || !hex.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }) return null
    val rgb = hex.toLongOrNull(16) ?: return null
    return 0xFF000000L or rgb
}
