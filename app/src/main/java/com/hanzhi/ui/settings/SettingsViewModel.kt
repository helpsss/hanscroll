package com.hanzhi.ui.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hanzhi.ai.formatAppCheckDiagnosticMessage
import com.hanzhi.ai.testAppCheckConnection as runAppCheckConnectionTest
import com.hanzhi.audio.ChineseTtsManager
import com.hanzhi.audio.SystemVoiceInfo
import com.hanzhi.audio.TtsState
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
sealed interface AppCheckTestState {
    data object Idle : AppCheckTestState
    data object Testing : AppCheckTestState
    data object Success : AppCheckTestState
    data class Error(val message: String) : AppCheckTestState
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
    private val ttsManager: ChineseTtsManager
) : ViewModel() {

    private val _appCheckTestState = MutableStateFlow<AppCheckTestState>(AppCheckTestState.Idle)
    val appCheckTestState: StateFlow<AppCheckTestState> = _appCheckTestState.asStateFlow()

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

    fun testAppCheckConnection() {
        if (_appCheckTestState.value is AppCheckTestState.Testing) return
        _appCheckTestState.value = AppCheckTestState.Testing
        viewModelScope.launch {
            val result = runAppCheckConnectionTest()
            _appCheckTestState.value = if (result.isSuccess) {
                AppCheckTestState.Success
            } else {
                val err = result.exceptionOrNull()
                    ?: IllegalStateException("App Check attestation failed.")
                AppCheckTestState.Error(formatAppCheckDiagnosticMessage(err, err))
            }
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
