package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ArticleDao {
    @Query("SELECT * FROM articles ORDER BY lastReadAt DESC, createdAt DESC")
    fun observeAll(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE id = :id")
    fun observeById(id: Long): Flow<ArticleEntity?>

    @Query("SELECT * FROM articles WHERE id = :id")
    suspend fun getById(id: Long): ArticleEntity?

    @Query("SELECT * FROM articles WHERE sourceUrl = :url LIMIT 1")
    suspend fun getBySourceUrl(url: String): ArticleEntity?

    @Query("SELECT COUNT(*) FROM articles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(article: ArticleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(articles: List<ArticleEntity>)

    @Update
    suspend fun update(article: ArticleEntity)

    @Query("UPDATE articles SET scrollProgress = :progress, currentParagraphIndex = :paragraphIndex, lastReadAt = :lastReadAt WHERE id = :id")
    suspend fun updateProgress(id: Long, progress: Float, paragraphIndex: Int, lastReadAt: Long)

    @Query("UPDATE articles SET isBookmarked = :bookmarked WHERE id = :id")
    suspend fun updateBookmark(id: Long, bookmarked: Boolean)

    @Query("DELETE FROM articles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM articles WHERE seriesId = :seriesId")
    suspend fun deleteBySeriesId(seriesId: Long)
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

    @Query("DELETE FROM series WHERE id = :id")
    suspend fun deleteById(id: Long)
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

    @Query("SELECT * FROM series_chapters WHERE seriesId = :seriesId AND isDownloaded = 0 AND isRead = 0 AND isVipLocked = 0 ORDER BY chapterIndex ASC LIMIT :limit")
    suspend fun getNextUnreadToDownload(seriesId: Long, limit: Int): List<SeriesChapterEntity>

    @Query("SELECT * FROM series_chapters WHERE seriesId = :seriesId AND isDownloaded = 0 AND isVipLocked = 0 ORDER BY chapterIndex ASC LIMIT :limit")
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

    @Query("DELETE FROM series_chapters WHERE seriesId = :seriesId")
    suspend fun deleteForSeries(seriesId: Long)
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(word: SavedWordEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(words: List<SavedWordEntity>)

    @Query("UPDATE saved_words SET personalNote = :note WHERE hanzi = :hanzi")
    suspend fun updateNote(hanzi: String, note: String)

    @Query("DELETE FROM saved_words WHERE hanzi = :hanzi")
    suspend fun deleteByHanzi(hanzi: String)
}

@Dao
interface DailyStatsDao {
    @Query("SELECT * FROM daily_stats ORDER BY dayKey DESC LIMIT 30")
    fun observeRecent(): Flow<List<DailyStatsEntity>>

    @Query("SELECT * FROM daily_stats WHERE dayKey = :dayKey")
    suspend fun getDay(dayKey: String): DailyStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stats: DailyStatsEntity)
}
