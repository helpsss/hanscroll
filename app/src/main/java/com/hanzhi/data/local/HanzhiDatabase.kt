package com.hanzhi.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ArticleEntity::class,
        SeriesEntity::class,
        SeriesChapterEntity::class,
        FlashcardDeckEntity::class,
        SavedWordEntity::class,
        ReviewLogEntity::class,
        DailyStatsEntity::class,
        TranslationCacheEntity::class,
        ArticleSegmentCacheEntity::class,
        SeriesNameEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class HanzhiDatabase : RoomDatabase() {
    abstract fun articleDao(): ArticleDao
    abstract fun seriesDao(): SeriesDao
    abstract fun seriesChapterDao(): SeriesChapterDao
    abstract fun flashcardDeckDao(): FlashcardDeckDao
    abstract fun savedWordDao(): SavedWordDao
    abstract fun reviewLogDao(): ReviewLogDao
    abstract fun dailyStatsDao(): DailyStatsDao
    abstract fun translationCacheDao(): TranslationCacheDao
    abstract fun articleSegmentCacheDao(): ArticleSegmentCacheDao
    abstract fun seriesNameDao(): SeriesNameDao

    companion object {
        private const val DB_NAME = "hanzhi.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `series_character_names` (
                        `seriesKey` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `isExcluded` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`seriesKey`, `name`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_series_character_names_seriesKey` ON `series_character_names` (`seriesKey`)"
                )
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `flashcard_decks` ADD COLUMN `includeInOverallReview` INTEGER NOT NULL DEFAULT 1"
                )
                db.execSQL(
                    "ALTER TABLE `flashcard_decks` ADD COLUMN `cardOrder` TEXT NOT NULL DEFAULT 'SEQUENTIAL'"
                )
                db.execSQL(
                    "ALTER TABLE `flashcard_decks` ADD COLUMN `shuffleNonce` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `flashcard_decks` ADD COLUMN `learningStepsMinutes` TEXT NOT NULL DEFAULT '1 10'"
                )
                db.execSQL(
                    "ALTER TABLE `flashcard_decks` ADD COLUMN `relearningStepsMinutes` TEXT NOT NULL DEFAULT '10'"
                )
                db.execSQL(
                    "ALTER TABLE `flashcard_decks` ADD COLUMN `maxIntervalDays` INTEGER NOT NULL DEFAULT 36500"
                )
                db.execSQL(
                    "ALTER TABLE `flashcard_decks` ADD COLUMN `enableFuzz` INTEGER NOT NULL DEFAULT 1"
                )
                db.execSQL(
                    "ALTER TABLE `flashcard_decks` ADD COLUMN `leechThreshold` INTEGER NOT NULL DEFAULT 8"
                )
            }
        }

        fun build(context: Context): HanzhiDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                HanzhiDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}

