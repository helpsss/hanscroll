package com.example.ui.settings

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.AppDarkMode
import com.example.data.local.PinyinMode
import com.example.ui.components.HskUnderlineLevelSelector
import com.example.ui.components.PinyinColorPickerSection
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp, start = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "settings_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "册汀 · Cètīng — Local reading desk & offline dictionary",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Reading Statistics Card
                item(key = "stats_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "READING PROGRESS",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                StatColumn("Shelf", "${uiState.totalArticles}", Modifier.weight(1f))
                                StatColumn("Saved", "${uiState.totalSavedWords}", Modifier.weight(1f))
                                StatColumn("Mastered", "${uiState.masteredWords}", Modifier.weight(1f))
                                StatColumn("Reviews", "${uiState.todayReviews}", Modifier.weight(1f))
                            }
                        }
                    }
                }

                // App Appearance
                item(key = "appearance_card") {
                    SettingsCard(title = "Appearance") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AppDarkMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = uiState.settings.appDarkMode == mode,
                                    onClick = { viewModel.setAppDarkMode(mode) },
                                    label = { Text(mode.label, maxLines = 1) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Reading Defaults
                item(key = "reading_defaults_card") {
                    SettingsCard(title = "Reader Defaults") {
                        Text(
                            text = "Default Pinyin Display",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PinyinMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = uiState.settings.pinyinMode == mode,
                                    onClick = { viewModel.setPinyinMode(mode) },
                                    label = { Text(mode.label, maxLines = 1) },
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }

                        // Word spacing default (local drag state -> persist on release for zero jank)
                        Column {
                            var spacingDraft by remember(uiState.settings.wordSpacingDp) {
                                mutableFloatStateOf(((uiState.settings.wordSpacingDp * 2f).roundToInt() / 2f).coerceIn(0f, 10f))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Word spacing", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${String.format(Locale.US, "%.1f", spacingDraft)} dp",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = spacingDraft,
                                onValueChange = { raw ->
                                    spacingDraft = ((raw * 2f).roundToInt() / 2f).coerceIn(0f, 10f)
                                },
                                onValueChangeFinished = {
                                    viewModel.setWordSpacingDp(spacingDraft)
                                },
                                valueRange = 0f..10f,
                                steps = 19,
                                modifier = Modifier.testTag("settings_word_spacing_slider")
                            )
                        }

                        SettingsSwitchRow(
                            label = "HSK 3.0 underlines",
                            checked = uiState.settings.showHskUnderlines,
                            onCheckedChange = viewModel::setShowHskUnderlines
                        )
                        if (uiState.settings.showHskUnderlines) {
                            HskUnderlineLevelSelector(
                                selectedLevels = uiState.settings.underlineHskLevels,
                                onToggleLevel = viewModel::toggleUnderlineHskLevel
                            )
                        }
                        SettingsSwitchRow(
                            label = "Common+ everyday words (SUBTLEX-CH)",
                            checked = uiState.settings.showCommonFreqUnderlines,
                            onCheckedChange = viewModel::setShowCommonFreqUnderlines
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Daily review goal", style = MaterialTheme.typography.bodyMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { viewModel.setDailyGoal(uiState.settings.dailyGoalWords - 5) }
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease daily goal")
                                }
                                Text(
                                    text = "${uiState.settings.dailyGoalWords}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(
                                    onClick = { viewModel.setDailyGoal(uiState.settings.dailyGoalWords + 5) }
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase daily goal")
                                }
                            }
                        }
                    }
                }

                // Custom Pinyin Colour (All 5 Tones)
                item(key = "pinyin_colors_card") {
                    val isDark = MaterialTheme.colorScheme.background.red < 0.3f
                    SettingsCard(title = "Pinyin & Revealed Hanzi Colour") {
                        PinyinColorPickerSection(
                            useToneColors = uiState.settings.toneColorPinyin,
                            colors = uiState.settings.pinyinColors,
                            isDark = isDark,
                            onToggleToneColors = viewModel::setToneColorPinyin,
                            onSelectSolidColor = viewModel::setPinyinSolidColor,
                            onSelectToneColor = viewModel::setPinyinToneColor,
                            onResetColors = viewModel::resetPinyinColors
                        )
                    }
                }

                // Built-in Android Mandarin Speech (Zero extra APK size)
                item(key = "tts_card") {
                    SettingsCard(title = "Mandarin Speech (Android TTS)") {
                        if (uiState.ttsState.statusMessage != null) {
                            Text(
                                text = uiState.ttsState.statusMessage ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Column {
                            var rateDraft by remember(uiState.settings.ttsSpeechRate) {
                                mutableFloatStateOf(uiState.settings.ttsSpeechRate)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Speech speed", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${String.format(Locale.US, "%.2f", rateDraft).trimEnd('0').trimEnd('.')}×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = rateDraft,
                                onValueChange = { rateDraft = it },
                                onValueChangeFinished = { viewModel.setTtsRate(rateDraft) },
                                valueRange = 0.55f..1.8f,
                                modifier = Modifier.testTag("tts_speed_slider")
                            )
                        }

                        Column {
                            var pitchDraft by remember(uiState.settings.ttsPitch) {
                                mutableFloatStateOf(uiState.settings.ttsPitch)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Voice pitch", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${String.format(Locale.US, "%.2f", pitchDraft).trimEnd('0').trimEnd('.')}×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = pitchDraft,
                                onValueChange = { pitchDraft = it },
                                onValueChangeFinished = { viewModel.setTtsPitch(pitchDraft) },
                                valueRange = 0.7f..1.3f,
                                modifier = Modifier.testTag("tts_pitch_slider")
                            )
                        }

                        if (uiState.systemVoices.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Device Mandarin Voices (${uiState.systemVoices.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = viewModel::refreshSystemVoices,
                                    modifier = Modifier.testTag("refresh_system_voices_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Refresh system voices",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = uiState.settings.ttsSystemVoiceName.isBlank(),
                                    onClick = { viewModel.setTtsSystemVoice("") },
                                    label = { Text("Auto (Best Offline)", maxLines = 1) },
                                    shape = RoundedCornerShape(10.dp)
                                )
                                uiState.systemVoices.forEach { voice ->
                                    FilterChip(
                                        selected = uiState.settings.ttsSystemVoiceName == voice.name,
                                        onClick = { viewModel.setTtsSystemVoice(voice.name) },
                                        label = { Text(voice.displayLabel, maxLines = 1) },
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = viewModel::testMandarinVoice,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("test_tts_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Preview", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                                    val fallbackIntent = Intent("com.android.settings.TTS_SETTINGS")
                                    try {
                                        context.startActivity(installIntent)
                                    } catch (_: Throwable) {
                                        try {
                                            context.startActivity(fallbackIntent)
                                        } catch (_: Throwable) {
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("manage_android_tts_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("System TTS", maxLines = 1)
                            }
                        }
                    }
                }

                // Data Export
                item(key = "export_card") {
                    SettingsCard(title = "Backup & Export") {
                        Text(
                            text = "Share your saved vocabulary list as tab-separated text for Anki or spreadsheets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    val exportText = viewModel.exportVocabularyText()
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Cètīng Vocabulary Export")
                                        putExtra(Intent.EXTRA_TEXT, exportText)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Export vocabulary"))
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_export_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Export ${uiState.totalSavedWords} Saved Words")
                        }
                    }
                }

                // Open-source dictionary, vocabulary & NLP attribution
                item(key = "credits_card") {
                    SettingsCard(title = "Open-Source Data & Engines") {
                        Text(
                            text = "Offline dictionary powered by CC-CEDICT (121k+ entries, MDBG, CC BY-SA 4.0) aligned with the Official HSK 3.0 Syllabus (2025/2026 CLEC Levels 1–9, CC BY 4.0) and Ghent University SUBTLEX-CH Top 20k corpus frequencies.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Example sentences powered by Official HSK 3.0 examples (CC BY 4.0) and the Tatoeba Mandarin–English corpus (CC BY 2.0 FR).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Segmentation and character name recognition powered by HanLP Portable 1.8.5 (Apache License 2.0).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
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
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
