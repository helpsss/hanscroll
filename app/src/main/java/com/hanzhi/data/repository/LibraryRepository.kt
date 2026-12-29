package com.hanzhi.data.repository

import com.hanzhi.data.dictionary.CachedSegmentationPayload
import com.hanzhi.data.dictionary.PinyinUtils
import com.hanzhi.data.dictionary.SegmentCacheCodec
import com.hanzhi.data.local.ArticleDao
import com.hanzhi.data.local.ArticleEntity
import com.hanzhi.data.local.ArticleSegmentCacheDao
import com.hanzhi.data.local.ArticleSegmentCacheEntity
import com.hanzhi.data.local.ArticleSummary
import com.hanzhi.data.local.ChapterGrouping
import com.hanzhi.data.local.SeriesChapterDao
import com.hanzhi.data.local.SeriesChapterEntity
import com.hanzhi.data.local.SeriesDao
import com.hanzhi.data.local.SeriesNameDao
import com.hanzhi.data.local.SeriesNameEntity
import com.hanzhi.data.local.StarterLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class LibraryRepository(
    private val articleDao: ArticleDao,
    private val seriesDao: SeriesDao,
    private val seriesChapterDao: SeriesChapterDao,
    private val articleSegmentCacheDao: ArticleSegmentCacheDao,
    private val seriesNameDao: SeriesNameDao,
    private val statsTracker: DailyStatsTracker,
    private val seriesRepository: SeriesRepository
) {
    val articleSummaries: Flow<List<ArticleSummary>> = articleDao.observeSummaries()
    val articleCount: Flow<Int> = articleDao.observeCount()
    val recentStats = statsTracker.recentStats

    fun observeSeriesNames(seriesKey: String): Flow<List<SeriesNameEntity>> =
        seriesNameDao.observeForSeries(seriesKey)

    suspend fun getSeriesNames(seriesKey: String): List<SeriesNameEntity> =
        withContext(Dispatchers.IO) { seriesNameDao.getForSeries(seriesKey) }

    suspend fun addCustomSeriesName(seriesKey: String, name: String) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (seriesKey.isBlank() || clean.length !in 2..6) return@withContext
        seriesNameDao.upsert(
            SeriesNameEntity(
                seriesKey = seriesKey,
                name = clean,
                isExcluded = false,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun excludeSeriesName(seriesKey: String, name: String) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (seriesKey.isBlank() || clean.length !in 2..6) return@withContext
        seriesNameDao.upsert(
            SeriesNameEntity(
                seriesKey = seriesKey,
                name = clean,
                isExcluded = true,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun removeSeriesNameOverride(seriesKey: String, name: String) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (seriesKey.isBlank() || clean.isEmpty()) return@withContext
        seriesNameDao.delete(seriesKey, clean)
    }

    fun observeArticle(id: Long): Flow<ArticleEntity?> = articleDao.observeById(id)

    suspend fun ensureSeeded() {
        if (articleDao.count() == 0) {
            articleDao.insertAll(StarterLibrary.starterArticles())
        }
    }

    suspend fun getCachedSegmentation(
        articleId: Long,
        bodyHash: Int,
        segmenterVersion: Int
    ): CachedSegmentationPayload? = withContext(Dispatchers.IO) {
        val row = articleSegmentCacheDao.get(articleId) ?: return@withContext null
        if (row.bodyHash != bodyHash || row.segmenterVersion != segmenterVersion) {
            return@withContext null
        }
        SegmentCacheCodec.decode(row.payload)
    }

    suspend fun saveCachedSegmentation(
        articleId: Long,
        bodyHash: Int,
        segmenterVersion: Int,
        payload: CachedSegmentationPayload
    ) = withContext(Dispatchers.IO) {
        val bytes = SegmentCacheCodec.encode(payload)
        articleSegmentCacheDao.upsert(
            ArticleSegmentCacheEntity(
                articleId = articleId,
                bodyHash = bodyHash,
                segmenterVersion = segmenterVersion,
                payload = bytes,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getRecentArticleBodies(): List<String> = withContext(Dispatchers.IO) {
        articleDao.getRecentBodies()
    }

    suspend fun getArticleById(id: Long): ArticleEntity? = articleDao.getById(id)

    suspend fun getArticleBySourceUrl(url: String): ArticleEntity? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        articleDao.getBySourceUrl(clean)?.let { return it }
        val targetNorm = ChapterGrouping.normalizeChapterUrl(clean)
        if (targetNorm.isEmpty()) return null
        val matched = articleDao.getAllOnlineSummaries().firstOrNull { candidate ->
            ChapterGrouping.normalizeChapterUrl(candidate.sourceUrl) == targetNorm
        } ?: return null
        return articleDao.getById(matched.id)
    }

    suspend fun getArticleIdByUrl(url: String): Long? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        articleDao.getBySourceUrl(clean)?.id?.let { return it }
        val targetNorm = ChapterGrouping.normalizeChapterUrl(clean)
        if (targetNorm.isNotEmpty()) {
            articleDao.getAllOnlineSummaries().firstOrNull {
                ChapterGrouping.normalizeChapterUrl(it.sourceUrl) == targetNorm
            }?.id?.let { return it }
        }
        return seriesChapterDao.getByUrl(clean)?.articleId
    }

    suspend fun getSeriesChapterForArticle(article: ArticleEntity): SeriesChapterEntity? {
        return seriesChapterDao.getByArticleId(article.id)
            ?: if (article.sourceUrl.isNotBlank()) seriesChapterDao.getByUrl(article.sourceUrl.trim()) else null
    }

    suspend fun getNextChaptersAheadInSeries(
        seriesId: Long,
        afterChapterIndex: Int,
        limit: Int
    ): List<SeriesChapterEntity> {
        return seriesChapterDao.getForSeries(seriesId)
            .filter { it.chapterIndex > afterChapterIndex && !it.isDownloaded && !it.isVipLocked }
            .take(limit)
    }

    suspend fun getAdjacentSeriesChapterUrls(article: ArticleEntity): Triple<String, String, String> {
        val chapter = seriesChapterDao.getByArticleId(article.id)
            ?: if (article.sourceUrl.isNotBlank()) seriesChapterDao.getByUrl(article.sourceUrl.trim()) else null
        val sanitizedPrev = if (ChapterGrouping.isValidChapterUrl(article.prevChapterUrl, article.sourceUrl)) {
            article.prevChapterUrl.trim()
        } else ""
        val sanitizedNext = if (ChapterGrouping.isValidChapterUrl(article.nextChapterUrl, article.sourceUrl)) {
            article.nextChapterUrl.trim()
        } else ""

        if (chapter == null) {
            return Triple(sanitizedPrev, sanitizedNext, deriveQidianCatalogUrl(article.sourceUrl))
        }
        val all = seriesChapterDao.getForSeries(chapter.seriesId)
        val idx = all.indexOfFirst { it.id == chapter.id }
        val prev = sanitizedPrev.ifBlank { if (idx > 0) all[idx - 1].chapterUrl else "" }
        val next = sanitizedNext.ifBlank { if (idx >= 0 && idx + 1 < all.size) all[idx + 1].chapterUrl else "" }
        val series = seriesDao.getById(chapter.seriesId)
        val catalog = series?.catalogUrl?.ifBlank { series.sourceUrl }
            ?.ifBlank { deriveQidianCatalogUrl(article.sourceUrl) }
            ?: deriveQidianCatalogUrl(article.sourceUrl)
        return Triple(prev, next, catalog)
    }

    private fun deriveQidianCatalogUrl(url: String): String {
        if (!url.contains("qidian.com", ignoreCase = true)) return ""
        val m = Regex("""/(?:chapter|book)/(\d+)""").find(url) ?: return ""
        val bookId = m.groupValues[1]
        return if (url.contains("www.qidian.com", ignoreCase = true)) {
            "https://www.qidian.com/book/$bookId/#Catalog"
        } else {
            "https://m.qidian.com/book/$bookId/catalog/"
        }
    }

    suspend fun importArticle(
        title: String,
        body: String,
        englishTitle: String = "",
        author: String = "",
        sourceUrl: String = "",
        category: String = "Pasted",
        hskLevel: Int = 3,
        nextChapterUrl: String = "",
        prevChapterUrl: String = "",
        seriesId: Long? = null,
        chapterIndex: Int = -1,
        coverUrl: String = "",
        markAsReadNow: Boolean = true,
        isBookmarked: Boolean = false
    ): Long {
        val cleanUrl = sourceUrl.trim()
        val cleanNext = if (ChapterGrouping.isValidChapterUrl(nextChapterUrl, cleanUrl)) nextChapterUrl.trim() else ""
        val cleanPrev = if (ChapterGrouping.isValidChapterUrl(prevChapterUrl, cleanUrl)) prevChapterUrl.trim() else ""
        val readTimestamp = if (markAsReadNow) System.currentTimeMillis() else 0L
        val defaultCover = if (cleanUrl.isNotBlank()) "scholar" else "starlight"
        val incomingTitle = ChapterGrouping.cleanChapterTitle(title)
        val incomingBookTitle = englishTitle.trim().replace("《", "").replace("》", "")
        val incomingBody = ChapterGrouping.sanitizeExtractedBody(body)

        if (cleanUrl.isNotBlank()) {
            val existing = getArticleBySourceUrl(cleanUrl)
            if (existing != null) {
                val resolvedCover = ChapterGrouping.resolveCoverKey(
                    explicitCoverUrl = coverUrl,
                    sourceUrl = cleanUrl,
                    existingCoverKey = existing.coverKey,
                    fallbackKey = defaultCover
                )
                val existingCleanTitle = ChapterGrouping.cleanChapterTitle(existing.title)
                val existingTitleIsGeneric = isGenericTitle(existingCleanTitle)
                val incomingTitleIsGeneric = isGenericTitle(incomingTitle)
                val finalTitle = when {
                    !existingTitleIsGeneric -> existingCleanTitle
                    !incomingTitleIsGeneric -> incomingTitle
                    else -> existingCleanTitle.ifBlank { incomingTitle.ifBlank { existing.title } }
                }
                val existingBook = existing.englishTitle.trim()
                val finalBookTitle = if (existingBook.isBlank() || ChapterGrouping.isSeoBoilerplateTitle(existingBook)) {
                    incomingBookTitle.ifBlank { existingBook }
                } else {
                    existingBook
                }
                val finalAuthor = existing.author.trim().ifBlank { author.trim() }
                val existingCleanBody = ChapterGrouping.sanitizeExtractedBody(existing.body)
                val finalBody = when {
                    existingCleanBody.length >= 150 -> existingCleanBody
                    incomingBody.length > existingCleanBody.length -> incomingBody
                    else -> existingCleanBody.ifBlank { incomingBody.ifBlank { existing.body } }
                }
                val finalChars = PinyinUtils.countCjkChars(finalBody)
                val updated = existing.copy(
                    title = finalTitle,
                    englishTitle = finalBookTitle,
                    author = finalAuthor,
                    coverKey = resolvedCover,
                    body = finalBody,
                    characterCount = finalChars,
                    estimatedMinutes = PinyinUtils.estimateReadingMinutes(finalChars),
                    isBookmarked = existing.isBookmarked || isBookmarked,
                    nextChapterUrl = cleanNext.ifBlank { existing.nextChapterUrl },
                    prevChapterUrl = cleanPrev.ifBlank { existing.prevChapterUrl },
                    seriesId = seriesId ?: existing.seriesId,
                    chapterIndex = if (chapterIndex >= 0) chapterIndex else existing.chapterIndex,
                    lastReadAt = if (markAsReadNow) readTimestamp else existing.lastReadAt
                )
                articleDao.update(updated)
                if (finalBody != existing.body || finalTitle != existing.title) {
                    articleSegmentCacheDao.deleteByArticleId(existing.id)
                }
                return existing.id
            }
        }

        val cleanBody = incomingBody.ifBlank { body.trim() }
        val cjkCount = PinyinUtils.countCjkChars(cleanBody)
        val cleanTitle = incomingTitle.ifBlank {
            cleanBody.lineSequence().firstOrNull { it.isNotBlank() }?.take(18)?.trim() ?: "Untitled"
        }
        val resolvedCoverKey = ChapterGrouping.resolveCoverKey(
            explicitCoverUrl = coverUrl,
            sourceUrl = cleanUrl,
            fallbackKey = defaultCover
        )
        val article = ArticleEntity(
            title = cleanTitle,
            englishTitle = incomingBookTitle,
            author = author.trim(),
            sourceUrl = cleanUrl,
            category = category,
            hskLevel = hskLevel.coerceIn(1, 6),
            coverKey = resolvedCoverKey,
            body = cleanBody,
            characterCount = cjkCount,
            estimatedMinutes = PinyinUtils.estimateReadingMinutes(cjkCount),
            scrollProgress = 0f,
            currentParagraphIndex = 0,
            isBookmarked = isBookmarked,
            isImported = true,
            nextChapterUrl = cleanNext,
            prevChapterUrl = cleanPrev,
            seriesId = seriesId,
            chapterIndex = chapterIndex,
            lastReadAt = readTimestamp,
            createdAt = System.currentTimeMillis()
        )
        val id = articleDao.insert(article)
        if (cleanUrl.isNotBlank()) {
            val matchedChapter = seriesChapterDao.getByUrl(cleanUrl)
            if (matchedChapter != null) {
                seriesChapterDao.markDownloaded(matchedChapter.id, id)
                seriesRepository.refreshSeriesCounts(matchedChapter.seriesId)
            }
            val hasRemoteCover = ChapterGrouping.isRemoteCoverUrl(resolvedCoverKey)
            if (cleanPrev.isNotBlank()) {
                val prevArt = getArticleBySourceUrl(cleanPrev)
                val needsCover = hasRemoteCover && prevArt != null && !ChapterGrouping.isRemoteCoverUrl(prevArt.coverKey)
                if (prevArt != null && (prevArt.nextChapterUrl.isBlank() || (prevArt.englishTitle.isBlank() && incomingBookTitle.isNotBlank()) || needsCover)) {
                    articleDao.update(
                        prevArt.copy(
                            nextChapterUrl = prevArt.nextChapterUrl.ifBlank { cleanUrl },
                            englishTitle = prevArt.englishTitle.ifBlank { incomingBookTitle },
                            coverKey = if (needsCover) resolvedCoverKey else prevArt.coverKey
                        )
                    )
                }
            }
            if (cleanNext.isNotBlank()) {
                val nextArt = getArticleBySourceUrl(cleanNext)
                val needsCover = hasRemoteCover && nextArt != null && !ChapterGrouping.isRemoteCoverUrl(nextArt.coverKey)
                if (nextArt != null && (nextArt.prevChapterUrl.isBlank() || (nextArt.englishTitle.isBlank() && incomingBookTitle.isNotBlank()) || needsCover)) {
                    articleDao.update(
                        nextArt.copy(
                            prevChapterUrl = nextArt.prevChapterUrl.ifBlank { cleanUrl },
                            englishTitle = nextArt.englishTitle.ifBlank { incomingBookTitle },
                            coverKey = if (needsCover) resolvedCoverKey else nextArt.coverKey
                        )
                    )
                }
            }
        }
        return id
    }

    suspend fun updateReadingProgress(articleId: Long, progress: Float, paragraphIndex: Int, charsDelta: Int = 0) {
        val clamped = progress.coerceIn(0f, 1f)
        articleDao.updateProgress(
            id = articleId,
            progress = clamped,
            paragraphIndex = paragraphIndex.coerceAtLeast(0),
            lastReadAt = System.currentTimeMillis()
        )
        if (charsDelta > 0) {
            statsTracker.incrementToday(charactersRead = charsDelta)
        }
        val ch = seriesChapterDao.getByArticleId(articleId)
        if (ch != null) {
            val s = seriesDao.getById(ch.seriesId)
            if (s != null && ch.chapterIndex != s.lastReadChapterIndex) {
                seriesDao.update(s.copy(lastReadChapterIndex = ch.chapterIndex, lastUpdatedAt = System.currentTimeMillis()))
            }
            if (clamped >= 0.85f && !ch.isRead) {
                seriesChapterDao.markRead(ch.id)
                seriesRepository.refreshSeriesCounts(ch.seriesId)
            }
        }
    }

    suspend fun toggleBookmark(articleId: Long, current: Boolean) {
        articleDao.updateBookmark(articleId, !current)
    }

    suspend fun setBookmarkForArticles(ids: List<Long>, bookmarked: Boolean) {
        if (ids.isEmpty()) return
        articleDao.updateBookmarkForIds(ids, bookmarked)
    }

    suspend fun deleteArticle(articleId: Long) {
        val ch = seriesChapterDao.getByArticleId(articleId)
        if (ch != null) {
            seriesChapterDao.update(ch.copy(articleId = null, isDownloaded = false))
            seriesRepository.refreshSeriesCounts(ch.seriesId)
        }
        articleDao.deleteById(articleId)
    }

    suspend fun deleteArticles(ids: List<Long>) {
        if (ids.isEmpty()) return
        articleDao.deleteByIds(ids)
    }

    private fun isGenericTitle(title: String): Boolean =
        title.isBlank() ||
            title.equals("Web Chapter", ignoreCase = true) ||
            title.equals("Imported Web Article", ignoreCase = true) ||
            title.equals("Untitled", ignoreCase = true) ||
            ChapterGrouping.isSeoBoilerplateTitle(title)
}
