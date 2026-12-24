package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "hanscroll_prefs")

enum class PinyinMode(val label: String) {
    ALWAYS("Always"),
    HSK3_PLUS("HSK 3+"),
    SAVED_ONLY("Saved"),
    OFF("Off")
}

enum class AppDarkMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class FlashcardStudyMode(val label: String, val shortLabel: String) {
    RECOGNITION("Hanzi → Meaning", "Read"),
    RECALL("Meaning → Hanzi", "Recall"),
    LISTENING("Audio → Meaning", "Listen")
}

data class ReaderSettings(
    val readerThemeId: String = "PAPER",
    val fontSizeSp: Float = 22f,
    val lineSpacingMultiplier: Float = 1.65f,
    val pinyinMode: PinyinMode = PinyinMode.ALWAYS,
    val showHskUnderlines: Boolean = true,
    val toneColorPinyin: Boolean = true,
    val spacedWords: Boolean = false,
    val ttsSpeechRate: Float = 0.95f,
    val dailyGoalWords: Int = 10,
    val appDarkMode: AppDarkMode = AppDarkMode.SYSTEM,
    val fsrsDesiredRetention: Float = 0.90f,
    val flashcardAutoPlayAudio: Boolean = false,
    val flashcardStudyMode: FlashcardStudyMode = FlashcardStudyMode.RECOGNITION,
    val flashcardShowExampleOnFront: Boolean = false,
    val flashcardNewCardsPerDay: Int = 20,
    val flashcardMaxReviewsPerDay: Int = 100
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val READER_THEME = stringPreferencesKey("reader_theme")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_SPACING = floatPreferencesKey("line_spacing")
        val PINYIN_MODE = stringPreferencesKey("pinyin_mode")
        val SHOW_HSK_UNDERLINES = booleanPreferencesKey("show_hsk_underlines")
        val TONE_COLOR_PINYIN = booleanPreferencesKey("tone_color_pinyin")
        val SPACED_WORDS = booleanPreferencesKey("spaced_words")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val DAILY_GOAL_WORDS = intPreferencesKey("daily_goal_words")
        val APP_DARK_MODE = stringPreferencesKey("app_dark_mode")
        val FSRS_RETENTION = floatPreferencesKey("fsrs_retention")
        val FC_AUTO_AUDIO = booleanPreferencesKey("fc_auto_audio")
        val FC_STUDY_MODE = stringPreferencesKey("fc_study_mode")
        val FC_EXAMPLE_FRONT = booleanPreferencesKey("fc_example_front")
        val FC_NEW_PER_DAY = intPreferencesKey("fc_new_per_day")
        val FC_MAX_REVIEWS = intPreferencesKey("fc_max_reviews")
    }

    val settings: Flow<ReaderSettings> = context.dataStore.data.map { prefs ->
        val pinyinMode = prefs[Keys.PINYIN_MODE]?.let { raw ->
            PinyinMode.entries.firstOrNull { it.name == raw }
        } ?: PinyinMode.ALWAYS

        val darkMode = prefs[Keys.APP_DARK_MODE]?.let { raw ->
            AppDarkMode.entries.firstOrNull { it.name == raw }
        } ?: AppDarkMode.SYSTEM

        val studyMode = prefs[Keys.FC_STUDY_MODE]?.let { raw ->
            FlashcardStudyMode.entries.firstOrNull { it.name == raw }
        } ?: FlashcardStudyMode.RECOGNITION

        ReaderSettings(
            readerThemeId = prefs[Keys.READER_THEME] ?: "PAPER",
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 22f).coerceIn(16f, 34f),
            lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: 1.65f).coerceIn(1.3f, 2.2f),
            pinyinMode = pinyinMode,
            showHskUnderlines = prefs[Keys.SHOW_HSK_UNDERLINES] ?: true,
            toneColorPinyin = prefs[Keys.TONE_COLOR_PINYIN] ?: true,
            spacedWords = prefs[Keys.SPACED_WORDS] ?: false,
            ttsSpeechRate = (prefs[Keys.TTS_SPEECH_RATE] ?: 0.95f).coerceIn(0.6f, 1.8f),
            dailyGoalWords = (prefs[Keys.DAILY_GOAL_WORDS] ?: 10).coerceIn(5, 100),
            appDarkMode = darkMode,
            fsrsDesiredRetention = (prefs[Keys.FSRS_RETENTION] ?: 0.90f).coerceIn(0.75f, 0.97f),
            flashcardAutoPlayAudio = prefs[Keys.FC_AUTO_AUDIO] ?: false,
            flashcardStudyMode = studyMode,
            flashcardShowExampleOnFront = prefs[Keys.FC_EXAMPLE_FRONT] ?: false,
            flashcardNewCardsPerDay = (prefs[Keys.FC_NEW_PER_DAY] ?: 20).coerceIn(5, 200),
            flashcardMaxReviewsPerDay = (prefs[Keys.FC_MAX_REVIEWS] ?: 100).coerceIn(20, 500)
        )
    }

    suspend fun updateReaderTheme(themeId: String) {
        context.dataStore.edit { it[Keys.READER_THEME] = themeId }
    }

    suspend fun updateFontSize(sizeSp: Float) {
        context.dataStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(16f, 34f) }
    }

    suspend fun updateLineSpacing(multiplier: Float) {
        context.dataStore.edit { it[Keys.LINE_SPACING] = multiplier.coerceIn(1.3f, 2.2f) }
    }

    suspend fun updatePinyinMode(mode: PinyinMode) {
        context.dataStore.edit { it[Keys.PINYIN_MODE] = mode.name }
    }

    suspend fun updateShowHskUnderlines(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_HSK_UNDERLINES] = enabled }
    }

    suspend fun updateToneColorPinyin(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TONE_COLOR_PINYIN] = enabled }
    }

    suspend fun updateSpacedWords(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPACED_WORDS] = enabled }
    }

    suspend fun updateTtsSpeechRate(rate: Float) {
        context.dataStore.edit { it[Keys.TTS_SPEECH_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun updateDailyGoalWords(goal: Int) {
        context.dataStore.edit { it[Keys.DAILY_GOAL_WORDS] = goal.coerceIn(5, 100) }
    }

    suspend fun updateAppDarkMode(mode: AppDarkMode) {
        context.dataStore.edit { it[Keys.APP_DARK_MODE] = mode.name }
    }

    suspend fun updateFsrsDesiredRetention(retention: Float) {
        context.dataStore.edit { it[Keys.FSRS_RETENTION] = retention.coerceIn(0.75f, 0.97f) }
    }

    suspend fun updateFlashcardAutoPlayAudio(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FC_AUTO_AUDIO] = enabled }
    }

    suspend fun updateFlashcardStudyMode(mode: FlashcardStudyMode) {
        context.dataStore.edit { it[Keys.FC_STUDY_MODE] = mode.name }
    }

    suspend fun updateFlashcardShowExampleOnFront(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FC_EXAMPLE_FRONT] = enabled }
    }

    suspend fun updateFlashcardNewCardsPerDay(limit: Int) {
        context.dataStore.edit { it[Keys.FC_NEW_PER_DAY] = limit.coerceIn(5, 200) }
    }

    suspend fun updateFlashcardMaxReviewsPerDay(limit: Int) {
        context.dataStore.edit { it[Keys.FC_MAX_REVIEWS] = limit.coerceIn(20, 500) }
    }
}
