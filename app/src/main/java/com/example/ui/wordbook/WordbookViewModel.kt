package com.example.ui.wordbook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ChineseTtsManager
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.ExampleSentenceProvider
import com.example.data.local.CardState
import com.example.data.local.DeckIds
import com.example.data.local.FlashcardDeckEntity
import com.example.data.local.FlashcardStudyMode
import com.example.data.local.PreferencesRepository
import com.example.data.local.ReaderSettings
import com.example.data.local.ReviewLogEntity
import com.example.data.local.SavedWordEntity
import com.example.data.local.WordStatus
import com.example.data.remote.SentenceTranslator
import com.example.data.repository.HanScrollRepository
import com.example.data.repository.ReviewUndoSnapshot
import com.example.data.srs.FsrsRating
import com.example.data.srs.FsrsSchedule
import com.example.data.srs.FsrsScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class CardAutoFillResult(
    val pinyin: String,
    val definition: String,
    val hskLevel: Int,
    val exampleChinese: String,
    val examplePinyin: String,
    val exampleTranslation: String,
    val statusNote: String
)

enum class WordbookTab(val label: String) {
    DECKS("Decks"),
    REVIEW("Study"),
    LIST("Cards")
}

enum class WordFilter(val label: String) {
    ALL("All"),
    DUE("Due"),
    NEW("New"),
    LEARNING("Learning"),
    MASTERED("Mature"),
    SUSPENDED("Suspended")
}

data class DeckSummary(
    val deck: FlashcardDeckEntity,
    val totalCount: Int,
    val newCount: Int,
    val learningCount: Int,
    val dueReviewCount: Int,
    val masteredCount: Int,
    val studiedNewToday: Int,
    val studiedReviewToday: Int
) {
    val newDueToday: Int get() = (deck.newCardsPerDay - studiedNewToday).coerceAtLeast(0).coerceAtMost(newCount)
    val totalDueNow: Int get() = learningCount + dueReviewCount + newDueToday
}

data class HskPackStatus(
    val level: Int,
    val availableCount: Int,
    val isInstalled: Boolean,
    val addedCount: Int,
    val dueCount: Int,
    val masteredCount: Int
)

data class StudyStatsSummary(
    val reviewedToday: Int = 0,
    val retentionPercent: Int = 0,
    val totalReviews30d: Int = 0,
    val forecast7Days: List<Int> = List(7) { 0 },
    val forecastLabels: List<String> = List(7) { "" }
)

data class WordbookUiState(
    val activeTab: WordbookTab = WordbookTab.DECKS,
    val activeDeckId: String = DeckIds.ALL,
    val activeDeckName: String = "All Decks",
    val browseDeckId: String = DeckIds.ALL,
    val filter: WordFilter = WordFilter.ALL,
    val searchQuery: String = "",
    val decks: List<DeckSummary> = emptyList(),
    val hskPacks: List<HskPackStatus> = emptyList(),
    val allWords: List<SavedWordEntity> = emptyList(),
    val filteredWords: List<SavedWordEntity> = emptyList(),
    val studyQueue: List<SavedWordEntity> = emptyList(),
    val nextLearningWaitMinutes: Int? = null,
    val queueNewCount: Int = 0,
    val queueLearnCount: Int = 0,
    val queueReviewCount: Int = 0,
    val currentCardPreviews: Map<FsrsRating, FsrsSchedule> = emptyMap(),
    val canUndo: Boolean = false,
    val reviewedThisSession: Int = 0,
    val stats: StudyStatsSummary = StudyStatsSummary(),
    val settings: ReaderSettings = ReaderSettings(),
    val isImportingHskLevel: Int? = null,
    val statusBanner: String? = null
)

private data class LocalWordbookState(
    val activeTab: WordbookTab,
    val activeDeckId: String,
    val browseDeckId: String,
    val filter: WordFilter,
    val searchQuery: String,
    val reviewedThisSession: Int,
    val canUndo: Boolean,
    val importingHsk: Int?,
    val banner: String?,
    val tickNow: Long
)

