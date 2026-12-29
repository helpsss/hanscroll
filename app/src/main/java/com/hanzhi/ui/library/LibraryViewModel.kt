package com.hanzhi.ui.library

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hanzhi.data.local.ArticleSummary
import com.hanzhi.data.local.ChapterGrouping
import com.hanzhi.data.local.OnlineBookGroup
import com.hanzhi.data.local.SeriesChapterEntity
import com.hanzhi.data.local.SeriesEntity
import com.hanzhi.data.local.SettingsStore
import com.hanzhi.data.local.StartupSnapshotCache
import com.hanzhi.data.remote.ArticleFetcher
import com.hanzhi.data.remote.FetchedArticle
import com.hanzhi.data.remote.SeriesDownloadProgress
import com.hanzhi.data.remote.SeriesDownloader
import com.hanzhi.data.repository.LibraryRepository
import com.hanzhi.data.repository.SeriesRepository
import com.hanzhi.data.repository.WordbookRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibrarySection(val label: String) {
    ONLINE("Online"),
    LOCAL("Local")
}

enum class LibraryFilter(val label: String) {
    ALL("All"),
    HSK_1_2("HSK 1–2"),
    HSK_3_4("HSK 3–4"),
    HSK_5_6("HSK 5–6"),
    PASTED("Pasted"),
    BOOKMARKED("Starred")
}

fun isOnlineArticle(article: ArticleSummary): Boolean =
    article.sourceUrl.isNotBlank() || article.seriesId != null

fun onlineSourceLabel(article: ArticleSummary): String {
    val url = article.sourceUrl.lowercase()
    return when {
        url.contains("qidian") -> "Qidian"
        url.contains("69shu") || url.contains("69shuba") -> "69shu"
        url.contains("biquge") -> "Biquge"
        url.contains("zongheng") -> "Zongheng"
        url.contains("jjwxc") -> "JJWXC"
        url.contains("zhihu") -> "Zhihu"
        url.contains("baike") -> "Baike"
        url.contains("wikipedia") -> "Wiki"
        article.sourceUrl.isNotBlank() -> try {
            Uri.parse(article.sourceUrl).host
                ?.removePrefix("www.")
                ?.removePrefix("m.")
                ?.takeIf { it.isNotBlank() } ?: "Web"
        } catch (_: Exception) {
            "Web"
        }
        article.seriesId != null -> "Series"
        else -> "Local"
    }
}

