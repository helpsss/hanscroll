package com.hanzhi

import android.content.Context
import com.hanzhi.ai.HanzhiAiService
import com.hanzhi.audio.ChineseTtsManager
import com.hanzhi.data.backup.HanzhiBackupManager
import com.hanzhi.data.dictionary.ChineseDictionary
import com.hanzhi.data.local.HanzhiDatabase
import com.hanzhi.data.local.SettingsStore
import com.hanzhi.data.local.StartupSnapshotCache
import com.hanzhi.data.remote.ArticleFetcher
import com.hanzhi.data.remote.SentenceTranslator
import com.hanzhi.data.remote.SeriesDownloader
import com.hanzhi.data.repository.DailyStatsTracker
import com.hanzhi.data.repository.LibraryRepository
import com.hanzhi.data.repository.SeriesRepository
import com.hanzhi.data.repository.WordbookRepository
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
    private val database = HanzhiDatabase.build(appContext)

    val settingsStore = SettingsStore(appContext)
    val startupCache = StartupSnapshotCache(appContext)
    val backupManager = HanzhiBackupManager(
        database = database,
        settingsStore = settingsStore,
        startupSnapshotCache = startupCache
    )
    val articleFetcher = ArticleFetcher()
    val sentenceTranslator = SentenceTranslator(database.translationCacheDao())
    val aiService = HanzhiAiService(appContext)
    val ttsManager = ChineseTtsManager(appContext)

    private val statsTracker = DailyStatsTracker(database.dailyStatsDao())

    val seriesRepository = SeriesRepository(
        seriesDao = database.seriesDao(),
        seriesChapterDao = database.seriesChapterDao(),
        articleDao = database.articleDao()
    )

    val libraryRepository = LibraryRepository(
        articleDao = database.articleDao(),
        seriesDao = database.seriesDao(),
        seriesChapterDao = database.seriesChapterDao(),
        articleSegmentCacheDao = database.articleSegmentCacheDao(),
        seriesNameDao = database.seriesNameDao(),
        statsTracker = statsTracker,
        seriesRepository = seriesRepository
    )

    val wordbookRepository = WordbookRepository(
        savedWordDao = database.savedWordDao(),
        deckDao = database.flashcardDeckDao(),
        reviewLogDao = database.reviewLogDao(),
        statsTracker = statsTracker,
        database = database
    )

    val seriesDownloader = SeriesDownloader(
        libraryRepository = libraryRepository,
        seriesRepository = seriesRepository,
        articleFetcher = articleFetcher
    )

    init {
        ChineseDictionary.initAsync(appContext)

        appScope.launch {
            libraryRepository.ensureSeeded()
            wordbookRepository.ensureDefaultDeck()
        }

        appScope.launch {
            if (settingsStore.getHsk30SyncVersion() < CURRENT_HSK30_SYNC_VERSION) {
                ChineseDictionary.readyVersion.collect { version ->
                    if (version > 0 && settingsStore.getHsk30SyncVersion() < CURRENT_HSK30_SYNC_VERSION) {
                        wordbookRepository.refreshHsk30InstalledCards()
                        settingsStore.setHsk30SyncVersion(CURRENT_HSK30_SYNC_VERSION)
                    }
                }
            }
        }

        appScope.launch {
            ttsManager.ensureInitialized()
            settingsStore.settings.collect { s ->
                ttsManager.applySettings(
                    speechRate = s.ttsSpeechRate,
                    pitch = s.ttsPitch,
                    systemVoiceName = s.ttsSystemVoiceName
                )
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
        private const val CURRENT_HSK30_SYNC_VERSION = 4

        @Volatile
        private var instance: AppContainer? = null

        fun getInstance(context: Context): AppContainer {
            return instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
        }
    }
}
