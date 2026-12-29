package com.hanzhi.data.remote

import android.webkit.CookieManager
import androidx.compose.runtime.Immutable
import com.hanzhi.data.local.ChapterGrouping
import com.hanzhi.data.local.SeriesChapterEntity
import com.hanzhi.data.repository.LibraryRepository
import com.hanzhi.data.repository.SeriesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Immutable
data class SeriesDownloadProgress(
    val seriesId: Long,
    val seriesTitle: String,
    val current: Int,
    val total: Int,
    val succeeded: Int,
    val skippedVip: Int,
    val failed: Int,
    val currentChapterTitle: String = "",
    val isFinished: Boolean = false
)

/**
 * Background coroutine downloader for saving unread/free web-novel chapters locally in Room.
 * Forwards live WebView cookies so authenticated Qidian sessions can download unlocked chapters.
 */
class SeriesDownloader(
    private val libraryRepository: LibraryRepository,
    private val seriesRepository: SeriesRepository,
    private val articleFetcher: ArticleFetcher
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    private val _progress = MutableStateFlow<SeriesDownloadProgress?>(null)
    val progress: StateFlow<SeriesDownloadProgress?> = _progress.asStateFlow()

    fun downloadUnread(seriesId: Long, limit: Int = 20) {
        startDownload(seriesId, unreadOnly = true, limit = limit)
    }

    fun downloadAllFree(seriesId: Long, limit: Int = 40) {
        startDownload(seriesId, unreadOnly = false, limit = limit)
    }

    /**
     * Downloads the next [count] chapters ahead of the chapter the user is currently reading.
     * - If the chapter belongs to a saved Series, downloads the next [count] un-downloaded chapters after its index.
     * - If it's a standalone web chapter (e.g. opened directly from Qidian without saving the series),
     *   walks the `nextChapterUrl` chain up to [count] new chapters and saves each offline in Room.
     */
    fun downloadChaptersAhead(startArticleId: Long, count: Int = 10) {
        val safeCount = count.coerceIn(1, 50)
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val startArticle = libraryRepository.getArticleById(startArticleId) ?: return@launch
            val matchedChapter = libraryRepository.getSeriesChapterForArticle(startArticle)
            val series = matchedChapter?.let { seriesRepository.getSeriesById(it.seriesId) }
                ?: startArticle.seriesId?.let { seriesRepository.getSeriesById(it) }

            if (series != null && matchedChapter != null) {
                val targets = libraryRepository.getNextChaptersAheadInSeries(
                    seriesId = series.id,
                    afterChapterIndex = matchedChapter.chapterIndex,
                    limit = safeCount
                )
                if (targets.isNotEmpty()) {
                    downloadSeriesTargets(series.id, series.title, series.author, series.siteName, series.coverKey, targets)
                    return@launch
                }
            }

            // Standalone chain walk via nextChapterUrl
            var discoveredBookTitle = startArticle.englishTitle.trim()
            val bookTitle = discoveredBookTitle.ifBlank { startArticle.title }
            val progressId = series?.id ?: -startArticle.id
            val visited = HashSet<String>().apply {
                val normStart = ChapterGrouping.normalizeChapterUrl(startArticle.sourceUrl)
                if (normStart.isNotBlank()) add(normStart)
            }

            var nextUrl = startArticle.nextChapterUrl.trim()
            if (nextUrl.isBlank()) {
                val (_, resolvedNext, _) = libraryRepository.getAdjacentSeriesChapterUrls(startArticle)
                nextUrl = resolvedNext.trim()
            }

            if (nextUrl.isBlank()) {
                _progress.value = SeriesDownloadProgress(
                    seriesId = progressId,
                    seriesTitle = bookTitle,
                    current = 0,
                    total = 0,
                    succeeded = 0,
                    skippedVip = 0,
                    failed = 0,
                    currentChapterTitle = "No next-chapter link found on this chapter.",
                    isFinished = true
                )
                return@launch
            }

            var succeeded = 0
            var skippedVip = 0
            var failed = 0
            var alreadyOffline = 0
            var step = 0
            var prevUrl = startArticle.sourceUrl.trim()

            while (succeeded < safeCount && nextUrl.isNotBlank() &&
                visited.add(ChapterGrouping.normalizeChapterUrl(nextUrl))
            ) {
                val existing = libraryRepository.getArticleBySourceUrl(nextUrl)
                if (existing != null) {
                    alreadyOffline++
                    if (discoveredBookTitle.isBlank() && existing.englishTitle.isNotBlank()) {
                        discoveredBookTitle = existing.englishTitle
                    }
                    prevUrl = existing.sourceUrl.trim().ifBlank { nextUrl }
                    nextUrl = existing.nextChapterUrl.trim()
                    continue
                }

                step++
                _progress.value = SeriesDownloadProgress(
                    seriesId = progressId,
                    seriesTitle = discoveredBookTitle.ifBlank { bookTitle },
                    current = step,
                    total = safeCount,
                    succeeded = succeeded,
                    skippedVip = skippedVip,
                    failed = failed,
                    currentChapterTitle = "Fetching chapter +$step…"
                )

                val cookies = try {
                    CookieManager.getInstance().getCookie(nextUrl)
                } catch (_: Throwable) {
                    null
                }

                val result = articleFetcher.fetchFromUrl(nextUrl, cookies)
                var stopChain = false
                result.fold(
                    onSuccess = { fetched ->
                        if (fetched.isVipLocked) {
                            skippedVip++
                            stopChain = true
                        } else {
                            if (discoveredBookTitle.isBlank() && fetched.bookTitle.isNotBlank()) {
                                discoveredBookTitle = fetched.bookTitle
                            }
                            val resolvedPrev = fetched.prevChapterUrl.ifBlank { prevUrl }
                            val resolvedNext = fetched.nextChapterUrl.trim()
                            val coverHint = fetched.coverUrl.ifBlank {
                                startArticle.coverKey.takeIf { ChapterGrouping.isRemoteCoverUrl(it) }.orEmpty()
                            }
                            libraryRepository.importArticle(
                                title = fetched.title.ifBlank { "Chapter +$step" },
                                englishTitle = discoveredBookTitle.ifBlank { fetched.bookTitle },
                                author = startArticle.author.ifBlank { fetched.author },
                                body = fetched.body,
                                sourceUrl = nextUrl,
                                category = startArticle.category.ifBlank {
                                    if (nextUrl.contains("qidian.com", true)) "Qidian" else "Web"
                                },
                                hskLevel = startArticle.hskLevel,
                                nextChapterUrl = resolvedNext,
                                prevChapterUrl = resolvedPrev,
                                seriesId = startArticle.seriesId,
                                coverUrl = coverHint,
                                markAsReadNow = false,
                                isBookmarked = true
                            )
                            if (succeeded == 0 && !startArticle.isBookmarked) {
                                libraryRepository.setBookmarkForArticles(listOf(startArticle.id), true)
                            }
                            succeeded++
                            prevUrl = nextUrl
                            nextUrl = resolvedNext
                        }
                    },
                    onFailure = {
                        failed++
                        stopChain = true
                    }
                )
                if (stopChain) break
                delay(300L)
            }

            val summary = when {
                succeeded > 0 -> "$succeeded chapters saved offline"
                alreadyOffline > 0 -> "Next $alreadyOffline chapters are already saved offline"
                skippedVip > 0 -> "Stopped at VIP-locked chapter"
                else -> "Could not download further chapters"
            }

            _progress.value = SeriesDownloadProgress(
                seriesId = progressId,
                seriesTitle = bookTitle,
                current = succeeded.coerceAtLeast(step),
                total = succeeded.coerceAtLeast(step),
                succeeded = succeeded,
                skippedVip = skippedVip,
                failed = failed,
                currentChapterTitle = summary,
                isFinished = true
            )
        }
    }

    fun cancel() {
        downloadJob?.cancel()
        downloadJob = null
        _progress.value = null
    }

    fun clearFinishedNotice() {
        if (_progress.value?.isFinished == true) {
            _progress.value = null
        }
    }

    private fun startDownload(seriesId: Long, unreadOnly: Boolean, limit: Int) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val series = seriesRepository.getSeriesById(seriesId) ?: return@launch
            val targets: List<SeriesChapterEntity> = if (unreadOnly) {
                seriesRepository.getNextUnreadChapters(seriesId, limit)
            } else {
                seriesRepository.getNextFreeChapters(seriesId, limit)
            }
            downloadSeriesTargets(seriesId, series.title, series.author, series.siteName, series.coverKey, targets)
        }
    }

    private suspend fun downloadSeriesTargets(
        seriesId: Long,
        seriesTitle: String,
        seriesAuthor: String,
        seriesSiteName: String,
        seriesCoverKey: String,
        targets: List<SeriesChapterEntity>
    ) {
        if (targets.isEmpty()) {
            _progress.value = SeriesDownloadProgress(
                seriesId = seriesId,
                seriesTitle = seriesTitle,
                current = 0,
                total = 0,
                succeeded = 0,
                skippedVip = 0,
                failed = 0,
                isFinished = true
            )
            return
        }

        var succeeded = 0
        var skippedVip = 0
        var failed = 0

        val allChapters = seriesRepository.getChaptersForSeries(seriesId)

        targets.forEachIndexed { idx, ch ->
            _progress.value = SeriesDownloadProgress(
                seriesId = seriesId,
                seriesTitle = seriesTitle,
                current = idx + 1,
                total = targets.size,
                succeeded = succeeded,
                skippedVip = skippedVip,
                failed = failed,
                currentChapterTitle = ch.title
            )

            val cookies = try {
                CookieManager.getInstance().getCookie(ch.chapterUrl)
            } catch (_: Throwable) {
                null
            }

            val result = articleFetcher.fetchFromUrl(ch.chapterUrl, cookies)
            result.fold(
                onSuccess = { fetched ->
                    if (fetched.isVipLocked) {
                        seriesRepository.markChapterVipLocked(ch.id, seriesId)
                        skippedVip++
                    } else {
                        val prevUrl = fetched.prevChapterUrl.ifBlank {
                            allChapters.getOrNull(ch.chapterIndex - 1)?.chapterUrl.orEmpty()
                        }
                        val nextUrl = fetched.nextChapterUrl.ifBlank {
                            allChapters.getOrNull(ch.chapterIndex + 1)?.chapterUrl.orEmpty()
                        }
                        val coverHint = fetched.coverUrl.ifBlank {
                            seriesCoverKey.takeIf { ChapterGrouping.isRemoteCoverUrl(it) }.orEmpty()
                        }
                        val articleId = libraryRepository.importArticle(
                            title = ch.title.ifBlank { fetched.title },
                            englishTitle = seriesTitle,
                            author = seriesAuthor.ifBlank { fetched.author },
                            body = fetched.body,
                            sourceUrl = ch.chapterUrl,
                            category = seriesSiteName,
                            hskLevel = 5,
                            nextChapterUrl = nextUrl,
                            prevChapterUrl = prevUrl,
                            seriesId = seriesId,
                            chapterIndex = ch.chapterIndex,
                            coverUrl = coverHint,
                            markAsReadNow = false,
                            isBookmarked = true
                        )
                        seriesRepository.markChapterDownloaded(ch.id, articleId, seriesId)
                        succeeded++
                    }
                },
                onFailure = {
                    failed++
                }
            )
            delay(300L) // Be polite to source servers
        }

        _progress.value = SeriesDownloadProgress(
            seriesId = seriesId,
            seriesTitle = seriesTitle,
            current = targets.size,
            total = targets.size,
            succeeded = succeeded,
            skippedVip = skippedVip,
            failed = failed,
            isFinished = true
        )
    }
}
