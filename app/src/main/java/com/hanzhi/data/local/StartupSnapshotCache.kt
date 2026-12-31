package com.hanzhi.data.local

import android.content.Context
import com.hanzhi.ui.wordbook.DeckSummary
import com.hanzhi.ui.wordbook.HskPackStatus
import com.hanzhi.ui.wordbook.RadicalsPackStatus
import com.hanzhi.ui.wordbook.StudyStatsSummary
import org.json.JSONArray
import org.json.JSONObject

data class LibraryStartupSnapshot(
    val articles: List<ArticleSummary>,
    val series: List<SeriesEntity>,
    val savedWordCount: Int
)

data class WordbookStartupSnapshot(
    val decks: List<DeckSummary>,
    val hskPacks: List<HskPackStatus>,
    val radicalsPack: RadicalsPackStatus,
    val stats: StudyStatsSummary,
    val studyQueuePreview: List<SavedWordEntity>,
    val queueNewCount: Int,
    val queueLearnCount: Int,
    val queueReviewCount: Int
)

/**
 * Synchronous startup snapshot cache backed by SharedPreferences JSON.
 * Lets Library and Wordbook render real user data on Frame 1 (0 ms blank screen)
 * while Room reconciles silently in the background.
 */
class StartupSnapshotCache(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        "hanzhi_startup_snapshots",
        Context.MODE_PRIVATE
    )

    @Volatile
    private var lastLibraryFingerprint: Int = 0

    @Volatile
    private var lastWordbookFingerprint: Int = 0

    fun loadLibrarySnapshot(): LibraryStartupSnapshot? {
        val raw = prefs.getString(KEY_LIBRARY, null) ?: return null
        return try {
            val root = JSONObject(raw)
            if (root.optInt("v", 0) != SNAPSHOT_VERSION) return null
            val savedWordCount = root.optInt("savedWordCount", 0)

            val articlesArr = root.optJSONArray("articles") ?: JSONArray()
            val articles = ArrayList<ArticleSummary>(articlesArr.length())
            for (i in 0 until articlesArr.length()) {
                val o = articlesArr.getJSONObject(i)
                val seriesIdVal = o.optLong("seriesId", -1L)
                articles.add(
                    ArticleSummary(
                        id = o.optLong("id", 0L),
                        title = o.optString("title", ""),
                        englishTitle = o.optString("englishTitle", ""),
                        author = o.optString("author", ""),
                        sourceUrl = o.optString("sourceUrl", ""),
                        category = o.optString("category", "Story"),
                        hskLevel = o.optInt("hskLevel", 2),
                        coverKey = o.optString("coverKey", "scholar"),
                        characterCount = o.optInt("characterCount", 0),
                        estimatedMinutes = o.optInt("estimatedMinutes", 2),
                        scrollProgress = o.optDouble("scrollProgress", 0.0).toFloat(),
                        currentParagraphIndex = o.optInt("currentParagraphIndex", 0),
                        isBookmarked = o.optBoolean("isBookmarked", false),
                        isImported = o.optBoolean("isImported", false),
                        nextChapterUrl = o.optString("nextChapterUrl", ""),
                        prevChapterUrl = o.optString("prevChapterUrl", ""),
                        seriesId = if (seriesIdVal > 0L) seriesIdVal else null,
                        chapterIndex = o.optInt("chapterIndex", -1),
                        lastReadAt = o.optLong("lastReadAt", 0L),
                        createdAt = o.optLong("createdAt", 0L)
                    )
                )
            }

            val seriesArr = root.optJSONArray("series") ?: JSONArray()
            val series = ArrayList<SeriesEntity>(seriesArr.length())
            for (i in 0 until seriesArr.length()) {
                val o = seriesArr.getJSONObject(i)
                series.add(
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
                )
            }

            LibraryStartupSnapshot(
                articles = articles,
                series = series,
                savedWordCount = savedWordCount
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun saveLibrarySnapshot(
        articles: List<ArticleSummary>,
        series: List<SeriesEntity>,
        savedWordCount: Int
    ) {
        if (articles.isEmpty() && series.isEmpty()) return
        var fp = savedWordCount * 31 + articles.size * 17 + series.size
        for (a in articles) {
            fp = fp * 31 + a.id.hashCode()
            fp = fp * 31 + a.title.hashCode()
            fp = fp * 31 + a.coverKey.hashCode()
            fp = fp * 31 + a.lastReadAt.hashCode()
            fp = fp * 31 + a.scrollProgress.toBits()
            fp = fp * 31 + (if (a.isBookmarked) 1 else 0)
        }
        for (s in series) {
            fp = fp * 31 + s.id.hashCode()
            fp = fp * 31 + s.downloadedChapters
            fp = fp * 31 + s.readChapters
        }
        if (fp == lastLibraryFingerprint) return
        lastLibraryFingerprint = fp

        try {
            val root = JSONObject()
            root.put("v", SNAPSHOT_VERSION)
            root.put("savedWordCount", savedWordCount)

            val articlesArr = JSONArray()
            for (a in articles) {
                articlesArr.put(
                    JSONObject().apply {
                        put("id", a.id)
                        put("title", a.title)
                        put("englishTitle", a.englishTitle)
                        put("author", a.author)
                        put("sourceUrl", a.sourceUrl)
                        put("category", a.category)
                        put("hskLevel", a.hskLevel)
                        put("coverKey", a.coverKey)
                        put("characterCount", a.characterCount)
                        put("estimatedMinutes", a.estimatedMinutes)
                        put("scrollProgress", a.scrollProgress.toDouble())
                        put("currentParagraphIndex", a.currentParagraphIndex)
                        put("isBookmarked", a.isBookmarked)
                        put("isImported", a.isImported)
                        put("nextChapterUrl", a.nextChapterUrl)
                        put("prevChapterUrl", a.prevChapterUrl)
                        put("seriesId", a.seriesId ?: -1L)
                        put("chapterIndex", a.chapterIndex)
                        put("lastReadAt", a.lastReadAt)
                        put("createdAt", a.createdAt)
                    }
                )
            }
            root.put("articles", articlesArr)

            val seriesArr = JSONArray()
            for (s in series) {
                seriesArr.put(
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
            root.put("series", seriesArr)

            prefs.edit().putString(KEY_LIBRARY, root.toString()).apply()
        } catch (_: Throwable) {
            // Best-effort cache write
        }
    }

    fun loadWordbookSnapshot(): WordbookStartupSnapshot? {
        val raw = prefs.getString(KEY_WORDBOOK, null) ?: return null
        return try {
            val root = JSONObject(raw)
            if (root.optInt("v", 0) != SNAPSHOT_VERSION) return null

            val decksArr = root.optJSONArray("decks") ?: JSONArray()
            val decks = ArrayList<DeckSummary>(decksArr.length())
            for (i in 0 until decksArr.length()) {
                val o = decksArr.getJSONObject(i)
                val deck = FlashcardDeckEntity(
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
                    shuffleNonce = o.optInt("shuffleNonce", 0)
                )
                decks.add(
                    DeckSummary(
                        deck = deck,
                        totalCount = o.optInt("totalCount", 0),
                        newCount = o.optInt("newCount", 0),
                        learningCount = o.optInt("learningCount", 0),
                        dueReviewCount = o.optInt("dueReviewCount", 0),
                        masteredCount = o.optInt("masteredCount", 0),
                        studiedNewToday = o.optInt("studiedNewToday", 0),
                        studiedReviewToday = o.optInt("studiedReviewToday", 0)
                    )
                )
            }

            val packsArr = root.optJSONArray("hskPacks") ?: JSONArray()
            val packs = ArrayList<HskPackStatus>(packsArr.length())
            for (i in 0 until packsArr.length()) {
                val o = packsArr.getJSONObject(i)
                packs.add(
                    HskPackStatus(
                        level = o.optInt("level", 1),
                        availableCount = o.optInt("availableCount", 0),
                        isInstalled = o.optBoolean("isInstalled", false),
                        addedCount = o.optInt("addedCount", 0),
                        dueCount = o.optInt("dueCount", 0),
                        masteredCount = o.optInt("masteredCount", 0)
                    )
                )
            }

            val radObj = root.optJSONObject("radicalsPack")
            val radicalsPack = RadicalsPackStatus(
                availableCount = radObj?.optInt("availableCount", 214) ?: 214,
                isInstalled = radObj?.optBoolean("isInstalled", false) ?: false,
                addedCount = radObj?.optInt("addedCount", 0) ?: 0,
                dueCount = radObj?.optInt("dueCount", 0) ?: 0,
                masteredCount = radObj?.optInt("masteredCount", 0) ?: 0
            )

            val statsObj = root.optJSONObject("stats")
            val forecastArr = statsObj?.optJSONArray("forecast7Days")
            val labelsArr = statsObj?.optJSONArray("forecastLabels")
            val forecast = if (forecastArr != null && forecastArr.length() == 7) {
                List(7) { idx -> forecastArr.optInt(idx, 0) }
            } else {
                List(7) { 0 }
            }
            val labels = if (labelsArr != null && labelsArr.length() == 7) {
                List(7) { idx -> labelsArr.optString(idx, "") }
            } else {
                List(7) { "" }
            }
            val stats = StudyStatsSummary(
                reviewedToday = statsObj?.optInt("reviewedToday", 0) ?: 0,
                retentionPercent = statsObj?.optInt("retentionPercent", 0) ?: 0,
                totalReviews30d = statsObj?.optInt("totalReviews30d", 0) ?: 0,
                forecast7Days = forecast,
                forecastLabels = labels
            )

            val queueArr = root.optJSONArray("queuePreview") ?: JSONArray()
            val queuePreview = ArrayList<SavedWordEntity>(queueArr.length())
            for (i in 0 until queueArr.length()) {
                val o = queueArr.getJSONObject(i)
                queuePreview.add(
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
                        repetitions = o.optInt("repetitions", 0),
                        nextReviewAt = o.optLong("nextReviewAt", 0L),
                        savedAt = o.optLong("savedAt", 0L),
                        lastReviewedAt = o.optLong("lastReviewedAt", 0L)
                    )
                )
            }

            WordbookStartupSnapshot(
                decks = decks,
                hskPacks = packs,
                radicalsPack = radicalsPack,
                stats = stats,
                studyQueuePreview = queuePreview,
                queueNewCount = root.optInt("queueNewCount", 0),
                queueLearnCount = root.optInt("queueLearnCount", 0),
                queueReviewCount = root.optInt("queueReviewCount", 0)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun saveWordbookSnapshot(
        decks: List<DeckSummary>,
        hskPacks: List<HskPackStatus>,
        radicalsPack: RadicalsPackStatus,
        stats: StudyStatsSummary,
        studyQueue: List<SavedWordEntity>,
        queueNewCount: Int,
        queueLearnCount: Int,
        queueReviewCount: Int
    ) {
        if (decks.isEmpty()) return
        val topCards = studyQueue.take(3)
        var fp = queueNewCount * 31 + queueLearnCount * 17 + queueReviewCount * 13 + stats.reviewedToday +
            (if (radicalsPack.isInstalled) 997 else 0) + radicalsPack.dueCount * 11
        for (d in decks) {
            fp = fp * 31 + d.deck.id.hashCode() + d.totalCount * 7 + d.totalDueNow +
                (if (d.deck.includeInOverallReview) 1 else 0) * 13 +
                d.deck.cardOrder.hashCode() + d.deck.shuffleNonce * 5
        }
        for (c in topCards) {
            fp = fp * 31 + c.hanzi.hashCode() + c.lastReviewedAt.hashCode()
        }
        if (fp == lastWordbookFingerprint) return
        lastWordbookFingerprint = fp

        try {
            val root = JSONObject()
            root.put("v", SNAPSHOT_VERSION)
            root.put("queueNewCount", queueNewCount)
            root.put("queueLearnCount", queueLearnCount)
            root.put("queueReviewCount", queueReviewCount)

            val decksArr = JSONArray()
            for (d in decks) {
                decksArr.put(
                    JSONObject().apply {
                        put("id", d.deck.id)
                        put("name", d.deck.name)
                        put("description", d.deck.description)
                        put("hskLevel", d.deck.hskLevel)
                        put("newCardsPerDay", d.deck.newCardsPerDay)
                        put("maxReviewsPerDay", d.deck.maxReviewsPerDay)
                        put("desiredRetention", d.deck.desiredRetention.toDouble())
                        put("isInstalled", d.deck.isInstalled)
                        put("sortOrder", d.deck.sortOrder)
                        put("createdAt", d.deck.createdAt)
                        put("includeInOverallReview", d.deck.includeInOverallReview)
                        put("cardOrder", d.deck.cardOrder)
                        put("shuffleNonce", d.deck.shuffleNonce)
                        put("totalCount", d.totalCount)
                        put("newCount", d.newCount)
                        put("learningCount", d.learningCount)
                        put("dueReviewCount", d.dueReviewCount)
                        put("masteredCount", d.masteredCount)
                        put("studiedNewToday", d.studiedNewToday)
                        put("studiedReviewToday", d.studiedReviewToday)
                    }
                )
            }
            root.put("decks", decksArr)

            val packsArr = JSONArray()
            for (p in hskPacks) {
                packsArr.put(
                    JSONObject().apply {
                        put("level", p.level)
                        put("availableCount", p.availableCount)
                        put("isInstalled", p.isInstalled)
                        put("addedCount", p.addedCount)
                        put("dueCount", p.dueCount)
                        put("masteredCount", p.masteredCount)
                    }
                )
            }
            root.put("hskPacks", packsArr)
            root.put(
                "radicalsPack",
                JSONObject().apply {
                    put("availableCount", radicalsPack.availableCount)
                    put("isInstalled", radicalsPack.isInstalled)
                    put("addedCount", radicalsPack.addedCount)
                    put("dueCount", radicalsPack.dueCount)
                    put("masteredCount", radicalsPack.masteredCount)
                }
            )

            val statsObj = JSONObject().apply {
                put("reviewedToday", stats.reviewedToday)
                put("retentionPercent", stats.retentionPercent)
                put("totalReviews30d", stats.totalReviews30d)
                put("forecast7Days", JSONArray(stats.forecast7Days))
                put("forecastLabels", JSONArray(stats.forecastLabels))
            }
            root.put("stats", statsObj)

            val queueArr = JSONArray()
            for (w in topCards) {
                queueArr.put(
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
                        put("repetitions", w.repetitions)
                        put("nextReviewAt", w.nextReviewAt)
                        put("savedAt", w.savedAt)
                        put("lastReviewedAt", w.lastReviewedAt)
                    }
                )
            }
            root.put("queuePreview", queueArr)

            prefs.edit().putString(KEY_WORDBOOK, root.toString()).apply()
        } catch (_: Throwable) {
            // Best-effort cache write
        }
    }

    fun clear() {
        lastLibraryFingerprint = 0
        lastWordbookFingerprint = 0
        prefs.edit().clear().apply()
    }

    companion object {
        private const val SNAPSHOT_VERSION = 1
        private const val KEY_LIBRARY = "library_snapshot_json"
        private const val KEY_WORDBOOK = "wordbook_snapshot_json"
    }
}
