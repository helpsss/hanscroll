package com.example

import android.content.Context
import com.example.audio.ChineseTtsManager
import com.example.data.dictionary.ChineseDictionary
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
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

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val database = AppDatabase.getInstance(appContext)

    val preferences = PreferencesRepository(appContext)
    val articleFetcher = ArticleFetcher()
    val sentenceTranslator = SentenceTranslator(database.translationCacheDao())
    val ttsManager = ChineseTtsManager(appContext)

    init {
        ChineseDictionary.initAsync(appContext)
        appScope.launch {
            preferences.settings.collect { s ->
                ttsManager.applySettings(
                    speechRate = s.ttsSpeechRate,
                    pitch = s.ttsPitch,
                    backendMode = s.ttsBackendMode,
                    systemVoiceName = s.ttsSystemVoiceName,
                    neuralPackId = s.ttsNeuralPackId
                )
            }
        }
    }
    val repository = HanScrollRepository(
        articleDao = database.articleDao(),
        savedWordDao = database.savedWordDao(),
        dailyStatsDao = database.dailyStatsDao(),
        seriesDao = database.seriesDao(),
        seriesChapterDao = database.seriesChapterDao(),
        deckDao = database.flashcardDeckDao(),
        reviewLogDao = database.reviewLogDao()
    )
    val seriesDownloader = SeriesDownloader(
        repository = repository,
        articleFetcher = articleFetcher
    )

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
}