class WordbookViewModel(
    private val repository: HanScrollRepository,
    private val preferences: PreferencesRepository,
    private val ttsManager: ChineseTtsManager,
    private val sentenceTranslator: SentenceTranslator? = null
) : ViewModel() {

    private val _activeTab = MutableStateFlow(WordbookTab.DECKS)
    private val _activeDeckId = MutableStateFlow(DeckIds.ALL)
    private val _browseDeckId = MutableStateFlow(DeckIds.ALL)
    private val _filter = MutableStateFlow(WordFilter.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _reviewedThisSession = MutableStateFlow(0)
    private val _canUndo = MutableStateFlow(false)
    private val _importingHsk = MutableStateFlow<Int?>(null)
    private val _statusBanner = MutableStateFlow<String?>(null)
    private val _tickNow = MutableStateFlow(System.currentTimeMillis())
    private val undoStack = ArrayDeque<ReviewUndoSnapshot>()

    init {
        // Tick every 20s so intraday learning-step cards (1m / 10m) return automatically
        viewModelScope.launch {
            while (true) {
                delay(20_000L)
                _tickNow.value = System.currentTimeMillis()
            }
        }
    }

    private val localPart1 = combine(
        _activeTab, _activeDeckId, _browseDeckId, _filter, _searchQuery
    ) { tab, activeDeck, browseDeck, filter, query ->
        LocalWordbookState(tab, activeDeck, browseDeck, filter, query, 0, false, null, null, 0L)
    }

    private val localPart2 = combine(
        _reviewedThisSession, _canUndo, _importingHsk, _statusBanner, _tickNow
    ) { reviewed, undo, importing, banner, now ->
        LocalWordbookState(WordbookTab.DECKS, DeckIds.ALL, DeckIds.ALL, WordFilter.ALL, "", reviewed, undo, importing, banner, now)
    }

    private val localState = combine(
        localPart1,
        localPart2,
        ChineseDictionary.readyVersion
    ) { p1, p2, _ ->
        p1.copy(
            reviewedThisSession = p2.reviewedThisSession,
            canUndo = p2.canUndo,
            importingHsk = p2.importingHsk,
            banner = p2.banner,
            tickNow = p2.tickNow
        )
    }

    val uiState: StateFlow<WordbookUiState> = combine(
        repository.savedWords,
        repository.decks,
        repository.recentReviewLogs,
        preferences.settings,
        localState
    ) { words, decks, logs, settings, local ->
        val now = local.tickNow.takeIf { it > 0L } ?: System.currentTimeMillis()
        val startOfToday = startOfTodayMillis()

        val logsToday = logs.filter { it.reviewedAt >= startOfToday }
        val newTodayByDeck = logsToday.filter { it.previousState == CardState.NEW }.groupingBy { it.deckId }.eachCount()
        val reviewTodayByDeck = logsToday.filter { it.previousState == CardState.REVIEW }.groupingBy { it.deckId }.eachCount()

        val effectiveDecks = decks.ifEmpty {
            listOf(
                FlashcardDeckEntity(
                    id = DeckIds.SAVED,
                    name = "Reading & Saved",
                    description = "Words tapped while reading or saved from the dictionary",
                    newCardsPerDay = settings.flashcardNewCardsPerDay,
                    maxReviewsPerDay = settings.flashcardMaxReviewsPerDay,
                    desiredRetention = settings.fsrsDesiredRetention
                )
            )
        }
        val wordsByDeck = words.groupBy { it.deckId }

        val deckSummaries = effectiveDecks.map { deck ->
            val deckWords = wordsByDeck[deck.id].orEmpty().filter { !it.suspended && it.buriedUntil <= now }
            val newCount = deckWords.count { isNewCard(it) }
            val learnCount = deckWords.count { isLearningCard(it) && it.nextReviewAt <= now }
            val dueRevCount = deckWords.count { isReviewCard(it) && it.nextReviewAt <= now }
            val masteredCount = wordsByDeck[deck.id].orEmpty().count { it.status == WordStatus.MASTERED || it.intervalDays >= 21 }
            DeckSummary(
                deck = deck,
                totalCount = wordsByDeck[deck.id].orEmpty().size,
                newCount = newCount,
                learningCount = learnCount,
                dueReviewCount = dueRevCount,
                masteredCount = masteredCount,
                studiedNewToday = newTodayByDeck[deck.id] ?: 0,
                studiedReviewToday = reviewTodayByDeck[deck.id] ?: 0
            )
        }

        val deckIdSet = effectiveDecks.map { it.id }.toSet()
        val hskAvailableCounts = ChineseDictionary.hskCounts()
        val hskPacks = (1..7).map { level ->
            val deckId = DeckIds.hsk(level)
            val dWords = wordsByDeck[deckId].orEmpty()
            HskPackStatus(
                level = level,
                availableCount = hskAvailableCounts[level] ?: 0,
                isInstalled = deckIdSet.contains(deckId),
                addedCount = dWords.size,
                dueCount = dWords.count { !it.suspended && it.buriedUntil <= now && it.nextReviewAt <= now },
                masteredCount = dWords.count { it.status == WordStatus.MASTERED || it.intervalDays >= 21 }
            )
        }

        // Build Anki-style study queue for the selected deck (or all decks)
        val scopedWords = if (local.activeDeckId == DeckIds.ALL) {
            words
        } else {
            wordsByDeck[local.activeDeckId].orEmpty()
        }.filter { !it.suspended && it.buriedUntil <= now }

        val activeDeckEntity = effectiveDecks.firstOrNull { it.id == local.activeDeckId }
        val activeDeckName = when {
            local.activeDeckId == DeckIds.ALL -> "All Decks"
            activeDeckEntity != null -> activeDeckEntity.name
            else -> "Reading & Saved"
        }

        val dueLearn = scopedWords.filter { isLearningCard(it) && it.nextReviewAt <= now }.sortedBy { it.nextReviewAt }
        val reviewLimit = activeDeckEntity?.maxReviewsPerDay ?: settings.flashcardMaxReviewsPerDay
        val reviewDone = if (local.activeDeckId == DeckIds.ALL) logsToday.count { it.previousState == CardState.REVIEW } else (reviewTodayByDeck[local.activeDeckId] ?: 0)
        val dueReviews = scopedWords.filter { isReviewCard(it) && it.nextReviewAt <= now }
            .sortedBy { it.nextReviewAt }
            .take((reviewLimit - reviewDone).coerceAtLeast(0))

        val newLimit = activeDeckEntity?.newCardsPerDay ?: settings.flashcardNewCardsPerDay
        val newDone = if (local.activeDeckId == DeckIds.ALL) logsToday.count { it.previousState == CardState.NEW } else (newTodayByDeck[local.activeDeckId] ?: 0)
        val newCards = scopedWords.filter { isNewCard(it) }
            .sortedBy { it.nextReviewAt }
            .take((newLimit - newDone).coerceAtLeast(0))

        // Interleave like Anki: learning steps first, then reviews, then new cards
        val queue = dueLearn + dueReviews + newCards
        val upcomingLearnMs = scopedWords
            .filter { isLearningCard(it) && it.nextReviewAt > now }
            .minOfOrNull { it.nextReviewAt }
        val waitMinutes = upcomingLearnMs?.let { (((it - now) / 60_000L).toInt()).coerceAtLeast(1) }

        val activeRetention = (activeDeckEntity?.desiredRetention ?: settings.fsrsDesiredRetention).toDouble()
        val frontCard = queue.firstOrNull()
        val previews = if (frontCard != null) {
            FsrsScheduler.previewAll(frontCard, activeRetention, now)
        } else {
            emptyMap()
        }

        // Card browser filtering
        val trimmed = local.searchQuery.trim().lowercase()
        val filtered = words.filter { word ->
            val matchesDeck = local.browseDeckId == DeckIds.ALL || word.deckId == local.browseDeckId
            val matchesFilter = when (local.filter) {
                WordFilter.ALL -> true
                WordFilter.DUE -> !word.suspended && word.buriedUntil <= now && word.nextReviewAt <= now
                WordFilter.NEW -> isNewCard(word)
                WordFilter.LEARNING -> isLearningCard(word) || (isReviewCard(word) && word.intervalDays < 21)
                WordFilter.MASTERED -> word.status == WordStatus.MASTERED || word.intervalDays >= 21
                WordFilter.SUSPENDED -> word.suspended
            }
            val matchesQuery = trimmed.isEmpty() ||
                word.hanzi.contains(trimmed) ||
                word.pinyin.lowercase().contains(trimmed) ||
                word.pinyinPlain.contains(trimmed) ||
                word.definition.lowercase().contains(trimmed) ||
                word.contextSentence.contains(trimmed)
            matchesDeck && matchesFilter && matchesQuery
        }

        val stats = buildStudyStats(words, logs, logsToday.size, startOfToday)

        WordbookUiState(
            activeTab = local.activeTab,
            activeDeckId = local.activeDeckId,
            activeDeckName = activeDeckName,
            browseDeckId = local.browseDeckId,
            filter = local.filter,
            searchQuery = local.searchQuery,
            decks = deckSummaries,
            hskPacks = hskPacks,
            allWords = words,
            filteredWords = filtered,
            studyQueue = queue,
            nextLearningWaitMinutes = waitMinutes,
            queueNewCount = newCards.size,
            queueLearnCount = dueLearn.size,
            queueReviewCount = dueReviews.size,
            currentCardPreviews = previews,
            canUndo = local.canUndo,
            reviewedThisSession = local.reviewedThisSession,
            stats = stats,
            settings = settings,
            isImportingHskLevel = local.importingHsk,
            statusBanner = local.banner
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = WordbookUiState()
    )

    private fun isNewCard(word: SavedWordEntity): Boolean =
        word.cardState == CardState.NEW && word.repetitions == 0

    private fun isLearningCard(word: SavedWordEntity): Boolean =
        word.cardState == CardState.LEARNING || word.cardState == CardState.RELEARNING

    private fun isReviewCard(word: SavedWordEntity): Boolean =
        word.cardState == CardState.REVIEW || (word.cardState == CardState.NEW && word.repetitions > 0)

    private fun startOfTodayMillis(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun buildStudyStats(
        words: List<SavedWordEntity>,
        logs: List<ReviewLogEntity>,
        reviewedToday: Int,
        startOfToday: Long
    ): StudyStatsSummary {
        val total30d = logs.size
        val passed30d = logs.count { it.rating > FsrsRating.AGAIN.value }
        val retentionPct = if (total30d > 0) ((passed30d.toFloat() / total30d.toFloat()) * 100f).toInt() else 0

        val dayMs = 86_400_000L
        val cal = Calendar.getInstance()
        val forecast = mutableListOf<Int>()
        val labels = mutableListOf<String>()
        val activeWords = words.filter { !it.suspended }
        for (d in 0 until 7) {
            val dayStart = startOfToday + d * dayMs
            val dayEnd = dayStart + dayMs
            val count = if (d == 0) {
                activeWords.count { it.nextReviewAt < dayEnd }
            } else {
                activeWords.count { it.nextReviewAt in dayStart until dayEnd && !isNewCard(it) }
            }
            forecast.add(count)
            labels.add(
                when (d) {
                    0 -> "Now"
                    1 -> "+1d"
                    else -> {
                        cal.timeInMillis = dayStart
                        when (cal.get(Calendar.DAY_OF_WEEK)) {
                            Calendar.MONDAY -> "M"
                            Calendar.TUESDAY -> "T"
                            Calendar.WEDNESDAY -> "W"
                            Calendar.THURSDAY -> "Th"
                            Calendar.FRIDAY -> "F"
                            Calendar.SATURDAY -> "Sa"
                            else -> "Su"
                        }
                    }
                }
            )
        }
        return StudyStatsSummary(
            reviewedToday = reviewedToday,
            retentionPercent = retentionPct,
            totalReviews30d = total30d,
            forecast7Days = forecast,
            forecastLabels = labels
        )
    }

    fun selectTab(tab: WordbookTab) {
        _activeTab.value = tab
    }

    fun studyDeck(deckId: String) {
        _activeDeckId.value = deckId
        _activeTab.value = WordbookTab.REVIEW
        _tickNow.value = System.currentTimeMillis()
    }

    fun selectBrowseDeck(deckId: String) {
        _browseDeckId.value = deckId
    }

    fun selectFilter(filter: WordFilter) {
        _filter.value = filter
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun speak(text: String) {
        ttsManager.speakWord(text)
    }

    fun speakSentence(sentence: String) {
        ttsManager.speakWord(sentence)
    }

    fun addHskDeck(level: Int) {
        if (_importingHsk.value != null) return
        viewModelScope.launch {
            _importingHsk.value = level
            try {
                val label = if (level == 7) "HSK 7–9" else "HSK $level"
                val count = repository.addHskDeck(level, uiState.value.settings.flashcardNewCardsPerDay)
                _statusBanner.value = "Added $label deck ($count words with examples)."
            } finally {
                _importingHsk.value = null
            }
        }
    }

    fun removeHskDeck(level: Int, deleteAllCards: Boolean = false) {
        viewModelScope.launch {
            repository.removeHskDeck(level, deleteAllCards)
            if (_activeDeckId.value == DeckIds.hsk(level)) {
                _activeDeckId.value = DeckIds.ALL
            }
            val label = if (level == 7) "HSK 7–9" else "HSK $level"
            _statusBanner.value = "Removed $label deck."
        }
    }

    fun createCustomDeck(name: String, description: String) {
        viewModelScope.launch {
            repository.createCustomDeck(name, description, uiState.value.settings.flashcardNewCardsPerDay)
            _statusBanner.value = "Created deck \"$name\"."
        }
    }

    fun deleteCustomDeck(deckId: String) {
        viewModelScope.launch {
            repository.deleteCustomDeck(deckId)
            if (_activeDeckId.value == deckId) _activeDeckId.value = DeckIds.ALL
        }
    }

    fun updateDeckAndFsrsOptions(
        deckId: String?,
        newPerDay: Int,
        maxReviews: Int,
        desiredRetention: Float,
        autoPlayAudio: Boolean,
        showExampleOnFront: Boolean,
        studyMode: FlashcardStudyMode
    ) {
        val safeNew = newPerDay.coerceIn(0, 999)
        val safeReviews = maxReviews.coerceIn(0, 9999)
        val safeRetention = desiredRetention.coerceIn(0.75f, 0.97f)
        viewModelScope.launch {
            preferences.updateFlashcardAutoPlayAudio(autoPlayAudio)
            preferences.updateFlashcardShowExampleOnFront(showExampleOnFront)
            preferences.updateFlashcardStudyMode(studyMode)
            if (deckId == null || deckId == DeckIds.ALL) {
                preferences.updateFlashcardNewCardsPerDay(safeNew)
                preferences.updateFlashcardMaxReviewsPerDay(safeReviews)
                preferences.updateFsrsDesiredRetention(safeRetention)
                repository.updateAllDecksOptions(safeNew, safeReviews, safeRetention)
            } else {
                repository.updateDeckOptions(deckId, safeNew, safeReviews, safeRetention)
            }
            _tickNow.value = System.currentTimeMillis()
        }
    }

    fun updateStudyMode(mode: FlashcardStudyMode) {
        viewModelScope.launch {
            preferences.updateFlashcardStudyMode(mode)
        }
    }

    fun gradeCardFsrs(word: SavedWordEntity, rating: FsrsRating) {
        viewModelScope.launch {
            val activeDeck = uiState.value.decks.firstOrNull { it.deck.id == word.deckId }?.deck
            val retention = (activeDeck?.desiredRetention ?: uiState.value.settings.fsrsDesiredRetention).toDouble()
            val snapshot = repository.gradeFlashcardFsrs(word, rating, retention)
            undoStack.addLast(snapshot)
            if (undoStack.size > 20) undoStack.removeFirst()
            _canUndo.value = undoStack.isNotEmpty()
            _reviewedThisSession.value += 1
            _tickNow.value = System.currentTimeMillis()
        }
    }

    fun undoLastReview() {
        val last = undoStack.removeLastOrNull() ?: return
        _canUndo.value = undoStack.isNotEmpty()
        viewModelScope.launch {
            repository.undoReview(last)
            _reviewedThisSession.value = (_reviewedThisSession.value - 1).coerceAtLeast(0)
            _tickNow.value = System.currentTimeMillis()
            _statusBanner.value = "Undid review for ${last.previousCard.hanzi}."
        }
    }

    fun buryCard(hanzi: String) {
        viewModelScope.launch {
            repository.buryWordForToday(hanzi)
            _tickNow.value = System.currentTimeMillis()
            _statusBanner.value = "Buried \"$hanzi\" until tomorrow."
        }
    }

    fun toggleSuspendCard(word: SavedWordEntity) {
        viewModelScope.launch {
            val next = !word.suspended
            repository.setWordSuspended(word.hanzi, next)
            _statusBanner.value = if (next) "Suspended \"${word.hanzi}\"." else "Unsuspended \"${word.hanzi}\"."
        }
    }

    fun resetCard(hanzi: String) {
        viewModelScope.launch {
            repository.resetCardProgress(hanzi)
            _tickNow.value = System.currentTimeMillis()
            _statusBanner.value = "Reset progress for \"$hanzi\"."
        }
    }

    suspend fun autoFillFromHanzi(hanzi: String): CardAutoFillResult {
        val clean = hanzi.trim()
        if (clean.isEmpty()) {
            return CardAutoFillResult("", "", 0, "", "", "", "Enter Hanzi first.")
        }
        val notes = mutableListOf<String>()
        val entry = ChineseDictionary.lookup(clean)
        val resolvedPinyin = entry?.pinyin?.takeIf { it.isNotBlank() }
            ?: ChineseDictionary.fallbackPinyin(clean)
        val hsk = entry?.hskLevel ?: 0

        var resolvedDef = entry?.primaryDefinition?.ifBlank { entry.definition }?.trim().orEmpty()
        if (resolvedDef.isNotEmpty()) {
            notes.add("Dictionary")
        } else if (sentenceTranslator != null) {
            sentenceTranslator.translateToEnglish(clean, kind = "word").onSuccess { tr ->
                resolvedDef = tr.trim()
                notes.add("Translated")
            }.onFailure {
                notes.add("Offline — meaning unavailable")
            }
        }

        val libraryBodies = try {
            repository.articles.first().take(12).map { it.body }
        } catch (_: Exception) {
            emptyList()
        }
        val example = ExampleSentenceProvider.primaryExampleFor(
            hanzi = clean,
            pinyin = resolvedPinyin,
            definition = resolvedDef,
            hskLevel = hsk,
            libraryBodies = libraryBodies
        )
        val exZh = example?.chinese.orEmpty()
        var exEn = example?.english?.trim().orEmpty()
        if (exEn.isEmpty() && exZh.isNotBlank() && sentenceTranslator != null) {
            sentenceTranslator.translateToEnglish(exZh, kind = "sentence").onSuccess { tr ->
                exEn = tr.trim()
                if (!notes.contains("Translated")) notes.add("Example translated")
            }
        }
        val status = if (notes.isEmpty()) "Auto-generated" else notes.joinToString(" · ")
        return CardAutoFillResult(
            pinyin = resolvedPinyin,
            definition = resolvedDef,
            hskLevel = hsk,
            exampleChinese = exZh,
            examplePinyin = example?.pinyin.orEmpty(),
            exampleTranslation = exEn,
            statusNote = status
        )
    }

    fun addCustomWord(
        hanzi: String,
        pinyin: String,
        definition: String,
        hskLevel: Int,
        example: String,
        examplePinyin: String = "",
        exampleTranslation: String,
        note: String,
        deckId: String
    ) {
        val clean = hanzi.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val needsAuto = pinyin.isBlank() || definition.isBlank() || example.isBlank()
            val auto = if (needsAuto) autoFillFromHanzi(clean) else null
            val finalPinyin = pinyin.trim().ifBlank { auto?.pinyin.orEmpty() }
            val finalDef = definition.trim().ifBlank { auto?.definition.orEmpty() }
            val finalHsk = if (hskLevel > 0) hskLevel else (auto?.hskLevel ?: 0)
            val finalEx = example.trim().ifBlank { auto?.exampleChinese.orEmpty() }
            val finalExPy = examplePinyin.trim().ifBlank { auto?.examplePinyin.orEmpty() }
            val finalExEn = exampleTranslation.trim().ifBlank { auto?.exampleTranslation.orEmpty() }

            repository.saveWord(
                hanzi = clean,
                pinyin = finalPinyin,
                definition = finalDef,
                hskLevel = finalHsk,
                contextSentence = finalEx,
                examplePinyin = finalExPy,
                exampleTranslation = finalExEn,
                personalNote = note,
                deckId = deckId
            )
            _statusBanner.value = "Saved \"$clean\" to flashcards."
        }
    }

    fun updateCard(
        hanzi: String,
        pinyin: String,
        definition: String,
        exampleSentence: String,
        examplePinyin: String,
        exampleTranslation: String,
        note: String,
        deckId: String
    ) {
        viewModelScope.launch {
            repository.updateCardFields(
                hanzi = hanzi,
                pinyin = pinyin,
                definition = definition,
                exampleSentence = exampleSentence,
                examplePinyin = examplePinyin,
                exampleTranslation = exampleTranslation,
                personalNote = note,
                deckId = deckId
            )
            _statusBanner.value = "Updated \"$hanzi\"."
        }
    }

    fun deleteWord(hanzi: String) {
        viewModelScope.launch {
            repository.deleteWord(hanzi)
        }
    }

    fun exportText(): String = repository.formatWordsForExport(uiState.value.allWords)
}
