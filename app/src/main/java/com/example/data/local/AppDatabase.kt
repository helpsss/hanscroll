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
        SeriesChapterEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun articleDao(): ArticleDao
    abstract fun savedWordDao(): SavedWordDao
    abstract fun dailyStatsDao(): DailyStatsDao
    abstract fun seriesDao(): SeriesDao
    abstract fun seriesChapterDao(): SeriesChapterDao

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

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hanscroll_database.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
