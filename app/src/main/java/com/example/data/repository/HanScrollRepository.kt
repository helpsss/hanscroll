package com.example.data.repository

import com.example.data.dictionary.PinyinUtils
import com.example.data.local.ArticleDao
import com.example.data.local.ArticleEntity
import com.example.data.local.DailyStatsDao
import com.example.data.local.DailyStatsEntity
import com.example.data.local.SavedWordDao
import com.example.data.local.SavedWordEntity
import com.example.data.local.SeriesChapterDao
import com.example.data.local.SeriesChapterEntity
import com.example.data.local.SeriesDao
import com.example.data.local.SeriesEntity
import com.example.data.local.StarterLibrary
import com.example.data.local.WordStatus
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class ParsedChapterItem(
    val title: String,
    val url: String,
    val isVipLocked: Boolean = false
)

enum class ReviewGrade(val label: String, val quality: Int) {
    AGAIN("Again", 1),
    HARD("Hard", 3),
    GOOD("Good", 4),
    EASY("Easy", 5)
}

class HanScrollRepository(
    private val articleDao: ArticleDao,
    private val savedWordDao: SavedWordDao,
    private val dailyStatsDao: DailyStatsDao,
    private val seriesDao: SeriesDao,
    private val seriesChapterDao: SeriesChapterDao
) {
    val articles: Flow<List<ArticleEntity>> = articleDao.observeAll()
    val series: Flow<List<SeriesEntity>> = seriesDao.observeAll()
    val savedWords: Flow<List<SavedWordEntity>> = savedWordDao.observeAll()
    val recentStats: Flow<List<DailyStatsEntity>> = dailyStatsDao.observeRecent()

    fun observeArticle(id: Long): Flow<ArticleEntity?> = articleDao.observeById(id)
    fun observeSeriesChapters(seriesId: Long): Flow<List<SeriesChapterEntity>> =
        seriesChapterDao.observeForSeries(seriesId)

    suspend fun ensureSeeded() {
        if (articleDao.count() == 0) {
            articleDao.insertAll(StarterLibrary.starterArticles())
        }
        if (savedWordDao.count() == 0) {
            savedWordDao.insertIgnoreAll(StarterLibrary.starterSavedWords())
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
        chapterIndex: Int = -1
    ): Long {
        val cleanUrl = sourceUrl.trim()
        if (cleanUrl.isNotBlank()) {
            val existing = articleDao.getBySourceUrl(cleanUrl)
            if (existing != null) {
                val updated = existing.copy(
                    title = title.trim().ifBlank { existing.title },
                    body = body.trim().ifBlank { existing.body },
                    nextChapterUrl = nextChapterUrl.trim().ifBlank { existing.nextChapterUrl },
                    prevChapterUrl = prevChapterUrl.trim().ifBlank { existing.prevChapterUrl },
                    seriesId = seriesId ?: existing.seriesId,
                    chapterIndex = if (chapterIndex >= 0) chapterIndex else existing.chapterIndex,
                    lastReadAt = System.currentTimeMillis()
                )
                articleDao.update(updated)
                return existing.id
            }
        }
        val cleanBody = body.trim()
        val cjkCount = PinyinUtils.countCjkChars(cleanBody)
        val cleanTitle = title.trim().ifBlank {
            cleanBody.lineSequence().firstOrNull { it.isNotBlank() }?.take(18)?.trim() ?: "Untitled"
        }
        val article = ArticleEntity(
            title = cleanTitle,
            englishTitle = englishTitle.trim(),
            author = author.trim(),
            sourceUrl = cleanUrl,
            category = category,
            hskLevel = hskLevel.coerceIn(1, 6),
            coverKey = if (cleanUrl.isNotBlank()) "scholar" else "starlight",
            body = cleanBody,
            characterCount = cjkCount,
            estimatedMinutes = PinyinUtils.estimateReadingMinutes(cjkCount),
            scrollProgress = 0f,
            currentParagraphIndex = 0,
            isBookmarked = false,
            isImported = true,
            nextChapterUrl = nextChapterUrl.trim(),
            prevChapterUrl = prevChapterUrl.trim(),
            seriesId = seriesId,
            chapterIndex = chapterIndex,
            lastReadAt = System.currentTimeMillis(),
            createdAt = System.currentTimeMillis()
        )
        val id = articleDao.insert(article)
        if (cleanUrl.isNotBlank()) {
            val matchedChapter = seriesChapterDao.getByUrl(cleanUrl)
            if (matchedChapter != null) {
                seriesChapterDao.markDownloaded(matchedChapter.id, id)
                refreshSeriesCounts(matchedChapter.seriesId)
            }
        }
        return id
    }

    suspend fun getArticleIdByUrl(url: String): Long? {
        val clean = url.trim()
        if (clean.isEmpty()) return null
        return articleDao.getBySourceUrl(clean)?.id
            ?: seriesChapterDao.getByUrl(clean)?.articleId
    }

    suspend fun getAdjacentSeriesChapterUrls(article: ArticleEntity): Triple<String, String, String> {
        val chapter = seriesChapterDao.getByArticleId(article.id)
            ?: if (article.sourceUrl.isNotBlank()) seriesChapterDao.getByUrl(article.sourceUrl.trim()) else null
        if (chapter == null) {
            val fallbackCatalog = deriveQidianCatalogUrl(article.sourceUrl)
            return Triple(article.prevChapterUrl, article.nextChapterUrl, fallbackCatalog)
        }
        val all = seriesChapterDao.getForSeries(chapter.seriesId)
        val idx = all.indexOfFirst { it.id == chapter.id }
        val prev = article.prevChapterUrl.ifBlank { if (idx > 0) all[idx - 1].chapterUrl else "" }
        val next = article.nextChapterUrl.ifBlank { if (idx >= 0 && idx + 1 < all.size) all[idx + 1].chapterUrl else "" }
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
        chapters: List<ParsedChapterItem>
    ): Long {
        val lookupUrl = catalogUrl.ifBlank { sourceUrl }
        val existing = seriesDao.getByUrl(lookupUrl) ?: seriesDao.getByUrl(sourceUrl)
        val now = System.currentTimeMillis()

        val seriesId = if (existing != null) {
            seriesDao.update(
                existing.copy(
                    title = title.ifBlank { existing.title },
                    author = author.ifBlank { existing.author },
                    catalogUrl = catalogUrl.ifBlank { existing.catalogUrl },
                    siteName = siteName.ifBlank { existing.siteName },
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
                    coverKey = if (siteName.equals("Qidian", true)) "lantern" else "scholar",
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
    }

    suspend fun saveWord(
        hanzi: String,
        pinyin: String,
        definition: String,
        hskLevel: Int,
        contextSentence: String = "",
        sourceArticleTitle: String = "",
        personalNote: String = ""
    ) {
        val cleanHanzi = hanzi.trim()
        if (cleanHanzi.isEmpty()) return
        val existing = savedWordDao.getByHanzi(cleanHanzi)
        val now = System.currentTimeMillis()
        if (existing != null) {
            savedWordDao.upsert(
                existing.copy(
                    pinyin = pinyin.trim().ifBlank { existing.pinyin },
                    pinyinPlain = PinyinUtils.stripTones(pinyin.trim().ifBlank { existing.pinyin }),
                    definition = definition.trim().ifBlank { existing.definition },
                    hskLevel = if (hskLevel > 0) hskLevel else existing.hskLevel,
                    contextSentence = contextSentence.ifBlank { existing.contextSentence },
                    sourceArticleTitle = sourceArticleTitle.ifBlank { existing.sourceArticleTitle },
                    personalNote = personalNote.ifBlank { existing.personalNote }
                )
            )
        } else {
            savedWordDao.upsert(
                SavedWordEntity(
                    hanzi = cleanHanzi,
                    pinyin = pinyin.trim(),
                    pinyinPlain = PinyinUtils.stripTones(pinyin.trim()),
                    definition = definition.trim().ifBlank { "Custom vocabulary entry" },
                    hskLevel = hskLevel.coerceIn(0, 6),
                    contextSentence = contextSentence.trim(),
                    sourceArticleTitle = sourceArticleTitle.trim(),
                    personalNote = personalNote.trim(),
                    status = WordStatus.LEARNING,
                    repetitions = 0,
                    intervalDays = 0,
                    easeFactor = 2.5f,
                    nextReviewAt = now,
                    savedAt = now
                )
            )
            incrementTodayStats(wordsSaved = 1)
        }
    }

    suspend fun updateWordNote(hanzi: String, note: String) {
        savedWordDao.updateNote(hanzi, note.trim())
    }

    suspend fun deleteWord(hanzi: String) {
        savedWordDao.deleteByHanzi(hanzi)
    }

    suspend fun gradeFlashcard(word: SavedWordEntity, grade: ReviewGrade) {
        val now = System.currentTimeMillis()
        val dayMs = 1000L * 60 * 60 * 24

        var reps = word.repetitions
        var interval = word.intervalDays
        var ease = word.easeFactor

        val nextReviewAt: Long
        val newStatus: String

        when (grade) {
            ReviewGrade.AGAIN -> {
                reps = 0
                interval = 0
                ease = (ease - 0.2f).coerceAtLeast(1.3f)
                nextReviewAt = now + 1000L * 60 * 2 // 2 minutes
                newStatus = WordStatus.LEARNING
            }
            ReviewGrade.HARD -> {
                interval = if (reps == 0) 1 else (interval * 1.2f).roundToInt().coerceAtLeast(1)
                reps += 1
                ease = (ease - 0.15f).coerceAtLeast(1.3f)
                nextReviewAt = now + interval * dayMs
                newStatus = WordStatus.REVIEWING
            }
            ReviewGrade.GOOD -> {
                interval = when (reps) {
                    0 -> 1
                    1 -> 4
                    else -> (interval * ease).roundToInt().coerceAtLeast(interval + 1)
                }
                reps += 1
                nextReviewAt = now + interval * dayMs
                newStatus = if (interval >= 10) WordStatus.MASTERED else WordStatus.REVIEWING
            }
            ReviewGrade.EASY -> {
                interval = when (reps) {
                    0 -> 4
                    1 -> 8
                    else -> (interval * ease * 1.3f).roundToInt().coerceAtLeast(interval + 3)
                }
                reps += 1
                ease = (ease + 0.15f).coerceAtMost(3.2f)
                nextReviewAt = now + interval * dayMs
                newStatus = if (interval >= 7) WordStatus.MASTERED else WordStatus.REVIEWING
            }
        }

        savedWordDao.upsert(
            word.copy(
                repetitions = reps,
                intervalDays = interval,
                easeFactor = ease,
                status = newStatus,
                nextReviewAt = nextReviewAt,
                lastReviewedAt = now
            )
        )
        incrementTodayStats(reviewsCompleted = 1)
    }

    fun formatWordsForExport(words: List<SavedWordEntity>): String {
        if (words.isEmpty()) return "No saved words yet in HanScroll."
        val header = "HanScroll Vocabulary Export\nHanzi\tPinyin\tHSK\tDefinition\tNote\n"
        val rows = words.joinToString("\n") { w ->
            val hsk = if (w.hskLevel > 0) "HSK ${w.hskLevel}" else "-"
            "${w.hanzi}\t${w.pinyin}\t$hsk\t${w.definition}\t${w.personalNote.replace("\n", " ")}"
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
