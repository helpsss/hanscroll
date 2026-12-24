package com.example.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ChineseTtsManager
import com.example.audio.TtsState
import com.example.data.local.AppDarkMode
import com.example.data.local.DailyStatsEntity
import com.example.data.local.PinyinMode
import com.example.data.local.PreferencesRepository
import com.example.data.local.ReaderSettings
import com.example.data.local.SavedWordEntity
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

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.settings,
        ttsManager.state,
        repository.articles,
        repository.savedWords,
        repository.recentStats
    ) { settings, ttsState, articles, words, stats ->
        val today = repository.todayKey()
        val todayStats = stats.firstOrNull { it.dayKey == today }
        SettingsUiState(
            settings = settings,
            ttsState = ttsState,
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
        initialValue = SettingsUiState()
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

    fun setTtsRate(rate: Float) {
        ttsManager.setSpeechRate(rate)
        viewModelScope.launch { preferences.updateTtsSpeechRate(rate) }
    }

    fun setDailyGoal(goal: Int) {
        viewModelScope.launch { preferences.updateDailyGoalWords(goal) }
    }

    fun setShowHskUnderlines(enabled: Boolean) {
        viewModelScope.launch { preferences.updateShowHskUnderlines(enabled) }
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
        ttsManager.setSpeechRate(uiState.value.settings.ttsSpeechRate)
        ttsManager.speakWord("欢迎使用汉卷阅读，祝你阅读愉快。")
    }

    fun exportVocabularyText(): String = repository.formatWordsForExport(uiState.value.savedWords)
}
