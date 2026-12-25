package com.example.ui.reader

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
import com.example.data.local.PinyinMode
import com.example.data.local.ReaderSettings
import com.example.ui.components.HskUnderlineLevelSelector
import com.example.ui.components.PinyinColorPickerSection
import com.example.ui.theme.InkReaderPalette
import com.example.ui.theme.JadeReaderPalette
import com.example.ui.theme.OledReaderPalette
import com.example.ui.theme.PaperReaderPalette
import com.example.ui.theme.PureReaderPalette
import com.example.ui.theme.readerPaletteFor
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

            // Theme swatches (Auto / Light / Dark / OLED)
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

            // Font size slider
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

            // Line spacing slider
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

            // Continuous word spacing slider (0.0 dp .. 10.0 dp, 0.5 dp steps)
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

            // Pinyin display mode
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Pinyin Annotations", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.lazy.LazyRow(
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

            // Custom Pinyin Colour Picker (All 5 Tones)
            PinyinColorPickerSection(
                useToneColors = settings.toneColorPinyin,
                colors = settings.pinyinColors,
                isDark = activePalette.isDark,
                onToggleToneColors = onToggleToneColors,
                onSelectSolidColor = onSelectSolidPinyinColor,
                onSelectToneColor = onSelectTonePinyinColor,
                onResetColors = onResetPinyinColors
            )

            // Underlines toggles
            ToggleRow("HSK 3.0 underlines", settings.showHskUnderlines, onToggleHskUnderlines)
            if (settings.showHskUnderlines) {
                HskUnderlineLevelSelector(
                    selectedLevels = settings.underlineHskLevels,
                    onToggleLevel = onToggleUnderlineHskLevel
                )
            }
            ToggleRow("Common+ everyday words (SUBTLEX-CH)", settings.showCommonFreqUnderlines, onToggleCommonFreqUnderlines)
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
