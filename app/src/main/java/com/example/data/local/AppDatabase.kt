package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ArticleEntity::class,
        SavedWordEntity::class,
        DailyStatsEntity::class,
        SeriesEntity::class,
        SeriesChapterEntity::class,
        FlashcardDeckEntity::class,
        ReviewLogEntity::class,
        TranslationCacheEntity::class,
        ArticleSegmentCacheEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun articleDao(): ArticleDao
    abstract fun savedWordDao(): SavedWordDao
    abstract fun dailyStatsDao(): DailyStatsDao
    abstract fun seriesDao(): SeriesDao
    abstract fun seriesChapterDao(): SeriesChapterDao
    abstract fun flashcardDeckDao(): FlashcardDeckDao
    abstract fun reviewLogDao(): ReviewLogDao
    abstract fun translationCacheDao(): TranslationCacheDao
    abstract fun articleSegmentCacheDao(): ArticleSegmentCacheDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE articles ADD COLUMN nextChapterUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE articles ADD COLUMN prevChapterUrl TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE articles ADD COLUMN seriesId INTEGER")
                db.execSQL("ALTER TABLE articles ADD COLUMN chapterIndex INTEGER NOT NULL DEFAULT -1")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `series` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `catalogUrl` TEXT NOT NULL,
                        `siteName` TEXT NOT NULL,
                        `coverKey` TEXT NOT NULL,
                        `totalChapters` INTEGER NOT NULL,
                        `downloadedChapters` INTEGER NOT NULL,
                        `readChapters` INTEGER NOT NULL,
                        `lastReadChapterIndex` INTEGER NOT NULL,
                        `lastUpdatedAt` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `series_chapters` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `seriesId` INTEGER NOT NULL,
                        `chapterIndex` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `chapterUrl` TEXT NOT NULL,
                        `articleId` INTEGER,
                        `isDownloaded` INTEGER NOT NULL,
                        `isRead` INTEGER NOT NULL,
                        `isVipLocked` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE saved_words ADD COLUMN examplePinyin TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN exampleTranslation TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN deckId TEXT NOT NULL DEFAULT 'saved'")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN cardState INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN fsrsStability REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN fsrsDifficulty REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN fsrsElapsedDays INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN fsrsScheduledDays INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN fsrsStep INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN lapses INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN suspended INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE saved_words ADD COLUMN buriedUntil INTEGER NOT NULL DEFAULT 0")

                // Preserve existing SM-2 progress inside FSRS fields so reviewed words keep their intervals
                db.execSQL(
                    """
                    UPDATE saved_words
                    SET cardState = CASE
                            WHEN repetitions > 0 AND intervalDays > 0 THEN 2
                            WHEN repetitions > 0 THEN 1
                            ELSE 0
                        END,
                        fsrsStability = CASE
                            WHEN intervalDays > 0 THEN CAST(intervalDays AS REAL)
                            ELSE 0.0
                        END,
                        fsrsScheduledDays = intervalDays,
                        fsrsDifficulty = CASE
                            WHEN repetitions > 0 THEN 5.0
                            ELSE 0.0
                        END
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `flashcard_decks` (
                        `id` TEXT PRIMARY KEY NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `hskLevel` INTEGER NOT NULL,
                        `newCardsPerDay` INTEGER NOT NULL,
                        `maxReviewsPerDay` INTEGER NOT NULL,
                        `desiredRetention` REAL NOT NULL,
                        `isInstalled` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `review_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `hanzi` TEXT NOT NULL,
                        `deckId` TEXT NOT NULL,
                        `rating` INTEGER NOT NULL,
                        `previousState` INTEGER NOT NULL,
                        `newState` INTEGER NOT NULL,
                        `elapsedDays` INTEGER NOT NULL,
                        `scheduledDays` INTEGER NOT NULL,
                        `stabilityAfter` REAL NOT NULL,
                        `difficultyAfter` REAL NOT NULL,
                        `reviewedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `translation_cache` (
                        `sourceText` TEXT PRIMARY KEY NOT NULL,
                        `translatedText` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `article_segment_cache` (
                        `articleId` INTEGER PRIMARY KEY NOT NULL,
                        `bodyHash` INTEGER NOT NULL,
                        `segmenterVersion` INTEGER NOT NULL,
                        `payload` BLOB NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hanscroll_database.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
