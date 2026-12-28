package com.example

import android.content.Context
import com.example.audio.ChineseTtsManager
import com.example.data.dictionary.ChineseDictionary
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.StartupSnapshotCache
import com.example.data.remote.ArticleFetcher
import com.example.data.remote.SentenceTranslator
import com.example.data.remote.SeriesDownloader
import com.example.data.repository.HanScrollRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppContainer private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val database = AppDatabase.getInstance(appContext)

    val preferences = PreferencesRepository(appContext)
    val startupCache = StartupSnapshotCache(appContext)
    val articleFetcher = ArticleFetcher()
    val sentenceTranslator = SentenceTranslator(database.translationCacheDao())
    val ttsManager = ChineseTtsManager(appContext)

    val repository = HanScrollRepository(
        articleDao = database.articleDao(),
        savedWordDao = database.savedWordDao(),
        dailyStatsDao = database.dailyStatsDao(),
        seriesDao = database.seriesDao(),
        seriesChapterDao = database.seriesChapterDao(),
        deckDao = database.flashcardDeckDao(),
        reviewLogDao = database.reviewLogDao(),
        articleSegmentCacheDao = database.articleSegmentCacheDao()
    )
    val seriesDownloader = SeriesDownloader(
        repository = repository,
        articleFetcher = articleFetcher
    )

    init {
        // Kick off dictionary & HanLP loading asynchronously in the background.
        ChineseDictionary.initAsync(appContext)

        // Version-gated one-time background seeding & DB maintenance: runs once per schema/story bump,
        // skipped completely on subsequent cold starts for instant launch.
        appScope.launch {
            val appliedSeed = preferences.getAppliedSeedVersion()
            if (appliedSeed < CURRENT_SEED_VERSION) {
                repository.ensureSeeded()
                preferences.setAppliedSeedVersion(CURRENT_SEED_VERSION)
            }
        }

        // Keep synchronous startup cache & TTS engine synchronized with DataStore in the background.
        appScope.launch {
            ttsManager.ensureInitialized()
            preferences.settings.collect { s ->
                preferences.mirrorSettingsToSyncCache(s)
                ttsManager.applySettings(
                    speechRate = s.ttsSpeechRate,
                    pitch = s.ttsPitch,
                    systemVoiceName = s.ttsSystemVoiceName
                )
            }
        }

        // Version-gated one-time legacy HSK flashcard normalization after dictionary loads.
        appScope.launch {
            ChineseDictionary.readyVersion.collect { ver ->
                if (ver >= 1 && preferences.getAppliedHskRefreshVersion() < CURRENT_HSK_REFRESH_VERSION) {
                    repository.refreshLegacyHskCardsAndExamples()
                    preferences.setAppliedHskRefreshVersion(CURRENT_HSK_REFRESH_VERSION)
                }
            }
        }
    }

    private val _pendingBrowserUrl = MutableStateFlow<String?>(null)
    val pendingBrowserUrl: StateFlow<String?> = _pendingBrowserUrl.asStateFlow()

    fun requestBrowserUrl(url: String) {
        val clean = url.trim()
        if (clean.isNotEmpty()) {
            _pendingBrowserUrl.value = clean
        }
    }

    fun consumeBrowserUrl() {
        _pendingBrowserUrl.value = null
    }

    companion object {
        /** Bump whenever starter stories or DB maintenance migrations change. */
        private const val CURRENT_SEED_VERSION = 2

        /** Bump whenever legacy HSK card refresh logic changes. */
        private const val CURRENT_HSK_REFRESH_VERSION = 2

        @Volatile
        private var instance: AppContainer? = null

        fun getInstance(context: Context): AppContainer {
            return instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
        }
    }
}
