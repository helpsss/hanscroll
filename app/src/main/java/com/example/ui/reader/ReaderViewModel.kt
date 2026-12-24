package com.example.ui.reader

import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ChineseTtsManager
import com.example.audio.TtsState
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.DictionaryEntry
import com.example.data.dictionary.PinyinUtils
import com.example.data.dictionary.TextToken
import com.example.data.local.ArticleEntity
import com.example.data.local.PinyinMode
import com.example.data.local.PreferencesRepository
import com.example.data.local.ReaderSettings
import com.example.data.local.SavedWordEntity
import com.example.data.repository.HanScrollRepository
import com.example.data.remote.SentenceTranslator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SelectedWordDetail(
    val hanzi: String,
    val pinyin: String,
    val definition: String,
    val hskLevel: Int,
    val contextSentence: String,
    val isSaved: Boolean,
    val personalNote: String,
    val sentenceIndex: Int = -1,
    val anchorRect: Rect? = null,
    val isLookingUpDefinition: Boolean = false,
    val isLiveTranslation: Boolean = false,
    val isDetectedName: Boolean = false
)

data class SentenceGlossItem(
    val hanzi: String,
    val pinyin: String,
    val shortMeaning: String
)

data class SelectedSentenceDetail(
    val sentenceIndex: Int,
    val chineseText: String,
    val translatedText: String? = null,
    val isTranslating: Boolean = false,
    val errorMessage: String? = null,
    val glossItems: List<SentenceGlossItem> = emptyList(),
    val anchorRect: Rect? = null
)

data class ReaderUiState(
    val article: ArticleEntity? = null,
    val titleTokens: List<TextToken> = emptyList(),
    val bookTitleTokens: List<TextToken> = emptyList(),
    val paragraphs: List<List<TextToken>> = emptyList(),
    val sentences: List<String> = emptyList(),
    val settings: ReaderSettings = ReaderSettings(),
    val savedWordsMap: Map<String, SavedWordEntity> = emptyMap(),
    val ttsState: TtsState = TtsState(),
    val selectedWord: SelectedWordDetail? = null,
    val selectedSentence: SelectedSentenceDetail? = null,
    val isLoading: Boolean = true
)

