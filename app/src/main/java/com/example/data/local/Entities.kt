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

object DeckIds {
    const val SAVED = "saved"
    const val ALL = "all"
    fun hsk(level: Int) = "hsk_$level"
}

object CardState {
    const val NEW = 0
    const val LEARNING = 1
    const val REVIEW = 2
    const val RELEARNING = 3
}

@Entity(tableName = "flashcard_decks")
data class FlashcardDeckEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val hskLevel: Int = 0,
    val newCardsPerDay: Int = 20,
    val maxReviewsPerDay: Int = 100,
    val desiredRetention: Float = 0.90f,
    val isInstalled: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_words")
data class SavedWordEntity(
    @PrimaryKey val hanzi: String,
    val pinyin: String,
    val pinyinPlain: String,
    val definition: String,
    val hskLevel: Int = 0,
    val contextSentence: String = "",
    val examplePinyin: String = "",
    val exampleTranslation: String = "",
    val personalNote: String = "",
    val sourceArticleTitle: String = "",
    val deckId: String = DeckIds.SAVED,
    val status: String = WordStatus.LEARNING,
    val cardState: Int = CardState.NEW,
    val fsrsStability: Double = 0.0,
    val fsrsDifficulty: Double = 0.0,
    val fsrsElapsedDays: Int = 0,
    val fsrsScheduledDays: Int = 0,
    val fsrsStep: Int = 0,
    val lapses: Int = 0,
    val suspended: Boolean = false,
    val buriedUntil: Long = 0L,
    val repetitions: Int = 0,
    val intervalDays: Int = 0,
    val easeFactor: Float = 2.5f,
    val nextReviewAt: Long = System.currentTimeMillis(),
    val savedAt: Long = System.currentTimeMillis(),
    val lastReviewedAt: Long = 0L
)

@Entity(tableName = "review_logs")
data class ReviewLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hanzi: String,
    val deckId: String,
    val rating: Int,
    val previousState: Int,
    val newState: Int,
    val elapsedDays: Int,
    val scheduledDays: Int,
    val stabilityAfter: Double,
    val difficultyAfter: Double,
    val reviewedAt: Long = System.currentTimeMillis()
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

@Entity(tableName = "translation_cache")
data class TranslationCacheEntity(
    @PrimaryKey val sourceText: String,
    val translatedText: String,
    val kind: String = "word",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "article_segment_cache")
data class ArticleSegmentCacheEntity(
    @PrimaryKey val articleId: Long,
    val bodyHash: Int,
    val segmenterVersion: Int,
    val payload: ByteArray,
    val updatedAt: Long = System.currentTimeMillis()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ArticleSegmentCacheEntity) return false
        return articleId == other.articleId &&
            bodyHash == other.bodyHash &&
            segmenterVersion == other.segmenterVersion &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = articleId.hashCode()
        result = 31 * result + bodyHash
        result = 31 * result + segmenterVersion
        result = 31 * result + payload.contentHashCode()
        return result
    }
}
