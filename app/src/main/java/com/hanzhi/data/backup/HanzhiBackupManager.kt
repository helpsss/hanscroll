package com.hanzhi.data.backup

import androidx.compose.runtime.Immutable
import androidx.room.withTransaction
import com.hanzhi.data.local.AppDarkMode
import com.hanzhi.data.local.ArticleEntity
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.DailyStatsEntity
import com.hanzhi.data.local.DeckCardOrder
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.FlashcardAutoPlayMode
import com.hanzhi.data.local.HanzhiDatabase
import com.hanzhi.data.local.PinyinColorConfig
import com.hanzhi.data.local.PinyinMode
import com.hanzhi.data.local.ReaderSettings
import com.hanzhi.data.local.ReviewLogEntity
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.local.SeriesChapterEntity
import com.hanzhi.data.local.SeriesEntity
import com.hanzhi.data.local.SeriesNameEntity
import com.hanzhi.data.local.SettingsBackupSnapshot
import com.hanzhi.data.local.SettingsStore
import com.hanzhi.data.local.StartupSnapshotCache
import com.hanzhi.data.local.TranslationCacheEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Immutable
data class BackupSummary(
    val formatVersion: Int,
    val createdAtMs: Long,
    val deckCount: Int,
    val savedWordCount: Int,
    val reviewLogCount: Int,
    val articleCount: Int,
    val seriesCount: Int,
    val chapterCount: Int
)

internal data class BackupPayload(
    val articles: List<ArticleEntity>,
    val series: List<SeriesEntity>,
    val seriesChapters: List<SeriesChapterEntity>,
    val decks: List<FlashcardDeckEntity>,
    val savedWords: List<SavedWordEntity>,
    val reviewLogs: List<ReviewLogEntity>,
    val dailyStats: List<DailyStatsEntity>,
    val seriesNames: List<SeriesNameEntity>,
    val translationCache: List<TranslationCacheEntity>,
    val settingsSnapshot: SettingsBackupSnapshot?
)

class ParsedBackup internal constructor(
    val summary: BackupSummary,
    internal val payload: BackupPayload
)

/**
 * Lossless, zero-permission local backup and atomic restore for all user data in Hánzhì:
 * flashcards & FSRS state, review logs, custom decks & options, daily stats, saved web novels,
 * chapters, articles, reading progress, character names, translation cache, and user settings.
 */