@Immutable
data class LibraryUiState(
    val articles: List<ArticleSummary> = emptyList(),
    val localArticles: List<ArticleSummary> = emptyList(),
    val onlineArticles: List<ArticleSummary> = emptyList(),
    val filteredArticles: List<ArticleSummary> = emptyList(),
    val onlineBookGroups: List<OnlineBookGroup> = emptyList(),
    val filteredOnlineGroups: List<OnlineBookGroup> = emptyList(),
    val selectedBookGroup: OnlineBookGroup? = null,
    val series: List<SeriesEntity> = emptyList(),
    val filteredSeries: List<SeriesEntity> = emptyList(),
    val selectedSeries: SeriesEntity? = null,
    val selectedSeriesChapters: List<SeriesChapterEntity> = emptyList(),
    val downloadProgress: SeriesDownloadProgress? = null,
    val continueArticle: ArticleSummary? = null,
    val continueChapterLabel: String = "",
    val continueBookTitle: String = "",
    val continueCoverKey: String = "",
    val selectedSection: LibrarySection = LibrarySection.LOCAL,
    val selectedFilter: LibraryFilter = LibraryFilter.ALL,
    val localCount: Int = 0,
    val onlineCount: Int = 0,
    val searchQuery: String = "",
    val savedWordCount: Int = 0,
    val isFetchingUrl: Boolean = false,
    val fetchError: String? = null,
    val fetchedPreview: FetchedArticle? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val seriesRepository: SeriesRepository,
    private val wordbookRepository: WordbookRepository,
    private val settingsStore: SettingsStore,
    private val articleFetcher: ArticleFetcher,
    private val seriesDownloader: SeriesDownloader,
    private val startupCache: StartupSnapshotCache? = null
) : ViewModel() {

    private val initialSection = if (settingsStore.getHasBookmarkedOnline()) {
        LibrarySection.ONLINE
    } else {
        LibrarySection.LOCAL
    }
    private val _selectedSection = MutableStateFlow(initialSection)
    @Volatile
    private var hasManualSectionSelection = false
    private val _selectedFilter = MutableStateFlow(LibraryFilter.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _isFetchingUrl = MutableStateFlow(false)
    private val _fetchError = MutableStateFlow<String?>(null)
    private val _fetchedPreview = MutableStateFlow<FetchedArticle?>(null)
    private val _selectedSeriesId = MutableStateFlow<Long?>(null)
    private val _selectedBookGroupKey = MutableStateFlow<String?>(null)

    private val _selectedSeriesChapters = _selectedSeriesId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else seriesRepository.observeSeriesChapters(id)
    }

    private val _seriesBundle = combine(
        seriesRepository.series,
        _selectedSeriesId,
        _selectedSeriesChapters,
        seriesDownloader.progress,
        _selectedBookGroupKey
    ) { seriesList, selectedId, chapters, dlProgress, selectedGroupKey ->
        SeriesBundle(seriesList, seriesList.firstOrNull { it.id == selectedId }, chapters, dlProgress, selectedGroupKey)
    }

    private data class SeriesBundle(
        val series: List<SeriesEntity>,
        val selectedSeries: SeriesEntity?,
        val chapters: List<SeriesChapterEntity>,
        val downloadProgress: SeriesDownloadProgress?,
        val selectedBookGroupKey: String?
    )

    private data class QueryState(
        val section: LibrarySection,
        val filter: LibraryFilter,
        val query: String
    )

    private val _queryState = combine(
        _selectedSection,
        _selectedFilter,
        _searchQuery
    ) { section, filter, query ->
        QueryState(section, filter, query)
    }

    private fun buildUiState(
        articles: List<ArticleSummary>,
        savedCount: Int,
        qs: QueryState,
        fetchState: Triple<Boolean, String?, FetchedArticle?>,
        sb: SeriesBundle
    ): LibraryUiState {
        val localList = articles
            .filter { !isOnlineArticle(it) }
            .sortedWith(
                compareBy<ArticleSummary> { it.hskLevel }
                    .thenBy { it.isImported }
                    .thenBy { it.id }
            )
        val onlineList = articles.filter { isOnlineArticle(it) }
        val allOnlineGroups = ChapterGrouping.groupOnlineArticles(onlineList, sb.series)
        val savedOnlineGroups = allOnlineGroups.filter { it.isBookmarked || it.seriesId != null }
        val savedOnlineArticleIds = savedOnlineGroups.flatMap { it.articleIds }.toHashSet()
        val trimmed = qs.query.trim().lowercase()

        val filteredLocal = localList.filter { article ->
            val matchesFilter = when (qs.filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.HSK_1_2 -> article.hskLevel in 1..2
                LibraryFilter.HSK_3_4 -> article.hskLevel in 3..4
                LibraryFilter.HSK_5_6 -> article.hskLevel in 5..6
                LibraryFilter.PASTED -> article.isImported
                LibraryFilter.BOOKMARKED -> article.isBookmarked
            }
            val matchesQuery = trimmed.isEmpty() ||
                article.title.lowercase().contains(trimmed) ||
                article.englishTitle.lowercase().contains(trimmed) ||
                article.author.lowercase().contains(trimmed) ||
                article.category.lowercase().contains(trimmed)
            matchesFilter && matchesQuery
        }

        val filteredGroups = savedOnlineGroups.filter { group ->
            val matchesFilter = when (qs.filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.HSK_1_2 -> group.hskLevel in 1..2
                LibraryFilter.HSK_3_4 -> group.hskLevel in 3..4
                LibraryFilter.HSK_5_6 -> group.hskLevel in 5..6
                LibraryFilter.PASTED -> false
                LibraryFilter.BOOKMARKED -> group.isBookmarked
            }
            val matchesQuery = trimmed.isEmpty() ||
                group.bookTitle.lowercase().contains(trimmed) ||
                group.author.lowercase().contains(trimmed) ||
                group.category.lowercase().contains(trimmed) ||
                group.chapters.any { ch ->
                    ch.article.title.lowercase().contains(trimmed) ||
                        ch.displayNumberLabel.lowercase().contains(trimmed) ||
                        onlineSourceLabel(ch.article).lowercase().contains(trimmed)
                }
            matchesFilter && matchesQuery
        }

        val filteredSeries = if (trimmed.isEmpty()) {
            sb.series
        } else {
            sb.series.filter { s ->
                s.title.lowercase().contains(trimmed) ||
                    s.author.lowercase().contains(trimmed) ||
                    s.siteName.lowercase().contains(trimmed)
            }
        }

        val continueItem = articles
            .filter { (!isOnlineArticle(it) || it.id in savedOnlineArticleIds) && (it.lastReadAt > 0L || it.scrollProgress > 0f) }
            .maxByOrNull { it.lastReadAt }

        val continueGroup = if (continueItem != null && isOnlineArticle(continueItem)) {
            savedOnlineGroups.firstOrNull { g -> g.chapters.any { it.article.id == continueItem.id } }
        } else null
        val continueChapterLabel = continueGroup?.chapters
            ?.firstOrNull { it.article.id == continueItem?.id }
            ?.displayNumberLabel
            .orEmpty()
        val continueBookTitle = continueGroup?.bookTitle.orEmpty()
        val continueCoverKey = continueGroup?.coverKey.orEmpty()

        val ungroupedSeriesCount = sb.series.count { s -> savedOnlineGroups.none { it.seriesId == s.id } }

        return LibraryUiState(
            articles = articles,
            localArticles = localList,
            onlineArticles = onlineList.filter { it.id in savedOnlineArticleIds },
            filteredArticles = filteredLocal,
            onlineBookGroups = savedOnlineGroups,
            filteredOnlineGroups = filteredGroups,
            selectedBookGroup = savedOnlineGroups.firstOrNull { it.groupKey == sb.selectedBookGroupKey },
            series = sb.series,
            filteredSeries = filteredSeries,
            selectedSeries = sb.selectedSeries,
            selectedSeriesChapters = sb.chapters,
            downloadProgress = sb.downloadProgress,
            continueArticle = continueItem,
            continueChapterLabel = continueChapterLabel,
            continueBookTitle = continueBookTitle,
            continueCoverKey = continueCoverKey,
            selectedSection = qs.section,
            selectedFilter = qs.filter,
            localCount = localList.size,
            onlineCount = savedOnlineGroups.size + ungroupedSeriesCount,
            searchQuery = qs.query,
            savedWordCount = savedCount,
            isFetchingUrl = fetchState.first,
            fetchError = fetchState.second,
            fetchedPreview = fetchState.third
        )
    }

    private val initialUiState: LibraryUiState = run {
        val snap = startupCache?.loadLibrarySnapshot()
        if (snap != null && (snap.articles.isNotEmpty() || snap.series.isNotEmpty())) {
            buildUiState(
                articles = snap.articles,
                savedCount = snap.savedWordCount,
                qs = QueryState(initialSection, LibraryFilter.ALL, ""),
                fetchState = Triple(false, null, null),
                sb = SeriesBundle(snap.series, null, emptyList(), null, null)
            )
        } else {
            LibraryUiState(selectedSection = initialSection)
        }
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        libraryRepository.articleSummaries,
        wordbookRepository.savedWordCount,
        _queryState,
        combine(_isFetchingUrl, _fetchError, _fetchedPreview) { f, e, p -> Triple(f, e, p) },
        _seriesBundle
    ) { articles, savedCount, qs, fetchState, sb ->
        val hasBookmarkedOnline = articles.any { isOnlineArticle(it) && it.isBookmarked } || sb.series.isNotEmpty()
        settingsStore.setHasBookmarkedOnline(hasBookmarkedOnline)
        startupCache?.saveLibrarySnapshot(articles, sb.series, savedCount)
        buildUiState(articles, savedCount, qs, fetchState, sb)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = initialUiState
    )

    init {
        viewModelScope.launch {
            val initialArticles = libraryRepository.articleSummaries.first()
            val initialSeries = seriesRepository.series.first()
            val hasBookmarkedOnline = initialArticles.any { isOnlineArticle(it) && it.isBookmarked } ||
                initialSeries.isNotEmpty()
            settingsStore.setHasBookmarkedOnline(hasBookmarkedOnline)
            if (!hasManualSectionSelection && _selectedSection.value != (if (hasBookmarkedOnline) LibrarySection.ONLINE else LibrarySection.LOCAL)) {
                _selectedSection.value = if (hasBookmarkedOnline) {
                    LibrarySection.ONLINE
                } else {
                    LibrarySection.LOCAL
                }
            }
        }
    }

    fun selectSection(section: LibrarySection) {
        hasManualSectionSelection = true
        _selectedSection.value = section
        if (section == LibrarySection.ONLINE && _selectedFilter.value == LibraryFilter.PASTED) {
            _selectedFilter.value = LibraryFilter.ALL
        }
    }

    fun selectFilter(filter: LibraryFilter) {
        _selectedFilter.value = filter
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun openBookGroupChapters(groupKey: String) {
        _selectedBookGroupKey.value = groupKey
    }

    fun closeBookGroupChapters() {
        _selectedBookGroupKey.value = null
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

    fun downloadAheadFromArticle(articleId: Long, count: Int = 10) {
        seriesDownloader.downloadChaptersAhead(articleId, count)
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
            seriesRepository.deleteSeries(seriesId, deleteDownloadedChapters = false)
        }
    }

    fun toggleBookmark(article: ArticleSummary) {
        viewModelScope.launch {
            libraryRepository.toggleBookmark(article.id, article.isBookmarked)
        }
    }

    fun toggleBookmarkForGroup(group: OnlineBookGroup) {
        viewModelScope.launch {
            libraryRepository.setBookmarkForArticles(group.articleIds, !group.isBookmarked)
        }
    }

    fun deleteBookGroup(group: OnlineBookGroup) {
        if (_selectedBookGroupKey.value == group.groupKey) _selectedBookGroupKey.value = null
        viewModelScope.launch {
            libraryRepository.deleteArticles(group.articleIds)
        }
    }

    fun deleteArticle(articleId: Long) {
        viewModelScope.launch {
            libraryRepository.deleteArticle(articleId)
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
        val previewCover = _fetchedPreview.value?.coverUrl.orEmpty()
        val previewAuthor = _fetchedPreview.value?.author.orEmpty()
        viewModelScope.launch {
            val id = libraryRepository.importArticle(
                title = title,
                englishTitle = englishTitle,
                author = previewAuthor,
                body = body,
                sourceUrl = sourceUrl,
                category = if (sourceUrl.isNotBlank()) "Web" else "Pasted",
                hskLevel = hskLevel,
                coverUrl = previewCover,
                isBookmarked = sourceUrl.isNotBlank()
            )
            clearFetchState()
            onCreated(id)
        }
    }
}
