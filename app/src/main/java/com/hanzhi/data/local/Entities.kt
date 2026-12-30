package com.hanzhi.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Immutable
@Entity(
    tableName = "articles",
    indices = [
        Index(value = ["sourceUrl"]),
        Index(value = ["seriesId"]),
        Index(value = ["lastReadAt"])
    ]
)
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
) {
    fun toSummary(): ArticleSummary = ArticleSummary(
        id = id,
        title = title,
        englishTitle = englishTitle,
        author = author,
        sourceUrl = sourceUrl,
        category = category,
        hskLevel = hskLevel,
        coverKey = coverKey,
        characterCount = characterCount,
        estimatedMinutes = estimatedMinutes,
        scrollProgress = scrollProgress,
        currentParagraphIndex = currentParagraphIndex,
        isBookmarked = isBookmarked,
        isImported = isImported,
        nextChapterUrl = nextChapterUrl,
        prevChapterUrl = prevChapterUrl,
        seriesId = seriesId,
        chapterIndex = chapterIndex,
        lastReadAt = lastReadAt,
        createdAt = createdAt
    )
}

/**
 * Lightweight, body-free projection of [ArticleEntity] used by the Library and chapter grouping
 * so full article texts are never deserialized until opened in the Reader.
 */
@Immutable
data class ArticleSummary(
    val id: Long = 0,
    val title: String,
    val englishTitle: String,
    val author: String = "",
    val sourceUrl: String = "",
    val category: String = "Story",
    val hskLevel: Int = 2,
    val coverKey: String = "scholar",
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

@Immutable
@Entity(
    tableName = "series",
    indices = [
        Index(value = ["sourceUrl"])
    ]
)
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

@Immutable
@Entity(
    tableName = "series_chapters",
    indices = [
        Index(value = ["seriesId"]),
        Index(value = ["chapterUrl"]),
        Index(value = ["articleId"])
    ],
    foreignKeys = [
        ForeignKey(
            entity = SeriesEntity::class,
            parentColumns = ["id"],
            childColumns = ["seriesId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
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
    const val RADICALS = "radicals_214"
    fun hsk(level: Int) = "hsk_$level"

    fun isPremadeDeckId(deckId: String): Boolean =
        deckId == RADICALS || deckId.startsWith("hsk_")

    /** True for Reading & Saved and user-created custom decks; false for premade HSK/Radicals decks. */
    fun isEditableDeckId(deckId: String): Boolean =
        deckId == SAVED || (deckId != ALL && !isPremadeDeckId(deckId))
}

object CardState {
    const val NEW = 0
    const val LEARNING = 1
    const val REVIEW = 2
    const val RELEARNING = 3
}

enum class DeckCardOrder(val label: String, val shortLabel: String) {
    SEQUENTIAL("In order", "Order"),
    RANDOM("Random", "Random"),
    FREQUENCY("Most common", "Freq");

    companion object {
        fun fromStored(value: String?): DeckCardOrder =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SEQUENTIAL
    }
}

@Immutable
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
    val createdAt: Long = System.currentTimeMillis(),
    val includeInOverallReview: Boolean = true,
    val cardOrder: String = DeckCardOrder.SEQUENTIAL.name,
    val shuffleNonce: Int = 0,
    val learningStepsMinutes: String = "1 10",
    val relearningStepsMinutes: String = "10",
    val maxIntervalDays: Int = 36500,
    val enableFuzz: Boolean = true,
    val leechThreshold: Int = 8
) {
    val resolvedCardOrder: DeckCardOrder
        get() = DeckCardOrder.fromStored(cardOrder)

    val isEditableDeck: Boolean
        get() = DeckIds.isEditableDeckId(id)
}

@Immutable
@Entity(
    tableName = "saved_words",
    indices = [
        Index(value = ["deckId"]),
        Index(value = ["nextReviewAt"])
    ]
)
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
    val nextReviewAt: Long = System.currentTimeMillis(),
    val savedAt: Long = System.currentTimeMillis(),
    val lastReviewedAt: Long = 0L
) {
    /** A review card is considered mature once FSRS schedules it at least 21 days out. */
    val isMature: Boolean
        get() = cardState == CardState.REVIEW && fsrsScheduledDays >= MATURE_INTERVAL_DAYS

    companion object {
        const val MATURE_INTERVAL_DAYS = 21
    }
}

@Immutable
@Entity(
    tableName = "review_logs",
    indices = [
        Index(value = ["reviewedAt"]),
        Index(value = ["deckId"])
    ]
)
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

@Immutable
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

@Entity(
    tableName = "article_segment_cache",
    foreignKeys = [
        ForeignKey(
            entity = ArticleEntity::class,
            parentColumns = ["id"],
            childColumns = ["articleId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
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

@Immutable
@Entity(
    tableName = "series_character_names",
    primaryKeys = ["seriesKey", "name"],
    indices = [Index(value = ["seriesKey"])]
)
data class SeriesNameEntity(
    val seriesKey: String,
    val name: String,
    val isExcluded: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

