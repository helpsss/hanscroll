package com.hanzhi.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PinyinMode(val label: String) {
    ALWAYS("All"),
    OFF("Off")
}

enum class AppDarkMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class FlashcardAutoPlayMode(val label: String) {
    NEVER("Never"),
    BEFORE_REVEAL("Before reveal"),
    AFTER_REVEAL("After reveal")
}

/**
 * User-customizable pinyin color configuration.
 * A value of 0L means "use the default theme-aware color".
 */
@Immutable
data class PinyinColorConfig(
    val solidColorArgb: Long = 0L,
    val tone1Argb: Long = 0L,
    val tone2Argb: Long = 0L,
    val tone3Argb: Long = 0L,
    val tone4Argb: Long = 0L,
    val tone5Argb: Long = 0L
) {
    fun customToneArgb(tone: Int): Long = when (tone) {
        1 -> tone1Argb
        2 -> tone2Argb
        3 -> tone3Argb
        4 -> tone4Argb
        else -> tone5Argb
    }

    val hasAnyCustomColor: Boolean
        get() = solidColorArgb != 0L || tone1Argb != 0L || tone2Argb != 0L ||
            tone3Argb != 0L || tone4Argb != 0L || tone5Argb != 0L
}

@Immutable
data class ReaderSettings(
    /** "FOLLOW_APP" syncs Paper/Dark Ink with app dark mode; or explicit PAPER/PURE/JADE/INK/OLED. */
    val readerThemeId: String = "FOLLOW_APP",
    val fontSizeSp: Float = 22f,
    val lineSpacingMultiplier: Float = 1.65f,
    val pinyinMode: PinyinMode = PinyinMode.ALWAYS,
    val showHskUnderlines: Boolean = true,
    /** Which HSK 3.0 bands (1..6, 7 = Band 7–9) show underlines when showHskUnderlines is enabled. */
    val underlineHskLevels: Set<Int> = DEFAULT_UNDERLINE_HSK_LEVELS,
    /** Underlines high-frequency non-HSK everyday words from SUBTLEX-CH (Common+). */
    val showCommonFreqUnderlines: Boolean = true,
    val toneColorPinyin: Boolean = true,
    val pinyinColors: PinyinColorConfig = PinyinColorConfig(),
    /** Continuous inter-word gap in dp (0.0..10.0, balanced default 2.5 dp). */
    val wordSpacingDp: Float = 2.5f,
    val ttsSpeechRate: Float = 0.95f,
    val ttsPitch: Float = 1.0f,
    val ttsSystemVoiceName: String = "",
    val appDarkMode: AppDarkMode = AppDarkMode.SYSTEM,
    val fsrsDesiredRetention: Float = 0.90f,
    val fsrsLearningSteps: String = "1 10",
    val fsrsRelearningSteps: String = "10",
    val fsrsMaxIntervalDays: Int = 36500,
    val fsrsEnableFuzz: Boolean = true,
    val fsrsLeechThreshold: Int = 8,
    val flashcardAutoPlayMode: FlashcardAutoPlayMode = FlashcardAutoPlayMode.NEVER,
    val flashcardHideHanziBeforeReveal: Boolean = false,
    val flashcardNewCardsPerDay: Int = 20,
    val flashcardMaxReviewsPerDay: Int = 100
) {
    companion object {
        val DEFAULT_UNDERLINE_HSK_LEVELS: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7)
    }
}

@Immutable
data class SettingsBackupSnapshot(
    val settings: ReaderSettings,
    val hasBookmarkedOnline: Boolean = false,
    val hsk30SyncVersion: Int = 0
)

