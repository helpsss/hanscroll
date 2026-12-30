package com.hanzhi.ui.dictionary

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hanzhi.ai.AiExplainMode
import com.hanzhi.ai.AiExplainRequest
import com.hanzhi.ai.AiExplainState
import com.hanzhi.ai.HanzhiAiService
import com.hanzhi.audio.ChineseTtsManager
import com.hanzhi.data.dictionary.ChineseDictionary
import com.hanzhi.data.dictionary.ClauseDiscourseSplitter
import com.hanzhi.data.dictionary.DictionaryEntry
import com.hanzhi.data.dictionary.ExampleSentence
import com.hanzhi.data.dictionary.ExampleSentenceProvider
import com.hanzhi.data.dictionary.PinyinUtils
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.remote.SentenceTranslator
import com.hanzhi.data.repository.LibraryRepository
import com.hanzhi.data.repository.WordbookRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class DictionaryCharacterTile(
    val char: String,
    val pinyin: String,
    val shortGloss: String,
    val hskLevel: Int
)

@Immutable
data class DictionaryUiState(
    val query: String = "",
    val selectedHsk: Int? = null,
    val results: List<DictionaryEntry> = emptyList(),
    val savedHanziSet: Set<String> = emptySet(),
    val savedDeckByHanzi: Map<String, String> = emptyMap(),
    val decks: List<FlashcardDeckEntity> = emptyList(),
    val editableDecks: List<FlashcardDeckEntity> = emptyList(),
    val totalLexiconSize: Int = 0,
    val isDictionaryLoaded: Boolean = false,
    val selectedEntry: DictionaryEntry? = null,
    val selectedExamples: List<ExampleSentence> = emptyList(),
    val selectedBreakdown: String = "",
    val selectedCharTiles: List<DictionaryCharacterTile> = emptyList(),
    val parentEntryHanzi: String? = null,
    val translatingSentence: String? = null,
    val translatedSentences: Map<String, String> = emptyMap(),
    val aiExplainMode: AiExplainMode? = null,
    val aiExplainState: AiExplainState = AiExplainState.Idle,
    val feedbackBanner: String? = null
) {
    val canPopDetailHistory: Boolean get() = parentEntryHanzi != null
}

