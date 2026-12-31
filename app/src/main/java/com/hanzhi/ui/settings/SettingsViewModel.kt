package com.hanzhi.ui.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hanzhi.audio.ChineseTtsManager
import com.hanzhi.audio.SystemVoiceInfo
import com.hanzhi.audio.TtsState
import com.hanzhi.data.backup.HanzhiBackupManager
import com.hanzhi.data.backup.ParsedBackup
import com.hanzhi.data.local.AppDarkMode
import com.hanzhi.data.local.PinyinMode
import com.hanzhi.data.local.ReaderSettings
import com.hanzhi.data.local.SettingsStore
import com.hanzhi.data.repository.LibraryRepository
import com.hanzhi.data.repository.WordbookRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
sealed interface BackupOperationState {
    data object Idle : BackupOperationState
    data class Working(val message: String) : BackupOperationState
    data class ConfirmRestore(val parsed: ParsedBackup) : BackupOperationState
    data class Success(val message: String) : BackupOperationState
    data class Error(val message: String) : BackupOperationState
}

@Immutable
data class SettingsUiState(
    val settings: ReaderSettings = ReaderSettings(),
    val ttsState: TtsState = TtsState(),
    val systemVoices: List<SystemVoiceInfo> = emptyList(),
    val totalArticles: Int = 0,
    val totalSavedWords: Int = 0,
    val matureWords: Int = 0,
    val totalCharsRead: Int = 0,
    val todayReviews: Int = 0
)

