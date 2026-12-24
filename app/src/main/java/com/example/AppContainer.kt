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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database = AppDatabase.getInstance(appContext)

    init {
        ChineseDictionary.initAsync(appContext)
    }

    val preferences = PreferencesRepository(appContext)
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
