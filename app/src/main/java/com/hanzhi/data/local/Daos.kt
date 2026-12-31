package com.hanzhi.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ArticleDao {
    @Query(
        """
        SELECT id, title, englishTitle, author, sourceUrl, category, hskLevel, coverKey,
               characterCount, estimatedMinutes, scrollProgress, currentParagraphIndex,
               isBookmarked, isImported, nextChapterUrl, prevChapterUrl, seriesId,
               chapterIndex, lastReadAt, createdAt
        FROM articles
        ORDER BY lastReadAt DESC, createdAt DESC
        """
    )
    fun observeSummaries(): Flow<List<ArticleSummary>>

    @Query(
        """
        SELECT id, title, englishTitle, author, sourceUrl, category, hskLevel, coverKey,
               characterCount, estimatedMinutes, scrollProgress, currentParagraphIndex,
               isBookmarked, isImported, nextChapterUrl, prevChapterUrl, seriesId,
               chapterIndex, lastReadAt, createdAt
        FROM articles
        WHERE sourceUrl != '' OR seriesId IS NOT NULL
        """
    )
    suspend fun getAllOnlineSummaries(): List<ArticleSummary>

    @Query("SELECT * FROM articles WHERE id = :id")
    fun observeById(id: Long): Flow<ArticleEntity?>

    @Query("SELECT * FROM articles WHERE id = :id")
    suspend fun getById(id: Long): ArticleEntity?

    @Query("SELECT * FROM articles WHERE sourceUrl = :url LIMIT 1")
    suspend fun getBySourceUrl(url: String): ArticleEntity?

    @Query("SELECT body FROM articles ORDER BY lastReadAt DESC LIMIT 20")
    suspend fun getRecentBodies(): List<String>

    @Query("SELECT COUNT(*) FROM articles")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM articles")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(article: ArticleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(articles: List<ArticleEntity>)

    @Update
    suspend fun update(article: ArticleEntity)

    @Query(
        """
        UPDATE articles
        SET scrollProgress = :progress, currentParagraphIndex = :paragraphIndex, lastReadAt = :lastReadAt
        WHERE id = :id
        """
    )
    suspend fun updateProgress(id: Long, progress: Float, paragraphIndex: Int, lastReadAt: Long)

    @Query("UPDATE articles SET isBookmarked = :bookmarked WHERE id = :id")
    suspend fun updateBookmark(id: Long, bookmarked: Boolean)

    @Query("UPDATE articles SET isBookmarked = :bookmarked WHERE id IN (:ids)")
    suspend fun updateBookmarkForIds(ids: List<Long>, bookmarked: Boolean)

    @Query("DELETE FROM articles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM articles WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT * FROM articles ORDER BY id ASC")
    suspend fun getAllSnapshot(): List<ArticleEntity>

    @Query("DELETE FROM articles WHERE seriesId = :seriesId")
    suspend fun deleteBySeriesId(seriesId: Long)

    @Query("DELETE FROM articles")
    suspend fun deleteAll()
}

@Dao
interface SeriesDao {
    @Query("SELECT * FROM series ORDER BY lastUpdatedAt DESC, createdAt DESC")
    fun observeAll(): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE id = :id")
    fun observeById(id: Long): Flow<SeriesEntity?>

    @Query("SELECT * FROM series WHERE id = :id")
    suspend fun getById(id: Long): SeriesEntity?

    @Query("SELECT * FROM series WHERE sourceUrl = :url OR (catalogUrl != '' AND catalogUrl = :url) LIMIT 1")
    suspend fun getByUrl(url: String): SeriesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(series: SeriesEntity): Long

    @Update
    suspend fun update(series: SeriesEntity)

    @Query("SELECT * FROM series ORDER BY id ASC")
    suspend fun getAllSnapshot(): List<SeriesEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(series: List<SeriesEntity>)

    @Query("DELETE FROM series WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM series")
    suspend fun deleteAll()
}

@Dao
interface SeriesChapterDao {
    @Query("SELECT * FROM series_chapters WHERE seriesId = :seriesId ORDER BY chapterIndex ASC")
    fun observeForSeries(seriesId: Long): Flow<List<SeriesChapterEntity>>

    @Query("SELECT * FROM series_chapters WHERE seriesId = :seriesId ORDER BY chapterIndex ASC")
    suspend fun getForSeries(seriesId: Long): List<SeriesChapterEntity>

    @Query("SELECT * FROM series_chapters WHERE chapterUrl = :url LIMIT 1")
    suspend fun getByUrl(url: String): SeriesChapterEntity?

