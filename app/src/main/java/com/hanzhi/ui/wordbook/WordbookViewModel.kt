package com.hanzhi.ui.wordbook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hanzhi.audio.ChineseTtsManager
import com.hanzhi.data.dictionary.ChineseDictionary
import com.hanzhi.data.dictionary.ClauseDiscourseSplitter
import com.hanzhi.data.dictionary.ExampleSentenceProvider
import com.hanzhi.data.dictionary.KangxiRadicals
import com.hanzhi.data.dictionary.PinyinUtils
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.DeckCardOrder
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardAutoPlayMode
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.ReviewLogEntity
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.local.SettingsStore
import com.hanzhi.data.local.StartupSnapshotCache
import com.hanzhi.data.remote.SentenceTranslator
import com.hanzhi.data.repository.LibraryRepository
import com.hanzhi.data.repository.ReviewUndoSnapshot
import com.hanzhi.data.repository.WordbookRepository
import com.hanzhi.data.srs.AnkiQueueBuilder
import com.hanzhi.data.srs.FsrsConfig
import com.hanzhi.data.srs.FsrsRating
import com.hanzhi.data.srs.FsrsScheduler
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
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer
import java.util.Calendar

private data class SessionReviewState(
    val reviewedThisSession: Int = 0,
    val canUndo: Boolean = false,
    val isGrading: Boolean = false,
    val lastReviewedHanzi: String? = null,
    val tickNow: Long = System.currentTimeMillis(),
    val pinnedCardHanzi: String? = null,
    val pendingOverrides: Map<String, SavedWordEntity> = emptyMap(),
    val pendingLogs: List<ReviewLogEntity> = emptyList()
)

private data class LocalWordbookState(
    val activeTab: WordbookTab,
    val activeDeckId: String,
    val browseDeckId: String,
    val filter: WordFilter,
    val searchQuery: String,
    val importingHsk: Int?,
    val importingRadicals: Boolean,
    val banner: String?,
    val session: SessionReviewState
)

