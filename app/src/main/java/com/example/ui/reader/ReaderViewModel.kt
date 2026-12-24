package com.example.ui.reader

import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ChineseTtsManager
import com.example.audio.TtsState
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.ClauseDiscourseSplitter
import com.example.data.dictionary.DictionaryEntry
import com.example.data.dictionary.DiscourseClause
import com.example.data.dictionary.PinyinUtils
import com.example.data.dictionary.TextToken
import com.example.data.local.ArticleEntity
import com.example.data.local.PinyinMode
import com.example.data.local.PreferencesRepository
import com.example.data.local.ReaderSettings
import com.example.data.local.SavedWordEntity
import com.example.data.local.SeriesChapterEntity
import com.example.data.remote.SentenceTranslator
import com.example.data.remote.SeriesDownloadProgress
import com.example.data.remote.SeriesDownloader
import com.example.data.repository.HanScrollRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SelectedWordDetail(
    val hanzi: String,
    val pinyin: String,
    val definition: String,
    val hskLevel: Int,
    val frequencyTier: Int = 0,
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
    val fullSentenceText: String,
    val clauses: List<DiscourseClause> = emptyList(),
    val activeClauseIndex: Int = 0,
    val isExpandedFullSentence: Boolean = false,
    val translatedText: String? = null,
    val isTranslating: Boolean = false,
    val errorMessage: String? = null,
    val glossItems: List<SentenceGlossItem> = emptyList(),
    val anchorRect: Rect? = null
) {
    val isMultiClause: Boolean get() = clauses.size > 1

    val activeClause: DiscourseClause?
        get() = clauses.getOrNull(activeClauseIndex.coerceIn(0, (clauses.size - 1).coerceAtLeast(0)))

    val chineseText: String
        get() = if (isExpandedFullSentence || !isMultiClause) {
            fullSentenceText
        } else {
            activeClause?.text ?: fullSentenceText
        }

    val highlightStartOffset: Int
        get() = if (isExpandedFullSentence || !isMultiClause) 0 else (activeClause?.startOffset ?: 0)

    val highlightEndOffset: Int
        get() = if (isExpandedFullSentence || !isMultiClause) 0 else (activeClause?.endOffset ?: 0)
}

private data class SegmentedChapterData(
    val articleId: Long = -1L,
    val titleParagraph: PreparedParagraph? = null,
    val bookTitleParagraph: PreparedParagraph? = null,
    val paragraphs: List<PreparedParagraph> = emptyList(),
    val sentences: List<String> = emptyList(),
    val resolvedPrevUrl: String = "",
    val resolvedNextUrl: String = "",
    val resolvedCatalogUrl: String = ""
)

