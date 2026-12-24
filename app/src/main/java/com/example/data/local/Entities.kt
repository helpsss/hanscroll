package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "articles")
data class ArticleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val englishTitle: String,
    val author: String = "",
    val sourceUrl: String = "",
    val category: String = "Story",
    val hskLevel: Int = 2,
    val coverKey: String = "scholar",
    val body: String,
    val characterCount: Int = 0,
    val estimatedMinutes: Int = 2,
    val scrollProgress: Float = 0f,
    val currentParagraphIndex: Int = 0,
    val isBookmarked: Boolean = false,
    val isImported: Boolean = false,
    val nextChapterUrl: String = "",
    val prevChapterUrl: String = "",
    val seriesId: Long? = null,
    val chapterIndex: Int = -1,
    val lastReadAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "series")
data class SeriesEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String = "",
    val sourceUrl: String,
    val catalogUrl: String = "",
    val siteName: String = "Web",
    val coverKey: String = "scholar",
    val totalChapters: Int = 0,
    val downloadedChapters: Int = 0,
    val readChapters: Int = 0,
    val lastReadChapterIndex: Int = -1,
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "series_chapters")
data class SeriesChapterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val seriesId: Long,
    val chapterIndex: Int,
    val title: String,
    val chapterUrl: String,
    val articleId: Long? = null,
    val isDownloaded: Boolean = false,
    val isRead: Boolean = false,
    val isVipLocked: Boolean = false
)

@Entity(tableName = "saved_words")
data class SavedWordEntity(
    @PrimaryKey val hanzi: String,
    val pinyin: String,
    val pinyinPlain: String,
    val definition: String,
    val hskLevel: Int = 0,
    val contextSentence: String = "",
    val personalNote: String = "",
    val sourceArticleTitle: String = "",
    val status: String = WordStatus.LEARNING,
    val repetitions: Int = 0,
    val intervalDays: Int = 0,
    val easeFactor: Float = 2.5f,
    val nextReviewAt: Long = System.currentTimeMillis(),
    val savedAt: Long = System.currentTimeMillis(),
    val lastReviewedAt: Long = 0L
)

object WordStatus {
    const val LEARNING = "LEARNING"
    const val REVIEWING = "REVIEWING"
    const val MASTERED = "MASTERED"
}

@Entity(tableName = "daily_stats")
data class DailyStatsEntity(
    @PrimaryKey val dayKey: String,
    val charactersRead: Int = 0,
    val wordsSaved: Int = 0,
    val reviewsCompleted: Int = 0,
    val minutesRead: Int = 0
)
