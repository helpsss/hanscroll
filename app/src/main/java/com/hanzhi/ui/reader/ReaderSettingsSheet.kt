package com.hanzhi.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hanzhi.data.local.PinyinMode
import com.hanzhi.data.local.ReaderSettings
import com.hanzhi.ui.components.HskUnderlineLevelSelector
import com.hanzhi.ui.components.PinyinColorPickerSection
import com.hanzhi.ui.theme.InkReaderPalette
import com.hanzhi.ui.theme.JadeReaderPalette
import com.hanzhi.ui.theme.OledReaderPalette
import com.hanzhi.ui.theme.PaperReaderPalette
import com.hanzhi.ui.theme.PureReaderPalette
import com.hanzhi.ui.theme.readerPaletteFor
import java.util.Locale
import kotlin.math.roundToInt

private data class ThemeSwatchOption(
    val id: String,
    val label: String,
    val background: Color,
    val textColor: Color
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    settings: ReaderSettings,
    isAppDark: Boolean,
    onSelectTheme: (String) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineSpacingChange: (Float) -> Unit,
    onWordSpacingChange: (Float) -> Unit,
    onPinyinModeChange: (PinyinMode) -> Unit,
    onToggleHskUnderlines: (Boolean) -> Unit,
    onToggleUnderlineHskLevel: (Int) -> Unit,
    onToggleCommonFreqUnderlines: (Boolean) -> Unit,
    onToggleToneColors: (Boolean) -> Unit,
    onSelectSolidPinyinColor: (Long) -> Unit,
    onSelectTonePinyinColor: (Int, Long) -> Unit,
    onResetPinyinColors: () -> Unit,
    characterNamesCount: Int = 0,
    onOpenSeriesNames: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val autoPreview = if (isAppDark) InkReaderPalette else PaperReaderPalette
    val activePalette = readerPaletteFor(settings.readerThemeId, isAppDark)

    val rowOneThemes = listOf(
        ThemeSwatchOption("FOLLOW_APP", "Auto", autoPreview.background, autoPreview.text),
        ThemeSwatchOption(PaperReaderPalette.id, PaperReaderPalette.label, PaperReaderPalette.background, PaperReaderPalette.text),
        ThemeSwatchOption(PureReaderPalette.id, PureReaderPalette.label, PureReaderPalette.background, PureReaderPalette.text)
    )
    val rowTwoThemes = listOf(
        ThemeSwatchOption(JadeReaderPalette.id, JadeReaderPalette.label, JadeReaderPalette.background, JadeReaderPalette.text),
        ThemeSwatchOption(InkReaderPalette.id, InkReaderPalette.label, InkReaderPalette.background, InkReaderPalette.text),
        ThemeSwatchOption(OledReaderPalette.id, OledReaderPalette.label, OledReaderPalette.background, OledReaderPalette.text)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Reading Appearance",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Canvas Theme",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                listOf(rowOneThemes, rowTwoThemes).forEach { rowOptions ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowOptions.forEach { option ->
                            val selected = settings.readerThemeId == option.id
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(option.background)
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onSelectTheme(option.id) }
                                    .padding(vertical = 12.dp, horizontal = 4.dp)
                                    .testTag("theme_swatch_${option.id.lowercase()}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(option.textColor)
                                )
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = option.textColor,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Character Size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${settings.fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onBackground)
                }
                Slider(
                    value = settings.fontSizeSp,
                    onValueChange = onFontSizeChange,
                    valueRange = 16f..34f,
                    modifier = Modifier.testTag("font_size_slider")
                )
            }

            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Line Breathing Room", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(String.format(Locale.US, "%.2f×", settings.lineSpacingMultiplier), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onBackground)
                }
                Slider(
                    value = settings.lineSpacingMultiplier,
                    onValueChange = onLineSpacingChange,
                    valueRange = 1.3f..2.2f
                )
            }

            Column {
                val snappedDp = ((settings.wordSpacingDp * 2f).roundToInt() / 2f).coerceIn(0f, 10f)
                val spacingDescriptor = when {
                    snappedDp <= 0.5f -> "Tight"
                    snappedDp <= 3.5f -> "Balanced"
                    snappedDp <= 6.5f -> "Airy"
                    else -> "Wide"
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Word Spacing", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "${String.format(Locale.US, "%.1f", snappedDp)} dp · $spacingDescriptor",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Slider(
                    value = snappedDp,
                    onValueChange = { raw ->
                        val stepped = ((raw * 2f).roundToInt() / 2f).coerceIn(0f, 10f)
                        onWordSpacingChange(stepped)
                    },
                    valueRange = 0f..10f,
                    steps = 19,
                    modifier = Modifier.testTag("word_spacing_slider")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Pinyin Annotations", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(PinyinMode.entries.size) { index ->
                        val mode = PinyinMode.entries[index]
                        FilterChip(
                            selected = settings.pinyinMode == mode,
                            onClick = { onPinyinModeChange(mode) },
                            label = { Text(mode.label, maxLines = 1, style = MaterialTheme.typography.labelMedium) },
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }
            }

            PinyinColorPickerSection(
                useToneColors = settings.toneColorPinyin,
                colors = settings.pinyinColors,
                isDark = activePalette.isDark,
                onToggleToneColors = onToggleToneColors,
                onSelectSolidColor = onSelectSolidPinyinColor,
                onSelectToneColor = onSelectTonePinyinColor,
                onResetColors = onResetPinyinColors
            )

            ToggleRow("HSK 3.0 underlines", settings.showHskUnderlines, onToggleHskUnderlines)
            if (settings.showHskUnderlines) {
                HskUnderlineLevelSelector(
                    selectedLevels = settings.underlineHskLevels,
                    onToggleLevel = onToggleUnderlineHskLevel
                )
            }
            ToggleRow("Common+ everyday words (SUBTLEX-CH)", settings.showCommonFreqUnderlines, onToggleCommonFreqUnderlines)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .clickable(onClick = onOpenSeriesNames)
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .testTag("settings_manage_names_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Character Names",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (characterNamesCount > 0) {
                            "$characterNamesCount active in this chapter · add or exclude"
                        } else {
                            "Add unrecognized names or remove false positives"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "Manage",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
