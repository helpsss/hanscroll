package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "hanscroll_prefs")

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
    val flashcardAutoPlayMode: FlashcardAutoPlayMode = FlashcardAutoPlayMode.NEVER,
    val flashcardNewCardsPerDay: Int = 20,
    val flashcardMaxReviewsPerDay: Int = 100
) {
    companion object {
        val DEFAULT_UNDERLINE_HSK_LEVELS: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7)
    }
}

class PreferencesRepository(private val context: Context) {
    private val syncPrefs by lazy {
        context.getSharedPreferences("hanscroll_theme_sync", Context.MODE_PRIVATE)
    }

    fun getCachedAppDarkMode(): AppDarkMode {
        val raw = syncPrefs.getString("app_dark_mode", null) ?: return AppDarkMode.SYSTEM
        return AppDarkMode.entries.firstOrNull { it.name == raw } ?: AppDarkMode.SYSTEM
    }

    fun getCachedHasBookmarkedOnline(): Boolean =
        syncPrefs.getBoolean("has_bookmarked_online", false)

    fun setCachedHasBookmarkedOnline(value: Boolean) {
        if (syncPrefs.getBoolean("has_bookmarked_online", false) != value) {
            syncPrefs.edit().putBoolean("has_bookmarked_online", value).apply()
        }
    }

    fun getAppliedSeedVersion(): Int = syncPrefs.getInt("applied_seed_version", 0)

    fun setAppliedSeedVersion(version: Int) {
        syncPrefs.edit().putInt("applied_seed_version", version).apply()
    }

    fun getAppliedHskRefreshVersion(): Int = syncPrefs.getInt("applied_hsk_refresh_version", 0)

    fun setAppliedHskRefreshVersion(version: Int) {
        syncPrefs.edit().putInt("applied_hsk_refresh_version", version).apply()
    }

    fun getCachedPinyinColors(): PinyinColorConfig = PinyinColorConfig(
        solidColorArgb = syncPrefs.getLong("pinyin_solid_argb", 0L),
        tone1Argb = syncPrefs.getLong("pinyin_tone1_argb", 0L),
        tone2Argb = syncPrefs.getLong("pinyin_tone2_argb", 0L),
        tone3Argb = syncPrefs.getLong("pinyin_tone3_argb", 0L),
        tone4Argb = syncPrefs.getLong("pinyin_tone4_argb", 0L),
        tone5Argb = syncPrefs.getLong("pinyin_tone5_argb", 0L)
    )

    /**
     * Synchronously returns the complete cached [ReaderSettings] on Frame 1 (<1 ms)
     * so theme, typography, pinyin display, and flashcard options never flicker on cold start.
     */
    fun getCachedSettings(): ReaderSettings {
        val pinyinMode = when (syncPrefs.getString("pinyin_mode", null)) {
            PinyinMode.OFF.name -> PinyinMode.OFF
            else -> PinyinMode.ALWAYS
        }
        val underlineLevels = syncPrefs.getString("underline_hsk_levels", null)?.let { raw ->
            if (raw.isBlank()) emptySet()
            else raw.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()
        } ?: ReaderSettings.DEFAULT_UNDERLINE_HSK_LEVELS
        val autoPlayMode = syncPrefs.getString("fc_auto_audio_mode", null)?.let { raw ->
            FlashcardAutoPlayMode.entries.firstOrNull { it.name == raw }
        } ?: FlashcardAutoPlayMode.NEVER

        return ReaderSettings(
            readerThemeId = syncPrefs.getString("reader_theme", "FOLLOW_APP") ?: "FOLLOW_APP",
            fontSizeSp = syncPrefs.getFloat("font_size_sp", 22f).coerceIn(16f, 34f),
            lineSpacingMultiplier = syncPrefs.getFloat("line_spacing", 1.65f).coerceIn(1.3f, 2.2f),
            pinyinMode = pinyinMode,
            showHskUnderlines = syncPrefs.getBoolean("show_hsk_underlines", true),
            underlineHskLevels = underlineLevels,
            showCommonFreqUnderlines = syncPrefs.getBoolean("show_common_freq_underlines", true),
            toneColorPinyin = syncPrefs.getBoolean("tone_color_pinyin", true),
            pinyinColors = getCachedPinyinColors(),
            wordSpacingDp = syncPrefs.getFloat("word_spacing_dp", 2.5f).coerceIn(0f, 10f),
            ttsSpeechRate = syncPrefs.getFloat("tts_speech_rate", 0.95f).coerceIn(0.55f, 1.8f),
            ttsPitch = syncPrefs.getFloat("tts_pitch", 1.0f).coerceIn(0.7f, 1.3f),
            ttsSystemVoiceName = syncPrefs.getString("tts_system_voice", "") ?: "",
            appDarkMode = getCachedAppDarkMode(),
            fsrsDesiredRetention = syncPrefs.getFloat("fsrs_retention", 0.90f).coerceIn(0.75f, 0.97f),
            flashcardAutoPlayMode = autoPlayMode,
            flashcardNewCardsPerDay = syncPrefs.getInt("fc_new_per_day", 20).coerceIn(0, 999),
            flashcardMaxReviewsPerDay = syncPrefs.getInt("fc_max_reviews", 100).coerceIn(0, 9999)
        )
    }