    @Query("SELECT * FROM series_chapters WHERE articleId = :articleId LIMIT 1")
    suspend fun getByArticleId(articleId: Long): SeriesChapterEntity?

    @Query(
        """
        SELECT * FROM series_chapters
        WHERE seriesId = :seriesId AND isDownloaded = 0 AND isRead = 0 AND isVipLocked = 0
        ORDER BY chapterIndex ASC
        LIMIT :limit
        """
    )
    suspend fun getNextUnreadToDownload(seriesId: Long, limit: Int): List<SeriesChapterEntity>

    @Query(
        """
        SELECT * FROM series_chapters
        WHERE seriesId = :seriesId AND isDownloaded = 0 AND isVipLocked = 0
        ORDER BY chapterIndex ASC
        LIMIT :limit
        """
    )
    suspend fun getNextFreeToDownload(seriesId: Long, limit: Int): List<SeriesChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chapters: List<SeriesChapterEntity>)

    @Update
    suspend fun update(chapter: SeriesChapterEntity)

    @Query("UPDATE series_chapters SET articleId = :articleId, isDownloaded = 1 WHERE id = :chapterId")
    suspend fun markDownloaded(chapterId: Long, articleId: Long)

    @Query("UPDATE series_chapters SET isRead = 1 WHERE id = :chapterId")
    suspend fun markRead(chapterId: Long)

    @Query("UPDATE series_chapters SET isVipLocked = 1 WHERE id = :chapterId")
    suspend fun markVipLocked(chapterId: Long)

    @Query("SELECT * FROM series_chapters ORDER BY id ASC")
    suspend fun getAllSnapshot(): List<SeriesChapterEntity>

    @Query("DELETE FROM series_chapters WHERE seriesId = :seriesId")
    suspend fun deleteForSeries(seriesId: Long)

    @Query("DELETE FROM series_chapters")
    suspend fun deleteAll()
}