/**
 * Single source of truth for user preferences.
 * Reads synchronously on Frame 1 (<1 ms) and exposes a reactive [StateFlow] without DataStore
 * duplication or cold-start theme flicker.
 */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _settings = MutableStateFlow(readAll())
    val settings: StateFlow<ReaderSettings> = _settings.asStateFlow()

    val current: ReaderSettings
        get() = _settings.value

    fun getHasBookmarkedOnline(): Boolean =
        prefs.getBoolean(KEY_HAS_BOOKMARKED_ONLINE, false)

    fun setHasBookmarkedOnline(value: Boolean) {
        if (prefs.getBoolean(KEY_HAS_BOOKMARKED_ONLINE, false) != value) {
            prefs.edit().putBoolean(KEY_HAS_BOOKMARKED_ONLINE, value).apply()
        }
    }

    fun updateReaderTheme(themeId: String) {
        prefs.edit().putString(KEY_READER_THEME, themeId).apply()
        _settings.value = _settings.value.copy(readerThemeId = themeId)
    }

    fun updateFontSize(sizeSp: Float) {
        val clamped = sizeSp.coerceIn(16f, 34f)
        prefs.edit().putFloat(KEY_FONT_SIZE_SP, clamped).apply()
        _settings.value = _settings.value.copy(fontSizeSp = clamped)
    }

    fun updateLineSpacing(multiplier: Float) {
        val clamped = multiplier.coerceIn(1.3f, 2.2f)
        prefs.edit().putFloat(KEY_LINE_SPACING, clamped).apply()
        _settings.value = _settings.value.copy(lineSpacingMultiplier = clamped)
    }

    fun updatePinyinMode(mode: PinyinMode) {
        prefs.edit().putString(KEY_PINYIN_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(pinyinMode = mode)
    }

    fun updateShowHskUnderlines(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_HSK_UNDERLINES, enabled).apply()
        _settings.value = _settings.value.copy(showHskUnderlines = enabled)
    }

    fun toggleUnderlineHskLevel(level: Int) {
        if (level !in 1..7) return
        val currentLevels = _settings.value.underlineHskLevels
        val updated = if (level in currentLevels) currentLevels - level else currentLevels + level
        prefs.edit().putString(KEY_UNDERLINE_HSK_LEVELS, updated.sorted().joinToString(",")).apply()
        _settings.value = _settings.value.copy(underlineHskLevels = updated)
    }

    fun updateShowCommonFreqUnderlines(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_COMMON_FREQ_UNDERLINES, enabled).apply()
        _settings.value = _settings.value.copy(showCommonFreqUnderlines = enabled)
    }

    fun updateToneColorPinyin(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TONE_COLOR_PINYIN, enabled).apply()
        _settings.value = _settings.value.copy(toneColorPinyin = enabled)
    }

    fun updateWordSpacingDp(spacingDp: Float) {
        val clamped = spacingDp.coerceIn(0f, 10f)
        prefs.edit().putFloat(KEY_WORD_SPACING_DP, clamped).apply()
        _settings.value = _settings.value.copy(wordSpacingDp = clamped)
    }

    fun updateTtsSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.55f, 1.8f)
        prefs.edit().putFloat(KEY_TTS_SPEECH_RATE, clamped).apply()
        _settings.value = _settings.value.copy(ttsSpeechRate = clamped)
    }

    fun updateTtsPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.7f, 1.3f)
        prefs.edit().putFloat(KEY_TTS_PITCH, clamped).apply()
        _settings.value = _settings.value.copy(ttsPitch = clamped)
    }

    fun updateTtsSystemVoiceName(voiceName: String) {
        prefs.edit().putString(KEY_TTS_SYSTEM_VOICE, voiceName).apply()
        _settings.value = _settings.value.copy(ttsSystemVoiceName = voiceName)
    }

    fun updateAppDarkMode(mode: AppDarkMode) {
        prefs.edit().putString(KEY_APP_DARK_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(appDarkMode = mode)
    }

    fun updateFsrsDesiredRetention(retention: Float) {
        val clamped = retention.coerceIn(0.75f, 0.97f)
        prefs.edit().putFloat(KEY_FSRS_RETENTION, clamped).apply()
        _settings.value = _settings.value.copy(fsrsDesiredRetention = clamped)
    }

    fun updateFsrsAdvancedDefaults(
        learningSteps: String,
        relearningSteps: String,
        maxIntervalDays: Int,
        enableFuzz: Boolean,
        leechThreshold: Int
    ) {
        val safeLearning = learningSteps.trim().ifBlank { "1 10" }
        val safeRelearning = relearningSteps.trim().ifBlank { "10" }
        val safeMax = maxIntervalDays.coerceIn(7, 36500)
        val safeLeech = leechThreshold.coerceIn(0, 99)
        prefs.edit()
            .putString(KEY_FSRS_LEARNING_STEPS, safeLearning)
            .putString(KEY_FSRS_RELEARNING_STEPS, safeRelearning)
            .putInt(KEY_FSRS_MAX_INTERVAL, safeMax)
            .putBoolean(KEY_FSRS_ENABLE_FUZZ, enableFuzz)
            .putInt(KEY_FSRS_LEECH_THRESHOLD, safeLeech)
            .apply()
        _settings.value = _settings.value.copy(
            fsrsLearningSteps = safeLearning,
            fsrsRelearningSteps = safeRelearning,
            fsrsMaxIntervalDays = safeMax,
            fsrsEnableFuzz = enableFuzz,
            fsrsLeechThreshold = safeLeech
        )
    }

    fun getHsk30SyncVersion(): Int = prefs.getInt(KEY_HSK30_SYNC_VERSION, 0)

    fun setHsk30SyncVersion(version: Int) {
        prefs.edit().putInt(KEY_HSK30_SYNC_VERSION, version).apply()
    }

    fun updateFlashcardAutoPlayMode(mode: FlashcardAutoPlayMode) {
        prefs.edit().putString(KEY_FC_AUTO_AUDIO_MODE, mode.name).apply()
        _settings.value = _settings.value.copy(flashcardAutoPlayMode = mode)
    }

    fun updateFlashcardHideHanziBeforeReveal(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FC_HIDE_HANZI_BEFORE_REVEAL, enabled).apply()
        _settings.value = _settings.value.copy(flashcardHideHanziBeforeReveal = enabled)
    }

    fun updateFlashcardNewCardsPerDay(limit: Int) {
        val clamped = limit.coerceIn(0, 999)
        prefs.edit().putInt(KEY_FC_NEW_PER_DAY, clamped).apply()
        _settings.value = _settings.value.copy(flashcardNewCardsPerDay = clamped)
    }

    fun updateFlashcardMaxReviewsPerDay(limit: Int) {
        val clamped = limit.coerceIn(0, 9999)
        prefs.edit().putInt(KEY_FC_MAX_REVIEWS, clamped).apply()
        _settings.value = _settings.value.copy(flashcardMaxReviewsPerDay = clamped)
    }

    fun updatePinyinSolidColor(argb: Long) {
        prefs.edit().putLong(KEY_PINYIN_SOLID_ARGB, argb).apply()
        val updatedColors = _settings.value.pinyinColors.copy(solidColorArgb = argb)
        _settings.value = _settings.value.copy(pinyinColors = updatedColors)
    }

    fun updatePinyinToneColor(tone: Int, argb: Long) {
        val key = when (tone) {
            1 -> KEY_PINYIN_TONE1_ARGB
            2 -> KEY_PINYIN_TONE2_ARGB
            3 -> KEY_PINYIN_TONE3_ARGB
            4 -> KEY_PINYIN_TONE4_ARGB
            else -> KEY_PINYIN_TONE5_ARGB
        }
        prefs.edit().putLong(key, argb).apply()
        val currentColors = _settings.value.pinyinColors
        val updatedColors = when (tone) {
            1 -> currentColors.copy(tone1Argb = argb)
            2 -> currentColors.copy(tone2Argb = argb)
            3 -> currentColors.copy(tone3Argb = argb)
            4 -> currentColors.copy(tone4Argb = argb)
            else -> currentColors.copy(tone5Argb = argb)
        }
        _settings.value = _settings.value.copy(pinyinColors = updatedColors)
    }

    fun resetPinyinColors() {
        prefs.edit()
            .remove(KEY_PINYIN_SOLID_ARGB)
            .remove(KEY_PINYIN_TONE1_ARGB)
            .remove(KEY_PINYIN_TONE2_ARGB)
            .remove(KEY_PINYIN_TONE3_ARGB)
            .remove(KEY_PINYIN_TONE4_ARGB)
            .remove(KEY_PINYIN_TONE5_ARGB)
            .apply()
        _settings.value = _settings.value.copy(pinyinColors = PinyinColorConfig())
    }

    fun exportSnapshot(): SettingsBackupSnapshot = SettingsBackupSnapshot(
        settings = readAll(),
        hasBookmarkedOnline = getHasBookmarkedOnline(),
        hsk30SyncVersion = getHsk30SyncVersion()
    )

    fun restoreSnapshot(snapshot: SettingsBackupSnapshot) {
        val s = snapshot.settings
        val safeLevels = s.underlineHskLevels.filter { it in 1..7 }.sorted().joinToString(",")
        prefs.edit()
            .clear()
            .putString(KEY_READER_THEME, s.readerThemeId.ifBlank { "FOLLOW_APP" })
            .putFloat(KEY_FONT_SIZE_SP, s.fontSizeSp.coerceIn(16f, 34f))
            .putFloat(KEY_LINE_SPACING, s.lineSpacingMultiplier.coerceIn(1.3f, 2.2f))
            .putString(KEY_PINYIN_MODE, s.pinyinMode.name)
            .putBoolean(KEY_SHOW_HSK_UNDERLINES, s.showHskUnderlines)
            .putString(KEY_UNDERLINE_HSK_LEVELS, safeLevels)
            .putBoolean(KEY_SHOW_COMMON_FREQ_UNDERLINES, s.showCommonFreqUnderlines)
            .putBoolean(KEY_TONE_COLOR_PINYIN, s.toneColorPinyin)
            .putLong(KEY_PINYIN_SOLID_ARGB, s.pinyinColors.solidColorArgb)
            .putLong(KEY_PINYIN_TONE1_ARGB, s.pinyinColors.tone1Argb)
            .putLong(KEY_PINYIN_TONE2_ARGB, s.pinyinColors.tone2Argb)
            .putLong(KEY_PINYIN_TONE3_ARGB, s.pinyinColors.tone3Argb)
            .putLong(KEY_PINYIN_TONE4_ARGB, s.pinyinColors.tone4Argb)
            .putLong(KEY_PINYIN_TONE5_ARGB, s.pinyinColors.tone5Argb)
            .putFloat(KEY_WORD_SPACING_DP, s.wordSpacingDp.coerceIn(0f, 10f))
            .putFloat(KEY_TTS_SPEECH_RATE, s.ttsSpeechRate.coerceIn(0.55f, 1.8f))
            .putFloat(KEY_TTS_PITCH, s.ttsPitch.coerceIn(0.7f, 1.3f))
            .putString(KEY_TTS_SYSTEM_VOICE, s.ttsSystemVoiceName)
            .putString(KEY_APP_DARK_MODE, s.appDarkMode.name)
            .putFloat(KEY_FSRS_RETENTION, s.fsrsDesiredRetention.coerceIn(0.75f, 0.97f))
            .putString(KEY_FSRS_LEARNING_STEPS, s.fsrsLearningSteps.trim().ifBlank { "1 10" })
            .putString(KEY_FSRS_RELEARNING_STEPS, s.fsrsRelearningSteps.trim().ifBlank { "10" })
            .putInt(KEY_FSRS_MAX_INTERVAL, s.fsrsMaxIntervalDays.coerceIn(7, 36500))
            .putBoolean(KEY_FSRS_ENABLE_FUZZ, s.fsrsEnableFuzz)
            .putInt(KEY_FSRS_LEECH_THRESHOLD, s.fsrsLeechThreshold.coerceIn(0, 99))
            .putString(KEY_FC_AUTO_AUDIO_MODE, s.flashcardAutoPlayMode.name)
            .putBoolean(KEY_FC_HIDE_HANZI_BEFORE_REVEAL, s.flashcardHideHanziBeforeReveal)
            .putInt(KEY_FC_NEW_PER_DAY, s.flashcardNewCardsPerDay.coerceIn(0, 999))
            .putInt(KEY_FC_MAX_REVIEWS, s.flashcardMaxReviewsPerDay.coerceIn(0, 9999))
            .putBoolean(KEY_HAS_BOOKMARKED_ONLINE, snapshot.hasBookmarkedOnline)
            .putInt(KEY_HSK30_SYNC_VERSION, snapshot.hsk30SyncVersion.coerceAtLeast(0))
            .commit()
        _settings.value = readAll()
    }

    private fun readAll(): ReaderSettings {
        val pinyinMode = when (prefs.getString(KEY_PINYIN_MODE, null)) {
            PinyinMode.OFF.name -> PinyinMode.OFF
            else -> PinyinMode.ALWAYS
        }
        val darkMode = prefs.getString(KEY_APP_DARK_MODE, null)?.let { raw ->
            AppDarkMode.entries.firstOrNull { it.name == raw }
        } ?: AppDarkMode.SYSTEM
        val underlineLevels = prefs.getString(KEY_UNDERLINE_HSK_LEVELS, null)?.let { raw ->
            if (raw.isBlank()) emptySet()
            else raw.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()
        } ?: ReaderSettings.DEFAULT_UNDERLINE_HSK_LEVELS
        val autoPlayMode = prefs.getString(KEY_FC_AUTO_AUDIO_MODE, null)?.let { raw ->
            FlashcardAutoPlayMode.entries.firstOrNull { it.name == raw }
        } ?: FlashcardAutoPlayMode.NEVER

        return ReaderSettings(
            readerThemeId = prefs.getString(KEY_READER_THEME, "FOLLOW_APP") ?: "FOLLOW_APP",
            fontSizeSp = prefs.getFloat(KEY_FONT_SIZE_SP, 22f).coerceIn(16f, 34f),
            lineSpacingMultiplier = prefs.getFloat(KEY_LINE_SPACING, 1.65f).coerceIn(1.3f, 2.2f),
            pinyinMode = pinyinMode,
            showHskUnderlines = prefs.getBoolean(KEY_SHOW_HSK_UNDERLINES, true),
            underlineHskLevels = underlineLevels,
            showCommonFreqUnderlines = prefs.getBoolean(KEY_SHOW_COMMON_FREQ_UNDERLINES, true),
            toneColorPinyin = prefs.getBoolean(KEY_TONE_COLOR_PINYIN, true),
            pinyinColors = PinyinColorConfig(
                solidColorArgb = prefs.getLong(KEY_PINYIN_SOLID_ARGB, 0L),
                tone1Argb = prefs.getLong(KEY_PINYIN_TONE1_ARGB, 0L),
                tone2Argb = prefs.getLong(KEY_PINYIN_TONE2_ARGB, 0L),
                tone3Argb = prefs.getLong(KEY_PINYIN_TONE3_ARGB, 0L),
                tone4Argb = prefs.getLong(KEY_PINYIN_TONE4_ARGB, 0L),
                tone5Argb = prefs.getLong(KEY_PINYIN_TONE5_ARGB, 0L)
            ),
            wordSpacingDp = prefs.getFloat(KEY_WORD_SPACING_DP, 2.5f).coerceIn(0f, 10f),
            ttsSpeechRate = prefs.getFloat(KEY_TTS_SPEECH_RATE, 0.95f).coerceIn(0.55f, 1.8f),
            ttsPitch = prefs.getFloat(KEY_TTS_PITCH, 1.0f).coerceIn(0.7f, 1.3f),
            ttsSystemVoiceName = prefs.getString(KEY_TTS_SYSTEM_VOICE, "") ?: "",
            appDarkMode = darkMode,
            fsrsDesiredRetention = prefs.getFloat(KEY_FSRS_RETENTION, 0.90f).coerceIn(0.75f, 0.97f),
            fsrsLearningSteps = prefs.getString(KEY_FSRS_LEARNING_STEPS, "1 10")?.takeIf { it.isNotBlank() } ?: "1 10",
            fsrsRelearningSteps = prefs.getString(KEY_FSRS_RELEARNING_STEPS, "10")?.takeIf { it.isNotBlank() } ?: "10",
            fsrsMaxIntervalDays = prefs.getInt(KEY_FSRS_MAX_INTERVAL, 36500).coerceIn(7, 36500),
            fsrsEnableFuzz = prefs.getBoolean(KEY_FSRS_ENABLE_FUZZ, true),
            fsrsLeechThreshold = prefs.getInt(KEY_FSRS_LEECH_THRESHOLD, 8).coerceIn(0, 99),
            flashcardAutoPlayMode = autoPlayMode,
            flashcardHideHanziBeforeReveal = prefs.getBoolean(KEY_FC_HIDE_HANZI_BEFORE_REVEAL, false),
            flashcardNewCardsPerDay = prefs.getInt(KEY_FC_NEW_PER_DAY, 20).coerceIn(0, 999),
            flashcardMaxReviewsPerDay = prefs.getInt(KEY_FC_MAX_REVIEWS, 100).coerceIn(0, 9999)
        )
    }

    companion object {
        private const val PREFS_NAME = "hanzhi_prefs"
        private const val KEY_READER_THEME = "reader_theme"
        private const val KEY_FONT_SIZE_SP = "font_size_sp"
        private const val KEY_LINE_SPACING = "line_spacing"
        private const val KEY_PINYIN_MODE = "pinyin_mode"
        private const val KEY_SHOW_HSK_UNDERLINES = "show_hsk_underlines"
        private const val KEY_UNDERLINE_HSK_LEVELS = "underline_hsk_levels"
        private const val KEY_SHOW_COMMON_FREQ_UNDERLINES = "show_common_freq_underlines"
        private const val KEY_TONE_COLOR_PINYIN = "tone_color_pinyin"
        private const val KEY_WORD_SPACING_DP = "word_spacing_dp"
        private const val KEY_TTS_SPEECH_RATE = "tts_speech_rate"
        private const val KEY_TTS_PITCH = "tts_pitch"
        private const val KEY_TTS_SYSTEM_VOICE = "tts_system_voice"
        private const val KEY_APP_DARK_MODE = "app_dark_mode"
        private const val KEY_FSRS_RETENTION = "fsrs_retention"
        private const val KEY_FSRS_LEARNING_STEPS = "fsrs_learning_steps"
        private const val KEY_FSRS_RELEARNING_STEPS = "fsrs_relearning_steps"
        private const val KEY_FSRS_MAX_INTERVAL = "fsrs_max_interval"
        private const val KEY_FSRS_ENABLE_FUZZ = "fsrs_enable_fuzz"
        private const val KEY_FSRS_LEECH_THRESHOLD = "fsrs_leech_threshold"
        private const val KEY_HSK30_SYNC_VERSION = "hsk30_sync_version"
        private const val KEY_FC_AUTO_AUDIO_MODE = "fc_auto_audio_mode"
        private const val KEY_FC_HIDE_HANZI_BEFORE_REVEAL = "fc_hide_hanzi_before_reveal"
        private const val KEY_FC_NEW_PER_DAY = "fc_new_per_day"
        private const val KEY_FC_MAX_REVIEWS = "fc_max_reviews"
        private const val KEY_PINYIN_SOLID_ARGB = "pinyin_solid_argb"
        private const val KEY_PINYIN_TONE1_ARGB = "pinyin_tone1_argb"
        private const val KEY_PINYIN_TONE2_ARGB = "pinyin_tone2_argb"
        private const val KEY_PINYIN_TONE3_ARGB = "pinyin_tone3_argb"
        private const val KEY_PINYIN_TONE4_ARGB = "pinyin_tone4_argb"
        private const val KEY_PINYIN_TONE5_ARGB = "pinyin_tone5_argb"
        private const val KEY_HAS_BOOKMARKED_ONLINE = "has_bookmarked_online"
    }
}