class HanzhiBackupManager(
    private val database: HanzhiDatabase,
    private val settingsStore: SettingsStore,
    private val startupSnapshotCache: StartupSnapshotCache? = null
) {

    fun suggestedBackupFileName(nowMs: Long = System.currentTimeMillis()): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        return "hanzhi-backup-$dateStr.hanzhibak"
    }

    suspend fun exportBackupToStream(outputStream: OutputStream): BackupSummary = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val payload = database.withTransaction {
            BackupPayload(
                articles = database.articleDao().getAllSnapshot(),
                series = database.seriesDao().getAllSnapshot(),
                seriesChapters = database.seriesChapterDao().getAllSnapshot(),
                decks = database.flashcardDeckDao().getAllSnapshot(),
                savedWords = database.savedWordDao().getAllSnapshot(),
                reviewLogs = database.reviewLogDao().getAllSnapshot(),
                dailyStats = database.dailyStatsDao().getAllSnapshot(),
                seriesNames = database.seriesNameDao().getAllSnapshot(),
                translationCache = database.translationCacheDao().getAllSnapshot(),
                settingsSnapshot = settingsStore.exportSnapshot()
            )
        }

        val root = JSONObject().apply {
            put("app", BACKUP_APP_MAGIC)
            put("formatVersion", CURRENT_FORMAT_VERSION)
            put("createdAtMs", nowMs)
            put("articles", encodeArticles(payload.articles))
            put("series", encodeSeries(payload.series))
            put("seriesChapters", encodeSeriesChapters(payload.seriesChapters))
            put("decks", encodeDecks(payload.decks))
            put("savedWords", encodeSavedWords(payload.savedWords))
            put("reviewLogs", encodeReviewLogs(payload.reviewLogs))
            put("dailyStats", encodeDailyStats(payload.dailyStats))
            put("seriesNames", encodeSeriesNames(payload.seriesNames))
            put("translationCache", encodeTranslationCache(payload.translationCache))
            payload.settingsSnapshot?.let { put("settings", encodeSettings(it)) }
        }

        val jsonBytes = root.toString().toByteArray(StandardCharsets.UTF_8)
        GZIPOutputStream(outputStream).use { gzip ->
            gzip.write(jsonBytes)
            gzip.finish()
        }

        BackupSummary(
            formatVersion = CURRENT_FORMAT_VERSION,
            createdAtMs = nowMs,
            deckCount = payload.decks.size,
            savedWordCount = payload.savedWords.size,
            reviewLogCount = payload.reviewLogs.size,
            articleCount = payload.articles.size,
            seriesCount = payload.series.size,
            chapterCount = payload.seriesChapters.size
        )
    }

    suspend fun inspectBackupStream(inputStream: InputStream): ParsedBackup = withContext(Dispatchers.IO) {
        val rawJson = readJsonText(inputStream)
        val root = try {
            JSONObject(rawJson)
        } catch (_: Throwable) {
            throw IllegalArgumentException("Selected file is not a valid Hánzhì backup.")
        }

        if (root.optString("app", "") != BACKUP_APP_MAGIC) {
            throw IllegalArgumentException("Selected file is not a Hánzhì backup archive.")
        }
        val version = root.optInt("formatVersion", 0)
        if (version !in 1..CURRENT_FORMAT_VERSION) {
            throw IllegalArgumentException("Unsupported backup version ($version). Please update Hánzhì first.")
        }

        val createdAtMs = root.optLong("createdAtMs", 0L)
        val payload = BackupPayload(
            articles = decodeArticles(root.optJSONArray("articles")),
            series = decodeSeries(root.optJSONArray("series")),
            seriesChapters = decodeSeriesChapters(root.optJSONArray("seriesChapters")),
            decks = decodeDecks(root.optJSONArray("decks")),
            savedWords = decodeSavedWords(root.optJSONArray("savedWords")),
            reviewLogs = decodeReviewLogs(root.optJSONArray("reviewLogs")),
            dailyStats = decodeDailyStats(root.optJSONArray("dailyStats")),
            seriesNames = decodeSeriesNames(root.optJSONArray("seriesNames")),
            translationCache = decodeTranslationCache(root.optJSONArray("translationCache")),
            settingsSnapshot = root.optJSONObject("settings")?.let(::decodeSettings)
        )

        val summary = BackupSummary(
            formatVersion = version,
            createdAtMs = createdAtMs,
            deckCount = payload.decks.size,
            savedWordCount = payload.savedWords.size,
            reviewLogCount = payload.reviewLogs.size,
            articleCount = payload.articles.size,
            seriesCount = payload.series.size,
            chapterCount = payload.seriesChapters.size
        )
        ParsedBackup(summary = summary, payload = payload)
    }

    suspend fun restoreParsedBackup(parsed: ParsedBackup): BackupSummary = withContext(Dispatchers.IO) {
        val p = parsed.payload
        val validSeriesIds = p.series.map { it.id }.toHashSet()
        val safeChapters = p.seriesChapters.filter { it.seriesId in validSeriesIds }
        val safeArticles = p.articles.map { article ->
            val sid = article.seriesId
            if (sid != null && sid !in validSeriesIds) article.copy(seriesId = null) else article
        }

        database.withTransaction {
            // Clear child tables before parent tables to honor foreign keys cleanly.
            database.articleSegmentCacheDao().deleteAll()
            database.seriesChapterDao().deleteAll()
            database.articleDao().deleteAll()
            database.seriesDao().deleteAll()
            database.reviewLogDao().deleteAll()
            database.savedWordDao().deleteAll()
            database.flashcardDeckDao().deleteAll()
            database.dailyStatsDao().deleteAll()
            database.seriesNameDao().deleteAll()
            database.translationCacheDao().deleteAll()

            // Re-insert parent tables before child tables.
            if (p.series.isNotEmpty()) database.seriesDao().insertAll(p.series)
            if (safeArticles.isNotEmpty()) database.articleDao().insertAll(safeArticles)
            if (safeChapters.isNotEmpty()) database.seriesChapterDao().insertAll(safeChapters)
            if (p.decks.isNotEmpty()) database.flashcardDeckDao().upsertAll(p.decks)
            if (p.savedWords.isNotEmpty()) database.savedWordDao().upsertAll(p.savedWords)
            if (p.reviewLogs.isNotEmpty()) database.reviewLogDao().insertAll(p.reviewLogs)
            if (p.dailyStats.isNotEmpty()) database.dailyStatsDao().upsertAll(p.dailyStats)
            if (p.seriesNames.isNotEmpty()) database.seriesNameDao().upsertAll(p.seriesNames)
            if (p.translationCache.isNotEmpty()) database.translationCacheDao().upsertAll(p.translationCache)
        }

        p.settingsSnapshot?.let { settingsStore.restoreSnapshot(it) }
        startupSnapshotCache?.clear()
        parsed.summary
    }

    private fun readJsonText(inputStream: InputStream): String {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(2)
        val b0 = buffered.read()
        val b1 = buffered.read()
        buffered.reset()
        val isGzip = b0 == 0x1F && b1 == 0x8B
        val source = if (isGzip) GZIPInputStream(buffered) else buffered
        source.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw IllegalArgumentException("Backup file exceeds maximum supported size.")
                }
                out.write(buf, 0, read)
            }
            return out.toString(StandardCharsets.UTF_8.name())
        }
    }

    private fun encodeArticles(items: List<ArticleEntity>) = JSONArray().apply {
        items.forEach { a ->
            put(
                JSONObject().apply {
                    put("id", a.id)
                    put("title", a.title)
                    put("englishTitle", a.englishTitle)
                    put("author", a.author)
                    put("sourceUrl", a.sourceUrl)
                    put("category", a.category)
                    put("hskLevel", a.hskLevel)
                    put("coverKey", a.coverKey)
                    put("body", a.body)
                    put("characterCount", a.characterCount)
                    put("estimatedMinutes", a.estimatedMinutes)
                    put("scrollProgress", a.scrollProgress.toDouble())
                    put("currentParagraphIndex", a.currentParagraphIndex)
                    put("isBookmarked", a.isBookmarked)
                    put("isImported", a.isImported)
                    put("nextChapterUrl", a.nextChapterUrl)
                    put("prevChapterUrl", a.prevChapterUrl)
                    if (a.seriesId != null) put("seriesId", a.seriesId) else put("seriesId", JSONObject.NULL)
                    put("chapterIndex", a.chapterIndex)
                    put("lastReadAt", a.lastReadAt)
                    put("createdAt", a.createdAt)
                }
            )
        }
    }

    private fun decodeArticles(arr: JSONArray?): List<ArticleEntity> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ArticleEntity(
                id = o.optLong("id", 0L),
                title = o.optString("title", ""),
                englishTitle = o.optString("englishTitle", ""),
                author = o.optString("author", ""),
                sourceUrl = o.optString("sourceUrl", ""),
                category = o.optString("category", "Story"),
                hskLevel = o.optInt("hskLevel", 2),
                coverKey = o.optString("coverKey", "scholar"),
                body = o.optString("body", ""),
                characterCount = o.optInt("characterCount", 0),
                estimatedMinutes = o.optInt("estimatedMinutes", 2),
                scrollProgress = o.optDouble("scrollProgress", 0.0).toFloat(),
                currentParagraphIndex = o.optInt("currentParagraphIndex", 0),
                isBookmarked = o.optBoolean("isBookmarked", false),
                isImported = o.optBoolean("isImported", false),
                nextChapterUrl = o.optString("nextChapterUrl", ""),
                prevChapterUrl = o.optString("prevChapterUrl", ""),
                seriesId = if (o.isNull("seriesId")) null else o.optLong("seriesId", -1L).takeIf { it > 0L },
                chapterIndex = o.optInt("chapterIndex", -1),
                lastReadAt = o.optLong("lastReadAt", 0L),
                createdAt = o.optLong("createdAt", 0L)
            )
        }
    }

    private fun encodeSeries(items: List<SeriesEntity>) = JSONArray().apply {
        items.forEach { s ->
            put(
                JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("author", s.author)
                    put("sourceUrl", s.sourceUrl)
                    put("catalogUrl", s.catalogUrl)
                    put("siteName", s.siteName)
                    put("coverKey", s.coverKey)
                    put("totalChapters", s.totalChapters)
                    put("downloadedChapters", s.downloadedChapters)
                    put("readChapters", s.readChapters)
                    put("lastReadChapterIndex", s.lastReadChapterIndex)
                    put("lastUpdatedAt", s.lastUpdatedAt)
                    put("createdAt", s.createdAt)
                }
            )
        }
    }

    private fun decodeSeries(arr: JSONArray?): List<SeriesEntity> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            SeriesEntity(
                id = o.optLong("id", 0L),
                title = o.optString("title", ""),
                author = o.optString("author", ""),
                sourceUrl = o.optString("sourceUrl", ""),
                catalogUrl = o.optString("catalogUrl", ""),
                siteName = o.optString("siteName", "Web"),
                coverKey = o.optString("coverKey", "scholar"),
                totalChapters = o.optInt("totalChapters", 0),
                downloadedChapters = o.optInt("downloadedChapters", 0),
                readChapters = o.optInt("readChapters", 0),
                lastReadChapterIndex = o.optInt("lastReadChapterIndex", -1),
                lastUpdatedAt = o.optLong("lastUpdatedAt", 0L),
                createdAt = o.optLong("createdAt", 0L)
            )
        }
    }

    private fun encodeSeriesChapters(items: List<SeriesChapterEntity>) = JSONArray().apply {
        items.forEach { c ->
            put(
                JSONObject().apply {
                    put("id", c.id)
                    put("seriesId", c.seriesId)
                    put("chapterIndex", c.chapterIndex)
                    put("title", c.title)
                    put("chapterUrl", c.chapterUrl)
                    if (c.articleId != null) put("articleId", c.articleId) else put("articleId", JSONObject.NULL)
                    put("isDownloaded", c.isDownloaded)
                    put("isRead", c.isRead)
                    put("isVipLocked", c.isVipLocked)
                }
            )
        }
    }

    private fun decodeSeriesChapters(arr: JSONArray?): List<SeriesChapterEntity> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            SeriesChapterEntity(
                id = o.optLong("id", 0L),
                seriesId = o.optLong("seriesId", 0L),
                chapterIndex = o.optInt("chapterIndex", 0),
                title = o.optString("title", ""),
                chapterUrl = o.optString("chapterUrl", ""),
                articleId = if (o.isNull("articleId")) null else o.optLong("articleId", -1L).takeIf { it > 0L },
                isDownloaded = o.optBoolean("isDownloaded", false),
                isRead = o.optBoolean("isRead", false),
                isVipLocked = o.optBoolean("isVipLocked", false)
            )
        }
    }

    private fun encodeDecks(items: List<FlashcardDeckEntity>) = JSONArray().apply {
        items.forEach { d ->
            put(
                JSONObject().apply {
                    put("id", d.id)
                    put("name", d.name)
                    put("description", d.description)
                    put("hskLevel", d.hskLevel)
                    put("newCardsPerDay", d.newCardsPerDay)
                    put("maxReviewsPerDay", d.maxReviewsPerDay)
                    put("desiredRetention", d.desiredRetention.toDouble())
                    put("isInstalled", d.isInstalled)
                    put("sortOrder", d.sortOrder)
                    put("createdAt", d.createdAt)
                    put("includeInOverallReview", d.includeInOverallReview)
                    put("cardOrder", d.cardOrder)
                    put("shuffleNonce", d.shuffleNonce)
                    put("learningStepsMinutes", d.learningStepsMinutes)
                    put("relearningStepsMinutes", d.relearningStepsMinutes)
                    put("maxIntervalDays", d.maxIntervalDays)
                    put("enableFuzz", d.enableFuzz)
                    put("leechThreshold", d.leechThreshold)
                }
            )
        }
    }

    private fun decodeDecks(arr: JSONArray?): List<FlashcardDeckEntity> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            FlashcardDeckEntity(
                id = o.optString("id", DeckIds.SAVED),
                name = o.optString("name", "Reading & Saved"),
                description = o.optString("description", ""),
                hskLevel = o.optInt("hskLevel", 0),
                newCardsPerDay = o.optInt("newCardsPerDay", 20),
                maxReviewsPerDay = o.optInt("maxReviewsPerDay", 100),
                desiredRetention = o.optDouble("desiredRetention", 0.90).toFloat(),
                isInstalled = o.optBoolean("isInstalled", true),
                sortOrder = o.optInt("sortOrder", 0),
                createdAt = o.optLong("createdAt", 0L),
                includeInOverallReview = o.optBoolean("includeInOverallReview", true),
                cardOrder = o.optString("cardOrder", DeckCardOrder.SEQUENTIAL.name),
                shuffleNonce = o.optInt("shuffleNonce", 0),
                learningStepsMinutes = o.optString("learningStepsMinutes", "1 10"),
                relearningStepsMinutes = o.optString("relearningStepsMinutes", "10"),
                maxIntervalDays = o.optInt("maxIntervalDays", 36500),
                enableFuzz = o.optBoolean("enableFuzz", true),
                leechThreshold = o.optInt("leechThreshold", 8)
            )
        }
    }

    private fun encodeSavedWords(items: List<SavedWordEntity>) = JSONArray().apply {
        items.forEach { w ->
            put(
                JSONObject().apply {
                    put("hanzi", w.hanzi)
                    put("pinyin", w.pinyin)
                    put("pinyinPlain", w.pinyinPlain)
                    put("definition", w.definition)
                    put("hskLevel", w.hskLevel)
                    put("contextSentence", w.contextSentence)
                    put("examplePinyin", w.examplePinyin)
                    put("exampleTranslation", w.exampleTranslation)
                    put("personalNote", w.personalNote)
                    put("sourceArticleTitle", w.sourceArticleTitle)
                    put("deckId", w.deckId)
                    put("cardState", w.cardState)
                    put("fsrsStability", w.fsrsStability)
                    put("fsrsDifficulty", w.fsrsDifficulty)
                    put("fsrsElapsedDays", w.fsrsElapsedDays)
                    put("fsrsScheduledDays", w.fsrsScheduledDays)
                    put("fsrsStep", w.fsrsStep)
                    put("lapses", w.lapses)
                    put("suspended", w.suspended)
                    put("buriedUntil", w.buriedUntil)
                    put("repetitions", w.repetitions)
                    put("nextReviewAt", w.nextReviewAt)
                    put("savedAt", w.savedAt)
                    put("lastReviewedAt", w.lastReviewedAt)
                }
            )
        }
    }

    private fun decodeSavedWords(arr: JSONArray?): List<SavedWordEntity> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            SavedWordEntity(
                hanzi = o.optString("hanzi", ""),
                pinyin = o.optString("pinyin", ""),
                pinyinPlain = o.optString("pinyinPlain", ""),
                definition = o.optString("definition", ""),
                hskLevel = o.optInt("hskLevel", 0),
                contextSentence = o.optString("contextSentence", ""),
                examplePinyin = o.optString("examplePinyin", ""),
                exampleTranslation = o.optString("exampleTranslation", ""),
                personalNote = o.optString("personalNote", ""),
                sourceArticleTitle = o.optString("sourceArticleTitle", ""),
                deckId = o.optString("deckId", DeckIds.SAVED),
                cardState = o.optInt("cardState", CardState.NEW),
                fsrsStability = o.optDouble("fsrsStability", 0.0),
                fsrsDifficulty = o.optDouble("fsrsDifficulty", 0.0),
                fsrsElapsedDays = o.optInt("fsrsElapsedDays", 0),
                fsrsScheduledDays = o.optInt("fsrsScheduledDays", 0),
                fsrsStep = o.optInt("fsrsStep", 0),
                lapses = o.optInt("lapses", 0),
                suspended = o.optBoolean("suspended", false),
                buriedUntil = o.optLong("buriedUntil", 0L),
                repetitions = o.optInt("repetitions", 0),
                nextReviewAt = o.optLong("nextReviewAt", 0L),
                savedAt = o.optLong("savedAt", 0L),
                lastReviewedAt = o.optLong("lastReviewedAt", 0L)
            )
        }.filter { it.hanzi.isNotBlank() }
    }

    private fun encodeReviewLogs(items: List<ReviewLogEntity>) = JSONArray().apply {
        items.forEach { l ->
            put(
                JSONObject().apply {
                    put("id", l.id)
                    put("hanzi", l.hanzi)
                    put("deckId", l.deckId)
                    put("rating", l.rating)
                    put("previousState", l.previousState)
                    put("newState", l.newState)
                    put("elapsedDays", l.elapsedDays)
                    put("scheduledDays", l.scheduledDays)
                    put("stabilityAfter", l.stabilityAfter)
                    put("difficultyAfter", l.difficultyAfter)
                    put("reviewedAt", l.reviewedAt)
                }
            )
        }
    }

    private fun decodeReviewLogs(arr: JSONArray?): List<ReviewLogEntity> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ReviewLogEntity(
                id = o.optLong("id", 0L),
                hanzi = o.optString("hanzi", ""),
                deckId = o.optString("deckId", DeckIds.SAVED),
                rating = o.optInt("rating", 3),
                previousState = o.optInt("previousState", CardState.NEW),
                newState = o.optInt("newState", CardState.LEARNING),
                elapsedDays = o.optInt("elapsedDays", 0),
                scheduledDays = o.optInt("scheduledDays", 0),
                stabilityAfter = o.optDouble("stabilityAfter", 0.0),
                difficultyAfter = o.optDouble("difficultyAfter", 0.0),
                reviewedAt = o.optLong("reviewedAt", 0L)
            )
        }
    }

    private fun encodeDailyStats(items: List<DailyStatsEntity>) = JSONArray().apply {
        items.forEach { d ->
            put(
                JSONObject().apply {
                    put("dayKey", d.dayKey)
                    put("charactersRead", d.charactersRead)
                    put("wordsSaved", d.wordsSaved)
                    put("reviewsCompleted", d.reviewsCompleted)
                    put("minutesRead", d.minutesRead)
                }
            )
        }
    }

    private fun decodeDailyStats(arr: JSONArray?): List<DailyStatsEntity> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            DailyStatsEntity(
                dayKey = o.optString("dayKey", ""),
                charactersRead = o.optInt("charactersRead", 0),
                wordsSaved = o.optInt("wordsSaved", 0),
                reviewsCompleted = o.optInt("reviewsCompleted", 0),
                minutesRead = o.optInt("minutesRead", 0)
            )
        }.filter { it.dayKey.isNotBlank() }
    }

    private fun encodeSeriesNames(items: List<SeriesNameEntity>) = JSONArray().apply {
        items.forEach { n ->
            put(
                JSONObject().apply {
                    put("seriesKey", n.seriesKey)
                    put("name", n.name)
                    put("isExcluded", n.isExcluded)
                    put("createdAt", n.createdAt)
                }
            )
        }
    }

    private fun decodeSeriesNames(arr: JSONArray?): List<SeriesNameEntity> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            SeriesNameEntity(
                seriesKey = o.optString("seriesKey", ""),
                name = o.optString("name", ""),
                isExcluded = o.optBoolean("isExcluded", false),
                createdAt = o.optLong("createdAt", 0L)
            )
        }.filter { it.seriesKey.isNotBlank() && it.name.isNotBlank() }
    }

    private fun encodeTranslationCache(items: List<TranslationCacheEntity>) = JSONArray().apply {
        items.forEach { t ->
            put(
                JSONObject().apply {
                    put("sourceText", t.sourceText)
                    put("translatedText", t.translatedText)
                    put("kind", t.kind)
                    put("updatedAt", t.updatedAt)
                }
            )
        }
    }

    private fun decodeTranslationCache(arr: JSONArray?): List<TranslationCacheEntity> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            TranslationCacheEntity(
                sourceText = o.optString("sourceText", ""),
                translatedText = o.optString("translatedText", ""),
                kind = o.optString("kind", "word"),
                updatedAt = o.optLong("updatedAt", 0L)
            )
        }.filter { it.sourceText.isNotBlank() }
    }

    private fun encodeSettings(snapshot: SettingsBackupSnapshot): JSONObject {
        val s = snapshot.settings
        return JSONObject().apply {
            put("readerThemeId", s.readerThemeId)
            put("fontSizeSp", s.fontSizeSp.toDouble())
            put("lineSpacingMultiplier", s.lineSpacingMultiplier.toDouble())
            put("pinyinMode", s.pinyinMode.name)
            put("showHskUnderlines", s.showHskUnderlines)
            put("underlineHskLevels", JSONArray(s.underlineHskLevels.sorted()))
            put("showCommonFreqUnderlines", s.showCommonFreqUnderlines)
            put("toneColorPinyin", s.toneColorPinyin)
            put("pinyinSolidArgb", s.pinyinColors.solidColorArgb)
            put("pinyinTone1Argb", s.pinyinColors.tone1Argb)
            put("pinyinTone2Argb", s.pinyinColors.tone2Argb)
            put("pinyinTone3Argb", s.pinyinColors.tone3Argb)
            put("pinyinTone4Argb", s.pinyinColors.tone4Argb)
            put("pinyinTone5Argb", s.pinyinColors.tone5Argb)
            put("wordSpacingDp", s.wordSpacingDp.toDouble())
            put("ttsSpeechRate", s.ttsSpeechRate.toDouble())
            put("ttsPitch", s.ttsPitch.toDouble())
            put("ttsSystemVoiceName", s.ttsSystemVoiceName)
            put("appDarkMode", s.appDarkMode.name)
            put("fsrsDesiredRetention", s.fsrsDesiredRetention.toDouble())
            put("fsrsLearningSteps", s.fsrsLearningSteps)
            put("fsrsRelearningSteps", s.fsrsRelearningSteps)
            put("fsrsMaxIntervalDays", s.fsrsMaxIntervalDays)
            put("fsrsEnableFuzz", s.fsrsEnableFuzz)
            put("fsrsLeechThreshold", s.fsrsLeechThreshold)
            put("flashcardAutoPlayMode", s.flashcardAutoPlayMode.name)
            put("flashcardHideHanziBeforeReveal", s.flashcardHideHanziBeforeReveal)
            put("flashcardNewCardsPerDay", s.flashcardNewCardsPerDay)
            put("flashcardMaxReviewsPerDay", s.flashcardMaxReviewsPerDay)
            put("hasBookmarkedOnline", snapshot.hasBookmarkedOnline)
            put("hsk30SyncVersion", snapshot.hsk30SyncVersion)
        }
    }

    private fun decodeSettings(o: JSONObject): SettingsBackupSnapshot {
        val levelsArr = o.optJSONArray("underlineHskLevels")
        val levels = if (levelsArr != null) {
            (0 until levelsArr.length()).mapNotNull { idx ->
                levelsArr.optInt(idx, -1).takeIf { it in 1..7 }
            }.toSet()
        } else {
            ReaderSettings.DEFAULT_UNDERLINE_HSK_LEVELS
        }
        val pinyinMode = PinyinMode.entries.firstOrNull { it.name == o.optString("pinyinMode") } ?: PinyinMode.ALWAYS
        val darkMode = AppDarkMode.entries.firstOrNull { it.name == o.optString("appDarkMode") } ?: AppDarkMode.SYSTEM
        val autoPlay = FlashcardAutoPlayMode.entries.firstOrNull { it.name == o.optString("flashcardAutoPlayMode") }
            ?: FlashcardAutoPlayMode.NEVER

        return SettingsBackupSnapshot(
            settings = ReaderSettings(
                readerThemeId = o.optString("readerThemeId", "FOLLOW_APP"),
                fontSizeSp = o.optDouble("fontSizeSp", 22.0).toFloat(),
                lineSpacingMultiplier = o.optDouble("lineSpacingMultiplier", 1.65).toFloat(),
                pinyinMode = pinyinMode,
                showHskUnderlines = o.optBoolean("showHskUnderlines", true),
                underlineHskLevels = levels,
                showCommonFreqUnderlines = o.optBoolean("showCommonFreqUnderlines", true),
                toneColorPinyin = o.optBoolean("toneColorPinyin", true),
                pinyinColors = PinyinColorConfig(
                    solidColorArgb = o.optLong("pinyinSolidArgb", 0L),
                    tone1Argb = o.optLong("pinyinTone1Argb", 0L),
                    tone2Argb = o.optLong("pinyinTone2Argb", 0L),
                    tone3Argb = o.optLong("pinyinTone3Argb", 0L),
                    tone4Argb = o.optLong("pinyinTone4Argb", 0L),
                    tone5Argb = o.optLong("pinyinTone5Argb", 0L)
                ),
                wordSpacingDp = o.optDouble("wordSpacingDp", 2.5).toFloat(),
                ttsSpeechRate = o.optDouble("ttsSpeechRate", 0.95).toFloat(),
                ttsPitch = o.optDouble("ttsPitch", 1.0).toFloat(),
                ttsSystemVoiceName = o.optString("ttsSystemVoiceName", ""),
                appDarkMode = darkMode,
                fsrsDesiredRetention = o.optDouble("fsrsDesiredRetention", 0.90).toFloat(),
                fsrsLearningSteps = o.optString("fsrsLearningSteps", "1 10"),
                fsrsRelearningSteps = o.optString("fsrsRelearningSteps", "10"),
                fsrsMaxIntervalDays = o.optInt("fsrsMaxIntervalDays", 36500),
                fsrsEnableFuzz = o.optBoolean("fsrsEnableFuzz", true),
                fsrsLeechThreshold = o.optInt("fsrsLeechThreshold", 8),
                flashcardAutoPlayMode = autoPlay,
                flashcardHideHanziBeforeReveal = o.optBoolean("flashcardHideHanziBeforeReveal", false),
                flashcardNewCardsPerDay = o.optInt("flashcardNewCardsPerDay", 20),
                flashcardMaxReviewsPerDay = o.optInt("flashcardMaxReviewsPerDay", 100)
            ),
            hasBookmarkedOnline = o.optBoolean("hasBookmarkedOnline", false),
            hsk30SyncVersion = o.optInt("hsk30SyncVersion", 0)
        )
    }

    companion object {
        private const val BACKUP_APP_MAGIC = "hanzhi_full_backup"
        const val CURRENT_FORMAT_VERSION = 1
        private const val MAX_DECOMPRESSED_BYTES = 128 * 1024 * 1024 // 128 MB safety guard
    }
}
