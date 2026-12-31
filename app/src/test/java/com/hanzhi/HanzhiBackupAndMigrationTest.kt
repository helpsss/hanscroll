package com.hanzhi

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.hanzhi.data.backup.HanzhiBackupManager
import com.hanzhi.data.local.AppDarkMode
import com.hanzhi.data.local.ArticleEntity
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.DailyStatsEntity
import com.hanzhi.data.local.DeckCardOrder
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardAutoPlayMode
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.HanzhiDatabase
import com.hanzhi.data.local.PinyinMode
import com.hanzhi.data.local.ReviewLogEntity
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.local.SeriesChapterEntity
import com.hanzhi.data.local.SeriesEntity
import com.hanzhi.data.local.SeriesNameEntity
import com.hanzhi.data.local.SettingsStore
import com.hanzhi.data.local.StartupSnapshotCache
import com.hanzhi.data.local.TranslationCacheEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream

@RunWith(RobolectricTestRunner::class)
class HanzhiBackupAndMigrationTest {

    private lateinit var context: Context
    private lateinit var db: HanzhiDatabase
    private lateinit var settingsStore: SettingsStore
    private lateinit var startupCache: StartupSnapshotCache
    private lateinit var backupManager: HanzhiBackupManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HanzhiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsStore = SettingsStore(context)
        startupCache = StartupSnapshotCache(context)
        backupManager = HanzhiBackupManager(
            database = db,
            settingsStore = settingsStore,
            startupSnapshotCache = startupCache
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun fullBackupAndRestorePreservesAllTablesAndSettingsLosslessly() = runTest {
        // Seed rich user data across all 9 persisted tables
        val series = SeriesEntity(
            id = 10L,
            title = "凡人修仙传",
            author = "忘语",
            sourceUrl = "https://example.com/novel/10",
            catalogUrl = "https://example.com/novel/10/catalog",
            siteName = "Qidian",
            totalChapters = 50,
            downloadedChapters = 1,
            readChapters = 1,
            lastReadChapterIndex = 0,
            lastUpdatedAt = 1_700_000_000_000L,
            createdAt = 1_699_000_000_000L
        )
        val article = ArticleEntity(
            id = 100L,
            title = "第一章 山边小村",
            englishTitle = "Chapter 1",
            author = "忘语",
            sourceUrl = "https://example.com/novel/10/ch1",
            category = "Web Novel",
            hskLevel = 5,
            body = "韩立站在山坡上，望着远方的云海。",
            characterCount = 15,
            estimatedMinutes = 1,
            scrollProgress = 0.65f,
            currentParagraphIndex = 3,
            isBookmarked = true,
            isImported = true,
            seriesId = 10L,
            chapterIndex = 0,
            lastReadAt = 1_700_000_500_000L,
            createdAt = 1_700_000_100_000L
        )
        val chapter = SeriesChapterEntity(
            id = 200L,
            seriesId = 10L,
            chapterIndex = 0,
            title = "第一章 山边小村",
            chapterUrl = "https://example.com/novel/10/ch1",
            articleId = 100L,
            isDownloaded = true,
            isRead = true,
            isVipLocked = false
        )
        val customDeck = FlashcardDeckEntity(
            id = "custom_xianxia",
            name = "Xianxia Terms",
            description = "Cultivation vocabulary",
            newCardsPerDay = 15,
            maxReviewsPerDay = 120,
            desiredRetention = 0.92f,
            isInstalled = true,
            sortOrder = 2,
            createdAt = 1_700_000_000_000L,
            includeInOverallReview = false,
            cardOrder = DeckCardOrder.RANDOM.name,
            shuffleNonce = 7,
            learningStepsMinutes = "2 15",
            relearningStepsMinutes = "5 20",
            maxIntervalDays = 180,
            enableFuzz = false,
            leechThreshold = 5
        )
        val word = SavedWordEntity(
            hanzi = "修仙",
            pinyin = "xiū xiān",
            pinyinPlain = "xiu xian",
            definition = "to cultivate immortality",
            hskLevel = 7,
            contextSentence = "韩立踏上了修仙之路。",
            examplePinyin = "Hán Lì tà shàng le xiū xiān zhī lù.",
            exampleTranslation = "Han Li embarked on the path of cultivation.",
            personalNote = "Core genre term",
            sourceArticleTitle = "凡人修仙传",
            deckId = "custom_xianxia",
            cardState = CardState.REVIEW,
            fsrsStability = 34.5,
            fsrsDifficulty = 4.2,
            fsrsElapsedDays = 12,
            fsrsScheduledDays = 35,
            fsrsStep = 0,
            lapses = 1,
            suspended = false,
            buriedUntil = 1_700_100_000_000L,
            repetitions = 6,
            nextReviewAt = 1_703_000_000_000L,
            savedAt = 1_699_500_000_000L,
            lastReviewedAt = 1_700_000_000_000L
        )
        val reviewLog = ReviewLogEntity(
            id = 500L,
            hanzi = "修仙",
            deckId = "custom_xianxia",
            rating = 3,
            previousState = CardState.LEARNING,
            newState = CardState.REVIEW,
            elapsedDays = 1,
            scheduledDays = 5,
            stabilityAfter = 5.2,
            difficultyAfter = 4.2,
            reviewedAt = 1_700_000_000_000L
        )
        val dailyStats = DailyStatsEntity(
            dayKey = "2026-12-30",
            charactersRead = 4200,
            wordsSaved = 14,
            reviewsCompleted = 88,
            minutesRead = 45
        )
        val seriesName = SeriesNameEntity(
            seriesKey = "series_10",
            name = "韩立",
            isExcluded = false,
            createdAt = 1_700_000_000_000L
        )
        val translation = TranslationCacheEntity(
            sourceText = "韩立站在山坡上",
            translatedText = "Han Li stood on the hillside",
            kind = "sentence",
            updatedAt = 1_700_000_000_000L
        )

        db.seriesDao().insertAll(listOf(series))
        db.articleDao().insertAll(listOf(article))
        db.seriesChapterDao().insertAll(listOf(chapter))
        db.flashcardDeckDao().upsertAll(listOf(customDeck))
        db.savedWordDao().upsertAll(listOf(word))
        db.reviewLogDao().insertAll(listOf(reviewLog))
        db.dailyStatsDao().upsertAll(listOf(dailyStats))
        db.seriesNameDao().upsertAll(listOf(seriesName))
        db.translationCacheDao().upsertAll(listOf(translation))

        settingsStore.updateAppDarkMode(AppDarkMode.DARK)
        settingsStore.updatePinyinMode(PinyinMode.OFF)
        settingsStore.updateFontSize(26f)
        settingsStore.updateWordSpacingDp(4.5f)
        settingsStore.updateFlashcardAutoPlayMode(FlashcardAutoPlayMode.BEFORE_REVEAL)
        settingsStore.updateFlashcardHideHanziBeforeReveal(true)
        settingsStore.updatePinyinToneColor(1, 0xFFCC3344L)
        settingsStore.setHsk30SyncVersion(3)

        // Export compressed backup
        val out = ByteArrayOutputStream()
        val exportSummary = backupManager.exportBackupToStream(out)
        val backupBytes = out.toByteArray()
        assertEquals(1, exportSummary.deckCount)
        assertEquals(1, exportSummary.savedWordCount)
        assertEquals(1, exportSummary.reviewLogCount)
        assertEquals(1, exportSummary.articleCount)
        assertEquals(1, exportSummary.seriesCount)
        assertEquals(1, exportSummary.chapterCount)

        // Wipe everything and mutate settings to different values
        db.clearAllTables()
        settingsStore.updateAppDarkMode(AppDarkMode.LIGHT)
        settingsStore.updatePinyinMode(PinyinMode.ALWAYS)
        settingsStore.updateFontSize(18f)
        settingsStore.updateFlashcardAutoPlayMode(FlashcardAutoPlayMode.NEVER)
        settingsStore.updateFlashcardHideHanziBeforeReveal(false)
        settingsStore.resetPinyinColors()
        settingsStore.setHsk30SyncVersion(0)

        assertTrue(db.savedWordDao().getAllSnapshot().isEmpty())
        assertTrue(db.articleDao().getAllSnapshot().isEmpty())

        // Inspect and restore from GZIP backup
        val parsed = backupManager.inspectBackupStream(ByteArrayInputStream(backupBytes))
        assertEquals(exportSummary.savedWordCount, parsed.summary.savedWordCount)
        backupManager.restoreParsedBackup(parsed)

        assertEquals(listOf(series), db.seriesDao().getAllSnapshot())
        assertEquals(listOf(article), db.articleDao().getAllSnapshot())
        assertEquals(listOf(chapter), db.seriesChapterDao().getAllSnapshot())
        assertEquals(listOf(customDeck), db.flashcardDeckDao().getAllSnapshot())
        assertEquals(listOf(word), db.savedWordDao().getAllSnapshot())
        assertEquals(listOf(reviewLog), db.reviewLogDao().getAllSnapshot())
        assertEquals(listOf(dailyStats), db.dailyStatsDao().getAllSnapshot())
        assertEquals(listOf(seriesName), db.seriesNameDao().getAllSnapshot())
        assertEquals(listOf(translation), db.translationCacheDao().getAllSnapshot())

        val restoredSettings = settingsStore.current
        assertEquals(AppDarkMode.DARK, restoredSettings.appDarkMode)
        assertEquals(PinyinMode.OFF, restoredSettings.pinyinMode)
        assertEquals(26f, restoredSettings.fontSizeSp)
        assertEquals(4.5f, restoredSettings.wordSpacingDp)
        assertEquals(FlashcardAutoPlayMode.BEFORE_REVEAL, restoredSettings.flashcardAutoPlayMode)
        assertTrue(restoredSettings.flashcardHideHanziBeforeReveal)
        assertEquals(0xFFCC3344L, restoredSettings.pinyinColors.tone1Argb)
        assertEquals(3, settingsStore.getHsk30SyncVersion())

        // Also verify plain uncompressed UTF-8 JSON backup imports cleanly
        val plainJsonBytes = GZIPInputStream(ByteArrayInputStream(backupBytes)).use { it.readBytes() }
        val plainParsed = backupManager.inspectBackupStream(ByteArrayInputStream(plainJsonBytes))
        assertEquals(1, plainParsed.summary.savedWordCount)
    }

    @Test
    fun corruptBackupFileIsRejectedWithoutModifyingExistingData() = runTest {
        db.flashcardDeckDao().upsert(FlashcardDeckEntity(id = DeckIds.SAVED, name = "Reading & Saved"))
        db.savedWordDao().upsert(
            SavedWordEntity(
                hanzi = "山",
                pinyin = "shān",
                pinyinPlain = "shan",
                definition = "mountain"
            )
        )

        var threw = false
        try {
            backupManager.inspectBackupStream(
                ByteArrayInputStream("not a valid backup".toByteArray(StandardCharsets.UTF_8))
            )
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Invalid backup file must throw IllegalArgumentException", threw)

        // Existing database rows remain completely untouched
        assertEquals(1, db.savedWordDao().count())
        assertEquals("山", db.savedWordDao().getByHanzi("山")?.hanzi)
    }

    @Test
    fun roomMigrations1Through4PreserveExistingDeckRowsWithoutDataLoss() {
        val dbName = "migration_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        // Version 1 flashcard_decks schema before migrations 1->2, 2->3, 3->4
                        db.execSQL(
                            """
                            CREATE TABLE `flashcard_decks` (
                                `id` TEXT NOT NULL PRIMARY KEY,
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
                            INSERT INTO `flashcard_decks`
                            VALUES ('saved', 'Reading & Saved', 'My cards', 0, 25, 150, 0.91, 1, 0, 1700000000000)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )

        val sqlite = helper.writableDatabase
        try {
            HanzhiDatabase.MIGRATION_1_2.migrate(sqlite)
            HanzhiDatabase.MIGRATION_2_3.migrate(sqlite)
            HanzhiDatabase.MIGRATION_3_4.migrate(sqlite)

            // Verify series_character_names table exists from migration 1->2
            sqlite.query("SELECT COUNT(*) FROM `series_character_names`").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }

            // Verify existing deck row survived intact with all new columns populated cleanly
            sqlite.query(
                """
                SELECT name, newCardsPerDay, includeInOverallReview, cardOrder, learningStepsMinutes,
                       relearningStepsMinutes, maxIntervalDays, enableFuzz, leechThreshold
                FROM `flashcard_decks` WHERE id = 'saved'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Reading & Saved", cursor.getString(0))
                assertEquals(25, cursor.getInt(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals("SEQUENTIAL", cursor.getString(3))
                assertEquals("1 10", cursor.getString(4))
                assertEquals("10", cursor.getString(5))
                assertEquals(36500, cursor.getInt(6))
                assertEquals(1, cursor.getInt(7))
                assertEquals(8, cursor.getInt(8))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }
}
