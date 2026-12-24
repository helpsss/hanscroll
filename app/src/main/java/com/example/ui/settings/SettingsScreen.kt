package com.example.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import com.example.ui.components.PinyinColorPickerSection

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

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
                            text = "Local reading desk · All stories & flashcards stay on your device",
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
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                    label = { Text(mode.label) },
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
                        androidx.compose.foundation.lazy.LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(PinyinMode.entries.size) { index ->
                                val mode = PinyinMode.entries[index]
                                FilterChip(
                                    selected = uiState.settings.pinyinMode == mode,
                                    onClick = { viewModel.setPinyinMode(mode) },
                                    label = { Text(mode.label, maxLines = 1) },
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                        SettingsSwitchRow(
                            label = "HSK level underlines",
                            checked = uiState.settings.showHskUnderlines,
                            onCheckedChange = viewModel::setShowHskUnderlines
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

                // Custom Pinyin Colour (applies to Reader, Flashcards, Dictionary)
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

                // Mandarin Audio / TTS
                item(key = "tts_card") {
                    SettingsCard(title = "Mandarin Read-Aloud (TTS)") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Speech speed", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${String.format("%.2f", uiState.settings.ttsSpeechRate).trimEnd('0').trimEnd('.')}×",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = uiState.settings.ttsSpeechRate,
                            onValueChange = viewModel::setTtsRate,
                            valueRange = 0.6f..1.6f
                        )
                        if (uiState.ttsState.statusMessage != null) {
                            Text(
                                text = uiState.ttsState.statusMessage ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = viewModel::testMandarinVoice,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("test_tts_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Mandarin Voice")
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
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "HanScroll Vocabulary Export")
                                    putExtra(Intent.EXTRA_TEXT, viewModel.exportVocabularyText())
                                }
                                context.startActivity(Intent.createChooser(intent, "Export vocabulary"))
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_export_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Export ${uiState.totalSavedWords} Saved Words")
                        }
                    }
                }

                // Open-source dictionary & NLP attribution
                item(key = "credits_card") {
                    SettingsCard(title = "Open-Source Dictionary & Engine") {
                        Text(
                            text = "Offline dictionary powered by CC-CEDICT (121,863 entries, maintained by MDBG, licensed under CC BY-SA 4.0).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Word segmentation and Chinese/foreign name recognition powered by HanLP Portable 1.8.5 (Apache License 2.0).",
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
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
