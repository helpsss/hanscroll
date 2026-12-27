package com.example.data.repository

import com.example.data.dictionary.CachedSegmentationPayload
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.ExampleSentenceProvider
import com.example.data.dictionary.PinyinUtils
import com.example.data.dictionary.SegmentCacheCodec
import com.example.data.local.ArticleDao
import com.example.data.local.ArticleEntity
import com.example.data.local.ArticleSegmentCacheDao
import com.example.data.local.ArticleSegmentCacheEntity
import com.example.data.local.CardState
import com.example.data.local.ChapterGrouping
import com.example.data.local.DailyStatsDao
import com.example.data.local.DailyStatsEntity
import com.example.data.local.DeckIds
import com.example.data.local.FlashcardDeckDao
import com.example.data.local.FlashcardDeckEntity
import com.example.data.local.ReviewLogDao
import com.example.data.local.ReviewLogEntity
import com.example.data.local.SavedWordDao
import com.example.data.local.SavedWordEntity
import com.example.data.local.SeriesChapterDao
import com.example.data.local.SeriesChapterEntity
import com.example.data.local.SeriesDao
import com.example.data.local.SeriesEntity
import com.example.data.local.StarterLibrary
import com.example.data.local.WordStatus
import com.example.data.srs.FsrsRating
import com.example.data.srs.FsrsScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ParsedChapterItem(
    val title: String,
    val url: String,
    val isVipLocked: Boolean = false
)

enum class ReviewGrade(val label: String, val quality: Int) {
    AGAIN("Again", 1),
    HARD("Hard", 3),
    GOOD("Good", 4),
    EASY("Easy", 5);

    fun toFsrs(): FsrsRating = when (this) {
        AGAIN -> FsrsRating.AGAIN
        HARD -> FsrsRating.HARD
        GOOD -> FsrsRating.GOOD
        EASY -> FsrsRating.EASY
    }
}

data class ReviewUndoSnapshot(
    val previousCard: SavedWordEntity,
    val reviewLogId: Long
)