    fun mirrorSettingsToSyncCache(s: ReaderSettings) {
        syncPrefs.edit()
            .putString("reader_theme", s.readerThemeId)
            .putFloat("font_size_sp", s.fontSizeSp)
            .putFloat("line_spacing", s.lineSpacingMultiplier)
            .putString("pinyin_mode", s.pinyinMode.name)
            .putBoolean("show_hsk_underlines", s.showHskUnderlines)
            .putString("underline_hsk_levels", s.underlineHskLevels.sorted().joinToString(","))
            .putBoolean("show_common_freq_underlines", s.showCommonFreqUnderlines)
            .putBoolean("tone_color_pinyin", s.toneColorPinyin)
            .putFloat("word_spacing_dp", s.wordSpacingDp)
            .putFloat("tts_speech_rate", s.ttsSpeechRate)
            .putFloat("tts_pitch", s.ttsPitch)
            .putString("tts_system_voice", s.ttsSystemVoiceName)
            .putString("app_dark_mode", s.appDarkMode.name)
            .putFloat("fsrs_retention", s.fsrsDesiredRetention)
            .putString("fc_auto_audio_mode", s.flashcardAutoPlayMode.name)
            .putInt("fc_new_per_day", s.flashcardNewCardsPerDay)
            .putInt("fc_max_reviews", s.flashcardMaxReviewsPerDay)
            .putLong("pinyin_solid_argb", s.pinyinColors.solidColorArgb)
            .putLong("pinyin_tone1_argb", s.pinyinColors.tone1Argb)
            .putLong("pinyin_tone2_argb", s.pinyinColors.tone2Argb)
            .putLong("pinyin_tone3_argb", s.pinyinColors.tone3Argb)
            .putLong("pinyin_tone4_argb", s.pinyinColors.tone4Argb)
            .putLong("pinyin_tone5_argb", s.pinyinColors.tone5Argb)
            .apply()
    }

    private object Keys {
        val READER_THEME = stringPreferencesKey("reader_theme")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_SPACING = floatPreferencesKey("line_spacing")
        val PINYIN_MODE = stringPreferencesKey("pinyin_mode")
        val SHOW_HSK_UNDERLINES = booleanPreferencesKey("show_hsk_underlines")
        val UNDERLINE_HSK_LEVELS = stringPreferencesKey("underline_hsk_levels")
        val SHOW_COMMON_FREQ_UNDERLINES = booleanPreferencesKey("show_common_freq_underlines")
        val TONE_COLOR_PINYIN = booleanPreferencesKey("tone_color_pinyin")
        val SPACED_WORDS = booleanPreferencesKey("spaced_words")
        val WORD_SPACING_DP = floatPreferencesKey("word_spacing_dp")
        val TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_SYSTEM_VOICE = stringPreferencesKey("tts_system_voice")
        val APP_DARK_MODE = stringPreferencesKey("app_dark_mode")
        val FSRS_RETENTION = floatPreferencesKey("fsrs_retention")
        val FC_AUTO_AUDIO = booleanPreferencesKey("fc_auto_audio")
        val FC_AUTO_AUDIO_MODE = stringPreferencesKey("fc_auto_audio_mode")
        val FC_NEW_PER_DAY = intPreferencesKey("fc_new_per_day")
        val FC_MAX_REVIEWS = intPreferencesKey("fc_max_reviews")
        val PINYIN_SOLID_ARGB = longPreferencesKey("pinyin_solid_argb")
        val PINYIN_TONE1_ARGB = longPreferencesKey("pinyin_tone1_argb")
        val PINYIN_TONE2_ARGB = longPreferencesKey("pinyin_tone2_argb")
        val PINYIN_TONE3_ARGB = longPreferencesKey("pinyin_tone3_argb")
        val PINYIN_TONE4_ARGB = longPreferencesKey("pinyin_tone4_argb")
        val PINYIN_TONE5_ARGB = longPreferencesKey("pinyin_tone5_argb")
    }

