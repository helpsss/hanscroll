package com.example.ui.settings

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.NeuralVoicePack
import com.example.audio.PackDownloadState
import com.example.data.local.AppDarkMode
import com.example.data.local.PinyinMode
import com.example.data.local.TtsBackendMode
import com.example.ui.components.PinyinColorPickerSection
import java.util.Locale
import kotlin.math.roundToInt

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
                            text = "册汀 · Cètīng — Local reading desk, offline dictionary & on-device voice",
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
                        LazyRow(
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

                        // Word spacing default
                        Column {
                            val snapped = ((uiState.settings.wordSpacingDp * 2f).roundToInt() / 2f).coerceIn(0f, 10f)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Word spacing", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${String.format(Locale.US, "%.1f", snapped)} dp",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = snapped,
                                onValueChange = { raw ->
                                    viewModel.setWordSpacingDp(((raw * 2f).roundToInt() / 2f).coerceIn(0f, 10f))
                                },
                                valueRange = 0f..10f,
                                steps = 19,
                                modifier = Modifier.testTag("settings_word_spacing_slider")
                            )
                        }

                        SettingsSwitchRow(
                            label = "HSK 3.0 underlines (Levels 3–9)",
                            checked = uiState.settings.showHskUnderlines,
                            onCheckedChange = viewModel::setShowHskUnderlines
                        )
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

                // On-Device Mandarin Voice Studio (System TTS + Sherpa-ONNX Neural Packs)
                item(key = "tts_card") {
                    SettingsCard(title = "Mandarin Voice Studio (On-Device)") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TtsBackendMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = uiState.settings.ttsBackendMode == mode,
                                    onClick = { viewModel.setTtsBackendMode(mode) },
                                    label = { Text(mode.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("tts_backend_${mode.name.lowercase()}")
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "ACTIVE VOICE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = uiState.ttsState.activeBackendLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    onClick = viewModel::testMandarinVoice,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("test_tts_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Preview")
                                }
                            }
                        }

                        if (uiState.ttsState.statusMessage != null) {
                            Text(
                                text = uiState.ttsState.statusMessage ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        // Speech speed slider
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Speech speed", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${String.format(Locale.US, "%.2f", uiState.settings.ttsSpeechRate).trimEnd('0').trimEnd('.')}×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = uiState.settings.ttsSpeechRate,
                                onValueChange = viewModel::setTtsRate,
                                valueRange = 0.55f..1.8f,
                                modifier = Modifier.testTag("tts_speed_slider")
                            )
                        }

                        // Voice pitch slider (for System TTS)
                        if (uiState.settings.ttsBackendMode == TtsBackendMode.SYSTEM) {
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Voice pitch", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "${String.format(Locale.US, "%.2f", uiState.settings.ttsPitch).trimEnd('0').trimEnd('.')}×",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = uiState.settings.ttsPitch,
                                    onValueChange = viewModel::setTtsPitch,
                                    valueRange = 0.7f..1.3f,
                                    modifier = Modifier.testTag("tts_pitch_slider")
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Installed Android Mandarin Voices (${uiState.systemVoices.size})",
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

                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item(key = "sys_voice_auto") {
                                    FilterChip(
                                        selected = uiState.settings.ttsSystemVoiceName.isBlank(),
                                        onClick = { viewModel.setTtsSystemVoice("") },
                                        label = { Text("Auto (Best Offline)", maxLines = 1) },
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }
                                items(uiState.systemVoices.size) { index ->
                                    val voice = uiState.systemVoices[index]
                                    FilterChip(
                                        selected = uiState.settings.ttsSystemVoiceName == voice.name,
                                        onClick = { viewModel.setTtsSystemVoice(voice.name) },
                                        label = { Text(voice.displayLabel, maxLines = 1) },
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }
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
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("manage_android_tts_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Manage Android Speech Voices")
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Lightweight On-Device Neural Voice Packs (Sherpa-ONNX INT8)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Lightweight On-Device Neural Voices (13.4 MB each)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Runs 100% locally via Sherpa-ONNX Piper VITS — natural Mandarin phrasing with zero cloud calls.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            uiState.neuralPacks.forEach { pack ->
                                val packState = uiState.neuralPackStates[pack.id] ?: PackDownloadState.NotInstalled
                                val isActive = uiState.settings.ttsBackendMode == TtsBackendMode.NEURAL_ONNX &&
                                    uiState.settings.ttsNeuralPackId == pack.id &&
                                    packState is PackDownloadState.Installed
                                NeuralPackRow(
                                    pack = pack,
                                    state = packState,
                                    isActive = isActive,
                                    onDownload = { viewModel.downloadNeuralPack(pack.id) },
                                    onCancel = { viewModel.cancelNeuralPackDownload(pack.id) },
                                    onSelect = { viewModel.selectNeuralPack(pack.id) },
                                    onDelete = { viewModel.deleteNeuralPack(pack.id) }
                                )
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
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Cètīng Vocabulary Export")
                                    putExtra(Intent.EXTRA_TEXT, viewModel.exportVocabularyText())
                                }
                                context.startActivity(Intent.createChooser(intent, "Export vocabulary"))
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
                            text = "Offline dictionary powered by CC-CEDICT (121,890 entries, MDBG, CC BY-SA 4.0) enriched with Complete HSK 3.0 Vocabulary (Levels 1–9, MIT) and Ghent University SUBTLEX-CH Top 20k corpus frequencies.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Segmentation and character name recognition powered by HanLP Portable 1.8.5 (Apache License 2.0). Optional on-device neural voices powered by Sherpa-ONNX & Piper VITS (Apache 2.0 / MIT).",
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
private fun NeuralPackRow(
    pack: NeuralVoicePack,
    state: PackDownloadState,
    isActive: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = pack.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isActive) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Active neural voice",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = "${pack.voiceProfile} · ${pack.sizeLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when (state) {
                    is PackDownloadState.NotInstalled, is PackDownloadState.Error -> {
                        OutlinedButton(
                            onClick = onDownload,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("download_pack_${pack.id}")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Download")
                        }
                    }
                    is PackDownloadState.Downloading -> {
                        IconButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("cancel_pack_${pack.id}")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel download")
                        }
                    }
                    is PackDownloadState.Extracting -> {
                        Text(
                            text = "Unpacking…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    is PackDownloadState.Installed -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!isActive) {
                                OutlinedButton(
                                    onClick = onSelect,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("select_pack_${pack.id}")
                                ) {
                                    Text("Use")
                                }
                            }
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("delete_pack_${pack.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete ${pack.displayName} pack",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (state is PackDownloadState.Downloading) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = String.format(Locale.US, "Downloading %.1f / %.1f MB…", state.downloadedMb, state.totalMb),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (state is PackDownloadState.Error) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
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