class HanScrollRepository(
    private val articleDao: ArticleDao,
    private val savedWordDao: SavedWordDao,
    private val dailyStatsDao: DailyStatsDao,
    private val seriesDao: SeriesDao,
    private val seriesChapterDao: SeriesChapterDao,
    private val deckDao: FlashcardDeckDao,
    private val reviewLogDao: ReviewLogDao,
    private val articleSegmentCacheDao: ArticleSegmentCacheDao? = null
) {
    val articles: Flow<List<ArticleEntity>> = articleDao.observeAll()
    val articleCount: Flow<Int> = articleDao.observeCount()
    val series: Flow<List<SeriesEntity>> = seriesDao.observeAll()
    val savedWords: Flow<List<SavedWordEntity>> = savedWordDao.observeAll()
    val savedWordCount: Flow<Int> = savedWordDao.observeCount()
    val masteredWordCount: Flow<Int> = savedWordDao.observeMasteredCount()
    val savedHanziList: Flow<List<String>> = savedWordDao.observeAllHanzi()
    val decks: Flow<List<FlashcardDeckEntity>> = deckDao.observeAll()
    val recentStats: Flow<List<DailyStatsEntity>> = dailyStatsDao.observeRecent()
    val recentReviewLogs: Flow<List<ReviewLogEntity>> =
        reviewLogDao.observeSince(System.currentTimeMillis() - 30L * 86_400_000L)

    fun observeArticle(id: Long): Flow<ArticleEntity?> = articleDao.observeById(id)
    fun observeSeriesChapters(seriesId: Long): Flow<List<SeriesChapterEntity>> =
        seriesChapterDao.observeForSeries(seriesId)

    suspend fun getAllSavedWordsSnapshot(): List<SavedWordEntity> = withContext(Dispatchers.IO) {
        savedWordDao.getAllSnapshot()
    }

    suspend fun getCachedSegmentation(
        articleId: Long,
        bodyHash: Int,
        segmenterVersion: Int
    ): CachedSegmentationPayload? = withContext(Dispatchers.IO) {
        val dao = articleSegmentCacheDao ?: return@withContext null
        val row = dao.get(articleId) ?: return@withContext null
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
        val dao = articleSegmentCacheDao ?: return@withContext
        val bytes = SegmentCacheCodec.encode(payload)
        dao.upsert(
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

    suspend fun ensureSeeded() {
        val starter = StarterLibrary.starterArticles()
        if (articleDao.count() == 0) {
            articleDao.insertAll(starter)
        } else {
            // Upgrade path for existing installs: sync unique cover keys on bundled stories
            // and add any newly bundled public-domain graded readers without disturbing user progress.
            val existingBundled = articleDao.getBundledArticles()
            val byTitle = existingBundled.associateBy { it.title }
            val toInsert = mutableListOf<ArticleEntity>()
            for (item in starter) {
                val existing = byTitle[item.title]
                if (existing == null) {
                    toInsert.add(item)
                } else if (existing.coverKey != item.coverKey) {
                    articleDao.update(existing.copy(coverKey = item.coverKey))
                }
            }
            if (toInsert.isNotEmpty()) {
                articleDao.insertAll(toInsert)
            }
        }
        if (deckDao.getById(DeckIds.SAVED) == null) {
            deckDao.upsert(
                FlashcardDeckEntity(
                    id = DeckIds.SAVED,
                    name = "Reading & Saved",
                    description = "Words tapped while reading or saved from the dictionary",
                    hskLevel = 0,
                    newCardsPerDay = 20,
                    maxReviewsPerDay = 100,
                    desiredRetention = 0.90f,
                    isInstalled = true,
                    sortOrder = 0
                )
            )
        }
        // Repair any previously scraped online chapters with duplicate paragraphs, trailing comment counts,
        // or hijacked Qidian recommendation cover URLs.
        val onlineArticles = articleDao.getAllOnline()
        for (art in onlineArticles) {
            val fixedTitle = ChapterGrouping.cleanChapterTitle(art.title).ifBlank { art.title }
            val fixedBody = ChapterGrouping.sanitizeExtractedBody(art.body).ifBlank { art.body }
            val fixedCover = ChapterGrouping.resolveCoverKey(
                sourceUrl = art.sourceUrl,
                existingCoverKey = art.coverKey,
                fallbackKey = "scholar"
            )
            if (fixedTitle != art.title || fixedBody != art.body || fixedCover != art.coverKey) {
                val fixedChars = PinyinUtils.countCjkChars(fixedBody)
                articleDao.update(
                    art.copy(
                        title = fixedTitle,
                        body = fixedBody,
                        coverKey = fixedCover,
                        characterCount = fixedChars,
                        estimatedMinutes = PinyinUtils.estimateReadingMinutes(fixedChars)
                    )
                )
                if (fixedBody != art.body || fixedTitle != art.title) {
                    articleSegmentCacheDao?.deleteByArticleId(art.id)
                }
            }
        }
        // Do not pre-seed random flashcards — users start with a clean wordbook
        // and can save words while reading, from the dictionary, or add HSK decks.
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
        markAsReadNow: Boolean = true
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
                val existingTitleIsGeneric = existingCleanTitle.isBlank() ||
                    existingCleanTitle.equals("Web Chapter", ignoreCase = true) ||
                    existingCleanTitle.equals("Imported Web Article", ignoreCase = true) ||
                    existingCleanTitle.equals("Untitled", ignoreCase = true)
                val incomingTitleIsGeneric = incomingTitle.isBlank() ||
                    incomingTitle.equals("Web Chapter", ignoreCase = true) ||
                    incomingTitle.equals("Imported Web Article", ignoreCase = true) ||
                    incomingTitle.equals("Untitled", ignoreCase = true)
                val finalTitle = when {
                    !existingTitleIsGeneric -> existingCleanTitle
                    !incomingTitleIsGeneric -> incomingTitle
                    else -> existingCleanTitle.ifBlank { incomingTitle.ifBlank { existing.title } }
                }
                val finalBookTitle = existing.englishTitle.trim().ifBlank { incomingBookTitle }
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
                    nextChapterUrl = cleanNext.ifBlank { existing.nextChapterUrl },
                    prevChapterUrl = cleanPrev.ifBlank { existing.prevChapterUrl },
                    seriesId = seriesId ?: existing.seriesId,
                    chapterIndex = if (chapterIndex >= 0) chapterIndex else existing.chapterIndex,
                    lastReadAt = if (markAsReadNow) readTimestamp else existing.lastReadAt
                )
                articleDao.update(updated)
                if (finalBody != existing.body || finalTitle != existing.title) {
                    articleSegmentCacheDao?.deleteByArticleId(existing.id)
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
            isBookmarked = false,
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
                refreshSeriesCounts(matchedChapter.seriesId)
            }
            val hasRemoteCover = ChapterGrouping.isRemoteCoverUrl(resolvedCoverKey)
            // Keep bidirectional links, bookTitle & remote cover synced with adjacent already-saved chapters
            if (cleanPrev.isNotBlank()) {
                val prevArt = getArticleBySourceUrl(cleanPrev)
                val needsCover = hasRemoteCover && prevArt != null && !ChapterGrouping.isRemoteCoverUrl(prevArt.coverKey)
                if (prevArt != null && (prevArt.nextChapterUrl.isBlank() || (prevArt.englishTitle.isBlank() && englishTitle.isNotBlank()) || needsCover)) {
                    articleDao.update(
                        prevArt.copy(
                            nextChapterUrl = prevArt.nextChapterUrl.ifBlank { cleanUrl },
                            englishTitle = prevArt.englishTitle.ifBlank { englishTitle.trim() },
                            coverKey = if (needsCover) resolvedCoverKey else prevArt.coverKey
                        )
                    )
                }
            }
            if (cleanNext.isNotBlank()) {
                val nextArt = getArticleBySourceUrl(cleanNext)
                val needsCover = hasRemoteCover && nextArt != null && !ChapterGrouping.isRemoteCoverUrl(nextArt.coverKey)
                if (nextArt != null && (nextArt.prevChapterUrl.isBlank() || (nextArt.englishTitle.isBlank() && englishTitle.isNotBlank()) || needsCover)) {
                    articleDao.update(
                        nextArt.copy(
                            prevChapterUrl = nextArt.prevChapterUrl.ifBlank { cleanUrl },
                            englishTitle = nextArt.englishTitle.ifBlank { englishTitle.trim() },
                            coverKey = if (needsCover) resolvedCoverKey else nextArt.coverKey
                        )
                    )
                }
            }
        }
        return id
    }

    suspend fun getArticleById(id: Long): ArticleEntity? = articleDao.getById(id)

    suspend fun getArticleBySourceUrl(url: String): ArticleEntity? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        articleDao.getBySourceUrl(clean)?.let { return it }
        val targetNorm = ChapterGrouping.normalizeChapterUrl(clean)
        if (targetNorm.isEmpty()) return null
        return articleDao.getAllOnline().firstOrNull { candidate ->
            ChapterGrouping.normalizeChapterUrl(candidate.sourceUrl) == targetNorm
        }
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

    suspend fun getArticleIdByUrl(url: String): Long? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        getArticleBySourceUrl(clean)?.id?.let { return it }
        return seriesChapterDao.getByUrl(clean)?.articleId
    }

    suspend fun setBookmarkForArticles(ids: List<Long>, bookmarked: Boolean) {
        if (ids.isEmpty()) return
        articleDao.updateBookmarkForIds(ids, bookmarked)
    }

    suspend fun deleteArticles(ids: List<Long>) {
        if (ids.isEmpty()) return
        articleDao.deleteByIds(ids)
        articleSegmentCacheDao?.deleteByArticleIds(ids)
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
            val fallbackCatalog = deriveQidianCatalogUrl(article.sourceUrl)
            return Triple(sanitizedPrev, sanitizedNext, fallbackCatalog)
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
        seriesChapterDao.deleteForSeries(seriesId)
        seriesDao.deleteById(seriesId)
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
            incrementTodayStats(charactersRead = charsDelta)
        }
        val ch = seriesChapterDao.getByArticleId(articleId)
        if (ch != null) {
            val s = seriesDao.getById(ch.seriesId)
            if (s != null && ch.chapterIndex != s.lastReadChapterIndex) {
                seriesDao.update(s.copy(lastReadChapterIndex = ch.chapterIndex, lastUpdatedAt = System.currentTimeMillis()))
            }
            if (clamped >= 0.85f && !ch.isRead) {
                seriesChapterDao.markRead(ch.id)
                refreshSeriesCounts(ch.seriesId)
            }
        }
    }

    suspend fun toggleBookmark(articleId: Long, current: Boolean) {
        articleDao.updateBookmark(articleId, !current)
    }

    suspend fun deleteArticle(articleId: Long) {
        val ch = seriesChapterDao.getByArticleId(articleId)
        if (ch != null) {
            seriesChapterDao.update(ch.copy(articleId = null, isDownloaded = false))
            refreshSeriesCounts(ch.seriesId)
        }
        articleDao.deleteById(articleId)
        articleSegmentCacheDao?.deleteByArticleId(articleId)
    }

    // -------------------------------------------------------------------------
    // Flashcard Decks & HSK Bulk Import
    // -------------------------------------------------------------------------

    suspend fun addHskDeck(level: Int, newCardsPerDay: Int = 20): Int = withContext(Dispatchers.Default) {
        val safeLevel = level.coerceIn(1, 7)
        val deckId = DeckIds.hsk(safeLevel)
        val deckTitle = if (safeLevel == 7) "HSK 7–9" else "HSK $safeLevel"
        val entries = ChineseDictionary.entriesByHsk(safeLevel)
        val descriptions = mapOf(
            1 to "Essential everyday foundation words (HSK 3.0)",
            2 to "Daily conversation & core reading verbs (HSK 3.0)",
            3 to "Intermediate stories & expressions (HSK 3.0)",
            4 to "Fluency vocabulary for web novels & news (HSK 3.0)",
            5 to "Advanced literary & narrative terms (HSK 3.0)",
            6 to "Mastery vocabulary & formal idioms (HSK 3.0)",
            7 to "Advanced literary, academic & idiomatic band (HSK 3.0 Band 7–9)"
        )
        deckDao.upsert(
            FlashcardDeckEntity(
                id = deckId,
                name = deckTitle,
                description = descriptions[safeLevel] ?: "$deckTitle vocabulary",
                hskLevel = safeLevel,
                newCardsPerDay = newCardsPerDay.coerceIn(0, 999),
                maxReviewsPerDay = 150,
                desiredRetention = 0.90f,
                isInstalled = true,
                sortOrder = safeLevel
            )
        )
        val now = System.currentTimeMillis()
        val cards = entries.mapIndexed { idx, entry ->
            val primaryDef = entry.primaryDefinition.ifBlank { entry.definition }
            val example = ExampleSentenceProvider.primaryExampleFor(
                hanzi = entry.hanzi,
                pinyin = entry.pinyin,
                definition = primaryDef,
                hskLevel = safeLevel
            )
            SavedWordEntity(
                hanzi = entry.hanzi,
                pinyin = entry.pinyin,
                pinyinPlain = entry.pinyinPlain,
                definition = primaryDef,
                hskLevel = safeLevel,
                contextSentence = example?.chinese.orEmpty(),
                examplePinyin = example?.pinyin.orEmpty(),
                exampleTranslation = example?.english.orEmpty(),
                sourceArticleTitle = deckTitle,
                deckId = deckId,
                status = WordStatus.LEARNING,
                cardState = CardState.NEW,
                nextReviewAt = now + idx,
                savedAt = now - idx
            )
        }
        cards.chunked(500).forEach { batch ->
            savedWordDao.insertIgnoreAll(batch)
        }
        cards.size
    }

    /**
     * Non-destructive upgrade pass:
     * 1. Aligns existing unedited HSK cards (e.g. 吧 bā "bar" -> 吧 ba "particle...") with official HSK 3.0 readings.
     * 2. Replaces any legacy synthetic placeholder example ("这个句子里有...") with real HSK/Tatoeba sentences.
     * Never modifies FSRS review progress, intervals, or user-authored personal notes.
     */
    suspend fun refreshLegacyHskCardsAndExamples() = withContext(Dispatchers.Default) {
        if (!ChineseDictionary.isDictionaryLoaded) return@withContext
        val allCards = savedWordDao.getAllSnapshot()
        if (allCards.isEmpty()) return@withContext
        val updates = ArrayList<SavedWordEntity>()
        for (card in allCards) {
            var next = card
            if (card.personalNote.isBlank() && card.deckId.startsWith("hsk_")) {
                val dict = ChineseDictionary.lookupBase(card.hanzi)
                if (dict != null) {
                    val expectedDef = dict.primaryDefinition.ifBlank { dict.definition }
                    if (card.pinyin != dict.pinyin || card.definition != expectedDef) {
                        next = next.copy(
                            pinyin = dict.pinyin,
                            pinyinPlain = dict.pinyinPlain,
                            definition = expectedDef
                        )
                    }
                }
            } else if (next.pinyin.isNotBlank() && !next.pinyin.contains(' ') && next.hanzi.length > 1) {
                val spaced = PinyinUtils.splitSyllables(next.pinyin).joinToString(" ")
                if (spaced != next.pinyin && spaced.contains(' ')) {
                    next = next.copy(pinyin = spaced)
                }
            }
            val needsExampleFix = ExampleSentenceProvider.isLegacyPlaceholder(
                next.contextSentence,
                next.exampleTranslation
            )
            if (needsExampleFix) {
                val replacement = ExampleSentenceProvider.primaryExampleFor(
                    hanzi = next.hanzi,
                    pinyin = next.pinyin,
                    definition = next.definition,
                    hskLevel = next.hskLevel
                )
                next = next.copy(
                    contextSentence = replacement?.chinese.orEmpty(),
                    examplePinyin = replacement?.pinyin.orEmpty(),
                    exampleTranslation = replacement?.english.orEmpty()
                )
            }
            if (next != card) {
                updates.add(next)
            }
        }
        if (updates.isNotEmpty()) {
            updates.chunked(500).forEach { batch ->
                savedWordDao.upsertAll(batch)
            }
        }
    }

    suspend fun removeHskDeck(level: Int, deleteAllCards: Boolean = false) {
        val deckId = DeckIds.hsk(level.coerceIn(1, 7))
        if (deleteAllCards) {
            savedWordDao.deleteAllInDeck(deckId)
        } else {
            savedWordDao.deleteUnreviewedInDeck(deckId)
        }
        deckDao.deleteById(deckId)
    }

    suspend fun createCustomDeck(name: String, description: String = "", newCardsPerDay: Int = 20): String {
        val cleanName = name.trim().ifBlank { "Custom Deck" }
        val id = "custom_${System.currentTimeMillis()}"
        deckDao.upsert(
            FlashcardDeckEntity(
                id = id,
                name = cleanName,
                description = description.trim(),
                hskLevel = 0,
                newCardsPerDay = newCardsPerDay.coerceIn(0, 999),
                maxReviewsPerDay = 100,
                desiredRetention = 0.90f,
                isInstalled = true,
                sortOrder = 20
            )
        )
        return id
    }

    suspend fun updateDeckOptions(
        deckId: String,
        newCardsPerDay: Int,
        maxReviewsPerDay: Int,
        desiredRetention: Float
    ) {
        val existing = deckDao.getById(deckId) ?: return
        deckDao.upsert(
            existing.copy(
                newCardsPerDay = newCardsPerDay.coerceIn(0, 999),
                maxReviewsPerDay = maxReviewsPerDay.coerceIn(0, 9999),
                desiredRetention = desiredRetention.coerceIn(0.75f, 0.97f)
            )
        )
    }

    suspend fun updateAllDecksOptions(
        newCardsPerDay: Int,
        maxReviewsPerDay: Int,
        desiredRetention: Float
    ) {
        deckDao.updateAllOptions(
            newCardsPerDay = newCardsPerDay.coerceIn(0, 999),
            maxReviewsPerDay = maxReviewsPerDay.coerceIn(0, 9999),
            desiredRetention = desiredRetention.coerceIn(0.75f, 0.97f)
        )
    }

    suspend fun deleteCustomDeck(deckId: String) {
        if (deckId == DeckIds.SAVED) return
        savedWordDao.deleteUnreviewedInDeck(deckId)
        deckDao.deleteById(deckId)
    }

    suspend fun saveWord(
        hanzi: String,
        pinyin: String,
        definition: String,
        hskLevel: Int,
        contextSentence: String = "",
        examplePinyin: String = "",
        exampleTranslation: String = "",
        sourceArticleTitle: String = "",
        personalNote: String = "",
        deckId: String = DeckIds.SAVED
    ) {
        val cleanHanzi = hanzi.trim()
        if (cleanHanzi.isEmpty()) return
        val resolvedPinyin = pinyin.trim().ifBlank { ChineseDictionary.fallbackPinyin(cleanHanzi) }
        val resolvedDef = definition.trim().ifBlank { "Custom vocabulary entry" }
        val resolvedExample = if (contextSentence.isBlank()) {
            ExampleSentenceProvider.primaryExampleFor(cleanHanzi, resolvedPinyin, resolvedDef, hskLevel)
        } else null

        val existing = savedWordDao.getByHanzi(cleanHanzi)
        val now = System.currentTimeMillis()
        if (existing != null) {
            savedWordDao.upsert(
                existing.copy(
                    pinyin = resolvedPinyin.ifBlank { existing.pinyin },
                    pinyinPlain = PinyinUtils.stripTones(resolvedPinyin.ifBlank { existing.pinyin }),
                    definition = resolvedDef.ifBlank { existing.definition },
                    hskLevel = if (hskLevel > 0) hskLevel else existing.hskLevel,
                    contextSentence = contextSentence.ifBlank { existing.contextSentence.ifBlank { resolvedExample?.chinese.orEmpty() } },
                    examplePinyin = examplePinyin.ifBlank { existing.examplePinyin.ifBlank { resolvedExample?.pinyin.orEmpty() } },
                    exampleTranslation = exampleTranslation.ifBlank { existing.exampleTranslation.ifBlank { resolvedExample?.english.orEmpty() } },
                    sourceArticleTitle = sourceArticleTitle.ifBlank { existing.sourceArticleTitle },
                    personalNote = personalNote.ifBlank { existing.personalNote },
                    deckId = if (deckId != DeckIds.SAVED) deckId else existing.deckId
                )
            )
        } else {
            savedWordDao.upsert(
                SavedWordEntity(
                    hanzi = cleanHanzi,
                    pinyin = resolvedPinyin,
                    pinyinPlain = PinyinUtils.stripTones(resolvedPinyin),
                    definition = resolvedDef,
                    hskLevel = hskLevel.coerceIn(0, 7),
                    contextSentence = contextSentence.trim().ifBlank { resolvedExample?.chinese.orEmpty() },
                    examplePinyin = examplePinyin.trim().ifBlank { resolvedExample?.pinyin.orEmpty() },
                    exampleTranslation = exampleTranslation.trim().ifBlank { resolvedExample?.english.orEmpty() },
                    sourceArticleTitle = sourceArticleTitle.trim(),
                    personalNote = personalNote.trim(),
                    deckId = deckId,
                    status = WordStatus.LEARNING,
                    cardState = CardState.NEW,
                    nextReviewAt = now,
                    savedAt = now
                )
            )
            incrementTodayStats(wordsSaved = 1)
        }
    }

    suspend fun updateCardFields(
        hanzi: String,
        pinyin: String,
        definition: String,
        exampleSentence: String,
        examplePinyin: String,
        exampleTranslation: String,
        personalNote: String,
        deckId: String
    ) {
        val existing = savedWordDao.getByHanzi(hanzi) ?: return
        val cleanPinyin = pinyin.trim().ifBlank { existing.pinyin }
        savedWordDao.upsert(
            existing.copy(
                pinyin = cleanPinyin,
                pinyinPlain = PinyinUtils.stripTones(cleanPinyin),
                definition = definition.trim().ifBlank { existing.definition },
                contextSentence = exampleSentence.trim(),
                examplePinyin = examplePinyin.trim(),
                exampleTranslation = exampleTranslation.trim(),
                personalNote = personalNote.trim(),
                deckId = deckId
            )
        )
    }

    suspend fun updateWordNote(hanzi: String, note: String) {
        savedWordDao.updateNote(hanzi, note.trim())
    }

    suspend fun setWordSuspended(hanzi: String, suspended: Boolean) {
        savedWordDao.setSuspended(hanzi, suspended)
    }

    suspend fun buryWordForToday(hanzi: String) {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 4)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        savedWordDao.setBuriedUntil(hanzi, cal.timeInMillis)
    }

    suspend fun resetCardProgress(hanzi: String) {
        val existing = savedWordDao.getByHanzi(hanzi) ?: return
        savedWordDao.upsert(
            existing.copy(
                cardState = CardState.NEW,
                fsrsStability = 0.0,
                fsrsDifficulty = 0.0,
                fsrsElapsedDays = 0,
                fsrsScheduledDays = 0,
                fsrsStep = 0,
                repetitions = 0,
                intervalDays = 0,
                lapses = 0,
                easeFactor = 2.5f,
                status = WordStatus.LEARNING,
                nextReviewAt = System.currentTimeMillis(),
                lastReviewedAt = 0L,
                buriedUntil = 0L
            )
        )
    }

    suspend fun moveWordToDeck(hanzi: String, deckId: String) {
        savedWordDao.moveToDeck(hanzi, deckId)
    }

    suspend fun deleteWord(hanzi: String) {
        savedWordDao.deleteByHanzi(hanzi)
    }

    suspend fun gradeFlashcard(word: SavedWordEntity, grade: ReviewGrade) {
        gradeFlashcardFsrs(word, grade.toFsrs(), desiredRetention = 0.90)
    }

    suspend fun gradeFlashcardFsrs(
        word: SavedWordEntity,
        rating: FsrsRating,
        desiredRetention: Double = 0.90,
        now: Long = System.currentTimeMillis()
    ): ReviewUndoSnapshot {
        val schedule = FsrsScheduler.schedule(word, rating, desiredRetention, now)
        val updated = FsrsScheduler.applySchedule(word, schedule, now)
        savedWordDao.upsert(updated)
        val logId = reviewLogDao.insert(
            ReviewLogEntity(
                hanzi = word.hanzi,
                deckId = word.deckId,
                rating = rating.value,
                previousState = word.cardState,
                newState = schedule.newState,
                elapsedDays = schedule.elapsedDays,
                scheduledDays = schedule.scheduledDays,
                stabilityAfter = schedule.stability,
                difficultyAfter = schedule.difficulty,
                reviewedAt = now
            )
        )
        incrementTodayStats(reviewsCompleted = 1)
        return ReviewUndoSnapshot(previousCard = word, reviewLogId = logId)
    }

    suspend fun undoReview(snapshot: ReviewUndoSnapshot) {
        savedWordDao.upsert(snapshot.previousCard)
        reviewLogDao.deleteById(snapshot.reviewLogId)
    }

    fun formatWordsForExport(words: List<SavedWordEntity>): String {
        if (words.isEmpty()) return "No saved words yet in HanScroll."
        val header = "#separator:tab\n#html:false\n#columns:Hanzi\tPinyin\tMeaning\tExample\tExamplePinyin\tExampleEnglish\tHSK\tDeck\tNote\n"
        val rows = words.joinToString("\n") { w ->
            val hsk = if (w.hskLevel > 0) "HSK_${w.hskLevel}" else ""
            listOf(
                w.hanzi,
                w.pinyin,
                w.definition,
                w.contextSentence,
                w.examplePinyin,
                w.exampleTranslation,
                hsk,
                w.deckId,
                w.personalNote
            ).joinToString("\t") { it.replace("\t", " ").replace("\n", " ") }
        }
        return header + rows
    }

    private suspend fun incrementTodayStats(
        charactersRead: Int = 0,
        wordsSaved: Int = 0,
        reviewsCompleted: Int = 0,
        minutesRead: Int = 0
    ) {
        val dayKey = todayKey()
        val existing = dailyStatsDao.getDay(dayKey) ?: DailyStatsEntity(dayKey = dayKey)
        dailyStatsDao.upsert(
            existing.copy(
                charactersRead = existing.charactersRead + charactersRead,
                wordsSaved = existing.wordsSaved + wordsSaved,
                reviewsCompleted = existing.reviewsCompleted + reviewsCompleted,
                minutesRead = existing.minutesRead + minutesRead
            )
        )
    }

    fun todayKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
}
