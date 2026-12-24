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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.PinyinMode
import com.example.data.local.ReaderSettings
import com.example.ui.components.PinyinColorPickerSection
import com.example.ui.theme.InkReaderPalette
import com.example.ui.theme.JadeReaderPalette
import com.example.ui.theme.PaperReaderPalette
import com.example.ui.theme.PureReaderPalette
import com.example.ui.theme.readerPaletteFor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsSheet(
    settings: ReaderSettings,
    onSelectTheme: (String) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineSpacingChange: (Float) -> Unit,
    onPinyinModeChange: (PinyinMode) -> Unit,
    onToggleHskUnderlines: (Boolean) -> Unit,
    onToggleToneColors: (Boolean) -> Unit,
    onSelectSolidPinyinColor: (Long) -> Unit,
    onSelectTonePinyinColor: (Int, Long) -> Unit,
    onResetPinyinColors: () -> Unit,
    onToggleSpacedWords: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val themes = listOf(PaperReaderPalette, PureReaderPalette, JadeReaderPalette, InkReaderPalette)
    val activePalette = readerPaletteFor(settings.readerThemeId)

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

            // Theme swatches
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Canvas Theme", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    themes.forEach { palette ->
                        val selected = settings.readerThemeId == palette.id
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.background)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectTheme(palette.id) }
                                .padding(vertical = 12.dp)
                                .testTag("theme_swatch_${palette.id.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(palette.text)
                            )
                            Text(
                                text = palette.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.text,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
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
                    Text(String.format("%.2f×", settings.lineSpacingMultiplier), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onBackground)
                }
                Slider(
                    value = settings.lineSpacingMultiplier,
                    onValueChange = onLineSpacingChange,
                    valueRange = 1.3f..2.2f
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

            // Custom Pinyin Colour Picker
            PinyinColorPickerSection(
                useToneColors = settings.toneColorPinyin,
                colors = settings.pinyinColors,
                isDark = activePalette.isDark,
                onToggleToneColors = onToggleToneColors,
                onSelectSolidColor = onSelectSolidPinyinColor,
                onSelectToneColor = onSelectTonePinyinColor,
                onResetColors = onResetPinyinColors
            )

            // Toggles
            ToggleRow("HSK level underlines", settings.showHskUnderlines, onToggleHskUnderlines)
            ToggleRow("Extra word spacing", settings.spacedWords, onToggleSpacedWords)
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
            color = MaterialTheme.colorScheme.onBackground
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