private data class DictSelectionState(
    val entry: DictionaryEntry? = null,
    val historyStack: List<DictionaryEntry> = emptyList(),
    val examples: List<ExampleSentence> = emptyList(),
    val breakdown: String = "",
    val charTiles: List<DictionaryCharacterTile> = emptyList(),
    val translating: String? = null,
    val translations: Map<String, String> = emptyMap(),
    val aiMode: AiExplainMode? = null,
    val aiState: AiExplainState = AiExplainState.Idle,
    val feedback: String? = null
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class DictionaryViewModel(
    private val wordbookRepository: WordbookRepository,
    private val libraryRepository: LibraryRepository,
    private val ttsManager: ChineseTtsManager,
    private val sentenceTranslator: SentenceTranslator,
    private val aiService: HanzhiAiService
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _selectedHsk = MutableStateFlow<Int?>(null)
    private val _selection = MutableStateFlow(DictSelectionState())
    private var cachedLibraryBodies: List<String> = emptyList()
    private var aiExplainJob: Job? = null

    private val searchResultsFlow = combine(
        _query.debounce(90L),
        _selectedHsk,
        ChineseDictionary.readyVersion
    ) { q, hsk, _ ->
        q to hsk
    }.mapLatest { (q, hsk) ->
        Triple(q, hsk, ChineseDictionary.search(q, hsk))
    }.flowOn(Dispatchers.Default)

    private val savedDeckByHanziFlow = wordbookRepository.savedWords
        .map { list -> list.associate { it.hanzi to it.deckId } }
        .flowOn(Dispatchers.Default)

    val uiState: StateFlow<DictionaryUiState> = combine(
        searchResultsFlow,
        savedDeckByHanziFlow,
        wordbookRepository.decks,
        _selection
    ) { (query, hsk, results), savedDeckMap, decks, sel ->
        val defaultSavedDeck = FlashcardDeckEntity(
            id = DeckIds.SAVED,
            name = "Reading & Saved",
            description = "Saved vocabulary"
        )
        val effectiveDecks = decks.ifEmpty { listOf(defaultSavedDeck) }
        val editableDecks = effectiveDecks.filter { it.isEditableDeck }.ifEmpty { listOf(defaultSavedDeck) }
        DictionaryUiState(
            query = query,
            selectedHsk = hsk,
            results = results,
            savedHanziSet = savedDeckMap.keys,
            savedDeckByHanzi = savedDeckMap,
            decks = effectiveDecks,
            editableDecks = editableDecks,
            totalLexiconSize = ChineseDictionary.totalEntryCount,
            isDictionaryLoaded = ChineseDictionary.isDictionaryLoaded,
            selectedEntry = sel.entry,
            selectedExamples = sel.examples,
            selectedBreakdown = sel.breakdown,
            selectedCharTiles = sel.charTiles,
            parentEntryHanzi = sel.historyStack.lastOrNull()?.hanzi,
            translatingSentence = sel.translating,
            translatedSentences = sel.translations,
            aiExplainMode = sel.aiMode,
            aiExplainState = sel.aiState,
            feedbackBanner = sel.feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = DictionaryUiState(
            totalLexiconSize = ChineseDictionary.totalEntryCount,
            isDictionaryLoaded = ChineseDictionary.isDictionaryLoaded
        )
    )

    fun updateQuery(value: String) {
        _query.value = value
    }

    fun selectHsk(level: Int?) {
        _selectedHsk.value = if (_selectedHsk.value == level) null else level
    }

    fun speak(text: String, pinyin: String? = null) {
        ttsManager.speakWord(text, pinyin)
    }

    fun openEntryDetail(entry: DictionaryEntry) {
        loadDetailEntry(entry = entry, historyStack = emptyList())
    }

    fun inspectCharacterFromDetail(char: String) {
        val clean = char.trim()
        if (clean.isEmpty()) return
        val current = _selection.value.entry
        if (current?.hanzi == clean) return
        val nextHistory = if (current != null) {
            _selection.value.historyStack + current
        } else {
            _selection.value.historyStack
        }
        val singleEntry = ChineseDictionary.lookup(clean)
            ?: ChineseDictionary.lookupBase(clean)
            ?: DictionaryEntry(
                hanzi = clean,
                pinyin = ChineseDictionary.fallbackPinyin(clean),
                definition = "No dictionary definition available.",
                hskLevel = 0
            )
        loadDetailEntry(entry = singleEntry, historyStack = nextHistory)
    }

    fun popDetailHistory() {
        val stack = _selection.value.historyStack
        if (stack.isEmpty()) {
            closeEntryDetail()
            return
        }
        val previous = stack.last()
        val remaining = stack.dropLast(1)
        loadDetailEntry(entry = previous, historyStack = remaining)
    }

    private fun loadDetailEntry(entry: DictionaryEntry, historyStack: List<DictionaryEntry>) {
        aiExplainJob?.cancel()
        viewModelScope.launch {
            if (cachedLibraryBodies.isEmpty()) {
                cachedLibraryBodies = libraryRepository.getRecentArticleBodies()
            }
            val examples = ExampleSentenceProvider.examplesFor(entry, cachedLibraryBodies, maxResults = 3)
            val breakdown = ChineseDictionary.characterBreakdown(entry.hanzi)
            val charTiles = buildCharacterTiles(entry.hanzi)
            _selection.value = _selection.value.copy(
                entry = entry,
                historyStack = historyStack,
                examples = examples,
                breakdown = breakdown,
                charTiles = charTiles,
                translating = null,
                aiMode = null,
                aiState = AiExplainState.Idle
            )
        }
    }

    private fun buildCharacterTiles(hanzi: String): List<DictionaryCharacterTile> {
        val cjkChars = hanzi.filter { PinyinUtils.isCjkChar(it) }
        if (cjkChars.length < 2) return emptyList()
        return cjkChars.map { ch ->
            val key = ch.toString()
            val entry = ChineseDictionary.lookupBase(key)
                ?.let { ChineseDictionary.resolveContextualReading(key, hanzi, it) }
            val py = entry?.pinyin?.takeIf { it.isNotBlank() } ?: ChineseDictionary.fallbackPinyin(key)
            val primary = entry?.primaryDefinition?.takeIf { it.isNotBlank() }
                ?: entry?.definition?.takeIf { it.isNotBlank() }
                ?: "—"
            val shortGloss = primary
                .substringBefore(';')
                .substringBefore('(')
                .trim()
                .ifBlank { primary.take(18) }
            DictionaryCharacterTile(
                char = key,
                pinyin = py,
                shortGloss = shortGloss,
                hskLevel = entry?.hskLevel ?: 0
            )
        }
    }

    fun closeEntryDetail() {
        aiExplainJob?.cancel()
        _selection.value = _selection.value.copy(
            entry = null,
            historyStack = emptyList(),
            charTiles = emptyList(),
            aiMode = null,
            aiState = AiExplainState.Idle
        )
    }

    fun explainSelectedEntry(mode: AiExplainMode, forceRefresh: Boolean = false) {
        val sel = _selection.value
        val entry = sel.entry ?: return
        val exampleSentence = sel.examples.firstOrNull()?.chinese.orEmpty()
        val request = AiExplainRequest(
            mode = mode,
            subject = entry.hanzi,
            pinyin = entry.pinyin,
            definition = entry.definition,
            contextSentence = exampleSentence
        )
        aiExplainJob?.cancel()
        _selection.value = _selection.value.copy(
            aiMode = mode,
            aiState = AiExplainState.Loading
        )
        aiExplainJob = viewModelScope.launch {
            aiService.explainStream(request, forceRefresh = forceRefresh).collect { state ->
                if (_selection.value.entry?.hanzi == entry.hanzi) {
                    _selection.value = _selection.value.copy(aiState = state)
                }
            }
        }
    }

    fun retryAiExplain() {
        val mode = _selection.value.aiMode ?: return
        explainSelectedEntry(mode, forceRefresh = true)
    }

    fun dismissFeedback() {
        _selection.value = _selection.value.copy(feedback = null)
    }

    fun removeEntry(entry: DictionaryEntry) {
        viewModelScope.launch {
            wordbookRepository.deleteWord(entry.hanzi)
            _selection.value = _selection.value.copy(feedback = "Removed \"${entry.hanzi}\" from flashcards.")
        }
    }

    fun toggleSave(entry: DictionaryEntry) {
        if (uiState.value.savedHanziSet.contains(entry.hanzi)) {
            removeEntry(entry)
        } else {
            addEntryToDeck(entry, DeckIds.SAVED, null)
        }
    }

    fun addEntryToDeck(entry: DictionaryEntry, deckId: String, example: ExampleSentence? = null) {
        val safeDeckId = if (DeckIds.isEditableDeckId(deckId)) deckId else DeckIds.SAVED
        viewModelScope.launch {
            val primaryDef = entry.primaryDefinition.ifBlank { entry.definition }
            val chosen = example ?: ExampleSentenceProvider.primaryExampleFor(
                entry.hanzi, entry.pinyin, primaryDef, entry.hskLevel, cachedLibraryBodies
            )
            val rawChinese = chosen?.chinese.orEmpty()
            val conciseChinese = if (rawChinese.length > 46) {
                ClauseDiscourseSplitter.extractConciseExampleClause(rawChinese, targetToken = entry.hanzi)
            } else {
                rawChinese
            }
            val exPinyin = if (conciseChinese == rawChinese && !chosen?.pinyin.isNullOrBlank()) {
                chosen.pinyin
            } else if (conciseChinese.isNotBlank()) {
                ExampleSentenceProvider.buildSentencePinyin(conciseChinese)
            } else {
                ""
            }
            val enText = chosen?.english?.ifBlank {
                _selection.value.translations[rawChinese].orEmpty()
            }.orEmpty().ifBlank {
                if (conciseChinese.isNotBlank()) sentenceTranslator.getCached(conciseChinese).orEmpty() else ""
            }
            wordbookRepository.saveWord(
                hanzi = entry.hanzi,
                pinyin = entry.pinyin,
                definition = primaryDef,
                hskLevel = entry.hskLevel,
                contextSentence = conciseChinese,
                examplePinyin = exPinyin,
                exampleTranslation = enText,
                deckId = safeDeckId
            )
            val deckName = uiState.value.editableDecks.firstOrNull { it.id == safeDeckId }?.name ?: "Reading & Saved"
            _selection.value = _selection.value.copy(feedback = "Saved \"${entry.hanzi}\" to $deckName.")

            if (conciseChinese.isNotBlank() && enText.isBlank()) {
                sentenceTranslator.translateToEnglish(conciseChinese, kind = "sentence")
                    .onSuccess { translated ->
                        val clean = translated.trim()
                        if (clean.isNotEmpty()) {
                            wordbookRepository.updateCardExampleTranslation(
                                hanzi = entry.hanzi,
                                trimmedSentence = conciseChinese,
                                examplePinyin = exPinyin,
                                translation = clean
                            )
                        }
                    }
            }
        }
    }

    fun translateExample(sentence: String) {
        val current = _selection.value
        if (current.translations.containsKey(sentence) || current.translating == sentence) return
        _selection.value = current.copy(translating = sentence)
        viewModelScope.launch {
            val res = sentenceTranslator.translateToEnglish(sentence)
            res.onSuccess { translated ->
                _selection.value = _selection.value.copy(
                    translating = null,
                    translations = _selection.value.translations + (sentence to translated)
                )
            }.onFailure { err ->
                _selection.value = _selection.value.copy(
                    translating = null,
                    feedback = err.localizedMessage ?: "Offline — unable to translate sentence."
                )
            }
        }
    }
}