data class ReaderUiState(
    val article: ArticleEntity? = null,
    val titleParagraph: PreparedParagraph? = null,
    val bookTitleParagraph: PreparedParagraph? = null,
    val paragraphs: List<PreparedParagraph> = emptyList(),
    val sentences: List<String> = emptyList(),
    val prevChapterUrl: String = "",
    val nextChapterUrl: String = "",
    val catalogUrl: String = "",
    val settings: ReaderSettings = ReaderSettings(),
    val savedWordsMap: Map<String, SavedWordEntity> = emptyMap(),
    val savedHanziSet: Set<String> = emptySet(),
    val ttsState: TtsState = TtsState(),
    val selectedWord: SelectedWordDetail? = null,
    val selectedSentence: SelectedSentenceDetail? = null,
    val downloadProgress: SeriesDownloadProgress? = null,
    val seriesChapters: List<SeriesChapterEntity> = emptyList(),
    val offlineBookArticles: List<ArticleEntity> = emptyList(),
    val isLoading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    private val articleId: Long,
    private val repository: HanScrollRepository,
    private val preferences: PreferencesRepository,
    private val ttsManager: ChineseTtsManager,
    private val sentenceTranslator: SentenceTranslator,
    private val seriesDownloader: SeriesDownloader
) : ViewModel() {

    private val _selectedWord = MutableStateFlow<SelectedWordDetail?>(null)
    private val _selectedSentence = MutableStateFlow<SelectedSentenceDetail?>(null)
    private var translateJob: Job? = null
    private var wordLookupJob: Job? = null
    private var progressWriteJob: Job? = null
    private var pendingProgress: Triple<Long, Float, Int>? = null
    private var maxParagraphLogged = -1

    private val _selectionState = combine(_selectedWord, _selectedSentence) { w, s -> w to s }

    // Emit only when the actual text / navigation fields change — NEVER on scroll progress writes!
    private val articleTextFlow = repository.observeArticle(articleId)
        .distinctUntilChanged { old, new ->
            old?.id == new?.id &&
                old?.title == new?.title &&
                old?.englishTitle == new?.englishTitle &&
                old?.body == new?.body &&
                old?.sourceUrl == new?.sourceUrl &&
                old?.nextChapterUrl == new?.nextChapterUrl &&
                old?.prevChapterUrl == new?.prevChapterUrl
        }

    // Decoupled saved words map — saving/unsaving a word is O(1) and NEVER re-segments the chapter!
    private val savedWordsMapFlow = repository.savedWords
        .map { list -> list.associateBy { it.hanzi } }
        .flowOn(Dispatchers.Default)

    private val _offlineBundleFlow = combine(
        articleTextFlow,
        repository.articles.distinctUntilChanged { old, new ->
            old.size == new.size && old.map { it.id } == new.map { it.id }
        },
        seriesDownloader.progress
    ) { currentArticle, allArticles, dlProgress ->
        val bookArticles = if (currentArticle == null) {
            emptyList()
        } else {
            val sameSeries = currentArticle.seriesId?.let { sid ->
                allArticles.filter { it.seriesId == sid }.sortedBy { it.chapterIndex }
            }
            if (!sameSeries.isNullOrEmpty()) {
                sameSeries
            } else if (currentArticle.englishTitle.isNotBlank()) {
                allArticles
                    .filter { it.englishTitle == currentArticle.englishTitle && it.sourceUrl.isNotBlank() }
                    .sortedBy { it.createdAt }
            } else {
                listOf(currentArticle)
            }
        }
        Triple(currentArticle?.seriesId, bookArticles, dlProgress)
    }.flatMapLatest { (seriesId, bookArticles, dlProgress) ->
        if (seriesId != null) {
            combine(repository.observeSeriesChapters(seriesId), flowOf(bookArticles), flowOf(dlProgress)) { chs, arts, dl ->
                Triple(chs, arts, dl)
            }
        } else {
            flowOf(Triple(emptyList<SeriesChapterEntity>(), bookArticles, dlProgress))
        }
    }

    // Heavy segmentation & name detection runs ONCE per chapter on Dispatchers.Default, completely off the UI thread.
    private val segmentedChapterFlow = combine(
        articleTextFlow,
        ChineseDictionary.readyVersion
    ) { article, _ ->
        if (article == null) {
            SegmentedChapterData()
        } else {
            val detectedNames = ChineseDictionary.detectCharacterNames(article.title + "\n" + article.body)
            val titleParagraph = if (article.title.any { PinyinUtils.isCjkChar(it) }) {
                val toks = ChineseDictionary.segmentParagraph(
                    paragraph = article.title,
                    sentenceOffset = TITLE_SENTENCE_INDEX,
                    detectedNames = detectedNames
                ).first.map { it.copy(sentenceIndex = TITLE_SENTENCE_INDEX) }
                PreparedParagraph.from(toks)
            } else null

            val bookTitleParagraph = if (article.englishTitle.any { PinyinUtils.isCjkChar(it) }) {
                val toks = ChineseDictionary.segmentParagraph(
                    paragraph = article.englishTitle,
                    sentenceOffset = BOOK_TITLE_SENTENCE_INDEX,
                    detectedNames = detectedNames
                ).first.map { it.copy(sentenceIndex = BOOK_TITLE_SENTENCE_INDEX) }
                PreparedParagraph.from(toks)
            } else null

            val rawParagraphs = PinyinUtils.splitParagraphs(article.body)
            val preparedParagraphs = ArrayList<PreparedParagraph>(rawParagraphs.size)
            var offset = 0
            for (para in rawParagraphs) {
                val (tokens, nextOffset) = ChineseDictionary.segmentParagraph(
                    paragraph = para,
                    sentenceOffset = offset,
                    detectedNames = detectedNames
                )
                preparedParagraphs.add(PreparedParagraph.from(tokens))
                offset = nextOffset
            }

            val allSentences = PinyinUtils.splitSentences(article.body)
            val (prevUrl, nextUrl, catalogUrl) = repository.getAdjacentSeriesChapterUrls(article)

            SegmentedChapterData(
                articleId = article.id,
                titleParagraph = titleParagraph,
                bookTitleParagraph = bookTitleParagraph,
                paragraphs = preparedParagraphs,
                sentences = allSentences,
                resolvedPrevUrl = prevUrl,
                resolvedNextUrl = nextUrl,
                resolvedCatalogUrl = catalogUrl
            )
        }
    }.flowOn(Dispatchers.Default)

    private val chapterWithSavedFlow = combine(
        repository.observeArticle(articleId),
        segmentedChapterFlow,
        savedWordsMapFlow
    ) { article, seg, savedMap ->
        Triple(article, seg, savedMap)
    }

    val uiState: StateFlow<ReaderUiState> = combine(
        chapterWithSavedFlow,
        preferences.settings,
        ttsManager.state,
        _selectionState,
        _offlineBundleFlow
    ) { (article, segmented, savedMap), settings, ttsState, (selectedWord, selectedSentence), (seriesChapters, offlineArticles, dlProgress) ->
        if (article != null && maxParagraphLogged < 0) {
            maxParagraphLogged = article.currentParagraphIndex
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
            titleParagraph = segmented.titleParagraph,
            bookTitleParagraph = segmented.bookTitleParagraph,
            paragraphs = segmented.paragraphs,
            sentences = segmented.sentences,
            prevChapterUrl = segmented.resolvedPrevUrl.ifBlank { article?.prevChapterUrl.orEmpty() },
            nextChapterUrl = segmented.resolvedNextUrl.ifBlank { article?.nextChapterUrl.orEmpty() },
            catalogUrl = segmented.resolvedCatalogUrl,
            settings = settings,
            savedWordsMap = savedMap,
            savedHanziSet = savedMap.keys,
            ttsState = ttsState,
            selectedWord = syncedSelectedWord,
            selectedSentence = selectedSentence,
            downloadProgress = dlProgress,
            seriesChapters = seriesChapters,
            offlineBookArticles = offlineArticles,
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
        val charBreakdown = if (saved == null && entry == null && token.text.length >= 2) {
            ChineseDictionary.characterBreakdown(token.text, state.savedWordsMap)
        } else {
            ""
        }
        val hasLocalDefinition = saved != null || entry != null || isAutoName

        _selectedWord.value = SelectedWordDetail(
            hanzi = token.text,
            pinyin = saved?.pinyin ?: entry?.pinyin ?: ChineseDictionary.fallbackPinyin(token.text),
            definition = when {
                saved != null -> saved.definition
                entry != null -> entry.definition
                isAutoName -> charBreakdown.ifEmpty { "Character name" }
                charBreakdown.isNotEmpty() -> charBreakdown
                else -> ""
            },
            hskLevel = saved?.hskLevel?.takeIf { it > 0 } ?: entry?.hskLevel ?: 0,
            frequencyTier = entry?.frequencyTier ?: 0,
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
                val cached = sentenceTranslator.getCached(wordText)
                val result = if (cached != null) Result.success(cached) else sentenceTranslator.translateToEnglish(wordText, kind = "word")
                val current = _selectedWord.value ?: return@launch
                if (current.hanzi != wordText || current.sentenceIndex != sentenceIdx) return@launch
                result.fold(
                    onSuccess = { translated ->
                        val combined = if (charBreakdown.isNotEmpty() && !translated.equals(charBreakdown, true)) {
                            "$translated\n($charBreakdown)"
                        } else {
                            translated
                        }
                        _selectedWord.value = current.copy(
                            definition = combined,
                            isLookingUpDefinition = false,
                            isLiveTranslation = true
                        )
                    },
                    onFailure = {
                        _selectedWord.value = current.copy(
                            definition = charBreakdown.ifEmpty {
                                "No built-in definition yet — offline or tap Edit to add a note."
                            },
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
        flushPendingProgress()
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

    fun downloadChaptersAhead(count: Int) {
        seriesDownloader.downloadChaptersAhead(articleId, count)
    }

    fun cancelDownload() {
        seriesDownloader.cancel()
    }

    fun clearDownloadNotice() {
        seriesDownloader.clearFinishedNotice()
    }

    fun onSentenceDoubleTapped(token: TextToken, anchorRect: Rect? = null, charOffsetInSentence: Int = -1) {
        wordLookupJob?.cancel()
        _selectedWord.value = null
        translateJob?.cancel()
        val state = uiState.value
        val fullSentence = resolveSentenceText(state, token.sentenceIndex, token.text)
        val splitResult = ClauseDiscourseSplitter.splitAndLocate(
            sentence = fullSentence,
            targetToken = token.text,
            approxCharOffset = charOffsetInSentence
        )
        val initialDetail = SelectedSentenceDetail(
            sentenceIndex = token.sentenceIndex,
            fullSentenceText = fullSentence,
            clauses = splitResult.clauses,
            activeClauseIndex = splitResult.activeIndex,
            isExpandedFullSentence = !splitResult.isMultiClause,
            translatedText = null,
            isTranslating = true,
            errorMessage = null,
            glossItems = buildGlossItems(splitResult.activeClause.text, state.savedWordsMap),
            anchorRect = anchorRect
        )
        _selectedSentence.value = initialDetail
        translateActiveSelection(initialDetail)
    }

    fun stepSelectedClause(delta: Int) {
        val current = _selectedSentence.value ?: return
        if (!current.isMultiClause) return
        val nextIdx = (current.activeClauseIndex + delta).coerceIn(0, current.clauses.lastIndex)
        if (nextIdx == current.activeClauseIndex && !current.isExpandedFullSentence) return
        val updated = current.copy(
            activeClauseIndex = nextIdx,
            isExpandedFullSentence = false,
            translatedText = null,
            isTranslating = true,
            errorMessage = null,
            glossItems = buildGlossItems(current.clauses[nextIdx].text, uiState.value.savedWordsMap)
        )
        _selectedSentence.value = updated
        translateActiveSelection(updated)
    }

    fun toggleExpandFullSentence() {
        val current = _selectedSentence.value ?: return
        if (!current.isMultiClause) return
        val nextExpanded = !current.isExpandedFullSentence
        val targetText = if (nextExpanded) current.fullSentenceText else (current.activeClause?.text ?: current.fullSentenceText)
        val updated = current.copy(
            isExpandedFullSentence = nextExpanded,
            translatedText = null,
            isTranslating = true,
            errorMessage = null,
            glossItems = buildGlossItems(targetText, uiState.value.savedWordsMap)
        )
        _selectedSentence.value = updated
        translateActiveSelection(updated)
    }

    private fun buildGlossItems(text: String, savedMap: Map<String, SavedWordEntity>): List<SentenceGlossItem> {
        val (tokens, _) = ChineseDictionary.segmentParagraph(text, savedMap, 0)
        return tokens
            .filter { it.isCjk }
            .distinctBy { it.text }
            .take(8)
            .map { tok ->
                val e = tok.entry ?: ChineseDictionary.lookup(tok.text, savedMap)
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
    }

    private fun translateActiveSelection(selection: SelectedSentenceDetail) {
        translateJob?.cancel()
        val targetText = selection.chineseText
        val sentIdx = selection.sentenceIndex
        val clauseIdx = selection.activeClauseIndex
        val expanded = selection.isExpandedFullSentence
        translateJob = viewModelScope.launch {
            val cached = sentenceTranslator.getCached(targetText)
            val result = if (cached != null) {
                Result.success(cached)
            } else {
                sentenceTranslator.translateToEnglish(targetText, kind = "sentence")
            }
            val current = _selectedSentence.value ?: return@launch
            if (current.sentenceIndex != sentIdx ||
                current.activeClauseIndex != clauseIdx ||
                current.isExpandedFullSentence != expanded
            ) return@launch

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
        pendingProgress = Triple(article.id, progress, firstVisibleIndex)
        progressWriteJob?.cancel()
        progressWriteJob = viewModelScope.launch {
            delay(450L)
            flushPendingProgressInternal(totalItems)
        }
    }

    fun flushPendingProgress() {
        val total = uiState.value.paragraphs.size
        progressWriteJob?.cancel()
        viewModelScope.launch {
            flushPendingProgressInternal(total)
        }
    }

    private suspend fun flushPendingProgressInternal(totalItems: Int) {
        val pending = pendingProgress ?: return
        pendingProgress = null
        val (id, progress, firstVisibleIndex) = pending
        val deltaChars = if (firstVisibleIndex > maxParagraphLogged && firstVisibleIndex in 0..totalItems) {
            val delta = (firstVisibleIndex - maxParagraphLogged).coerceAtMost(10) * 20
            maxParagraphLogged = firstVisibleIndex
            delta
        } else {
            0
        }
        repository.updateReadingProgress(id, progress, firstVisibleIndex, deltaChars)
    }

    fun speakWord(text: String) {
        val s = uiState.value.settings
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, s.ttsBackendMode, s.ttsSystemVoiceName, s.ttsNeuralPackId)
        ttsManager.speakWord(text)
    }

    fun togglePlayPause() {
        val state = uiState.value
        if (state.ttsState.isPlaying) {
            ttsManager.pause()
        } else {
            val startIdx = if (state.ttsState.activeSentenceIndex >= 0) state.ttsState.activeSentenceIndex else 0
            val s = state.settings
            ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, s.ttsBackendMode, s.ttsSystemVoiceName, s.ttsNeuralPackId)
            ttsManager.startReadingSentences(state.sentences, startIdx)
        }
    }

    fun stepSentence(delta: Int) {
        val s = uiState.value.settings
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, s.ttsBackendMode, s.ttsSystemVoiceName, s.ttsNeuralPackId)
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

    fun toggleQuickDarkReader(currentlyDark: Boolean) {
        val target = if (currentlyDark) "PAPER" else "INK"
        viewModelScope.launch { preferences.updateReaderTheme(target) }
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

    fun updateShowCommonFreqUnderlines(enabled: Boolean) {
        viewModelScope.launch { preferences.updateShowCommonFreqUnderlines(enabled) }
    }

    fun updateToneColorPinyin(enabled: Boolean) {
        viewModelScope.launch { preferences.updateToneColorPinyin(enabled) }
    }

    fun updatePinyinSolidColor(argb: Long) {
        viewModelScope.launch { preferences.updatePinyinSolidColor(argb) }
    }

    fun updatePinyinToneColor(tone: Int, argb: Long) {
        viewModelScope.launch { preferences.updatePinyinToneColor(tone, argb) }
    }

    fun resetPinyinColors() {
        viewModelScope.launch { preferences.resetPinyinColors() }
    }

    fun updateWordSpacingDp(spacingDp: Float) {
        viewModelScope.launch { preferences.updateWordSpacingDp(spacingDp) }
    }

    override fun onCleared() {
        super.onCleared()
        flushPendingProgress()
        ttsManager.stop()
    }

    companion object {
        const val TITLE_SENTENCE_INDEX = -100
        const val BOOK_TITLE_SENTENCE_INDEX = -200
    }
}
