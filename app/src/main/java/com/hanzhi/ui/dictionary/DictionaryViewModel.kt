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
import com.hanzhi.data.dictionary.DictionaryEntry
import com.hanzhi.data.dictionary.ExampleSentence
import com.hanzhi.data.dictionary.ExampleSentenceProvider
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
data class DictionaryUiState(
    val query: String = "",
    val selectedHsk: Int? = null,
    val results: List<DictionaryEntry> = emptyList(),
    val savedHanziSet: Set<String> = emptySet(),
    val decks: List<FlashcardDeckEntity> = emptyList(),
    val totalLexiconSize: Int = 0,
    val isDictionaryLoaded: Boolean = false,
    val selectedEntry: DictionaryEntry? = null,
    val selectedExamples: List<ExampleSentence> = emptyList(),
    val selectedBreakdown: String = "",
    val translatingSentence: String? = null,
    val translatedSentences: Map<String, String> = emptyMap(),
    val aiExplainMode: AiExplainMode? = null,
    val aiExplainState: AiExplainState = AiExplainState.Idle,
    val feedbackBanner: String? = null
)

private data class DictSelectionState(
    val entry: DictionaryEntry? = null,
    val examples: List<ExampleSentence> = emptyList(),
    val breakdown: String = "",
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

    private val savedHanziSetFlow = wordbookRepository.savedHanziList
        .map { it.toHashSet() as Set<String> }
        .flowOn(Dispatchers.Default)

    val uiState: StateFlow<DictionaryUiState> = combine(
        searchResultsFlow,
        savedHanziSetFlow,
        wordbookRepository.decks,
        _selection
    ) { (query, hsk, results), savedSet, decks, sel ->
        val effectiveDecks = decks.ifEmpty {
            listOf(
                FlashcardDeckEntity(
                    id = DeckIds.SAVED,
                    name = "Reading & Saved",
                    description = "Saved vocabulary"
                )
            )
        }
        DictionaryUiState(
            query = query,
            selectedHsk = hsk,
            results = results,
            savedHanziSet = savedSet,
            decks = effectiveDecks,
            totalLexiconSize = ChineseDictionary.totalEntryCount,
            isDictionaryLoaded = ChineseDictionary.isDictionaryLoaded,
            selectedEntry = sel.entry,
            selectedExamples = sel.examples,
            selectedBreakdown = sel.breakdown,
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
        aiExplainJob?.cancel()
        viewModelScope.launch {
            if (cachedLibraryBodies.isEmpty()) {
                cachedLibraryBodies = libraryRepository.getRecentArticleBodies()
            }
            val examples = ExampleSentenceProvider.examplesFor(entry, cachedLibraryBodies, maxResults = 3)
            val breakdown = ChineseDictionary.characterBreakdown(entry.hanzi)
            _selection.value = _selection.value.copy(
                entry = entry,
                examples = examples,
                breakdown = breakdown,
                translating = null,
                aiMode = null,
                aiState = AiExplainState.Idle
            )
        }
    }

    fun closeEntryDetail() {
        aiExplainJob?.cancel()
        _selection.value = _selection.value.copy(
            entry = null,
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

    fun toggleSave(entry: DictionaryEntry) {
        viewModelScope.launch {
            if (uiState.value.savedHanziSet.contains(entry.hanzi)) {
                wordbookRepository.deleteWord(entry.hanzi)
                _selection.value = _selection.value.copy(feedback = "Removed \"${entry.hanzi}\" from flashcards.")
            } else {
                val primaryDef = entry.primaryDefinition.ifBlank { entry.definition }
                val ex = ExampleSentenceProvider.primaryExampleFor(
                    entry.hanzi, entry.pinyin, primaryDef, entry.hskLevel, cachedLibraryBodies
                )
                wordbookRepository.saveWord(
                    hanzi = entry.hanzi,
                    pinyin = entry.pinyin,
                    definition = primaryDef,
                    hskLevel = entry.hskLevel,
                    contextSentence = ex?.chinese.orEmpty(),
                    examplePinyin = ex?.pinyin.orEmpty(),
                    exampleTranslation = ex?.english.orEmpty(),
                    deckId = DeckIds.SAVED
                )
                _selection.value = _selection.value.copy(feedback = "Added \"${entry.hanzi}\" to Reading & Saved.")
            }
        }
    }

    fun addEntryToDeck(entry: DictionaryEntry, deckId: String, example: ExampleSentence?) {
        viewModelScope.launch {
            val primaryDef = entry.primaryDefinition.ifBlank { entry.definition }
            val chosen = example ?: ExampleSentenceProvider.primaryExampleFor(
                entry.hanzi, entry.pinyin, primaryDef, entry.hskLevel, cachedLibraryBodies
            )
            val enText = chosen?.english?.ifBlank {
                _selection.value.translations[chosen.chinese].orEmpty()
            }.orEmpty()
            wordbookRepository.saveWord(
                hanzi = entry.hanzi,
                pinyin = entry.pinyin,
                definition = primaryDef,
                hskLevel = entry.hskLevel,
                contextSentence = chosen?.chinese.orEmpty(),
                examplePinyin = chosen?.pinyin.orEmpty(),
                exampleTranslation = enText,
                deckId = deckId
            )
            val deckName = uiState.value.decks.firstOrNull { it.id == deckId }?.name ?: "deck"
            _selection.value = _selection.value.copy(feedback = "Saved \"${entry.hanzi}\" to $deckName.")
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
