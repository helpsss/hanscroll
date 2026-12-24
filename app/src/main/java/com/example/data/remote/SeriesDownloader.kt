package com.example.data.remote

import android.webkit.CookieManager
import com.example.data.local.SeriesChapterEntity
import com.example.data.repository.HanScrollRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
    private val repository: HanScrollRepository,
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
            val series = repository.getSeriesById(seriesId) ?: return@launch
            val targets: List<SeriesChapterEntity> = if (unreadOnly) {
                repository.getNextUnreadChapters(seriesId, limit)
            } else {
                repository.getNextFreeChapters(seriesId, limit)
            }

            if (targets.isEmpty()) {
                _progress.value = SeriesDownloadProgress(
                    seriesId = seriesId,
                    seriesTitle = series.title,
                    current = 0,
                    total = 0,
                    succeeded = 0,
                    skippedVip = 0,
                    failed = 0,
                    isFinished = true
                )
                return@launch
            }

            var succeeded = 0
            var skippedVip = 0
            var failed = 0

            val allChapters = repository.getChaptersForSeries(seriesId)

            targets.forEachIndexed { idx, ch ->
                _progress.value = SeriesDownloadProgress(
                    seriesId = seriesId,
                    seriesTitle = series.title,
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
                            repository.markChapterVipLocked(ch.id, seriesId)
                            skippedVip++
                        } else {
                            val prevUrl = fetched.prevChapterUrl.ifBlank {
                                allChapters.getOrNull(ch.chapterIndex - 1)?.chapterUrl.orEmpty()
                            }
                            val nextUrl = fetched.nextChapterUrl.ifBlank {
                                allChapters.getOrNull(ch.chapterIndex + 1)?.chapterUrl.orEmpty()
                            }
                            val articleId = repository.importArticle(
                                title = ch.title.ifBlank { fetched.title },
                                englishTitle = series.title,
                                author = series.author,
                                body = fetched.body,
                                sourceUrl = ch.chapterUrl,
                                category = series.siteName,
                                hskLevel = 5,
                                nextChapterUrl = nextUrl,
                                prevChapterUrl = prevUrl,
                                seriesId = seriesId,
                                chapterIndex = ch.chapterIndex
                            )
                            repository.markChapterDownloaded(ch.id, articleId, seriesId)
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
                seriesTitle = series.title,
                current = targets.size,
                total = targets.size,
                succeeded = succeeded,
                skippedVip = skippedVip,
                failed = failed,
                isFinished = true
            )
        }
    }
}
