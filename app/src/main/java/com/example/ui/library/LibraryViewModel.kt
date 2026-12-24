package com.example.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ArticleEntity
import com.example.data.local.SeriesChapterEntity
import com.example.data.local.SeriesEntity
import com.example.data.remote.ArticleFetcher
import com.example.data.remote.FetchedArticle
import com.example.data.remote.SeriesDownloadProgress
import com.example.data.remote.SeriesDownloader
import com.example.data.repository.HanScrollRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    ALL("All"),
    HSK_1_2("HSK 1–2"),
    HSK_3_4("HSK 3–4"),
    HSK_5_6("HSK 5–6"),
    IMPORTED("Imported"),
    BOOKMARKED("Saved")
}

data class LibraryUiState(
    val articles: List<ArticleEntity> = emptyList(),
    val filteredArticles: List<ArticleEntity> = emptyList(),
    val series: List<SeriesEntity> = emptyList(),
    val selectedSeries: SeriesEntity? = null,
    val selectedSeriesChapters: List<SeriesChapterEntity> = emptyList(),
    val downloadProgress: SeriesDownloadProgress? = null,
    val continueArticle: ArticleEntity? = null,
    val selectedFilter: LibraryFilter = LibraryFilter.ALL,
    val searchQuery: String = "",
    val savedWordCount: Int = 0,
    val isFetchingUrl: Boolean = false,
    val fetchError: String? = null,
    val fetchedPreview: FetchedArticle? = null
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val repository: HanScrollRepository,
    private val articleFetcher: ArticleFetcher,
    private val seriesDownloader: SeriesDownloader
) : ViewModel() {

    private val _selectedFilter = MutableStateFlow(LibraryFilter.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _isFetchingUrl = MutableStateFlow(false)
    private val _fetchError = MutableStateFlow<String?>(null)
    private val _fetchedPreview = MutableStateFlow<FetchedArticle?>(null)
    private val _selectedSeriesId = MutableStateFlow<Long?>(null)

    private val _selectedSeriesChapters = _selectedSeriesId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeSeriesChapters(id)
    }

    private val _seriesBundle = combine(
        repository.series,
        _selectedSeriesId,
        _selectedSeriesChapters,
        seriesDownloader.progress
    ) { seriesList, selectedId, chapters, dlProgress ->
        SeriesBundle(seriesList, seriesList.firstOrNull { it.id == selectedId }, chapters, dlProgress)
    }

    private data class SeriesBundle(
        val series: List<SeriesEntity>,
        val selectedSeries: SeriesEntity?,
        val chapters: List<SeriesChapterEntity>,
        val downloadProgress: SeriesDownloadProgress?
    )

    val uiState: StateFlow<LibraryUiState> = combine(
        repository.articles,
        repository.savedWords,
        _selectedFilter,
        _searchQuery,
        combine(_isFetchingUrl, _fetchError, _fetchedPreview) { f, e, p -> Triple(f, e, p) },
    ) { articles, savedWords, filter, query, fetchState ->
        val trimmed = query.trim().lowercase()
        val filtered = articles.filter { article ->
            val matchesFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.HSK_1_2 -> article.hskLevel in 1..2
                LibraryFilter.HSK_3_4 -> article.hskLevel in 3..4
                LibraryFilter.HSK_5_6 -> article.hskLevel in 5..6
                LibraryFilter.IMPORTED -> article.isImported
                LibraryFilter.BOOKMARKED -> article.isBookmarked
            }
            val matchesQuery = trimmed.isEmpty() ||
                article.title.lowercase().contains(trimmed) ||
                article.englishTitle.lowercase().contains(trimmed) ||
                article.author.lowercase().contains(trimmed) ||
                article.category.lowercase().contains(trimmed)
            matchesFilter && matchesQuery
        }

        val continueItem = articles
            .filter { it.lastReadAt > 0L }
            .maxByOrNull { it.lastReadAt }
            ?: articles.firstOrNull()

        LibraryUiState(
            articles = articles,
            filteredArticles = filtered,
            continueArticle = continueItem,
            selectedFilter = filter,
            searchQuery = query,
            savedWordCount = savedWords.size,
            isFetchingUrl = fetchState.first,
            fetchError = fetchState.second,
            fetchedPreview = fetchState.third
        )
    }.combine(_seriesBundle) { base, sb ->
        base.copy(
            series = sb.series,
            selectedSeries = sb.selectedSeries,
            selectedSeriesChapters = sb.chapters,
            downloadProgress = sb.downloadProgress
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = LibraryUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
        }
    }

    fun selectFilter(filter: LibraryFilter) {
        _selectedFilter.value = filter
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun openSeriesDetail(seriesId: Long) {
        _selectedSeriesId.value = seriesId
    }

    fun closeSeriesDetail() {
        _selectedSeriesId.value = null
    }

    fun downloadUnreadForSeries(seriesId: Long) {
        seriesDownloader.downloadUnread(seriesId, limit = 20)
    }

    fun downloadAllFreeForSeries(seriesId: Long) {
        seriesDownloader.downloadAllFree(seriesId, limit = 40)
    }

    fun cancelDownload() {
        seriesDownloader.cancel()
    }

    fun clearDownloadNotice() {
        seriesDownloader.clearFinishedNotice()
    }

    fun deleteSeries(seriesId: Long) {
        if (_selectedSeriesId.value == seriesId) _selectedSeriesId.value = null
        viewModelScope.launch {
            repository.deleteSeries(seriesId, deleteDownloadedChapters = false)
        }
    }

    fun toggleBookmark(article: ArticleEntity) {
        viewModelScope.launch {
            repository.toggleBookmark(article.id, article.isBookmarked)
        }
    }

    fun deleteArticle(articleId: Long) {
        viewModelScope.launch {
            repository.deleteArticle(articleId)
        }
    }

    fun fetchUrl(url: String) {
        if (_isFetchingUrl.value) return
        viewModelScope.launch {
            _isFetchingUrl.value = true
            _fetchError.value = null
            _fetchedPreview.value = null
            val result = articleFetcher.fetchFromUrl(url)
            result.fold(
                onSuccess = { _fetchedPreview.value = it },
                onFailure = { _fetchError.value = it.message ?: "Unable to fetch page." }
            )
            _isFetchingUrl.value = false
        }
    }

    fun clearFetchState() {
        _fetchError.value = null
        _fetchedPreview.value = null
        _isFetchingUrl.value = false
    }

    fun importText(
        title: String,
        englishTitle: String,
        body: String,
        hskLevel: Int,
        sourceUrl: String = "",
        onCreated: (Long) -> Unit
    ) {
        if (body.isBlank()) return
        viewModelScope.launch {
            val id = repository.importArticle(
                title = title,
                englishTitle = englishTitle,
                body = body,
                sourceUrl = sourceUrl,
                category = if (sourceUrl.isNotBlank()) "Web" else "Pasted",
                hskLevel = hskLevel
            )
            clearFetchState()
            onCreated(id)
        }
    }
}
