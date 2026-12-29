package com.hanzhi.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
        ArticleSegmentCacheEntity::class
    ],
    version = 1,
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

    companion object {
        private const val DB_NAME = "hanzhi.db"

        fun build(context: Context): HanzhiDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                HanzhiDatabase::class.java,
                DB_NAME
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