@Dao
interface FlashcardDeckDao {
    @Query("SELECT * FROM flashcard_decks ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAll(): Flow<List<FlashcardDeckEntity>>

    @Query("SELECT * FROM flashcard_decks WHERE id = :id")
    suspend fun getById(id: String): FlashcardDeckEntity?

    @Query("SELECT COUNT(*) FROM flashcard_decks")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(deck: FlashcardDeckEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(decks: List<FlashcardDeckEntity>)

    @Query(
        """
        UPDATE flashcard_decks
        SET newCardsPerDay = :newCardsPerDay,
            maxReviewsPerDay = :maxReviewsPerDay,
            desiredRetention = :desiredRetention,
            cardOrder = :cardOrder,
            shuffleNonce = shuffleNonce + :nonceDelta
        """
    )
    suspend fun updateAllOptions(
        newCardsPerDay: Int,
        maxReviewsPerDay: Int,
        desiredRetention: Float,
        cardOrder: String,
        nonceDelta: Int = 0
    )

    @Query("SELECT * FROM flashcard_decks ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAllSnapshot(): List<FlashcardDeckEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(decks: List<FlashcardDeckEntity>)

    @Query("DELETE FROM flashcard_decks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM flashcard_decks")
    suspend fun deleteAll()
}

@Dao
interface SavedWordDao {
    @Query("SELECT * FROM saved_words ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<SavedWordEntity>>

    @Query("SELECT * FROM saved_words WHERE nextReviewAt <= :now ORDER BY nextReviewAt ASC")
    fun observeDue(now: Long): Flow<List<SavedWordEntity>>

    @Query("SELECT * FROM saved_words WHERE hanzi = :hanzi")
    suspend fun getByHanzi(hanzi: String): SavedWordEntity?

    @Query("SELECT COUNT(*) FROM saved_words")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM saved_words")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM saved_words WHERE cardState = 2 AND fsrsScheduledDays >= 21")
    fun observeMatureCount(): Flow<Int>

    @Query("SELECT hanzi FROM saved_words")
    fun observeAllHanzi(): Flow<List<String>>

    @Query("SELECT * FROM saved_words ORDER BY savedAt DESC")
    suspend fun getAllSnapshot(): List<SavedWordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(word: SavedWordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(words: List<SavedWordEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(words: List<SavedWordEntity>)

    @Query("UPDATE saved_words SET personalNote = :note WHERE hanzi = :hanzi")
    suspend fun updateNote(hanzi: String, note: String)

    @Query("UPDATE saved_words SET suspended = :suspended WHERE hanzi = :hanzi")
    suspend fun setSuspended(hanzi: String, suspended: Boolean)

    @Query("UPDATE saved_words SET buriedUntil = :buriedUntil WHERE hanzi = :hanzi")
    suspend fun setBuriedUntil(hanzi: String, buriedUntil: Long)

    @Query("UPDATE saved_words SET deckId = :deckId WHERE hanzi = :hanzi")
    suspend fun moveToDeck(hanzi: String, deckId: String)

    @Query("DELETE FROM saved_words WHERE hanzi = :hanzi")
    suspend fun deleteByHanzi(hanzi: String)

    @Query("DELETE FROM saved_words WHERE deckId = :deckId AND cardState = 0 AND repetitions = 0")
    suspend fun deleteUnreviewedInDeck(deckId: String)

    @Query("DELETE FROM saved_words WHERE deckId = :deckId")
    suspend fun deleteAllInDeck(deckId: String)

    @Query("DELETE FROM saved_words")
    suspend fun deleteAll()
}

@Dao
interface ReviewLogDao {
    @Query("SELECT * FROM review_logs WHERE reviewedAt >= :since ORDER BY reviewedAt DESC")
    fun observeSince(since: Long): Flow<List<ReviewLogEntity>>

    @Query("SELECT * FROM review_logs ORDER BY id ASC")
    suspend fun getAllSnapshot(): List<ReviewLogEntity>

    @Insert
    suspend fun insert(log: ReviewLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(logs: List<ReviewLogEntity>)

    @Query("DELETE FROM review_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM review_logs")
    suspend fun deleteAll()
}

@Dao
interface DailyStatsDao {
    @Query("SELECT * FROM daily_stats ORDER BY dayKey DESC LIMIT 30")
    fun observeRecent(): Flow<List<DailyStatsEntity>>

    @Query("SELECT * FROM daily_stats ORDER BY dayKey ASC")
    suspend fun getAllSnapshot(): List<DailyStatsEntity>

    @Query("SELECT * FROM daily_stats WHERE dayKey = :dayKey")
    suspend fun getDay(dayKey: String): DailyStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stats: DailyStatsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(stats: List<DailyStatsEntity>)

    @Query("DELETE FROM daily_stats")
    suspend fun deleteAll()
}

@Dao
interface TranslationCacheDao {
    @Query("SELECT * FROM translation_cache WHERE sourceText = :sourceText LIMIT 1")
    suspend fun get(sourceText: String): TranslationCacheEntity?

    @Query("SELECT * FROM translation_cache ORDER BY updatedAt ASC")
    suspend fun getAllSnapshot(): List<TranslationCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: TranslationCacheEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<TranslationCacheEntity>)

    @Query("SELECT COUNT(*) FROM translation_cache")
    suspend fun count(): Int

    @Query("DELETE FROM translation_cache")
    suspend fun deleteAll()
}

@Dao
interface ArticleSegmentCacheDao {
    @Query("SELECT * FROM article_segment_cache WHERE articleId = :articleId LIMIT 1")
    suspend fun get(articleId: Long): ArticleSegmentCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ArticleSegmentCacheEntity)

    @Query("DELETE FROM article_segment_cache WHERE articleId = :articleId")
    suspend fun deleteByArticleId(articleId: Long)

    @Query("DELETE FROM article_segment_cache WHERE articleId IN (:ids)")
    suspend fun deleteByArticleIds(ids: List<Long>)

    @Query("DELETE FROM article_segment_cache")
    suspend fun deleteAll()
}

@Dao
interface SeriesNameDao {
    @Query("SELECT * FROM series_character_names WHERE seriesKey = :seriesKey ORDER BY createdAt ASC")
    fun observeForSeries(seriesKey: String): Flow<List<SeriesNameEntity>>

    @Query("SELECT * FROM series_character_names WHERE seriesKey = :seriesKey ORDER BY createdAt ASC")
    suspend fun getForSeries(seriesKey: String): List<SeriesNameEntity>

    @Query("SELECT * FROM series_character_names ORDER BY seriesKey ASC, createdAt ASC")
    suspend fun getAllSnapshot(): List<SeriesNameEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: SeriesNameEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<SeriesNameEntity>)

    @Query("DELETE FROM series_character_names WHERE seriesKey = :seriesKey AND name = :name")
    suspend fun delete(seriesKey: String, name: String)

    @Query("DELETE FROM series_character_names")
    suspend fun deleteAll()
}