class WordbookViewModel(
    private val wordbookRepository: WordbookRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsStore: SettingsStore,
    private val ttsManager: ChineseTtsManager,
    private val sentenceTranslator: SentenceTranslator? = null,
    private val startupCache: StartupSnapshotCache? = null
) : ViewModel() {

    private val _activeTab = MutableStateFlow(WordbookTab.DECKS)
    private val _activeDeckId = MutableStateFlow(DeckIds.ALL)
    private val _browseDeckId = MutableStateFlow(DeckIds.ALL)
    private val _filter = MutableStateFlow(WordFilter.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _importingHsk = MutableStateFlow<Int?>(null)
    private val _importingRadicals = MutableStateFlow(false)
    private val _statusBanner = MutableStateFlow<String?>(null)
    private val _session = MutableStateFlow(SessionReviewState())
    private val undoStack = ArrayDeque<ReviewUndoSnapshot>()
    private val attemptedTranslationBackfills = mutableSetOf<String>()

    @Volatile
    private var displayedFrontHanzi: String? = null

    init {
        // Tick every 20s only while actively on the Study tab so background tabs stay quiet during swipes.
        // Never swap out a card already on screen when another learning card comes off cooldown.
        viewModelScope.launch {
            while (true) {
                delay(20_000L)
                if (_activeTab.value == WordbookTab.REVIEW && !_session.value.isGrading) {
                    val cur = _session.value
                    _session.value = cur.copy(
                        tickNow = System.currentTimeMillis(),
                        pinnedCardHanzi = cur.pinnedCardHanzi ?: displayedFrontHanzi
                    )
                }
            }
        }
    }

    private val localNavPart = combine(
        _activeTab, _activeDeckId, _browseDeckId, _filter, _searchQuery
    ) { tab, activeDeck, browseDeck, filter, query ->
        LocalWordbookState(tab, activeDeck, browseDeck, filter, query, null, false, null, SessionReviewState())
    }

    private val importingFlow = combine(_importingHsk, _importingRadicals) { hsk, rad -> hsk to rad }

    private val localState = combine(
        localNavPart,
        importingFlow,
        _statusBanner,
        _session,
        ChineseDictionary.readyVersion
    ) { nav, importing, banner, session, _ ->
        nav.copy(
            importingHsk = importing.first,
            importingRadicals = importing.second,
            banner = banner,
            session = session
        )
    }

    val uiState: StateFlow<WordbookUiState> = combine(
        wordbookRepository.savedWords,
        wordbookRepository.decks,
        wordbookRepository.recentReviewLogs,
        settingsStore.settings,
        localState
    ) { dbWords, decks, dbLogs, settings, local ->
        val session = local.session
        val now = session.tickNow.takeIf { it > 0L } ?: System.currentTimeMillis()
        val startOfToday = startOfTodayMillis()

        // Merge any in-flight optimistic FSRS grade atomically so the queue never flashes an intermediate card
        val words = if (session.pendingOverrides.isEmpty()) {
            dbWords
        } else {
            dbWords.map { w ->
                val override = session.pendingOverrides[w.hanzi]
                if (override != null && w.lastReviewedAt < override.lastReviewedAt) override else w
            }
        }
        val logs = if (session.pendingLogs.isEmpty()) {
            dbLogs
        } else {
            val missingPending = session.pendingLogs.filter { pl ->
                dbLogs.none { dl -> dl.hanzi == pl.hanzi && dl.reviewedAt == pl.reviewedAt }
            }
            if (missingPending.isEmpty()) dbLogs else dbLogs + missingPending
        }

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

        val learnAheadCutoff = now + AnkiQueueBuilder.LEARN_AHEAD_MS
        val deckSummaries = effectiveDecks.map { deck ->
            val allDeckWords = wordsByDeck[deck.id].orEmpty()
            val activeDeckWords = allDeckWords.filter { !it.suspended && it.buriedUntil <= now }
            val newCount = activeDeckWords.count { AnkiQueueBuilder.isNew(it) }
            val learnCount = activeDeckWords.count { AnkiQueueBuilder.isLearning(it) && it.nextReviewAt <= learnAheadCutoff }
            val dueRevCount = activeDeckWords.count { AnkiQueueBuilder.isReview(it) && it.nextReviewAt <= now }
            val matureCount = allDeckWords.count { it.isMature }
            DeckSummary(
                deck = deck,
                totalCount = allDeckWords.size,
                newCount = newCount,
                learningCount = learnCount,
                dueReviewCount = dueRevCount,
                masteredCount = matureCount,
                studiedNewToday = newTodayByDeck[deck.id] ?: 0,
                studiedReviewToday = reviewTodayByDeck[deck.id] ?: 0
            )
        }

        val deckSummaryById = deckSummaries.associateBy { it.deck.id }
        val deckIdSet = effectiveDecks.map { it.id }.toSet()
        val hskAvailableCounts = ChineseDictionary.hskCounts()
        val hskPacks = (1..7).map { level ->
            val deckId = DeckIds.hsk(level)
            val dWords = wordsByDeck[deckId].orEmpty()
            val summary = deckSummaryById[deckId]
            HskPackStatus(
                level = level,
                availableCount = hskAvailableCounts[level] ?: 0,
                isInstalled = deckIdSet.contains(deckId),
                addedCount = dWords.size,
                dueCount = summary?.totalDueNow ?: dWords.count {
                    !it.suspended && it.buriedUntil <= now &&
                        (it.nextReviewAt <= now || (AnkiQueueBuilder.isLearning(it) && it.nextReviewAt <= learnAheadCutoff))
                },
                masteredCount = dWords.count { it.isMature }
            )
        }
        val radicalWords = wordsByDeck[DeckIds.RADICALS].orEmpty()
        val radicalsSummary = deckSummaryById[DeckIds.RADICALS]
        val radicalsPack = RadicalsPackStatus(
            availableCount = KangxiRadicals.all.size,
            isInstalled = deckIdSet.contains(DeckIds.RADICALS),
            addedCount = radicalWords.size,
            dueCount = radicalsSummary?.totalDueNow ?: radicalWords.count {
                !it.suspended && it.buriedUntil <= now &&
                    (it.nextReviewAt <= now || (AnkiQueueBuilder.isLearning(it) && it.nextReviewAt <= learnAheadCutoff))
            },
            masteredCount = radicalWords.count { it.isMature }
        )

        val includedDecks = effectiveDecks.filter { it.includeInOverallReview }
        val includedDeckIds = includedDecks.map { it.id }.toSet()
        val deckById = effectiveDecks.associateBy { it.id }
        val freqProvider: (String) -> Int = { hanzi ->
            ChineseDictionary.lookup(hanzi)?.frequencyTier?.takeIf { it in 1..3 } ?: 99
        }

        // Anki-style parent caps for Study All: combined daily limits across included sub-decks
        // without ever overwriting individual sub-deck settings.
        val includedNewDoneToday = includedDecks.sumOf { newTodayByDeck[it.id] ?: 0 }
        val includedReviewDoneToday = includedDecks.sumOf { reviewTodayByDeck[it.id] ?: 0 }
        val parentNewRemaining = (settings.flashcardNewCardsPerDay - includedNewDoneToday).coerceAtLeast(0)
        val parentReviewRemaining = (settings.flashcardMaxReviewsPerDay - includedReviewDoneToday).coerceAtLeast(0)

        val includedSummaries = deckSummaries.filter { it.deck.includeInOverallReview }
        val studyAllNewDue = includedSummaries.sumOf { it.newDueToday }.coerceAtMost(parentNewRemaining)
        val studyAllLearnDue = includedSummaries.sumOf { it.learningCount }
        val studyAllReviewDue = includedSummaries.sumOf { it.reviewDueToday }.coerceAtMost(parentReviewRemaining)

        // Build Anki-faithful Recognition study queue with 20-minute Learn-Ahead rotation
        val scopedWords = if (local.activeDeckId == DeckIds.ALL) {
            words.filter { it.deckId in includedDeckIds || it.deckId !in deckIdSet }
        } else {
            wordsByDeck[local.activeDeckId].orEmpty()
        }.filter { !it.suspended && it.buriedUntil <= now }

        val activeDeckEntity = deckById[local.activeDeckId]
        val activeDeckName = when {
            local.activeDeckId == DeckIds.ALL -> "All Decks"
            activeDeckEntity != null -> activeDeckEntity.name
            else -> "Reading & Saved"
        }

        val queueResult = if (local.activeDeckId == DeckIds.ALL) {
            val specs = ArrayList<AnkiQueueBuilder.DeckQueueSpec>(includedDecks.size + 1)
            for (deck in includedDecks) {
                val deckActiveWords = wordsByDeck[deck.id].orEmpty().filter { !it.suspended && it.buriedUntil <= now }
                val newDoneForDeck = newTodayByDeck[deck.id] ?: 0
                val reviewDoneForDeck = reviewTodayByDeck[deck.id] ?: 0
                specs.add(
                    AnkiQueueBuilder.DeckQueueSpec(
                        words = deckActiveWords,
                        newRemaining = (deck.newCardsPerDay - newDoneForDeck).coerceAtLeast(0),
                        reviewRemaining = (deck.maxReviewsPerDay - reviewDoneForDeck).coerceAtLeast(0),
                        cardOrder = deck.resolvedCardOrder,
                        shuffleSeed = dailyDeckSeed(deck.id, startOfToday, deck.shuffleNonce)
                    )
                )
            }
            val orphanWords = words.filter { it.deckId !in deckIdSet && !it.suspended && it.buriedUntil <= now }
            if (orphanWords.isNotEmpty()) {
                specs.add(
                    AnkiQueueBuilder.DeckQueueSpec(
                        words = orphanWords,
                        newRemaining = settings.flashcardNewCardsPerDay,
                        reviewRemaining = settings.flashcardMaxReviewsPerDay,
                        cardOrder = DeckCardOrder.SEQUENTIAL,
                        shuffleSeed = dailyDeckSeed("orphan", startOfToday, 0)
                    )
                )
            }
            AnkiQueueBuilder.buildMultiDeck(
                deckSpecs = specs,
                now = now,
                lastReviewedHanzi = session.lastReviewedHanzi,
                frequencyTierProvider = freqProvider,
                parentNewRemaining = parentNewRemaining,
                parentReviewRemaining = parentReviewRemaining
            )
        } else {
            val reviewLimit = activeDeckEntity?.maxReviewsPerDay ?: settings.flashcardMaxReviewsPerDay
            val reviewDone = reviewTodayByDeck[local.activeDeckId] ?: 0
            val newLimit = activeDeckEntity?.newCardsPerDay ?: settings.flashcardNewCardsPerDay
            val newDone = newTodayByDeck[local.activeDeckId] ?: 0
            val deckOrder = activeDeckEntity?.resolvedCardOrder ?: DeckCardOrder.SEQUENTIAL
            val deckSeed = dailyDeckSeed(local.activeDeckId, startOfToday, activeDeckEntity?.shuffleNonce ?: 0)
            AnkiQueueBuilder.build(
                scopedWords = scopedWords,
                now = now,
                newRemaining = (newLimit - newDone).coerceAtLeast(0),
                reviewRemaining = (reviewLimit - reviewDone).coerceAtLeast(0),
                lastReviewedHanzi = session.lastReviewedHanzi,
                cardOrder = deckOrder,
                shuffleSeed = deckSeed,
                frequencyTierProvider = freqProvider
            )
        }
        val rawQueue = queueResult.queue
        val pinnedHanzi = if (local.activeTab == WordbookTab.REVIEW) session.pinnedCardHanzi else null
        val queue = if (pinnedHanzi != null && rawQueue.firstOrNull()?.hanzi != pinnedHanzi) {
            val pinnedInQueue = rawQueue.firstOrNull { it.hanzi == pinnedHanzi }
            val pinnedInScope = pinnedInQueue ?: scopedWords.firstOrNull { it.hanzi == pinnedHanzi }
            if (pinnedInScope != null) {
                listOf(pinnedInScope) + rawQueue.filterNot { it.hanzi == pinnedHanzi }
            } else {
                rawQueue
            }
        } else {
            rawQueue
        }
        val waitMinutes = queueResult.nextWaitMinutes

        val frontCard = queue.firstOrNull()
        if (local.activeTab == WordbookTab.REVIEW) {
            displayedFrontHanzi = frontCard?.hanzi
        }
        val previews = if (frontCard != null) {
            val cardDeck = deckById[frontCard.deckId]
            val cardFsrsConfig = if (cardDeck != null) {
                FsrsConfig.fromDeck(cardDeck)
            } else {
                FsrsConfig.fromSettings(settings)
            }
            FsrsScheduler.previewAll(frontCard, cardFsrsConfig, now)
        } else {
            emptyMap()
        }

        val trimmed = local.searchQuery.trim().lowercase()
        val pinyinQuery = PinyinUtils.stripTones(trimmed).replace('v', 'u')
        val filtered = words.filter { word ->
            val matchesDeck = local.browseDeckId == DeckIds.ALL || word.deckId == local.browseDeckId
            val matchesFilter = when (local.filter) {
                WordFilter.ALL -> true
                WordFilter.DUE -> !word.suspended && word.buriedUntil <= now && word.nextReviewAt <= now
                WordFilter.NEW -> AnkiQueueBuilder.isNew(word)
                WordFilter.LEARNING -> AnkiQueueBuilder.isLearning(word) ||
                    (AnkiQueueBuilder.isReview(word) && word.fsrsScheduledDays < 21)
                WordFilter.MATURE -> word.isMature
                WordFilter.SUSPENDED -> word.suspended
            }
            val matchesQuery = trimmed.isEmpty() ||
                word.hanzi.contains(trimmed) ||
                Normalizer.normalize(word.hanzi, Normalizer.Form.NFKC).contains(trimmed) ||
                word.pinyin.lowercase().contains(trimmed) ||
                word.pinyinPlain.replace('v', 'u').contains(pinyinQuery) ||
                word.definition.lowercase().contains(trimmed) ||
                word.contextSentence.contains(trimmed) ||
                word.personalNote.lowercase().contains(trimmed)
            matchesDeck && matchesFilter && matchesQuery
        }

        val forecastWords = words.filter { it.deckId in includedDeckIds || it.deckId !in deckIdSet }
        val stats = buildStudyStats(forecastWords, logs, logsToday.size, startOfToday)
        startupCache?.saveWordbookSnapshot(
            decks = deckSummaries,
            hskPacks = hskPacks,
            radicalsPack = radicalsPack,
            stats = stats,
            studyQueue = queue,
            queueNewCount = queueResult.newCount,
            queueLearnCount = queueResult.learnCount,
            queueReviewCount = queueResult.reviewCount
        )

        WordbookUiState(
            activeTab = local.activeTab,
            activeDeckId = local.activeDeckId,
            activeDeckName = activeDeckName,
            browseDeckId = local.browseDeckId,
            filter = local.filter,
            searchQuery = local.searchQuery,
            decks = deckSummaries,
            hskPacks = hskPacks,
            radicalsPack = radicalsPack,
            allWords = words,
            filteredWords = filtered,
            studyQueue = queue,
            nextLearningWaitMinutes = waitMinutes,
            queueNewCount = queueResult.newCount,
            queueLearnCount = queueResult.learnCount,
            queueReviewCount = queueResult.reviewCount,
            studyAllNewDue = studyAllNewDue,
            studyAllLearnDue = studyAllLearnDue,
            studyAllReviewDue = studyAllReviewDue,
            currentCardPreviews = previews,
            canUndo = session.canUndo,
            isGrading = session.isGrading,
            reviewedThisSession = session.reviewedThisSession,
            stats = stats,
            settings = settings,
            isImportingHskLevel = local.importingHsk,
            isImportingRadicals = local.importingRadicals,
            statusBanner = local.banner
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = run {
            val cachedSettings = settingsStore.current
            val snap = startupCache?.loadWordbookSnapshot()
            if (snap != null) {
                WordbookUiState(
                    decks = snap.decks,
                    hskPacks = snap.hskPacks,
                    radicalsPack = snap.radicalsPack,
                    studyQueue = snap.studyQueuePreview,
                    queueNewCount = snap.queueNewCount,
                    queueLearnCount = snap.queueLearnCount,
                    queueReviewCount = snap.queueReviewCount,
                    studyAllNewDue = snap.queueNewCount,
                    studyAllLearnDue = snap.queueLearnCount,
                    studyAllReviewDue = snap.queueReviewCount,
                    stats = snap.stats,
                    settings = cachedSettings
                )
            } else {
                WordbookUiState(settings = cachedSettings)
            }
        }
    )

    private fun startOfTodayMillis(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun dailyDeckSeed(deckId: String, startOfToday: Long, shuffleNonce: Int): Long {
        val dayIndex = startOfToday / 86_400_000L
        return (deckId.hashCode().toLong() shl 24) xor (dayIndex * 31L) xor (shuffleNonce.toLong() * 0x4F1BBCDCBFA53E0BL)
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
                activeWords.count { it.nextReviewAt in dayStart until dayEnd && !AnkiQueueBuilder.isNew(it) }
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
        if (tab != _activeTab.value && tab != WordbookTab.REVIEW) {
            displayedFrontHanzi = null
            if (_session.value.pinnedCardHanzi != null) {
                _session.value = _session.value.copy(pinnedCardHanzi = null)
            }
        }
        _activeTab.value = tab
    }

    fun pinActiveCard(hanzi: String) {
        val cur = _session.value
        if (cur.pinnedCardHanzi != hanzi) {
            displayedFrontHanzi = hanzi
            _session.value = cur.copy(pinnedCardHanzi = hanzi)
        }
    }

    fun studyDeck(deckId: String) {
        _activeDeckId.value = deckId
        _activeTab.value = WordbookTab.REVIEW
        displayedFrontHanzi = null
        _session.value = _session.value.copy(
            tickNow = System.currentTimeMillis(),
            pinnedCardHanzi = null
        )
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

    fun speak(text: String, pinyin: String? = null) {
        ttsManager.speakWord(text, pinyin)
    }

    fun addHskDeck(level: Int) {
        if (_importingHsk.value != null || _importingRadicals.value) return
        viewModelScope.launch {
            _importingHsk.value = level
            try {
                val label = if (level == 7) "HSK 7–9" else "HSK $level"
                val count = wordbookRepository.addHskDeck(level, settingsStore.current.flashcardNewCardsPerDay)
                _statusBanner.value = "Added $label deck ($count words with examples)."
            } finally {
                _importingHsk.value = null
            }
        }
    }

    fun removeHskDeck(level: Int, deleteAllCards: Boolean = false) {
        viewModelScope.launch {
            wordbookRepository.removeHskDeck(level, deleteAllCards)
            if (_activeDeckId.value == DeckIds.hsk(level)) {
                _activeDeckId.value = DeckIds.ALL
            }
            val label = if (level == 7) "HSK 7–9" else "HSK $level"
            _statusBanner.value = "Removed $label deck."
        }
    }

    fun addRadicalsDeck() {
        if (_importingRadicals.value || _importingHsk.value != null) return
        viewModelScope.launch {
            _importingRadicals.value = true
            try {
                val count = wordbookRepository.addRadicalsDeck(settingsStore.current.flashcardNewCardsPerDay)
                _statusBanner.value = "Added Kangxi Radicals deck ($count radicals)."
            } finally {
                _importingRadicals.value = false
            }
        }
    }

    fun removeRadicalsDeck(deleteAllCards: Boolean = false) {
        viewModelScope.launch {
            wordbookRepository.removeRadicalsDeck(deleteAllCards)
            if (_activeDeckId.value == DeckIds.RADICALS) {
                _activeDeckId.value = DeckIds.ALL
            }
            _statusBanner.value = "Removed Kangxi Radicals deck."
        }
    }

    fun createCustomDeck(name: String, description: String) {
        viewModelScope.launch {
            wordbookRepository.createCustomDeck(name, description, settingsStore.current.flashcardNewCardsPerDay)
            _statusBanner.value = "Created deck \"$name\"."
        }
    }

    fun deleteCustomDeck(deckId: String) {
        viewModelScope.launch {
            wordbookRepository.deleteCustomDeck(deckId)
            if (_activeDeckId.value == deckId) _activeDeckId.value = DeckIds.ALL
        }
    }

    fun updateDeckAndFsrsOptions(
        deckId: String?,
        newPerDay: Int,
        maxReviews: Int,
        desiredRetention: Float,
        autoPlayMode: FlashcardAutoPlayMode,
        hideHanziBeforeReveal: Boolean = settingsStore.current.flashcardHideHanziBeforeReveal,
        includeInOverallReview: Boolean = true,
        cardOrder: DeckCardOrder = DeckCardOrder.SEQUENTIAL,
        reshuffleNow: Boolean = false,
        learningStepsMinutes: String = FsrsConfig.DEFAULT_LEARNING_STEPS,
        relearningStepsMinutes: String = FsrsConfig.DEFAULT_RELEARNING_STEPS,
        maxIntervalDays: Int = FsrsConfig.DEFAULT_MAX_INTERVAL_DAYS,
        enableFuzz: Boolean = true,
        leechThreshold: Int = FsrsConfig.DEFAULT_LEECH_THRESHOLD
    ) {
        val safeNew = newPerDay.coerceIn(0, 999)
        val safeReviews = maxReviews.coerceIn(0, 9999)
        val safeRetention = desiredRetention.coerceIn(0.75f, 0.97f)
        val safeLearning = FsrsConfig.normalizeStepsText(learningStepsMinutes, FsrsConfig.DEFAULT_LEARNING_STEPS)
        val safeRelearning = FsrsConfig.normalizeStepsText(relearningStepsMinutes, FsrsConfig.DEFAULT_RELEARNING_STEPS)
        val safeMaxInterval = maxIntervalDays.coerceIn(7, FsrsConfig.DEFAULT_MAX_INTERVAL_DAYS)
        val safeLeech = leechThreshold.coerceIn(0, 99)

        settingsStore.updateFlashcardAutoPlayMode(autoPlayMode)
        settingsStore.updateFlashcardHideHanziBeforeReveal(hideHanziBeforeReveal)
        viewModelScope.launch {
            if (deckId == null || deckId == DeckIds.ALL) {
                // Anki-style parent caps: Study All stores its own combined daily caps & defaults
                // without overwriting individual sub-deck configurations.
                settingsStore.updateFlashcardNewCardsPerDay(safeNew)
                settingsStore.updateFlashcardMaxReviewsPerDay(safeReviews)
                settingsStore.updateFsrsDesiredRetention(safeRetention)
                settingsStore.updateFsrsAdvancedDefaults(
                    learningSteps = safeLearning,
                    relearningSteps = safeRelearning,
                    maxIntervalDays = safeMaxInterval,
                    enableFuzz = enableFuzz,
                    leechThreshold = safeLeech
                )
            } else {
                wordbookRepository.updateDeckOptions(
                    deckId = deckId,
                    newCardsPerDay = safeNew,
                    maxReviewsPerDay = safeReviews,
                    desiredRetention = safeRetention,
                    includeInOverallReview = includeInOverallReview,
                    cardOrder = cardOrder,
                    reshuffleNow = reshuffleNow,
                    learningStepsMinutes = safeLearning,
                    relearningStepsMinutes = safeRelearning,
                    maxIntervalDays = safeMaxInterval,
                    enableFuzz = enableFuzz,
                    leechThreshold = safeLeech
                )
            }
            val shouldKeepCurrentCard = !reshuffleNow && _activeTab.value == WordbookTab.REVIEW
            _session.value = _session.value.copy(
                tickNow = System.currentTimeMillis(),
                pinnedCardHanzi = if (shouldKeepCurrentCard) {
                    _session.value.pinnedCardHanzi ?: displayedFrontHanzi
                } else {
                    displayedFrontHanzi = null
                    null
                }
            )
        }
    }

    /**
     * Backfills a concise trimmed clause + English translation for existing saved cards
     * that captured a raw web-novel sentence with no English translation yet.
     */
    fun ensureExampleTranslationForCard(word: SavedWordEntity) {
        val translator = sentenceTranslator ?: return
        if (word.deckId == DeckIds.RADICALS) return
        val rawSentence = word.contextSentence.trim()
        if (rawSentence.isEmpty() || word.exampleTranslation.isNotBlank()) return
        if (!attemptedTranslationBackfills.add(word.hanzi)) return

        viewModelScope.launch {
            val trimmed = if (rawSentence.length > 42 && rawSentence.contains(word.hanzi)) {
                ClauseDiscourseSplitter.extractConciseExampleClause(rawSentence, targetToken = word.hanzi)
            } else {
                rawSentence
            }
            val updatedPinyin = if (trimmed != rawSentence || word.examplePinyin.isBlank()) {
                ExampleSentenceProvider.buildSentencePinyin(trimmed)
            } else {
                word.examplePinyin
            }
            translator.translateToEnglish(trimmed, kind = "sentence").onSuccess { english ->
                val cleanEnglish = english.trim()
                if (cleanEnglish.isNotEmpty()) {
                    wordbookRepository.updateCardExampleTranslation(
                        hanzi = word.hanzi,
                        trimmedSentence = trimmed,
                        examplePinyin = updatedPinyin,
                        translation = cleanEnglish
                    )
                }
            }
        }
    }

    fun gradeCardFsrs(word: SavedWordEntity, rating: FsrsRating) {
        val currentSession = _session.value
        if (currentSession.isGrading) return

        val now = System.currentTimeMillis()
        val activeDeck = uiState.value.decks.firstOrNull { it.deck.id == word.deckId }?.deck
        val fsrsConfig = if (activeDeck != null) {
            FsrsConfig.fromDeck(activeDeck)
        } else {
            FsrsConfig.fromSettings(settingsStore.current)
        }
        val schedule = FsrsScheduler.schedule(word, rating, fsrsConfig, now, applyFuzz = true)
        val optimisticCard = FsrsScheduler.applySchedule(word, schedule, now)
        val optimisticLog = ReviewLogEntity(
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

        // Single atomic transition: updates card schedule + session counter + lastReviewedHanzi together
        displayedFrontHanzi = null
        _session.value = currentSession.copy(
            reviewedThisSession = currentSession.reviewedThisSession + 1,
            lastReviewedHanzi = word.hanzi,
            pinnedCardHanzi = null,
            tickNow = now,
            isGrading = true,
            pendingOverrides = currentSession.pendingOverrides + (word.hanzi to optimisticCard),
            pendingLogs = currentSession.pendingLogs + optimisticLog
        )

        viewModelScope.launch {
            var writeSucceeded = false
            try {
                val snapshot = wordbookRepository.gradeFlashcardFsrs(word, rating, fsrsConfig, now)
                writeSucceeded = true
                undoStack.addLast(snapshot)
                if (undoStack.size > 20) undoStack.removeFirst()
                if (snapshot.triggeredLeech) {
                    _statusBanner.value = "Suspended \"${word.hanzi}\" (reached leech limit)."
                }
            } catch (err: Throwable) {
                // Roll back optimistic state if the database write failed
                val latest = _session.value
                _session.value = latest.copy(
                    isGrading = false,
                    reviewedThisSession = (latest.reviewedThisSession - 1).coerceAtLeast(0),
                    pendingOverrides = if (latest.pendingOverrides[word.hanzi]?.lastReviewedAt == now) {
                        latest.pendingOverrides - word.hanzi
                    } else {
                        latest.pendingOverrides
                    },
                    pendingLogs = latest.pendingLogs.filterNot { it.hanzi == word.hanzi && it.reviewedAt == now }
                )
                throw err
            }

            if (writeSucceeded) {
                // Release grading lock right away so rapid reviews feel instantaneous,
                // while keeping the optimistic override/log until Room's Flow delivers the committed row
                // so the queue can never briefly flash a stale pre-grade card.
                _session.value = _session.value.copy(
                    canUndo = undoStack.isNotEmpty(),
                    isGrading = false
                )
                withTimeoutOrNull(3_000L) {
                    wordbookRepository.savedWords.first { dbWords ->
                        val committed = dbWords.firstOrNull { it.hanzi == word.hanzi }
                        committed == null || committed.lastReviewedAt >= now
                    }
                    wordbookRepository.recentReviewLogs.first { dbLogs ->
                        dbLogs.any { it.hanzi == word.hanzi && it.reviewedAt == now }
                    }
                }
                val latest = _session.value
                val remainingOverrides = if (latest.pendingOverrides[word.hanzi]?.lastReviewedAt == now) {
                    latest.pendingOverrides - word.hanzi
                } else {
                    latest.pendingOverrides
                }
                val remainingLogs = latest.pendingLogs.filterNot { it.hanzi == word.hanzi && it.reviewedAt == now }
                if (remainingOverrides !== latest.pendingOverrides || remainingLogs.size != latest.pendingLogs.size) {
                    _session.value = latest.copy(
                        pendingOverrides = remainingOverrides,
                        pendingLogs = remainingLogs
                    )
                }
            }
        }
    }

    fun undoLastReview() {
        val last = undoStack.removeLastOrNull() ?: return
        val cur = _session.value
        displayedFrontHanzi = null
        _session.value = cur.copy(
            canUndo = undoStack.isNotEmpty(),
            lastReviewedHanzi = null,
            pinnedCardHanzi = null,
            reviewedThisSession = (cur.reviewedThisSession - 1).coerceAtLeast(0),
            tickNow = System.currentTimeMillis(),
            pendingOverrides = cur.pendingOverrides - last.previousCard.hanzi,
            pendingLogs = cur.pendingLogs.filterNot { it.hanzi == last.previousCard.hanzi }
        )
        viewModelScope.launch {
            wordbookRepository.undoReview(last)
            _statusBanner.value = "Undid review for ${last.previousCard.hanzi}."
        }
    }

    fun buryCard(hanzi: String) {
        viewModelScope.launch {
            wordbookRepository.buryWordForToday(hanzi)
            val cur = _session.value
            if (cur.pinnedCardHanzi == hanzi) displayedFrontHanzi = null
            _session.value = cur.copy(
                tickNow = System.currentTimeMillis(),
                pinnedCardHanzi = if (cur.pinnedCardHanzi == hanzi) null else cur.pinnedCardHanzi,
                pendingOverrides = cur.pendingOverrides - hanzi
            )
            _statusBanner.value = "Buried \"$hanzi\" until tomorrow."
        }
    }

    fun toggleSuspendCard(word: SavedWordEntity) {
        viewModelScope.launch {
            val next = !word.suspended
            wordbookRepository.setWordSuspended(word.hanzi, next)
            if (next && _session.value.pinnedCardHanzi == word.hanzi) {
                displayedFrontHanzi = null
                _session.value = _session.value.copy(pinnedCardHanzi = null)
            }
            _statusBanner.value = if (next) "Suspended \"${word.hanzi}\"." else "Unsuspended \"${word.hanzi}\"."
        }
    }

    fun resetCard(hanzi: String) {
        viewModelScope.launch {
            wordbookRepository.resetCardProgress(hanzi)
            val cur = _session.value
            if (cur.pinnedCardHanzi == hanzi) displayedFrontHanzi = null
            _session.value = cur.copy(
                tickNow = System.currentTimeMillis(),
                pinnedCardHanzi = if (cur.pinnedCardHanzi == hanzi) null else cur.pinnedCardHanzi,
                pendingOverrides = cur.pendingOverrides - hanzi
            )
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
            libraryRepository.getRecentArticleBodies()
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

            wordbookRepository.saveWord(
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
            wordbookRepository.updateCardFields(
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
            wordbookRepository.deleteWord(hanzi)
            if (_session.value.pinnedCardHanzi == hanzi) {
                displayedFrontHanzi = null
                _session.value = _session.value.copy(pinnedCardHanzi = null)
            }
        }
    }

    fun exportText(): String = wordbookRepository.formatWordsForExport(uiState.value.allWords)
}