class SettingsViewModel(
    private val libraryRepository: LibraryRepository,
    private val wordbookRepository: WordbookRepository,
    private val settingsStore: SettingsStore,
    private val ttsManager: ChineseTtsManager,
    private val backupManager: HanzhiBackupManager
) : ViewModel() {

    private val _backupState = MutableStateFlow<BackupOperationState>(BackupOperationState.Idle)
    val backupState: StateFlow<BackupOperationState> = _backupState.asStateFlow()

    private val voiceBundleFlow = combine(
        ttsManager.state,
        ttsManager.availableSystemVoices
    ) { ttsState, sysVoices ->
        ttsState to sysVoices
    }

    private val countsBundleFlow = combine(
        libraryRepository.articleCount,
        wordbookRepository.savedWordCount,
        wordbookRepository.matureWordCount
    ) { artCount, savedCount, matureCount ->
        Triple(artCount, savedCount, matureCount)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsStore.settings,
        voiceBundleFlow,
        countsBundleFlow,
        libraryRepository.recentStats
    ) { settings, (ttsState, sysVoices), (artCount, savedCount, matureCount), stats ->
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val todayStats = stats.firstOrNull { it.dayKey == today }
        SettingsUiState(
            settings = settings,
            ttsState = ttsState,
            systemVoices = sysVoices,
            totalArticles = artCount,
            totalSavedWords = savedCount,
            matureWords = matureCount,
            totalCharsRead = stats.sumOf { it.charactersRead },
            todayReviews = todayStats?.reviewsCompleted ?: 0
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = SettingsUiState(settings = settingsStore.current)
    )

    fun suggestedBackupFileName(): String = backupManager.suggestedBackupFileName()

    fun createBackupToUri(contentResolver: ContentResolver, uri: Uri) {
        if (_backupState.value is BackupOperationState.Working) return
        _backupState.value = BackupOperationState.Working("Creating backup…")
        viewModelScope.launch {
            try {
                val summary = withContext(Dispatchers.IO) {
                    val outputStream = contentResolver.openOutputStream(uri, "wt")
                        ?: throw IllegalStateException("Could not open destination file for writing.")
                    outputStream.use { stream ->
                        backupManager.exportBackupToStream(stream)
                    }
                }
                _backupState.value = BackupOperationState.Success(
                    "Backup saved (${summary.savedWordCount} cards, ${summary.deckCount} decks, ${summary.articleCount} texts)."
                )
            } catch (e: Throwable) {
                _backupState.value = BackupOperationState.Error(
                    e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Backup failed. Please try another location."
                )
            }
        }
    }

    fun inspectBackupFromUri(contentResolver: ContentResolver, uri: Uri) {
        if (_backupState.value is BackupOperationState.Working) return
        _backupState.value = BackupOperationState.Working("Reading backup file…")
        viewModelScope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val inputStream = contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Could not open selected backup file.")
                    inputStream.use { stream ->
                        backupManager.inspectBackupStream(stream)
                    }
                }
                _backupState.value = BackupOperationState.ConfirmRestore(parsed)
            } catch (e: Throwable) {
                _backupState.value = BackupOperationState.Error(
                    e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Could not read backup file."
                )
            }
        }
    }

    fun confirmPendingRestore() {
        val pending = _backupState.value as? BackupOperationState.ConfirmRestore ?: return
        _backupState.value = BackupOperationState.Working("Restoring data…")
        viewModelScope.launch {
            try {
                val summary = backupManager.restoreParsedBackup(pending.parsed)
                _backupState.value = BackupOperationState.Success(
                    "Restored ${summary.savedWordCount} cards, ${summary.deckCount} decks, ${summary.reviewLogCount} reviews, and ${summary.articleCount} texts."
                )
            } catch (e: Throwable) {
                _backupState.value = BackupOperationState.Error(
                    e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Restore failed. Existing data was kept unchanged."
                )
            }
        }
    }

    fun dismissBackupState() {
        if (_backupState.value !is BackupOperationState.Working) {
            _backupState.value = BackupOperationState.Idle
        }
    }

    fun setAppDarkMode(mode: AppDarkMode) = settingsStore.updateAppDarkMode(mode)

    fun setReaderTheme(themeId: String) = settingsStore.updateReaderTheme(themeId)

    fun setPinyinMode(mode: PinyinMode) = settingsStore.updatePinyinMode(mode)

    fun setWordSpacingDp(spacingDp: Float) = settingsStore.updateWordSpacingDp(spacingDp)

    fun setTtsRate(rate: Float) {
        ttsManager.setSpeechRate(rate)
        settingsStore.updateTtsSpeechRate(rate)
    }

    fun setTtsPitch(pitch: Float) {
        ttsManager.setPitch(pitch)
        settingsStore.updateTtsPitch(pitch)
    }

    fun setTtsSystemVoice(voiceName: String) {
        val s = settingsStore.current
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, voiceName)
        settingsStore.updateTtsSystemVoiceName(voiceName)
    }

    fun refreshSystemVoices() = ttsManager.refreshSystemVoices()

    fun setShowHskUnderlines(enabled: Boolean) = settingsStore.updateShowHskUnderlines(enabled)

    fun toggleUnderlineHskLevel(level: Int) = settingsStore.toggleUnderlineHskLevel(level)

    fun setShowCommonFreqUnderlines(enabled: Boolean) = settingsStore.updateShowCommonFreqUnderlines(enabled)

    fun setToneColorPinyin(enabled: Boolean) = settingsStore.updateToneColorPinyin(enabled)

    fun setPinyinSolidColor(argb: Long) = settingsStore.updatePinyinSolidColor(argb)

    fun setPinyinToneColor(tone: Int, argb: Long) = settingsStore.updatePinyinToneColor(tone, argb)

    fun resetPinyinColors() = settingsStore.resetPinyinColors()

    fun testMandarinVoice() {
        val s = settingsStore.current
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, s.ttsSystemVoiceName)
        ttsManager.speakWord("欢迎使用涵帙阅读，春风拂面，读书正当时。")
    }

    suspend fun exportVocabularyText(): String = withContext(Dispatchers.IO) {
        wordbookRepository.formatWordsForExport(wordbookRepository.getAllSavedWordsSnapshot())
    }
}