    val settings: Flow<ReaderSettings> = context.dataStore.data.map { prefs ->
        val pinyinMode = when (prefs[Keys.PINYIN_MODE]) {
            PinyinMode.ALWAYS.name -> PinyinMode.ALWAYS
            PinyinMode.OFF.name, "HSK3_PLUS", "SAVED_ONLY" -> PinyinMode.OFF
            else -> PinyinMode.ALWAYS
        }

        val darkMode = prefs[Keys.APP_DARK_MODE]?.let { raw ->
            AppDarkMode.entries.firstOrNull { it.name == raw }
        } ?: AppDarkMode.SYSTEM

        // Smooth migration from legacy boolean spacedWords -> continuous wordSpacingDp
        val resolvedWordSpacing = prefs[Keys.WORD_SPACING_DP]
            ?: if (prefs[Keys.SPACED_WORDS] == true) 5.5f else 2.5f

        val resolvedUnderlineLevels = prefs[Keys.UNDERLINE_HSK_LEVELS]?.let { raw ->
            if (raw.isBlank()) {
                emptySet()
            } else {
                raw.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()
            }
        } ?: ReaderSettings.DEFAULT_UNDERLINE_HSK_LEVELS

        val autoPlayMode = prefs[Keys.FC_AUTO_AUDIO_MODE]?.let { raw ->
            FlashcardAutoPlayMode.entries.firstOrNull { it.name == raw }
        } ?: if (prefs[Keys.FC_AUTO_AUDIO] == true) {
            FlashcardAutoPlayMode.BEFORE_REVEAL
        } else {
            FlashcardAutoPlayMode.NEVER
        }

        ReaderSettings(
            readerThemeId = prefs[Keys.READER_THEME] ?: "FOLLOW_APP",
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 22f).coerceIn(16f, 34f),
            lineSpacingMultiplier = (prefs[Keys.LINE_SPACING] ?: 1.65f).coerceIn(1.3f, 2.2f),
            pinyinMode = pinyinMode,
            showHskUnderlines = prefs[Keys.SHOW_HSK_UNDERLINES] ?: true,
            underlineHskLevels = resolvedUnderlineLevels,
            showCommonFreqUnderlines = prefs[Keys.SHOW_COMMON_FREQ_UNDERLINES] ?: true,
            toneColorPinyin = prefs[Keys.TONE_COLOR_PINYIN] ?: true,
            pinyinColors = PinyinColorConfig(
                solidColorArgb = prefs[Keys.PINYIN_SOLID_ARGB] ?: 0L,
                tone1Argb = prefs[Keys.PINYIN_TONE1_ARGB] ?: 0L,
                tone2Argb = prefs[Keys.PINYIN_TONE2_ARGB] ?: 0L,
                tone3Argb = prefs[Keys.PINYIN_TONE3_ARGB] ?: 0L,
                tone4Argb = prefs[Keys.PINYIN_TONE4_ARGB] ?: 0L,
                tone5Argb = prefs[Keys.PINYIN_TONE5_ARGB] ?: 0L
            ),
            wordSpacingDp = resolvedWordSpacing.coerceIn(0f, 10f),
            ttsSpeechRate = (prefs[Keys.TTS_SPEECH_RATE] ?: 0.95f).coerceIn(0.55f, 1.8f),
            ttsPitch = (prefs[Keys.TTS_PITCH] ?: 1.0f).coerceIn(0.7f, 1.3f),
            ttsSystemVoiceName = prefs[Keys.TTS_SYSTEM_VOICE] ?: "",
            appDarkMode = darkMode,
            fsrsDesiredRetention = (prefs[Keys.FSRS_RETENTION] ?: 0.90f).coerceIn(0.75f, 0.97f),
            flashcardAutoPlayMode = autoPlayMode,
            flashcardNewCardsPerDay = (prefs[Keys.FC_NEW_PER_DAY] ?: 20).coerceIn(0, 999),
            flashcardMaxReviewsPerDay = (prefs[Keys.FC_MAX_REVIEWS] ?: 100).coerceIn(0, 9999)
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

    suspend fun toggleUnderlineHskLevel(level: Int) {
        if (level !in 1..7) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.UNDERLINE_HSK_LEVELS]?.let { raw ->
                if (raw.isBlank()) emptySet()
                else raw.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()
            } ?: ReaderSettings.DEFAULT_UNDERLINE_HSK_LEVELS
            val updated = if (level in current) current - level else current + level
            prefs[Keys.UNDERLINE_HSK_LEVELS] = updated.sorted().joinToString(",")
        }
    }

    suspend fun updateShowCommonFreqUnderlines(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_COMMON_FREQ_UNDERLINES] = enabled }
    }

    suspend fun updateToneColorPinyin(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TONE_COLOR_PINYIN] = enabled }
    }

    suspend fun updateWordSpacingDp(spacingDp: Float) {
        context.dataStore.edit { it[Keys.WORD_SPACING_DP] = spacingDp.coerceIn(0f, 10f) }
    }

    suspend fun updateTtsSpeechRate(rate: Float) {
        context.dataStore.edit { it[Keys.TTS_SPEECH_RATE] = rate.coerceIn(0.55f, 1.8f) }
    }

    suspend fun updateTtsPitch(pitch: Float) {
        context.dataStore.edit { it[Keys.TTS_PITCH] = pitch.coerceIn(0.7f, 1.3f) }
    }

    suspend fun updateTtsSystemVoiceName(voiceName: String) {
        context.dataStore.edit { it[Keys.TTS_SYSTEM_VOICE] = voiceName }
    }

    suspend fun updateAppDarkMode(mode: AppDarkMode) {
        syncPrefs.edit().putString("app_dark_mode", mode.name).apply()
        context.dataStore.edit { it[Keys.APP_DARK_MODE] = mode.name }
    }

    suspend fun updateFsrsDesiredRetention(retention: Float) {
        context.dataStore.edit { it[Keys.FSRS_RETENTION] = retention.coerceIn(0.75f, 0.97f) }
    }

    suspend fun updateFlashcardAutoPlayMode(mode: FlashcardAutoPlayMode) {
        context.dataStore.edit {
            it[Keys.FC_AUTO_AUDIO_MODE] = mode.name
            it.remove(Keys.FC_AUTO_AUDIO)
        }
    }

    suspend fun updateFlashcardNewCardsPerDay(limit: Int) {
        context.dataStore.edit { it[Keys.FC_NEW_PER_DAY] = limit.coerceIn(0, 999) }
    }

    suspend fun updateFlashcardMaxReviewsPerDay(limit: Int) {
        context.dataStore.edit { it[Keys.FC_MAX_REVIEWS] = limit.coerceIn(0, 9999) }
    }

    suspend fun updatePinyinSolidColor(argb: Long) {
        syncPrefs.edit().putLong("pinyin_solid_argb", argb).apply()
        context.dataStore.edit { it[Keys.PINYIN_SOLID_ARGB] = argb }
    }

    suspend fun updatePinyinToneColor(tone: Int, argb: Long) {
        val (prefKey, syncKey) = when (tone) {
            1 -> Keys.PINYIN_TONE1_ARGB to "pinyin_tone1_argb"
            2 -> Keys.PINYIN_TONE2_ARGB to "pinyin_tone2_argb"
            3 -> Keys.PINYIN_TONE3_ARGB to "pinyin_tone3_argb"
            4 -> Keys.PINYIN_TONE4_ARGB to "pinyin_tone4_argb"
            else -> Keys.PINYIN_TONE5_ARGB to "pinyin_tone5_argb"
        }
        syncPrefs.edit().putLong(syncKey, argb).apply()
        context.dataStore.edit { it[prefKey] = argb }
    }

    suspend fun resetPinyinColors() {
        syncPrefs.edit()
            .remove("pinyin_solid_argb")
            .remove("pinyin_tone1_argb")
            .remove("pinyin_tone2_argb")
            .remove("pinyin_tone3_argb")
            .remove("pinyin_tone4_argb")
            .remove("pinyin_tone5_argb")
            .apply()
        context.dataStore.edit {
            it.remove(Keys.PINYIN_SOLID_ARGB)
            it.remove(Keys.PINYIN_TONE1_ARGB)
            it.remove(Keys.PINYIN_TONE2_ARGB)
            it.remove(Keys.PINYIN_TONE3_ARGB)
            it.remove(Keys.PINYIN_TONE4_ARGB)
            it.remove(Keys.PINYIN_TONE5_ARGB)
        }
    }
}