class ReaderViewModel(
    private val articleId: Long,
    private val repository: HanScrollRepository,
    private val preferences: PreferencesRepository,
    private val ttsManager: ChineseTtsManager,
    private val sentenceTranslator: SentenceTranslator
) : ViewModel() {

    private val _selectedWord = MutableStateFlow<SelectedWordDetail?>(null)
    private val _selectedSentence = MutableStateFlow<SelectedSentenceDetail?>(null)
    private var translateJob: Job? = null
    private var wordLookupJob: Job? = null
    private var maxParagraphLogged = -1

    private val _selectionState = combine(_selectedWord, _selectedSentence) { w, s -> w to s }

    val uiState: StateFlow<ReaderUiState> = combine(
        repository.observeArticle(articleId),
        repository.savedWords,
        preferences.settings,
        ttsManager.state,
        _selectionState
    ) { article, savedWords, settings, ttsState, (selectedWord, selectedSentence) ->
        val savedMap = savedWords.associateBy { it.hanzi }
        val segmentedParagraphs = mutableListOf<List<TextToken>>()
        val allSentences = mutableListOf<String>()
        var titleTokens: List<TextToken> = emptyList()
        var bookTitleTokens: List<TextToken> = emptyList()

        if (article != null) {
            val detectedNames = ChineseDictionary.detectCharacterNames(article.title + "\n" + article.body)
            if (article.title.any { PinyinUtils.isCjkChar(it) }) {
                titleTokens = ChineseDictionary.segmentParagraph(
                    paragraph = article.title,
                    savedWords = savedMap,
                    sentenceOffset = TITLE_SENTENCE_INDEX,
                    detectedNames = detectedNames
                ).first.map { it.copy(sentenceIndex = TITLE_SENTENCE_INDEX) }
            }
            if (article.englishTitle.any { PinyinUtils.isCjkChar(it) }) {
                bookTitleTokens = ChineseDictionary.segmentParagraph(
                    paragraph = article.englishTitle,
                    savedWords = savedMap,
                    sentenceOffset = BOOK_TITLE_SENTENCE_INDEX,
                    detectedNames = detectedNames
                ).first.map { it.copy(sentenceIndex = BOOK_TITLE_SENTENCE_INDEX) }
            }
            val rawParagraphs = PinyinUtils.splitParagraphs(article.body)
            var offset = 0
            for (para in rawParagraphs) {
                val (tokens, nextOffset) = ChineseDictionary.segmentParagraph(
                    paragraph = para,
                    savedWords = savedMap,
                    sentenceOffset = offset,
                    detectedNames = detectedNames
                )
                segmentedParagraphs.add(tokens)
                offset = nextOffset
            }
            allSentences.addAll(PinyinUtils.splitSentences(article.body))
            if (maxParagraphLogged < 0) {
                maxParagraphLogged = article.currentParagraphIndex
            }
        }

        val syncedSelectedWord = selectedWord?.let { current ->
            val saved = savedMap[current.hanzi]
            current.copy(
                isSaved = saved != null,
                personalNote = saved?.personalNote ?: current.personalNote,
                definition = saved?.definition ?: current.definition,
                pinyin = saved?.pinyin ?: current.pinyin
            )
        }

        ReaderUiState(
            article = article,
            titleTokens = titleTokens,
            bookTitleTokens = bookTitleTokens,
            paragraphs = segmentedParagraphs,
            sentences = allSentences,
            settings = settings,
            savedWordsMap = savedMap,
            ttsState = ttsState,
            selectedWord = syncedSelectedWord,
            selectedSentence = selectedSentence,
            isLoading = false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = ReaderUiState()
    )

    private fun resolveSentenceText(state: ReaderUiState, sentenceIndex: Int, fallbackToken: String): String {
        return when (sentenceIndex) {
            TITLE_SENTENCE_INDEX -> state.article?.title.orEmpty().ifBlank { fallbackToken }
            BOOK_TITLE_SENTENCE_INDEX -> state.article?.englishTitle.orEmpty().ifBlank { fallbackToken }
            else -> state.sentences.getOrNull(sentenceIndex)
                ?: state.sentences.firstOrNull { it.contains(fallbackToken) }
                ?: fallbackToken
        }
    }

    fun onWordTapped(token: TextToken, anchorRect: Rect? = null) {
        translateJob?.cancel()
        wordLookupJob?.cancel()
        _selectedSentence.value = null
        val state = uiState.value
        val entry: DictionaryEntry? = token.entry ?: ChineseDictionary.lookup(token.text, state.savedWordsMap)
        val saved = state.savedWordsMap[token.text]
        val contextSentence = resolveSentenceText(state, token.sentenceIndex, token.text)
        val isAutoName = token.isDetectedName && saved == null && entry == null
        val hasLocalDefinition = saved != null || entry != null || isAutoName

        _selectedWord.value = SelectedWordDetail(
            hanzi = token.text,
            pinyin = saved?.pinyin ?: entry?.pinyin ?: ChineseDictionary.fallbackPinyin(token.text),
            definition = when {
                saved != null -> saved.definition
                entry != null -> entry.definition
                isAutoName -> "Character name (auto-detected) — tap Save to keep in your Wordbook."
                else -> ""
            },
            hskLevel = saved?.hskLevel ?: entry?.hskLevel ?: 0,
            contextSentence = contextSentence,
            isSaved = saved != null,
            personalNote = saved?.personalNote ?: "",
            sentenceIndex = token.sentenceIndex,
            anchorRect = anchorRect,
            isLookingUpDefinition = !hasLocalDefinition,
            isLiveTranslation = false,
            isDetectedName = isAutoName
        )

        if (!hasLocalDefinition) {
            val wordText = token.text
            val sentenceIdx = token.sentenceIndex
            wordLookupJob = viewModelScope.launch {
                val result = sentenceTranslator.translateToEnglish(wordText)
                val current = _selectedWord.value ?: return@launch
                if (current.hanzi != wordText || current.sentenceIndex != sentenceIdx) return@launch
                result.fold(
                    onSuccess = { translated ->
                        _selectedWord.value = current.copy(
                            definition = translated,
                            isLookingUpDefinition = false,
                            isLiveTranslation = true
                        )
                    },
                    onFailure = {
                        _selectedWord.value = current.copy(
                            definition = "No built-in definition yet — offline or tap Edit to add a note.",
                            isLookingUpDefinition = false,
                            isLiveTranslation = false
                        )
                    }
                )
            }
        }
    }

    fun openChapterUrlSmart(
        url: String,
        onOpenDownloadedArticle: (Long) -> Unit,
        onOpenInBrowser: (String) -> Unit
    ) {
        stopAudio()
        viewModelScope.launch {
            val downloadedId = repository.getArticleIdByUrl(url)
            if (downloadedId != null) {
                onOpenDownloadedArticle(downloadedId)
            } else {
                onOpenInBrowser(url)
            }
        }
    }

    fun onSentenceDoubleTapped(token: TextToken, anchorRect: Rect? = null) {
        wordLookupJob?.cancel()
        _selectedWord.value = null
        translateJob?.cancel()
        val state = uiState.value
        val sentenceText = resolveSentenceText(state, token.sentenceIndex, token.text)

        val (tokens, _) = ChineseDictionary.segmentParagraph(sentenceText, state.savedWordsMap, 0)
        val glossItems = tokens
            .filter { it.isCjk }
            .distinctBy { it.text }
            .take(8)
            .map { tok ->
                val e = tok.entry ?: ChineseDictionary.lookup(tok.text, state.savedWordsMap)
                val shortDef = e?.definition
                    ?.substringBefore(';')
                    ?.substringBefore(',')
                    ?.trim()
                    ?: ""
                SentenceGlossItem(
                    hanzi = tok.text,
                    pinyin = e?.pinyin ?: ChineseDictionary.fallbackPinyin(tok.text),
                    shortMeaning = shortDef
                )
            }

        _selectedSentence.value = SelectedSentenceDetail(
            sentenceIndex = token.sentenceIndex,
            chineseText = sentenceText,
            translatedText = null,
            isTranslating = true,
            errorMessage = null,
            glossItems = glossItems,
            anchorRect = anchorRect
        )

        translateJob = viewModelScope.launch {
            val result = sentenceTranslator.translateToEnglish(sentenceText)
            val current = _selectedSentence.value ?: return@launch
            if (current.sentenceIndex != token.sentenceIndex) return@launch
            result.fold(
                onSuccess = { translated ->
                    _selectedSentence.value = current.copy(
                        translatedText = translated,
                        isTranslating = false,
                        errorMessage = null
                    )
                },
                onFailure = { err ->
                    _selectedSentence.value = current.copy(
                        isTranslating = false,
                        errorMessage = err.message ?: "Offline — showing word-by-word gloss."
                    )
                }
            )
        }
    }

    fun dismissWordLookup() {
        wordLookupJob?.cancel()
        _selectedWord.value = null
    }

    fun dismissSentencePopup() {
        translateJob?.cancel()
        _selectedSentence.value = null
    }

    fun dismissAllPopups() {
        wordLookupJob?.cancel()
        _selectedWord.value = null
        translateJob?.cancel()
        _selectedSentence.value = null
    }

    fun toggleSaveSelectedWord(customDefinition: String? = null, customPinyin: String? = null) {
        val detail = _selectedWord.value ?: return
        val articleTitle = uiState.value.article?.title ?: ""
        viewModelScope.launch {
            if (detail.isSaved) {
                repository.deleteWord(detail.hanzi)
            } else {
                repository.saveWord(
                    hanzi = detail.hanzi,
                    pinyin = customPinyin?.ifBlank { detail.pinyin } ?: detail.pinyin,
                    definition = customDefinition?.ifBlank { detail.definition } ?: detail.definition,
                    hskLevel = detail.hskLevel,
                    contextSentence = detail.contextSentence,
                    sourceArticleTitle = articleTitle,
                    personalNote = detail.personalNote
                )
            }
        }
    }

    fun saveWordNote(hanzi: String, note: String, definition: String, pinyin: String) {
        val detail = _selectedWord.value ?: return
        val articleTitle = uiState.value.article?.title ?: ""
        viewModelScope.launch {
            repository.saveWord(
                hanzi = hanzi,
                pinyin = pinyin.ifBlank { detail.pinyin },
                definition = definition.ifBlank { detail.definition },
                hskLevel = detail.hskLevel,
                contextSentence = detail.contextSentence,
                sourceArticleTitle = articleTitle,
                personalNote = note
            )
            _selectedWord.value = detail.copy(
                personalNote = note,
                definition = definition.ifBlank { detail.definition },
                pinyin = pinyin.ifBlank { detail.pinyin },
                isSaved = true
            )
        }
    }

    fun toggleBookmark() {
        val article = uiState.value.article ?: return
        viewModelScope.launch {
            repository.toggleBookmark(article.id, article.isBookmarked)
        }
    }

    fun reportScrollProgress(firstVisibleIndex: Int, totalItems: Int) {
        val article = uiState.value.article ?: return
        if (totalItems <= 0) return
        val progress = ((firstVisibleIndex + 1).toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
        val deltaChars = if (firstVisibleIndex > maxParagraphLogged && firstVisibleIndex in 0..totalItems) {
            maxParagraphLogged = firstVisibleIndex
            20
        } else {
            0
        }
        viewModelScope.launch {
            repository.updateReadingProgress(article.id, progress, firstVisibleIndex, deltaChars)
        }
    }

    fun speakWord(text: String) {
        ttsManager.setSpeechRate(uiState.value.settings.ttsSpeechRate)
        ttsManager.speakWord(text)
    }

    fun togglePlayPause() {
        val state = uiState.value
        if (state.ttsState.isPlaying) {
            ttsManager.pause()
        } else {
            val startIdx = if (state.ttsState.activeSentenceIndex >= 0) state.ttsState.activeSentenceIndex else 0
            ttsManager.setSpeechRate(state.settings.ttsSpeechRate)
            ttsManager.startReadingSentences(state.sentences, startIdx)
        }
    }

    fun stepSentence(delta: Int) {
        ttsManager.setSpeechRate(uiState.value.settings.ttsSpeechRate)
        ttsManager.stepSentence(delta, uiState.value.sentences)
    }

    fun stopAudio() {
        ttsManager.stop()
    }

    fun cycleSpeechRate() {
        val current = uiState.value.settings.ttsSpeechRate
        val next = when {
            current < 0.85f -> 0.95f
            current < 1.1f -> 1.2f
            current < 1.4f -> 1.5f
            else -> 0.75f
        }
        ttsManager.setSpeechRate(next)
        viewModelScope.launch { preferences.updateTtsSpeechRate(next) }
    }

    fun updateTheme(themeId: String) {
        viewModelScope.launch { preferences.updateReaderTheme(themeId) }
    }

    fun updateFontSize(sizeSp: Float) {
        viewModelScope.launch { preferences.updateFontSize(sizeSp) }
    }

    fun updateLineSpacing(multiplier: Float) {
        viewModelScope.launch { preferences.updateLineSpacing(multiplier) }
    }

    fun updatePinyinMode(mode: PinyinMode) {
        viewModelScope.launch { preferences.updatePinyinMode(mode) }
    }

    fun updateShowHskUnderlines(enabled: Boolean) {
        viewModelScope.launch { preferences.updateShowHskUnderlines(enabled) }
    }

    fun updateToneColorPinyin(enabled: Boolean) {
        viewModelScope.launch { preferences.updateToneColorPinyin(enabled) }
    }

    fun updateSpacedWords(enabled: Boolean) {
        viewModelScope.launch { preferences.updateSpacedWords(enabled) }
    }

    override fun onCleared() {
        super.onCleared()
        ttsManager.stop()
    }

    companion object {
        const val TITLE_SENTENCE_INDEX = -100
        const val BOOK_TITLE_SENTENCE_INDEX = -200
    }
}
