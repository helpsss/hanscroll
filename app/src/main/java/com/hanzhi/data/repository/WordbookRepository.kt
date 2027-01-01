package com.hanzhi.data.repository

import androidx.room.withTransaction
import com.hanzhi.data.dictionary.ChineseDictionary
import com.hanzhi.data.dictionary.ExampleSentenceProvider
import com.hanzhi.data.dictionary.KangxiRadicals
import com.hanzhi.data.dictionary.PinyinUtils
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.DeckCardOrder
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardDeckDao
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.HanzhiDatabase
import com.hanzhi.data.local.ReviewLogDao
import com.hanzhi.data.local.ReviewLogEntity
import com.hanzhi.data.local.SavedWordDao
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.srs.FsrsConfig
import com.hanzhi.data.srs.FsrsRating
import com.hanzhi.data.srs.FsrsScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.Calendar

data class ReviewUndoSnapshot(
    val previousCard: SavedWordEntity,
    val reviewLogId: Long,
    val triggeredLeech: Boolean = false
)

class WordbookRepository(
    private val savedWordDao: SavedWordDao,
    private val deckDao: FlashcardDeckDao,
    private val reviewLogDao: ReviewLogDao,
    private val statsTracker: DailyStatsTracker,
    private val database: HanzhiDatabase? = null
) {
    val savedWords: Flow<List<SavedWordEntity>> = savedWordDao.observeAll()
    val savedWordCount: Flow<Int> = savedWordDao.observeCount()
    val matureWordCount: Flow<Int> = savedWordDao.observeMatureCount()
    val savedHanziList: Flow<List<String>> = savedWordDao.observeAllHanzi()
    val decks: Flow<List<FlashcardDeckEntity>> = deckDao.observeAll()
    val recentStats = statsTracker.recentStats
    val recentReviewLogs: Flow<List<ReviewLogEntity>> =
        reviewLogDao.observeSince(System.currentTimeMillis() - 30L * 86_400_000L)

    suspend fun ensureDefaultDeck() {
        if (deckDao.getById(DeckIds.SAVED) == null) {
            deckDao.upsert(
                FlashcardDeckEntity(
                    id = DeckIds.SAVED,
                    name = "Reading & Saved",
                    description = "Words tapped while reading or saved from the dictionary",
                    hskLevel = 0,
                    newCardsPerDay = 20,
                    maxReviewsPerDay = 100,
                    desiredRetention = 0.90f,
                    isInstalled = true,
                    sortOrder = 0
                )
            )
        }
    }

    suspend fun getAllSavedWordsSnapshot(): List<SavedWordEntity> = withContext(Dispatchers.IO) {
        savedWordDao.getAllSnapshot()
    }

    /**
     * One-time non-destructive HSK 3.0 upgrade pass for already-installed premade HSK decks
     * and saved words with stale HSK 2.0 single-sense glosses (e.g. 花 missing "flower").
     * Preserves all FSRS progress, personal notes, and custom examples.
     */
    suspend fun refreshHsk30InstalledCards(): Int = withContext(Dispatchers.Default) {
        val allCards = savedWordDao.getAllSnapshot()
        if (allCards.isEmpty()) return@withContext 0
        val toUpdate = ArrayList<SavedWordEntity>()
        val staleTagRegex = Regex("""\s*\((?:[\u4e00-\u9fff][0-9]?|used with /)\)""")
        for (card in allCards) {
            if (card.deckId == DeckIds.RADICALS) continue
            val entry = ChineseDictionary.lookup(card.hanzi) ?: continue
            val newPrimaryDef = entry.primaryDefinition.ifBlank { entry.definition }.trim()
            if (newPrimaryDef.isBlank()) continue
            val isPremadeHsk = card.deckId.startsWith("hsk_")
            val hasStaleTag = staleTagRegex.containsMatchIn(card.definition)
            val isStaleHua = card.hanzi == "花" && !card.definition.contains("flower", ignoreCase = true)
            val isStaleMian = card.hanzi == "面" && !card.definition.contains("face", ignoreCase = true)
            val isStaleBen = card.hanzi == "本" && !card.definition.contains("root", ignoreCase = true)
            val isStaleMei = card.hanzi == "没" && card.pinyin.trim().equals("mò", ignoreCase = true)
            val isStalePinyin = (card.hanzi == "起来" && !card.pinyin.contains('ǐ')) ||
                card.pinyin.contains("u:", ignoreCase = true) ||
                card.pinyin.contains('˙')
            val shouldRefreshGloss = isPremadeHsk || hasStaleTag || isStaleHua || isStaleMian || isStaleBen || isStaleMei
            val shouldRefreshPinyin = shouldRefreshGloss || isStalePinyin
            val hskChanged = card.hskLevel != entry.hskLevel

            if (shouldRefreshGloss || shouldRefreshPinyin || hskChanged) {
                val updated = card.copy(
                    pinyin = if (shouldRefreshPinyin) entry.pinyin else card.pinyin,
                    pinyinPlain = if (shouldRefreshPinyin) entry.pinyinPlain else card.pinyinPlain,
                    definition = if (shouldRefreshGloss) newPrimaryDef else card.definition,
                    hskLevel = entry.hskLevel
                )
                if (updated != card) {
                    toUpdate.add(updated)
                }
            }
        }
        toUpdate.chunked(400).forEach { batch ->
            savedWordDao.upsertAll(batch)
        }

        // Reconcile installed premade HSK decks if syllabus level assignments changed:
        // remove purely untouched cards that no longer belong to the deck's level and add missing ones.
        val installedHskLevels = (1..7).filter { lvl -> deckDao.getById(DeckIds.hsk(lvl)) != null }
        if (installedHskLevels.isNotEmpty()) {
            val installedSet = installedHskLevels.toSet()
            for (card in allCards) {
                if (!card.deckId.startsWith("hsk_")) continue
                val deckLevel = card.deckId.removePrefix("hsk_").toIntOrNull() ?: continue
                if (deckLevel !in installedSet) continue
                val currentLevel = ChineseDictionary.lookup(card.hanzi)?.hskLevel ?: 0
                val isUntouched = card.cardState == CardState.NEW &&
                    card.repetitions == 0 &&
                    card.lastReviewedAt == 0L &&
                    card.personalNote.isBlank()
                if (currentLevel != deckLevel && isUntouched) {
                    savedWordDao.deleteByHanzi(card.hanzi)
                }
            }
            for (lvl in installedHskLevels) {
                insertHskDeckCards(lvl)
            }
        }
        toUpdate.size
    }

    private suspend fun insertHskDeckCards(safeLevel: Int): Int {
        val deckId = DeckIds.hsk(safeLevel)
        val deckTitle = if (safeLevel == 7) "HSK 7–9" else "HSK $safeLevel"
        val entries = ChineseDictionary.entriesByHsk(safeLevel)
        val now = System.currentTimeMillis()
        val cards = entries.mapIndexed { idx, entry ->
            val primaryDef = entry.primaryDefinition.ifBlank { entry.definition }
            val example = ExampleSentenceProvider.primaryExampleFor(
                hanzi = entry.hanzi,
                pinyin = entry.pinyin,
                definition = primaryDef,
                hskLevel = safeLevel
            )
            SavedWordEntity(
                hanzi = entry.hanzi,
                pinyin = entry.pinyin,
                pinyinPlain = entry.pinyinPlain,
                definition = primaryDef,
                hskLevel = safeLevel,
                contextSentence = example?.chinese.orEmpty(),
                examplePinyin = example?.pinyin.orEmpty(),
                exampleTranslation = example?.english.orEmpty(),
                sourceArticleTitle = deckTitle,
                deckId = deckId,
                cardState = CardState.NEW,
                nextReviewAt = now + idx,
                savedAt = now - idx
            )
        }
        cards.chunked(500).forEach { batch ->
            savedWordDao.insertIgnoreAll(batch)
        }
        return cards.size
    }

    suspend fun updateCardExampleTranslation(
        hanzi: String,
        trimmedSentence: String? = null,
        examplePinyin: String? = null,
        translation: String
    ) {
        val cleanTr = translation.trim()
        if (cleanTr.isEmpty()) return
        val existing = savedWordDao.getByHanzi(hanzi) ?: return
        savedWordDao.upsert(
            existing.copy(
                contextSentence = trimmedSentence?.takeIf { it.isNotBlank() } ?: existing.contextSentence,
                examplePinyin = examplePinyin?.takeIf { it.isNotBlank() } ?: existing.examplePinyin,
                exampleTranslation = cleanTr
            )
        )
    }

    suspend fun addHskDeck(level: Int, newCardsPerDay: Int = 20): Int = withContext(Dispatchers.Default) {
        val safeLevel = level.coerceIn(1, 7)
        val deckId = DeckIds.hsk(safeLevel)
        val deckTitle = if (safeLevel == 7) "HSK 7–9" else "HSK $safeLevel"
        val descriptions = mapOf(
            1 to "Essential everyday foundation words (HSK 3.0)",
            2 to "Daily conversation & core reading verbs (HSK 3.0)",
            3 to "Intermediate stories & expressions (HSK 3.0)",
            4 to "Fluency vocabulary for web novels & news (HSK 3.0)",
            5 to "Advanced literary & narrative terms (HSK 3.0)",
            6 to "Mastery vocabulary & formal idioms (HSK 3.0)",
            7 to "Advanced literary, academic & idiomatic band (HSK 3.0 Band 7–9)"
        )
        deckDao.upsert(
            FlashcardDeckEntity(
                id = deckId,
                name = deckTitle,
                description = descriptions[safeLevel] ?: "$deckTitle vocabulary",
                hskLevel = safeLevel,
                newCardsPerDay = newCardsPerDay.coerceIn(0, 999),
                maxReviewsPerDay = 150,
                desiredRetention = 0.90f,
                isInstalled = true,
                sortOrder = safeLevel
            )
        )
        insertHskDeckCards(safeLevel)
    }

    suspend fun removeHskDeck(level: Int, deleteAllCards: Boolean = false) {
        val deckId = DeckIds.hsk(level.coerceIn(1, 7))
        if (deleteAllCards) {
            savedWordDao.deleteAllInDeck(deckId)
        } else {
            savedWordDao.deleteUnreviewedInDeck(deckId)
        }
        deckDao.deleteById(deckId)
    }

    suspend fun addRadicalsDeck(newCardsPerDay: Int = 20): Int = withContext(Dispatchers.Default) {
        val deckId = DeckIds.RADICALS
        deckDao.upsert(
            FlashcardDeckEntity(
                id = deckId,
                name = "Kangxi Radicals",
                description = "All 214 traditional Kangxi radicals & character components",
                hskLevel = 0,
                newCardsPerDay = newCardsPerDay.coerceIn(0, 999),
                maxReviewsPerDay = 150,
                desiredRetention = 0.90f,
                isInstalled = true,
                sortOrder = 8
            )
        )
        val now = System.currentTimeMillis()
        val cards = KangxiRadicals.all.mapIndexed { idx, radical ->
            val variantInfo = if (radical.variants.isNotBlank()) " · Variants: ${radical.variants}" else ""
            val metaLine = "Radical #${radical.number} · ${radical.strokes} stroke${if (radical.strokes == 1) "" else "s"}$variantInfo"
            SavedWordEntity(
                hanzi = radical.unicodeRadical,
                pinyin = radical.pinyin,
                pinyinPlain = PinyinUtils.stripTones(radical.pinyin),
                definition = radical.meaning,
                hskLevel = 0,
                contextSentence = radical.examples,
                examplePinyin = "",
                exampleTranslation = metaLine,
                personalNote = "",
                sourceArticleTitle = "Kangxi Radicals",
                deckId = deckId,
                cardState = CardState.NEW,
                nextReviewAt = now + idx,
                savedAt = now - idx
            )
        }
        cards.chunked(250).forEach { batch ->
            savedWordDao.insertIgnoreAll(batch)
        }
        cards.size
    }

    suspend fun removeRadicalsDeck(deleteAllCards: Boolean = false) {
        val deckId = DeckIds.RADICALS
        if (deleteAllCards) {
            savedWordDao.deleteAllInDeck(deckId)
        } else {
            savedWordDao.deleteUnreviewedInDeck(deckId)
        }
        deckDao.deleteById(deckId)
    }

    suspend fun createCustomDeck(name: String, description: String = "", newCardsPerDay: Int = 20): String {
        val cleanName = name.trim().ifBlank { "Custom Deck" }
        val id = "custom_${System.currentTimeMillis()}"
        deckDao.upsert(
            FlashcardDeckEntity(
                id = id,
                name = cleanName,
                description = description.trim(),
                hskLevel = 0,
                newCardsPerDay = newCardsPerDay.coerceIn(0, 999),
                maxReviewsPerDay = 100,
                desiredRetention = 0.90f,
                isInstalled = true,
                sortOrder = 20
            )
        )
        return id
    }

    suspend fun updateDeckOptions(
        deckId: String,
        newCardsPerDay: Int,
        maxReviewsPerDay: Int,
        desiredRetention: Float,
        includeInOverallReview: Boolean? = null,
        cardOrder: DeckCardOrder? = null,
        reshuffleNow: Boolean = false,
        learningStepsMinutes: String? = null,
        relearningStepsMinutes: String? = null,
        maxIntervalDays: Int? = null,
        enableFuzz: Boolean? = null,
        leechThreshold: Int? = null
    ) {
        val existing = deckDao.getById(deckId) ?: return
        val nextOrder = cardOrder ?: existing.resolvedCardOrder
        val bumpNonce = reshuffleNow || (nextOrder == DeckCardOrder.RANDOM && existing.resolvedCardOrder != DeckCardOrder.RANDOM)
        deckDao.upsert(
            existing.copy(
                newCardsPerDay = newCardsPerDay.coerceIn(0, 999),
                maxReviewsPerDay = maxReviewsPerDay.coerceIn(0, 9999),
                desiredRetention = desiredRetention.coerceIn(0.75f, 0.97f),
                includeInOverallReview = includeInOverallReview ?: existing.includeInOverallReview,
                cardOrder = nextOrder.name,
                shuffleNonce = if (bumpNonce) existing.shuffleNonce + 1 else existing.shuffleNonce,
                learningStepsMinutes = learningStepsMinutes?.let {
                    FsrsConfig.normalizeStepsText(it, existing.learningStepsMinutes)
                } ?: existing.learningStepsMinutes,
                relearningStepsMinutes = relearningStepsMinutes?.let {
                    FsrsConfig.normalizeStepsText(it, existing.relearningStepsMinutes)
                } ?: existing.relearningStepsMinutes,
                maxIntervalDays = maxIntervalDays?.coerceIn(7, FsrsConfig.DEFAULT_MAX_INTERVAL_DAYS) ?: existing.maxIntervalDays,
                enableFuzz = enableFuzz ?: existing.enableFuzz,
                leechThreshold = leechThreshold?.coerceIn(0, 99) ?: existing.leechThreshold
            )
        )
    }

    suspend fun deleteCustomDeck(deckId: String) {
        if (deckId == DeckIds.SAVED) return
        savedWordDao.deleteUnreviewedInDeck(deckId)
        deckDao.deleteById(deckId)
    }

    suspend fun saveWord(
        hanzi: String,
        pinyin: String,
        definition: String,
        hskLevel: Int,
        contextSentence: String = "",
        examplePinyin: String = "",
        exampleTranslation: String = "",
        sourceArticleTitle: String = "",
        personalNote: String = "",
        deckId: String = DeckIds.SAVED
    ) {
        val cleanHanzi = hanzi.trim()
        if (cleanHanzi.isEmpty()) return
        val resolvedPinyin = pinyin.trim().ifBlank { ChineseDictionary.fallbackPinyin(cleanHanzi) }
        val resolvedDef = definition.trim().ifBlank { "Custom vocabulary entry" }
        val resolvedExample = if (contextSentence.isBlank()) {
            ExampleSentenceProvider.primaryExampleFor(cleanHanzi, resolvedPinyin, resolvedDef, hskLevel)
        } else null

        val existing = savedWordDao.getByHanzi(cleanHanzi)
        val now = System.currentTimeMillis()
        if (existing != null) {
            savedWordDao.upsert(
                existing.copy(
                    pinyin = resolvedPinyin.ifBlank { existing.pinyin },
                    pinyinPlain = PinyinUtils.stripTones(resolvedPinyin.ifBlank { existing.pinyin }),
                    definition = resolvedDef.ifBlank { existing.definition },
                    hskLevel = if (hskLevel > 0) hskLevel else existing.hskLevel,
                    contextSentence = contextSentence.ifBlank { existing.contextSentence.ifBlank { resolvedExample?.chinese.orEmpty() } },
                    examplePinyin = examplePinyin.ifBlank { existing.examplePinyin.ifBlank { resolvedExample?.pinyin.orEmpty() } },
                    exampleTranslation = exampleTranslation.ifBlank { existing.exampleTranslation.ifBlank { resolvedExample?.english.orEmpty() } },
                    sourceArticleTitle = sourceArticleTitle.ifBlank { existing.sourceArticleTitle },
                    personalNote = personalNote.ifBlank { existing.personalNote },
                    deckId = if (DeckIds.isEditableDeckId(deckId)) deckId else existing.deckId
                )
            )
        } else {
            savedWordDao.upsert(
                SavedWordEntity(
                    hanzi = cleanHanzi,
                    pinyin = resolvedPinyin,
                    pinyinPlain = PinyinUtils.stripTones(resolvedPinyin),
                    definition = resolvedDef,
                    hskLevel = hskLevel.coerceIn(0, 7),
                    contextSentence = contextSentence.trim().ifBlank { resolvedExample?.chinese.orEmpty() },
                    examplePinyin = examplePinyin.trim().ifBlank { resolvedExample?.pinyin.orEmpty() },
                    exampleTranslation = exampleTranslation.trim().ifBlank { resolvedExample?.english.orEmpty() },
                    sourceArticleTitle = sourceArticleTitle.trim(),
                    personalNote = personalNote.trim(),
                    deckId = deckId,
                    cardState = CardState.NEW,
                    nextReviewAt = now,
                    savedAt = now
                )
            )
            statsTracker.incrementToday(wordsSaved = 1)
        }
    }

    suspend fun updateCardFields(
        hanzi: String,
        pinyin: String,
        definition: String,
        exampleSentence: String,
        examplePinyin: String,
        exampleTranslation: String,
        personalNote: String,
        deckId: String
    ) {
        val existing = savedWordDao.getByHanzi(hanzi) ?: return
        val cleanPinyin = pinyin.trim().ifBlank { existing.pinyin }
        savedWordDao.upsert(
            existing.copy(
                pinyin = cleanPinyin,
                pinyinPlain = PinyinUtils.stripTones(cleanPinyin),
                definition = definition.trim().ifBlank { existing.definition },
                contextSentence = exampleSentence.trim(),
                examplePinyin = examplePinyin.trim(),
                exampleTranslation = exampleTranslation.trim(),
                personalNote = personalNote.trim(),
                deckId = deckId
            )
        )
    }

    suspend fun updateWordNote(hanzi: String, note: String) {
        savedWordDao.updateNote(hanzi, note.trim())
    }

    suspend fun setWordSuspended(hanzi: String, suspended: Boolean) {
        savedWordDao.setSuspended(hanzi, suspended)
    }

    suspend fun buryWordForToday(hanzi: String) {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 4)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        savedWordDao.setBuriedUntil(hanzi, cal.timeInMillis)
    }

    suspend fun resetCardProgress(hanzi: String) {
        val existing = savedWordDao.getByHanzi(hanzi) ?: return
        savedWordDao.upsert(
            existing.copy(
                cardState = CardState.NEW,
                fsrsStability = 0.0,
                fsrsDifficulty = 0.0,
                fsrsElapsedDays = 0,
                fsrsScheduledDays = 0,
                fsrsStep = 0,
                repetitions = 0,
                lapses = 0,
                nextReviewAt = System.currentTimeMillis(),
                lastReviewedAt = 0L,
                buriedUntil = 0L
            )
        )
    }

    suspend fun moveWordToDeck(hanzi: String, deckId: String) {
        savedWordDao.moveToDeck(hanzi, deckId)
    }

    suspend fun deleteWord(hanzi: String) {
        savedWordDao.deleteByHanzi(hanzi)
    }

    suspend fun gradeFlashcardFsrs(
        word: SavedWordEntity,
        rating: FsrsRating,
        config: FsrsConfig = FsrsConfig(),
        now: Long = System.currentTimeMillis()
    ): ReviewUndoSnapshot {
        val schedule = FsrsScheduler.schedule(word, rating, config, now, applyFuzz = true)
        val updated = FsrsScheduler.applySchedule(word, schedule, now)
        val logEntry = ReviewLogEntity(
            hanzi = word.hanzi,
            deckId = word.deckId,
            rating = rating.value,
            previousState = word.cardState,
            newState = schedule.newState,
            elapsedDays = schedule.elapsedDays,
            scheduledDays = schedule.scheduledDays,
            stabilityAfter = schedule.stability,
            difficultyAfter = schedule.difficulty,
            reviewedAt = now
        )
        val db = database
        val logId = if (db != null) {
            db.withTransaction {
                savedWordDao.upsert(updated)
                val insertedId = reviewLogDao.insert(logEntry)
                statsTracker.incrementToday(reviewsCompleted = 1)
                insertedId
            }
        } else {
            savedWordDao.upsert(updated)
            val insertedId = reviewLogDao.insert(logEntry)
            statsTracker.incrementToday(reviewsCompleted = 1)
            insertedId
        }
        return ReviewUndoSnapshot(
            previousCard = word,
            reviewLogId = logId,
            triggeredLeech = schedule.isLeech
        )
    }

    suspend fun undoReview(snapshot: ReviewUndoSnapshot) {
        val db = database
        if (db != null) {
            db.withTransaction {
                savedWordDao.upsert(snapshot.previousCard)
                reviewLogDao.deleteById(snapshot.reviewLogId)
            }
        } else {
            savedWordDao.upsert(snapshot.previousCard)
            reviewLogDao.deleteById(snapshot.reviewLogId)
        }
    }

    fun formatWordsForExport(words: List<SavedWordEntity>): String {
        if (words.isEmpty()) return "No saved words yet in Hánzhì."
        val header = "#separator:tab\n#html:false\n#columns:Hanzi\tPinyin\tMeaning\tExample\tExamplePinyin\tExampleEnglish\tHSK\tDeck\tNote\n"
        val rows = words.joinToString("\n") { w ->
            val hsk = if (w.hskLevel > 0) "HSK_${w.hskLevel}" else ""
            listOf(
                w.hanzi,
                w.pinyin,
                w.definition,
                w.contextSentence,
                w.examplePinyin,
                w.exampleTranslation,
                hsk,
                w.deckId,
                w.personalNote
            ).joinToString("\t") { it.replace("\t", " ").replace("\n", " ") }
        }
        return header + rows
    }
}
