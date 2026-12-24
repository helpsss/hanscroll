package com.example.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ChineseTtsManager
import com.example.audio.NeuralVoicePack
import com.example.audio.PackDownloadState
import com.example.audio.SystemVoiceInfo
import com.example.audio.TtsState
import com.example.data.local.AppDarkMode
import com.example.data.local.DailyStatsEntity
import com.example.data.local.PinyinMode
import com.example.data.local.PreferencesRepository
import com.example.data.local.ReaderSettings
import com.example.data.local.SavedWordEntity
import com.example.data.local.TtsBackendMode
import com.example.data.local.WordStatus
import com.example.data.repository.HanScrollRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: ReaderSettings = ReaderSettings(),
    val ttsState: TtsState = TtsState(),
    val systemVoices: List<SystemVoiceInfo> = emptyList(),
    val neuralPacks: List<NeuralVoicePack> = emptyList(),
    val neuralPackStates: Map<String, PackDownloadState> = emptyMap(),
    val totalArticles: Int = 0,
    val totalSavedWords: Int = 0,
    val masteredWords: Int = 0,
    val totalCharsRead: Int = 0,
    val todayReviews: Int = 0,
    val recentStats: List<DailyStatsEntity> = emptyList(),
    val savedWords: List<SavedWordEntity> = emptyList()
)

class SettingsViewModel(
    private val repository: HanScrollRepository,
    private val preferences: PreferencesRepository,
    private val ttsManager: ChineseTtsManager
) : ViewModel() {

    private val voiceBundleFlow = combine(
        ttsManager.state,
        ttsManager.availableSystemVoices,
        ttsManager.neuralPackStates
    ) { ttsState, sysVoices, packStates ->
        Triple(ttsState, sysVoices, packStates)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.settings,
        voiceBundleFlow,
        repository.articles,
        repository.savedWords,
        repository.recentStats
    ) { settings, (ttsState, sysVoices, packStates), articles, words, stats ->
        val today = repository.todayKey()
        val todayStats = stats.firstOrNull { it.dayKey == today }
        SettingsUiState(
            settings = settings,
            ttsState = ttsState,
            systemVoices = sysVoices,
            neuralPacks = ttsManager.neuralPacks,
            neuralPackStates = packStates,
            totalArticles = articles.size,
            totalSavedWords = words.size,
            masteredWords = words.count { it.status == WordStatus.MASTERED },
            totalCharsRead = stats.sumOf { it.charactersRead },
            todayReviews = todayStats?.reviewsCompleted ?: 0,
            recentStats = stats,
            savedWords = words
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = SettingsUiState(neuralPacks = ttsManager.neuralPacks)
    )

    fun setAppDarkMode(mode: AppDarkMode) {
        viewModelScope.launch { preferences.updateAppDarkMode(mode) }
    }

    fun setReaderTheme(themeId: String) {
        viewModelScope.launch { preferences.updateReaderTheme(themeId) }
    }

    fun setPinyinMode(mode: PinyinMode) {
        viewModelScope.launch { preferences.updatePinyinMode(mode) }
    }

    fun setWordSpacingDp(spacingDp: Float) {
        viewModelScope.launch { preferences.updateWordSpacingDp(spacingDp) }
    }

    fun setTtsRate(rate: Float) {
        ttsManager.setSpeechRate(rate)
        viewModelScope.launch { preferences.updateTtsSpeechRate(rate) }
    }

    fun setTtsPitch(pitch: Float) {
        ttsManager.setPitch(pitch)
        viewModelScope.launch { preferences.updateTtsPitch(pitch) }
    }

    fun setTtsBackendMode(mode: TtsBackendMode) {
        val s = uiState.value.settings
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, mode, s.ttsSystemVoiceName, s.ttsNeuralPackId)
        viewModelScope.launch { preferences.updateTtsBackendMode(mode) }
    }

    fun setTtsSystemVoice(voiceName: String) {
        val s = uiState.value.settings
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, TtsBackendMode.SYSTEM, voiceName, s.ttsNeuralPackId)
        viewModelScope.launch {
            preferences.updateTtsSystemVoiceName(voiceName)
            preferences.updateTtsBackendMode(TtsBackendMode.SYSTEM)
        }
    }

    fun refreshSystemVoices() {
        ttsManager.refreshSystemVoices()
    }

    fun selectNeuralPack(packId: String) {
        val s = uiState.value.settings
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, TtsBackendMode.NEURAL_ONNX, s.ttsSystemVoiceName, packId)
        viewModelScope.launch {
            preferences.updateTtsNeuralPackId(packId)
            preferences.updateTtsBackendMode(TtsBackendMode.NEURAL_ONNX)
        }
    }

    fun downloadNeuralPack(packId: String) {
        ttsManager.downloadNeuralPack(packId) {
            selectNeuralPack(packId)
        }
    }

    fun cancelNeuralPackDownload(packId: String) {
        ttsManager.cancelNeuralPackDownload(packId)
    }

    fun deleteNeuralPack(packId: String) {
        ttsManager.deleteNeuralPack(packId)
    }

    fun setDailyGoal(goal: Int) {
        viewModelScope.launch { preferences.updateDailyGoalWords(goal) }
    }

    fun setShowHskUnderlines(enabled: Boolean) {
        viewModelScope.launch { preferences.updateShowHskUnderlines(enabled) }
    }

    fun setShowCommonFreqUnderlines(enabled: Boolean) {
        viewModelScope.launch { preferences.updateShowCommonFreqUnderlines(enabled) }
    }

    fun setToneColorPinyin(enabled: Boolean) {
        viewModelScope.launch { preferences.updateToneColorPinyin(enabled) }
    }

    fun setPinyinSolidColor(argb: Long) {
        viewModelScope.launch { preferences.updatePinyinSolidColor(argb) }
    }

    fun setPinyinToneColor(tone: Int, argb: Long) {
        viewModelScope.launch { preferences.updatePinyinToneColor(tone, argb) }
    }

    fun resetPinyinColors() {
        viewModelScope.launch { preferences.resetPinyinColors() }
    }

    fun testMandarinVoice() {
        val s = uiState.value.settings
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, s.ttsBackendMode, s.ttsSystemVoiceName, s.ttsNeuralPackId)
        ttsManager.speakWord("欢迎使用册汀阅读，春风拂面，读书正当时。")
    }

    fun exportVocabularyText(): String = repository.formatWordsForExport(uiState.value.savedWords)
}
