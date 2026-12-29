package com.hanzhi.data.repository

import com.hanzhi.data.local.ArticleDao
import com.hanzhi.data.local.ChapterGrouping
import com.hanzhi.data.local.SeriesChapterDao
import com.hanzhi.data.local.SeriesChapterEntity
import com.hanzhi.data.local.SeriesDao
import com.hanzhi.data.local.SeriesEntity
import kotlinx.coroutines.flow.Flow

data class ParsedChapterItem(
    val title: String,
    val url: String,
    val isVipLocked: Boolean = false
)

class SeriesRepository(
    private val seriesDao: SeriesDao,
    private val seriesChapterDao: SeriesChapterDao,
    private val articleDao: ArticleDao
) {
    val series: Flow<List<SeriesEntity>> = seriesDao.observeAll()

    fun observeSeriesChapters(seriesId: Long): Flow<List<SeriesChapterEntity>> =
        seriesChapterDao.observeForSeries(seriesId)

    suspend fun getChaptersForSeries(seriesId: Long): List<SeriesChapterEntity> =
        seriesChapterDao.getForSeries(seriesId)

    suspend fun getSeriesById(seriesId: Long): SeriesEntity? =
        seriesDao.getById(seriesId)

    suspend fun getNextUnreadChapters(seriesId: Long, limit: Int): List<SeriesChapterEntity> =
        seriesChapterDao.getNextUnreadToDownload(seriesId, limit)

    suspend fun getNextFreeChapters(seriesId: Long, limit: Int): List<SeriesChapterEntity> =
        seriesChapterDao.getNextFreeToDownload(seriesId, limit)

    suspend fun markChapterDownloaded(chapterId: Long, articleId: Long, seriesId: Long) {
        seriesChapterDao.markDownloaded(chapterId, articleId)
        refreshSeriesCounts(seriesId)
    }

    suspend fun markChapterVipLocked(chapterId: Long, seriesId: Long) {
        seriesChapterDao.markVipLocked(chapterId)
        refreshSeriesCounts(seriesId)
    }

    suspend fun saveOrUpdateSeries(
        title: String,
        author: String,
        sourceUrl: String,
        catalogUrl: String,
        siteName: String,
        chapters: List<ParsedChapterItem>,
        coverUrl: String = ""
    ): Long {
        val lookupUrl = catalogUrl.ifBlank { sourceUrl }
        val existing = seriesDao.getByUrl(lookupUrl) ?: seriesDao.getByUrl(sourceUrl)
        val now = System.currentTimeMillis()
        val fallbackCover = if (siteName.equals("Qidian", true)) "lantern" else "scholar"
        val resolvedCover = ChapterGrouping.resolveCoverKey(
            explicitCoverUrl = coverUrl,
            sourceUrl = lookupUrl.ifBlank { sourceUrl },
            existingCoverKey = existing?.coverKey.orEmpty(),
            fallbackKey = fallbackCover
        )

        val seriesId = if (existing != null) {
            seriesDao.update(
                existing.copy(
                    title = title.ifBlank { existing.title },
                    author = author.ifBlank { existing.author },
                    catalogUrl = catalogUrl.ifBlank { existing.catalogUrl },
                    siteName = siteName.ifBlank { existing.siteName },
                    coverKey = resolvedCover,
                    lastUpdatedAt = now
                )
            )
            existing.id
        } else {
            seriesDao.insert(
                SeriesEntity(
                    title = title.ifBlank { "Saved Series" },
                    author = author.trim(),
                    sourceUrl = sourceUrl.trim(),
                    catalogUrl = catalogUrl.trim(),
                    siteName = siteName.ifBlank { "Web" },
                    coverKey = resolvedCover,
                    totalChapters = chapters.size,
                    lastUpdatedAt = now,
                    createdAt = now
                )
            )
        }

        if (chapters.isNotEmpty()) {
            val existingByUrl = seriesChapterDao.getForSeries(seriesId).associateBy { it.chapterUrl }
            val merged = chapters.mapIndexed { idx, item ->
                val prev = existingByUrl[item.url]
                if (prev != null) {
                    prev.copy(
                        chapterIndex = idx,
                        title = item.title.ifBlank { prev.title },
                        isVipLocked = prev.isVipLocked || item.isVipLocked
                    )
                } else {
                    val alreadyArticle = articleDao.getBySourceUrl(item.url)
                    SeriesChapterEntity(
                        seriesId = seriesId,
                        chapterIndex = idx,
                        title = item.title,
                        chapterUrl = item.url,
                        articleId = alreadyArticle?.id,
                        isDownloaded = alreadyArticle != null,
                        isRead = (alreadyArticle?.scrollProgress ?: 0f) >= 0.85f,
                        isVipLocked = item.isVipLocked
                    )
                }
            }
            seriesChapterDao.deleteForSeries(seriesId)
            seriesChapterDao.insertAll(merged)
        }

        refreshSeriesCounts(seriesId)
        return seriesId
    }

    suspend fun refreshSeriesCounts(seriesId: Long) {
        val series = seriesDao.getById(seriesId) ?: return
        val chapters = seriesChapterDao.getForSeries(seriesId)
        val downloaded = chapters.count { it.isDownloaded }
        val read = chapters.count { it.isRead }
        seriesDao.update(
            series.copy(
                totalChapters = chapters.size,
                downloadedChapters = downloaded,
                readChapters = read,
                lastUpdatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteSeries(seriesId: Long, deleteDownloadedChapters: Boolean = false) {
        if (deleteDownloadedChapters) {
            articleDao.deleteBySeriesId(seriesId)
        }
        seriesDao.deleteById(seriesId)
    }
}
