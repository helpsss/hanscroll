package com.hanzhi.ui.reader

import android.webkit.CookieManager
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hanzhi.ai.AiExplainMode
import com.hanzhi.ai.AiExplainRequest
import com.hanzhi.ai.AiExplainState
import com.hanzhi.ai.HanzhiAiService
import com.hanzhi.audio.ChineseTtsManager
import com.hanzhi.data.dictionary.CachedSegmentationPayload
import com.hanzhi.data.dictionary.ChineseDictionary
import com.hanzhi.data.dictionary.ClauseDiscourseSplitter
import com.hanzhi.data.dictionary.DictionaryEntry
import com.hanzhi.data.dictionary.ExampleSentenceProvider
import com.hanzhi.data.dictionary.PinyinUtils
import com.hanzhi.data.dictionary.TextToken
import com.hanzhi.data.local.ArticleEntity
import com.hanzhi.data.local.ChapterGrouping
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.GroupedChapterItem
import com.hanzhi.data.local.PinyinMode
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.local.SeriesChapterEntity
import com.hanzhi.data.local.SeriesNameEntity
import com.hanzhi.data.local.SettingsStore
import com.hanzhi.data.remote.ArticleFetcher
import com.hanzhi.data.remote.SentenceTranslator
import com.hanzhi.data.remote.SeriesDownloader
import com.hanzhi.data.repository.LibraryRepository
import com.hanzhi.data.repository.SeriesRepository
import com.hanzhi.data.repository.WordbookRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SegmentedChapterData(
    val articleId: Long = -1L,
    val titleParagraph: PreparedParagraph? = null,
    val bookTitleParagraph: PreparedParagraph? = null,
    val paragraphs: List<PreparedParagraph> = emptyList(),
    val sentences: List<String> = emptyList(),
    val autoDetectedNames: List<String> = emptyList(),
    val resolvedPrevUrl: String = "",
    val resolvedNextUrl: String = "",
    val resolvedCatalogUrl: String = ""
)

private data class SegmentCacheKey(
    val articleId: Long,
    val bodyHash: Int,
    val dictVersion: Int,
    val namesHash: Int
)

private data class ChapterCoreBundle(
    val article: ArticleEntity?,
    val segmented: SegmentedChapterData,
    val savedMap: Map<String, SavedWordEntity>,
    val editableDecks: List<FlashcardDeckEntity>,
    val seriesNames: List<SeriesNameEntity>
)

private data class ChapterNavStatus(
    val isSwitching: Boolean = false,
    val switchingDirection: Int = 0,
    val bufferedNextArticleId: Long? = null
)

private data class ReaderSelectionBundle(
    val selectedWord: SelectedWordDetail? = null,
    val selectedSentence: SelectedSentenceDetail? = null,
    val navStatus: ChapterNavStatus = ChapterNavStatus(),
    val aiRequest: AiExplainRequest? = null,
    val aiState: AiExplainState = AiExplainState.Idle
)

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    initialArticleId: Long,
    private val libraryRepository: LibraryRepository,
    private val seriesRepository: SeriesRepository,
    private val wordbookRepository: WordbookRepository,
    private val settingsStore: SettingsStore,
    private val ttsManager: ChineseTtsManager,
    private val sentenceTranslator: SentenceTranslator,
    private val aiService: HanzhiAiService,
    private val seriesDownloader: SeriesDownloader,
    private val articleFetcher: ArticleFetcher
) : ViewModel() {

    private val _currentArticleId = MutableStateFlow(initialArticleId)
    private val _instantArticle = MutableStateFlow<ArticleEntity?>(null)
    private val _selectedWord = MutableStateFlow<SelectedWordDetail?>(null)
    private val _selectedSentence = MutableStateFlow<SelectedSentenceDetail?>(null)
    private val _chapterNavStatus = MutableStateFlow(ChapterNavStatus())
    private val _aiExplainRequest = MutableStateFlow<AiExplainRequest?>(null)
    private val _aiExplainState = MutableStateFlow<AiExplainState>(AiExplainState.Idle)
    private val _notices = MutableSharedFlow<ReaderNoticeEvent>(extraBufferCapacity = 4)
    val notices: SharedFlow<ReaderNoticeEvent> = _notices.asSharedFlow()

    private var translateJob: Job? = null
    private var wordLookupJob: Job? = null
    private var aiExplainJob: Job? = null
    private var progressWriteJob: Job? = null
    private var touchReadJob: Job? = null
    private var prefetchJob: Job? = null
    private var switchJob: Job? = null
    private var pendingProgress: Triple<Long, Float, Int>? = null
    private var maxParagraphLogged = -1
    private var lastPrefetchedSourceKey: String = ""

    private fun computeNamesHash(customNames: Set<String>, excludedNames: Set<String>): Int {
        if (customNames.isEmpty() && excludedNames.isEmpty()) return 0
        var h = 17
        for (name in customNames.sorted()) h = h * 31 + name.hashCode()
        h = h * 31 + 1009
        for (name in excludedNames.sorted()) h = h * 31 + name.hashCode()
        return h
    }

    private fun peekCachedSegment(
        article: ArticleEntity,
        dictVersion: Int,
        namesHash: Int
    ): SegmentedChapterData? {
        val bodyHash = (article.title.hashCode() * 31) + (article.englishTitle.hashCode() * 17) + article.body.hashCode()
        val key = SegmentCacheKey(article.id, bodyHash, dictVersion, namesHash)
        return synchronized(segmentCacheLock) { segmentCache[key] }
    }

    private fun rememberArticleEntity(article: ArticleEntity) {
        synchronized(articleEntityCacheLock) {
            articleEntityCache[article.id] = article
        }
    }

    private fun peekCachedArticleEntity(articleId: Long): ArticleEntity? {
        return synchronized(articleEntityCacheLock) { articleEntityCache[articleId] }
    }

    private val _selectionState = combine(
        _selectedWord,
        _selectedSentence,
        _chapterNavStatus,
        _aiExplainRequest,
        _aiExplainState
    ) { w, s, nav, aiReq, aiState ->
        ReaderSelectionBundle(w, s, nav, aiReq, aiState)
    }

    private val currentArticleFlow = _currentArticleId.flatMapLatest { id ->
        val instant = _instantArticle.value?.takeIf { it.id == id } ?: peekCachedArticleEntity(id)
        libraryRepository.observeArticle(id).onStart {
            if (instant != null) emit(instant)
        }
    }

    private val articleTextFlow = currentArticleFlow
        .distinctUntilChanged { old, new ->
            old?.id == new?.id &&
                old?.title == new?.title &&
                old?.englishTitle == new?.englishTitle &&
                old?.body == new?.body &&
                old?.sourceUrl == new?.sourceUrl &&
                old?.nextChapterUrl == new?.nextChapterUrl &&
                old?.prevChapterUrl == new?.prevChapterUrl
        }

    private val savedWordsMapFlow = wordbookRepository.savedWords
        .map { list -> list.associateBy { it.hanzi } }
        .flowOn(Dispatchers.Default)

    private val _offlineBundleFlow = combine(
        articleTextFlow,
        libraryRepository.articleSummaries.distinctUntilChanged { old, new ->
            old.size == new.size && old.map { Triple(it.id, it.title, it.nextChapterUrl) } ==
                new.map { Triple(it.id, it.title, it.nextChapterUrl) }
        },
        seriesRepository.series,
        seriesDownloader.progress
    ) { currentArticle, allSummaries, allSeries, dlProgress ->
        val bookChapters = if (currentArticle == null) {
            emptyList()
        } else {
            ChapterGrouping.findOrderedBookChaptersFor(currentArticle.toSummary(), allSummaries, allSeries)
        }
        Triple(currentArticle?.seriesId, bookChapters, dlProgress)
    }.flatMapLatest { (seriesId, bookChapters, dlProgress) ->
        if (seriesId != null) {
            combine(seriesRepository.observeSeriesChapters(seriesId), flowOf(bookChapters), flowOf(dlProgress)) { chs, arts, dl ->
                Triple(chs, arts, dl)
            }
        } else {
            flowOf(Triple(emptyList<SeriesChapterEntity>(), bookChapters, dlProgress))
        }
    }

    private val seriesNamesFlow = articleTextFlow
        .map { it?.let(ChapterGrouping::seriesNameKeyFor).orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { key ->
            if (key.isBlank()) flowOf(emptyList()) else libraryRepository.observeSeriesNames(key)
        }

    private val segmentedChapterFlow = combine(
        articleTextFlow,
        ChineseDictionary.readyVersion,
        seriesNamesFlow
    ) { article, dictVersion, seriesNames ->
        if (article == null) {
            SegmentedChapterData()
        } else {
            rememberArticleEntity(article)
            val customNames = seriesNames.filter { !it.isExcluded }.map { it.name }.toSet()
            val excludedNames = seriesNames.filter { it.isExcluded }.map { it.name }.toSet()
            val seg = getOrSegmentArticle(article, dictVersion, customNames, excludedNames)
            scheduleAdjacentChapterWarmup(
                currentArticle = article,
                resolvedPrevUrl = seg.resolvedPrevUrl,
                resolvedNextUrl = seg.resolvedNextUrl,
                offlineChapters = uiState.value.offlineBookChapters,
                dictVersion = dictVersion,
                customNames = customNames,
                excludedNames = excludedNames
            )
            seg
        }
    }.flowOn(Dispatchers.Default)

    private val editableDecksFlow = wordbookRepository.decks
        .map { decks ->
            val editable = decks.filter { it.isEditableDeck }
            editable.ifEmpty {
                listOf(
                    FlashcardDeckEntity(
                        id = DeckIds.SAVED,
                        name = "Reading & Saved",
                        description = "Saved vocabulary"
                    )
                )
            }
        }
        .flowOn(Dispatchers.Default)

    private val chapterWithSavedFlow = combine(
        currentArticleFlow,
        segmentedChapterFlow,
        savedWordsMapFlow,
        editableDecksFlow,
        seriesNamesFlow
    ) { article, seg, savedMap, editableDecks, seriesNames ->
        ChapterCoreBundle(article, seg, savedMap, editableDecks, seriesNames)
    }

    val uiState: StateFlow<ReaderUiState> = combine(
        chapterWithSavedFlow,
        settingsStore.settings,
        ttsManager.state,
        _selectionState,
        _offlineBundleFlow
    ) { core, settings, ttsState, selection, (seriesChapters, offlineChapters, dlProgress) ->
        val selectedWord = selection.selectedWord
        val selectedSentence = selection.selectedSentence
        val navStatus = selection.navStatus
        val article = core.article
        val segmented = core.segmented
        val savedMap = core.savedMap
        val seriesNames = core.seriesNames

        if (article != null && maxParagraphLogged < 0) {
            maxParagraphLogged = article.currentParagraphIndex
        }

        val customNamesList = seriesNames.filter { !it.isExcluded }.map { it.name }
        val excludedNamesList = seriesNames.filter { it.isExcluded }.map { it.name }
        val customNamesSet = customNamesList.toSet()
        val excludedNamesSet = excludedNamesList.toSet()
        val namesHash = computeNamesHash(customNamesSet, excludedNamesSet)

        val dictVersion = ChineseDictionary.readyVersion.value
        val effectiveSegmented = when {
            article == null -> segmented
            segmented.articleId == article.id -> segmented
            else -> peekCachedSegment(article, dictVersion, namesHash) ?: segmented
        }

        if (article != null && offlineChapters.size > 1) {
            scheduleAdjacentChapterWarmup(
                currentArticle = article,
                resolvedPrevUrl = effectiveSegmented.resolvedPrevUrl,
                resolvedNextUrl = effectiveSegmented.resolvedNextUrl,
                offlineChapters = offlineChapters,
                dictVersion = dictVersion,
                customNames = customNamesSet,
                excludedNames = excludedNamesSet
            )
        }

        val syncedSelectedWord = selectedWord?.let { current ->
            val saved = savedMap[current.hanzi]
            current.copy(
                isSaved = saved != null,
                savedDeckId = saved?.deckId,
                personalNote = saved?.personalNote ?: current.personalNote,
                isCustomName = current.hanzi in customNamesSet
            )
        }

        val currentIdxInBook = if (article != null) {
            offlineChapters.indexOfFirst { it.article.id == article.id }
        } else -1
        val currentChapterLabel = offlineChapters.getOrNull(currentIdxInBook)?.displayNumberLabel.orEmpty()
        val hasOfflinePrev = currentIdxInBook > 0
        val hasOfflineNext = currentIdxInBook >= 0 && currentIdxInBook + 1 < offlineChapters.size

        val resolvedPrevUrl = effectiveSegmented.resolvedPrevUrl.ifBlank {
            if (article != null && ChapterGrouping.isValidChapterUrl(article.prevChapterUrl, article.sourceUrl)) {
                article.prevChapterUrl
            } else ""
        }
        val resolvedNextUrl = effectiveSegmented.resolvedNextUrl.ifBlank {
            if (article != null && ChapterGrouping.isValidChapterUrl(article.nextChapterUrl, article.sourceUrl)) {
                article.nextChapterUrl
            } else ""
        }

        val nextOfflineArticle = if (hasOfflineNext) offlineChapters[currentIdxInBook + 1].article else null
        val isNextBuffered = (nextOfflineArticle != null) ||
            (navStatus.bufferedNextArticleId != null && navStatus.bufferedNextArticleId != article?.id)

        val segMatchesArticle = article != null && effectiveSegmented.articleId == article.id
        val seriesKey = article?.let(ChapterGrouping::seriesNameKeyFor).orEmpty()
        val seriesDisplayName = article?.englishTitle?.trim()?.ifBlank { article.title } ?: ""

        ReaderUiState(
            article = article,
            currentChapterNumberLabel = currentChapterLabel,
            titleParagraph = if (segMatchesArticle) effectiveSegmented.titleParagraph else null,
            bookTitleParagraph = if (segMatchesArticle) effectiveSegmented.bookTitleParagraph else null,
            paragraphs = if (segMatchesArticle) effectiveSegmented.paragraphs else emptyList(),
            sentences = if (segMatchesArticle) effectiveSegmented.sentences else emptyList(),
            prevChapterUrl = resolvedPrevUrl,
            nextChapterUrl = resolvedNextUrl,
            catalogUrl = effectiveSegmented.resolvedCatalogUrl,
            canGoPrev = hasOfflinePrev || resolvedPrevUrl.isNotBlank(),
            canGoNext = hasOfflineNext || resolvedNextUrl.isNotBlank(),
            isSwitchingChapter = navStatus.isSwitching,
            switchingDirection = navStatus.switchingDirection,
            isNextChapterBuffered = isNextBuffered,
            settings = settings,
            savedWordsMap = savedMap,
            savedHanziSet = savedMap.keys,
            editableDecks = core.editableDecks,
            ttsState = ttsState,
            selectedWord = syncedSelectedWord,
            selectedSentence = selectedSentence,
            downloadProgress = dlProgress,
            seriesChapters = seriesChapters,
            offlineBookChapters = offlineChapters,
            seriesNameKey = seriesKey,
            seriesDisplayName = seriesDisplayName,
            autoDetectedNames = if (segMatchesArticle) effectiveSegmented.autoDetectedNames else emptyList(),
            customSeriesNames = customNamesList,
            excludedSeriesNames = excludedNamesList,
            aiExplainRequest = selection.aiRequest,
            aiExplainState = selection.aiState,
            isLoading = !segMatchesArticle && article == null
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = ReaderUiState(settings = settingsStore.current)
    )

    private suspend fun getOrSegmentArticle(
        article: ArticleEntity,
        dictVersion: Int,
        customNames: Set<String> = emptySet(),
        excludedNames: Set<String> = emptySet()
    ): SegmentedChapterData {
        val baseBodyHash = (article.title.hashCode() * 31) + (article.englishTitle.hashCode() * 17) + article.body.hashCode()
        val namesHash = computeNamesHash(customNames, excludedNames)
        val effectiveBodyHash = baseBodyHash * 31 + namesHash
        val key = SegmentCacheKey(article.id, baseBodyHash, dictVersion, namesHash)
        synchronized(segmentCacheLock) {
            segmentCache[key]?.let { cached ->
                return cached
            }
        }

        if (ChineseDictionary.isDictionaryLoaded) {
            val persisted = libraryRepository.getCachedSegmentation(
                articleId = article.id,
                bodyHash = effectiveBodyHash,
                segmenterVersion = ChineseDictionary.SEGMENTER_VERSION
            )
            if (persisted != null) {
                val (prevUrl, nextUrl, catalogUrl) = libraryRepository.getAdjacentSeriesChapterUrls(article)
                val cachedAutoNames = LinkedHashSet<String>()
                persisted.titleTokens.orEmpty().forEach { if (it.isDetectedName) cachedAutoNames.add(it.text) }
                persisted.paragraphTokens.forEach { para ->
                    para.forEach { if (it.isDetectedName) cachedAutoNames.add(it.text) }
                }
                cachedAutoNames.removeAll(customNames)
                cachedAutoNames.removeAll(excludedNames)
                val hydrated = SegmentedChapterData(
                    articleId = article.id,
                    titleParagraph = persisted.titleTokens?.let { PreparedParagraph.from(it) },
                    bookTitleParagraph = persisted.bookTitleTokens?.let { PreparedParagraph.from(it) },
                    paragraphs = persisted.paragraphTokens.map { PreparedParagraph.from(it) },
                    sentences = persisted.sentences,
                    autoDetectedNames = cachedAutoNames.sorted(),
                    resolvedPrevUrl = prevUrl,
                    resolvedNextUrl = nextUrl,
                    resolvedCatalogUrl = catalogUrl
                )
                synchronized(segmentCacheLock) {
                    segmentCache[key] = hydrated
                }
                return hydrated
            }
        }

        val detectedNames = ChineseDictionary.detectCharacterNames(article.title + "\n" + article.body)
        val titleTokens = if (article.title.any { PinyinUtils.isCjkChar(it) }) {
            ChineseDictionary.segmentParagraph(
                paragraph = article.title,
                sentenceOffset = TITLE_SENTENCE_INDEX,
                detectedNames = detectedNames,
                customNames = customNames,
                excludedNames = excludedNames
            ).first.map { it.copy(sentenceIndex = TITLE_SENTENCE_INDEX) }
        } else null
        val titleParagraph = titleTokens?.let { PreparedParagraph.from(it) }

        val bookTitleTokens = if (article.englishTitle.any { PinyinUtils.isCjkChar(it) }) {
            ChineseDictionary.segmentParagraph(
                paragraph = article.englishTitle,
                sentenceOffset = BOOK_TITLE_SENTENCE_INDEX,
                detectedNames = detectedNames,
                customNames = customNames,
                excludedNames = excludedNames
            ).first.map { it.copy(sentenceIndex = BOOK_TITLE_SENTENCE_INDEX) }
        } else null
        val bookTitleParagraph = bookTitleTokens?.let { PreparedParagraph.from(it) }

        val rawParagraphs = PinyinUtils.splitParagraphs(article.body)
        val rawParagraphTokens = ArrayList<List<TextToken>>(rawParagraphs.size)
        val preparedParagraphs = ArrayList<PreparedParagraph>(rawParagraphs.size)
        val activeAutoNames = LinkedHashSet<String>()
        titleTokens.orEmpty().forEach { if (it.isDetectedName) activeAutoNames.add(it.text) }
        var offset = 0
        for (para in rawParagraphs) {
            val (tokens, nextOffset) = ChineseDictionary.segmentParagraph(
                paragraph = para,
                sentenceOffset = offset,
                detectedNames = detectedNames,
                customNames = customNames,
                excludedNames = excludedNames
            )
            tokens.forEach { if (it.isDetectedName) activeAutoNames.add(it.text) }
            rawParagraphTokens.add(tokens)
            preparedParagraphs.add(PreparedParagraph.from(tokens))
            offset = nextOffset
        }
        activeAutoNames.removeAll(customNames)
        activeAutoNames.removeAll(excludedNames)

        val allSentences = PinyinUtils.splitSentences(article.body)
        val (prevUrl, nextUrl, catalogUrl) = libraryRepository.getAdjacentSeriesChapterUrls(article)

        val result = SegmentedChapterData(
            articleId = article.id,
            titleParagraph = titleParagraph,
            bookTitleParagraph = bookTitleParagraph,
            paragraphs = preparedParagraphs,
            sentences = allSentences,
            autoDetectedNames = activeAutoNames.sorted(),
            resolvedPrevUrl = prevUrl,
            resolvedNextUrl = nextUrl,
            resolvedCatalogUrl = catalogUrl
        )
        synchronized(segmentCacheLock) {
            segmentCache[key] = result
        }
        if (ChineseDictionary.isDictionaryLoaded && dictVersion >= 2) {
            libraryRepository.saveCachedSegmentation(
                articleId = article.id,
                bodyHash = effectiveBodyHash,
                segmenterVersion = ChineseDictionary.SEGMENTER_VERSION,
                payload = CachedSegmentationPayload(
                    titleTokens = titleTokens,
                    bookTitleTokens = bookTitleTokens,
                    paragraphTokens = rawParagraphTokens,
                    sentences = allSentences
                )
            )
        }
        return result
    }

    private fun scheduleAdjacentChapterWarmup(
        currentArticle: ArticleEntity,
        resolvedPrevUrl: String,
        resolvedNextUrl: String,
        offlineChapters: List<GroupedChapterItem>,
        dictVersion: Int,
        customNames: Set<String> = emptySet(),
        excludedNames: Set<String> = emptySet()
    ) {
        val namesHash = computeNamesHash(customNames, excludedNames)
        val sourceKey = "${currentArticle.id}:$resolvedPrevUrl:$resolvedNextUrl:${offlineChapters.size}:$dictVersion:$namesHash"
        if (sourceKey == lastPrefetchedSourceKey) return
        lastPrefetchedSourceKey = sourceKey

        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val curIdx = offlineChapters.indexOfFirst { it.article.id == currentArticle.id }
                val warmIds = ArrayList<Long>(8)
                val seenIds = HashSet<Long>().apply { add(currentArticle.id) }
                if (curIdx >= 0) {
                    val offsets = intArrayOf(-1, 1, -2, 2, -3, 3)
                    for (delta in offsets) {
                        val candidateId = offlineChapters.getOrNull(curIdx + delta)?.article?.id ?: continue
                        if (seenIds.add(candidateId)) {
                            warmIds.add(candidateId)
                        }
                    }
                }

                val warmEntities = ArrayList<ArticleEntity>(warmIds.size + 2)
                for (id in warmIds) {
                    val entity = peekCachedArticleEntity(id)
                        ?: withContext(Dispatchers.IO) { libraryRepository.getArticleById(id) }
                    if (entity != null) {
                        rememberArticleEntity(entity)
                        warmEntities.add(entity)
                    }
                }

                val prevByUrl = if (resolvedPrevUrl.isNotBlank()) {
                    withContext(Dispatchers.IO) { libraryRepository.getArticleBySourceUrl(resolvedPrevUrl) }
                } else null
                if (prevByUrl != null && seenIds.add(prevByUrl.id)) {
                    rememberArticleEntity(prevByUrl)
                    warmEntities.add(0, prevByUrl)
                }

                var nextArticle = if (curIdx >= 0 && curIdx + 1 < offlineChapters.size) {
                    val nextId = offlineChapters[curIdx + 1].article.id
                    peekCachedArticleEntity(nextId)
                        ?: withContext(Dispatchers.IO) { libraryRepository.getArticleById(nextId) }
                } else if (resolvedNextUrl.isNotBlank()) {
                    withContext(Dispatchers.IO) { libraryRepository.getArticleBySourceUrl(resolvedNextUrl) }
                } else null
                if (nextArticle != null) {
                    rememberArticleEntity(nextArticle)
                    if (seenIds.add(nextArticle.id)) {
                        warmEntities.add(nextArticle)
                    }
                }

                for (neighbor in warmEntities) {
                    if (peekCachedSegment(neighbor, dictVersion, namesHash) == null) {
                        getOrSegmentArticle(neighbor, dictVersion, customNames, excludedNames)
                    }
                }

                if (nextArticle == null && ChapterGrouping.isValidChapterUrl(resolvedNextUrl, currentArticle.sourceUrl)) {
                    val fetchedId = fetchAndStoreChapter(
                        targetUrl = resolvedNextUrl,
                        referenceArticle = currentArticle,
                        isNextFromReference = true,
                        markAsReadNow = false
                    ).getOrNull()
                    if (fetchedId != null) {
                        nextArticle = withContext(Dispatchers.IO) { libraryRepository.getArticleById(fetchedId) }
                        if (nextArticle != null && nextArticle.id != currentArticle.id) {
                            rememberArticleEntity(nextArticle)
                            getOrSegmentArticle(nextArticle, dictVersion, customNames, excludedNames)
                        }
                    }
                }

                if (nextArticle != null && nextArticle.id != currentArticle.id) {
                    _chapterNavStatus.value = _chapterNavStatus.value.copy(
                        bufferedNextArticleId = nextArticle.id
                    )
                }
            } catch (_: Throwable) {
                // Silent background warmup
            }
        }
    }

    private suspend fun fetchAndStoreChapter(
        targetUrl: String,
        referenceArticle: ArticleEntity,
        isNextFromReference: Boolean,
        markAsReadNow: Boolean
    ): Result<Long> = withContext(Dispatchers.IO) {
        val cookies = try {
            CookieManager.getInstance().getCookie(targetUrl)
        } catch (_: Throwable) {
            null
        }
        val fetched = articleFetcher.fetchFromUrl(targetUrl, cookies).getOrElse { err ->
            return@withContext Result.failure(err)
        }
        if (fetched.isVipLocked) {
            return@withContext Result.failure(
                IllegalStateException("This chapter is VIP-locked or requires signing in.")
            )
        }
        val prevLink = fetched.prevChapterUrl.ifBlank {
            if (isNextFromReference) referenceArticle.sourceUrl else ""
        }
        val nextLink = fetched.nextChapterUrl.ifBlank {
            if (!isNextFromReference) referenceArticle.sourceUrl else ""
        }
        val coverHint = fetched.coverUrl.ifBlank {
            if (ChapterGrouping.isRemoteCoverUrl(referenceArticle.coverKey)) referenceArticle.coverKey else ""
        }
        val newId = libraryRepository.importArticle(
            title = fetched.title,
            englishTitle = referenceArticle.englishTitle.ifBlank { fetched.bookTitle },
            author = referenceArticle.author.ifBlank { fetched.author },
            body = fetched.body,
            sourceUrl = targetUrl,
            category = referenceArticle.category.ifBlank {
                if (targetUrl.contains("qidian.com", true)) "Qidian" else "Web"
            },
            hskLevel = referenceArticle.hskLevel,
            nextChapterUrl = nextLink,
            prevChapterUrl = prevLink,
            seriesId = referenceArticle.seriesId,
            coverUrl = coverHint,
            markAsReadNow = markAsReadNow,
            isBookmarked = referenceArticle.isBookmarked
        )
        Result.success(newId)
    }

    fun switchToArticle(targetArticleId: Long) {
        if (targetArticleId <= 0L || targetArticleId == _currentArticleId.value) return
        if (pendingProgress != null) flushPendingProgress()
        if (ttsManager.state.value.isPlaying) stopAudio()
        if (_selectedWord.value != null || _selectedSentence.value != null) dismissAllPopups()

        val inMemoryTarget = peekCachedArticleEntity(targetArticleId)
        _instantArticle.value = inMemoryTarget
        maxParagraphLogged = inMemoryTarget?.currentParagraphIndex ?: -1
        _chapterNavStatus.value = ChapterNavStatus()
        _currentArticleId.value = targetArticleId

        touchReadJob?.cancel()
        touchReadJob = viewModelScope.launch(Dispatchers.IO) {
            delay(650L)
            if (_currentArticleId.value != targetArticleId) return@launch
            val art = libraryRepository.getArticleById(targetArticleId)
            if (art != null) {
                libraryRepository.updateReadingProgress(
                    articleId = art.id,
                    progress = art.scrollProgress,
                    paragraphIndex = art.currentParagraphIndex,
                    charsDelta = 0
                )
            }
        }
    }

    fun navigateAdjacentChapter(isNext: Boolean) {
        val state = uiState.value
        val currentArticle = state.article ?: return
        if (state.isSwitchingChapter) return

        val bookChapters = state.offlineBookChapters
        val curIdx = bookChapters.indexOfFirst { it.article.id == currentArticle.id }
        val localAdjacentIdx = if (curIdx >= 0) curIdx + (if (isNext) 1 else -1) else -1
        val localAdjacent = bookChapters.getOrNull(localAdjacentIdx)
        val targetUrl = if (isNext) state.nextChapterUrl else state.prevChapterUrl

        if (localAdjacent != null) {
            val urlMatchesLocal = targetUrl.isBlank() ||
                ChapterGrouping.normalizeChapterUrl(localAdjacent.article.sourceUrl) ==
                ChapterGrouping.normalizeChapterUrl(targetUrl)
            if (urlMatchesLocal) {
                switchToArticle(localAdjacent.article.id)
                return
            }
        }

        if (targetUrl.isBlank()) {
            if (localAdjacent != null) {
                switchToArticle(localAdjacent.article.id)
            } else {
                _notices.tryEmit(
                    ReaderNoticeEvent(
                        message = if (isNext) "You've reached the latest available chapter." else "You're already on the first chapter."
                    )
                )
            }
            return
        }

        switchJob?.cancel()
        switchJob = viewModelScope.launch {
            val downloadedId = withContext(Dispatchers.IO) {
                libraryRepository.getArticleIdByUrl(targetUrl)
            }
            if (downloadedId != null && downloadedId != currentArticle.id) {
                switchToArticle(downloadedId)
                return@launch
            }

            _chapterNavStatus.value = _chapterNavStatus.value.copy(
                isSwitching = true,
                switchingDirection = if (isNext) 1 else -1
            )
            val result = fetchAndStoreChapter(
                targetUrl = targetUrl,
                referenceArticle = currentArticle,
                isNextFromReference = isNext,
                markAsReadNow = true
            )
            _chapterNavStatus.value = _chapterNavStatus.value.copy(
                isSwitching = false,
                switchingDirection = 0
            )
            result.fold(
                onSuccess = { newId ->
                    switchToArticle(newId)
                },
                onFailure = { err ->
                    if (localAdjacent != null) {
                        switchToArticle(localAdjacent.article.id)
                    } else {
                        _notices.tryEmit(
                            ReaderNoticeEvent(
                                message = err.message ?: "Could not load chapter directly.",
                                browserFallbackUrl = targetUrl
                            )
                        )
                    }
                }
            )
        }
    }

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
        val contextSentence = resolveSentenceText(state, token.sentenceIndex, token.text)
        val isCustomName = token.text in state.customSeriesNames
        val baseEntry: DictionaryEntry? = if (isCustomName) {
            null
        } else {
            token.entry
                ?: ChineseDictionary.lookupBase(token.text)
                    ?.let { ChineseDictionary.resolveContextualReading(token.text, contextSentence, it) }
        }
        val saved = state.savedWordsMap[token.text]
        val hasCustomSavedDef = saved != null &&
            !saved.deckId.startsWith("hsk_") &&
            saved.definition.isNotBlank() &&
            baseEntry != null &&
            saved.definition != baseEntry.primaryDefinition &&
            saved.definition != baseEntry.definition &&
            !baseEntry.definition.contains(saved.definition, ignoreCase = true)

        val isAutoName = isCustomName || (token.isDetectedName && saved == null && baseEntry == null)
        val charBreakdown = if (saved == null && baseEntry == null && token.text.length >= 2) {
            ChineseDictionary.characterBreakdown(token.text, state.savedWordsMap)
        } else {
            ""
        }
        val hasLocalDefinition = saved != null || baseEntry != null || isAutoName
        val breakdownItems = buildCharacterBreakdown(token.text, state.savedWordsMap)

        val resolvedPinyin = when {
            hasCustomSavedDef && saved.pinyin.isNotBlank() -> saved.pinyin
            baseEntry != null -> baseEntry.pinyin
            saved != null && saved.pinyin.isNotBlank() -> saved.pinyin
            else -> ChineseDictionary.fallbackPinyin(token.text)
        }
        val resolvedDefinition = when {
            hasCustomSavedDef -> saved.definition
            baseEntry != null -> baseEntry.definition
            saved != null -> saved.definition
            isAutoName -> charBreakdown.ifEmpty { "Character name" }
            charBreakdown.isNotEmpty() -> charBreakdown
            else -> ""
        }

        _selectedWord.value = SelectedWordDetail(
            hanzi = token.text,
            pinyin = resolvedPinyin,
            definition = resolvedDefinition,
            hskLevel = saved?.hskLevel?.takeIf { it > 0 } ?: baseEntry?.hskLevel ?: 0,
            frequencyTier = baseEntry?.frequencyTier ?: 0,
            contextSentence = contextSentence,
            isSaved = saved != null,
            savedDeckId = saved?.deckId,
            personalNote = saved?.personalNote ?: "",
            sentenceIndex = token.sentenceIndex,
            anchorRect = anchorRect,
            isLookingUpDefinition = !hasLocalDefinition,
            isLiveTranslation = false,
            isDetectedName = isAutoName,
            isCustomName = isCustomName,
            characterBreakdown = breakdownItems,
            parentWord = null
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
                            definition = charBreakdown.ifEmpty { "No definition available." },
                            isLookingUpDefinition = false,
                            isLiveTranslation = false
                        )
                    }
                )
            }
        }
    }

    private fun buildCharacterBreakdown(
        hanzi: String,
        savedMap: Map<String, SavedWordEntity>
    ): List<CharacterBreakdownItem> {
        val cjkChars = hanzi.filter { PinyinUtils.isCjkChar(it) }
        if (cjkChars.length < 2) return emptyList()
        return cjkChars.map { ch ->
            val key = ch.toString()
            val saved = savedMap[key]
            val baseEntry = ChineseDictionary.lookupBase(key)
                ?.let { ChineseDictionary.resolveContextualReading(key, hanzi, it) }
            val py = baseEntry?.pinyin?.takeIf { it.isNotBlank() }
                ?: saved?.pinyin?.takeIf { it.isNotBlank() }
                ?: ChineseDictionary.fallbackPinyin(key)
            val fullDef = baseEntry?.definition?.takeIf { it.isNotBlank() }
                ?: saved?.definition?.takeIf { it.isNotBlank() }
                ?: "—"
            val primary = baseEntry?.primaryDefinition?.takeIf { it.isNotBlank() }
                ?: saved?.definition?.takeIf { it.isNotBlank() }
                ?: fullDef
            val shortGloss = primary
                .substringBefore(';')
                .substringBefore('(')
                .trim()
                .ifBlank { primary.take(18) }
            CharacterBreakdownItem(
                char = key,
                pinyin = py,
                shortGloss = shortGloss,
                fullDefinition = fullDef,
                hskLevel = saved?.hskLevel?.takeIf { it > 0 } ?: baseEntry?.hskLevel ?: 0,
                frequencyTier = baseEntry?.frequencyTier ?: 0
            )
        }
    }

    fun inspectCharacter(item: CharacterBreakdownItem) {
        val current = _selectedWord.value ?: return
        val parent = current.parentWord ?: current
        val saved = uiState.value.savedWordsMap[item.char]
        _selectedWord.value = SelectedWordDetail(
            hanzi = item.char,
            pinyin = item.pinyin,
            definition = item.fullDefinition,
            hskLevel = saved?.hskLevel?.takeIf { it > 0 } ?: item.hskLevel,
            frequencyTier = item.frequencyTier,
            contextSentence = parent.contextSentence,
            isSaved = saved != null,
            savedDeckId = saved?.deckId,
            personalNote = saved?.personalNote.orEmpty(),
            sentenceIndex = parent.sentenceIndex,
            anchorRect = parent.anchorRect,
            isLookingUpDefinition = false,
            isLiveTranslation = false,
            isDetectedName = false,
            characterBreakdown = emptyList(),
            parentWord = parent
        )
    }

    fun returnToParentWord() {
        val parent = _selectedWord.value?.parentWord ?: return
        val saved = uiState.value.savedWordsMap[parent.hanzi]
        _selectedWord.value = parent.copy(
            isSaved = saved != null,
            savedDeckId = saved?.deckId,
            personalNote = saved?.personalNote ?: parent.personalNote
        )
    }

    fun downloadChaptersAhead(count: Int) {
        val activeId = _currentArticleId.value
        if (activeId > 0L) {
            seriesDownloader.downloadChaptersAhead(activeId, count)
        }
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
            errorMessage = null
        )
        _selectedSentence.value = updated
        translateActiveSelection(updated)
    }

    fun toggleExpandFullSentence() {
        val current = _selectedSentence.value ?: return
        if (!current.isMultiClause) return
        val updated = current.copy(
            isExpandedFullSentence = !current.isExpandedFullSentence,
            translatedText = null,
            isTranslating = true,
            errorMessage = null
        )
        _selectedSentence.value = updated
        translateActiveSelection(updated)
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
                        errorMessage = err.message ?: "Translation unavailable offline."
                    )
                }
            )
        }
    }

    fun dismissAllPopups() {
        wordLookupJob?.cancel()
        _selectedWord.value = null
        translateJob?.cancel()
        _selectedSentence.value = null
    }

    fun requestWordAiExplain(word: SelectedWordDetail, mode: AiExplainMode? = null) {
        val cjkLen = word.hanzi.count { PinyinUtils.isCjkChar(it) }
        val resolvedMode = mode ?: if (cjkLen <= 1) AiExplainMode.CHARACTER_ETYMOLOGY else AiExplainMode.WORD_OR_IDIOM
        val request = AiExplainRequest(
            mode = resolvedMode,
            subject = word.hanzi,
            pinyin = word.pinyin,
            definition = word.definition,
            contextSentence = word.contextSentence,
            sourceTitle = uiState.value.article?.title.orEmpty()
        )
        runAiExplain(request, forceRefresh = false)
    }

    fun requestSentenceAiExplain(sentence: SelectedSentenceDetail) {
        val request = AiExplainRequest(
            mode = AiExplainMode.SENTENCE,
            subject = sentence.chineseText,
            sourceTitle = uiState.value.article?.title.orEmpty()
        )
        runAiExplain(request, forceRefresh = false)
    }

    fun switchAiExplainMode(mode: AiExplainMode) {
        val current = _aiExplainRequest.value ?: return
        if (current.mode == mode) return
        runAiExplain(current.copy(mode = mode), forceRefresh = false)
    }

    fun retryAiExplain() {
        val current = _aiExplainRequest.value ?: return
        runAiExplain(current, forceRefresh = true)
    }

    fun dismissAiExplain() {
        aiExplainJob?.cancel()
        _aiExplainRequest.value = null
        _aiExplainState.value = AiExplainState.Idle
    }

    private fun runAiExplain(request: AiExplainRequest, forceRefresh: Boolean) {
        aiExplainJob?.cancel()
        _aiExplainRequest.value = request
        _aiExplainState.value = AiExplainState.Loading
        aiExplainJob = viewModelScope.launch {
            aiService.explainStream(request, forceRefresh = forceRefresh).collect { state ->
                _aiExplainState.value = state
            }
        }
    }

    fun saveSelectedWordToDeck(
        deckId: String = DeckIds.SAVED,
        customDefinition: String? = null,
        customPinyin: String? = null
    ) {
        val detail = _selectedWord.value ?: return
        val safeDeckId = if (DeckIds.isEditableDeckId(deckId)) deckId else DeckIds.SAVED
        val articleTitle = uiState.value.article?.title ?: ""
        val trimmedExample = if (detail.contextSentence.isNotBlank()) {
            ClauseDiscourseSplitter.extractConciseExampleClause(
                sentence = detail.contextSentence,
                targetToken = detail.hanzi
            )
        } else {
            ""
        }
        val examplePinyin = if (trimmedExample.isNotBlank()) {
            ExampleSentenceProvider.buildSentencePinyin(trimmedExample)
        } else {
            ""
        }
        val resolvedPinyin = customPinyin?.ifBlank { detail.pinyin } ?: detail.pinyin
        val resolvedDef = customDefinition?.ifBlank { detail.definition } ?: detail.definition
        val deckName = uiState.value.editableDecks.firstOrNull { it.id == safeDeckId }?.name ?: "Reading & Saved"

        // Update selectedWord immediately so subsequent taps never see stale isSaved state
        _selectedWord.value = detail.copy(
            isSaved = true,
            savedDeckId = safeDeckId,
            pinyin = resolvedPinyin,
            definition = resolvedDef
        )

        viewModelScope.launch {
            val cachedTranslation = if (trimmedExample.isNotBlank()) {
                sentenceTranslator.getCached(trimmedExample).orEmpty()
            } else {
                ""
            }
            wordbookRepository.saveWord(
                hanzi = detail.hanzi,
                pinyin = resolvedPinyin,
                definition = resolvedDef,
                hskLevel = detail.hskLevel,
                contextSentence = trimmedExample,
                examplePinyin = examplePinyin,
                exampleTranslation = cachedTranslation,
                sourceArticleTitle = articleTitle,
                personalNote = detail.personalNote,
                deckId = safeDeckId
            )
            _notices.tryEmit(ReaderNoticeEvent("Saved \"${detail.hanzi}\" to $deckName"))

            if (trimmedExample.isNotBlank() && cachedTranslation.isBlank()) {
                sentenceTranslator.translateToEnglish(trimmedExample, kind = "sentence")
                    .onSuccess { english ->
                        val clean = english.trim()
                        if (clean.isNotEmpty()) {
                            wordbookRepository.updateCardExampleTranslation(
                                hanzi = detail.hanzi,
                                trimmedSentence = trimmedExample,
                                examplePinyin = examplePinyin,
                                translation = clean
                            )
                        }
                    }
            }
        }
    }

    fun removeSelectedWord() {
        val detail = _selectedWord.value ?: return
        _selectedWord.value = detail.copy(
            isSaved = false,
            savedDeckId = null
        )
        viewModelScope.launch {
            wordbookRepository.deleteWord(detail.hanzi)
            _notices.tryEmit(ReaderNoticeEvent("Removed \"${detail.hanzi}\" from flashcards"))
        }
    }

    fun toggleSaveSelectedWord(customDefinition: String? = null, customPinyin: String? = null) {
        val detail = _selectedWord.value ?: return
        val currentlySaved = uiState.value.savedWordsMap.containsKey(detail.hanzi)
        if (currentlySaved) {
            removeSelectedWord()
        } else {
            saveSelectedWordToDeck(
                deckId = DeckIds.SAVED,
                customDefinition = customDefinition,
                customPinyin = customPinyin
            )
        }
    }

    fun saveWordNote(hanzi: String, note: String, definition: String, pinyin: String) {
        val detail = _selectedWord.value ?: return
        val articleTitle = uiState.value.article?.title ?: ""
        val existingDeckId = uiState.value.savedWordsMap[hanzi]?.deckId
            ?.takeIf { DeckIds.isEditableDeckId(it) }
            ?: DeckIds.SAVED
        val trimmedExample = if (detail.contextSentence.isNotBlank()) {
            ClauseDiscourseSplitter.extractConciseExampleClause(
                sentence = detail.contextSentence,
                targetToken = hanzi
            )
        } else {
            ""
        }
        val examplePinyin = if (trimmedExample.isNotBlank()) {
            ExampleSentenceProvider.buildSentencePinyin(trimmedExample)
        } else {
            ""
        }
        val resolvedDef = definition.ifBlank { detail.definition }
        val resolvedPinyin = pinyin.ifBlank { detail.pinyin }
        _selectedWord.value = detail.copy(
            personalNote = note,
            definition = resolvedDef,
            pinyin = resolvedPinyin,
            isSaved = true,
            savedDeckId = existingDeckId
        )
        viewModelScope.launch {
            val cachedTranslation = if (trimmedExample.isNotBlank()) {
                sentenceTranslator.getCached(trimmedExample).orEmpty()
            } else {
                ""
            }
            wordbookRepository.saveWord(
                hanzi = hanzi,
                pinyin = resolvedPinyin,
                definition = resolvedDef,
                hskLevel = detail.hskLevel,
                contextSentence = trimmedExample,
                examplePinyin = examplePinyin,
                exampleTranslation = cachedTranslation,
                sourceArticleTitle = articleTitle,
                personalNote = note,
                deckId = existingDeckId
            )
            if (trimmedExample.isNotBlank() && cachedTranslation.isBlank()) {
                sentenceTranslator.translateToEnglish(trimmedExample, kind = "sentence")
                    .onSuccess { english ->
                        val clean = english.trim()
                        if (clean.isNotEmpty()) {
                            wordbookRepository.updateCardExampleTranslation(
                                hanzi = hanzi,
                                trimmedSentence = trimmedExample,
                                examplePinyin = examplePinyin,
                                translation = clean
                            )
                        }
                    }
            }
        }
    }

    fun addCustomSeriesName(rawName: String) {
        val state = uiState.value
        val seriesKey = state.seriesNameKey
        val clean = rawName.trim()
        if (seriesKey.isBlank()) return
        if (clean.length !in 2..6 || !clean.all { PinyinUtils.isCjkChar(it) }) {
            _notices.tryEmit(ReaderNoticeEvent("Enter 2–6 Chinese characters for a name."))
            return
        }
        viewModelScope.launch {
            libraryRepository.addCustomSeriesName(seriesKey, clean)
            if (_selectedWord.value?.hanzi == clean) {
                _selectedWord.value = null
            }
            _notices.tryEmit(ReaderNoticeEvent("Added \"$clean\" as a character name"))
        }
    }

    fun excludeSeriesName(rawName: String) {
        val state = uiState.value
        val seriesKey = state.seriesNameKey
        val clean = rawName.trim()
        if (seriesKey.isBlank() || clean.length !in 2..6) return
        viewModelScope.launch {
            if (clean in state.customSeriesNames) {
                libraryRepository.removeSeriesNameOverride(seriesKey, clean)
            } else {
                libraryRepository.excludeSeriesName(seriesKey, clean)
            }
            if (_selectedWord.value?.hanzi == clean) {
                _selectedWord.value = null
            }
            _notices.tryEmit(ReaderNoticeEvent("Removed \"$clean\" from character names"))
        }
    }

    fun removeSeriesNameOverride(rawName: String) {
        val state = uiState.value
        val seriesKey = state.seriesNameKey
        val clean = rawName.trim()
        if (seriesKey.isBlank() || clean.isEmpty()) return
        viewModelScope.launch {
            libraryRepository.removeSeriesNameOverride(seriesKey, clean)
        }
    }

    fun toggleBookmark() {
        val state = uiState.value
        val article = state.article ?: return
        val nextBookmarked = !article.isBookmarked
        val isOnline = article.sourceUrl.isNotBlank() || article.seriesId != null
        viewModelScope.launch {
            if (isOnline && state.offlineBookChapters.size > 1) {
                libraryRepository.setBookmarkForArticles(
                    ids = state.offlineBookChapters.map { it.article.id },
                    bookmarked = nextBookmarked
                )
            } else {
                libraryRepository.toggleBookmark(article.id, article.isBookmarked)
            }
            val msg = when {
                isOnline && nextBookmarked -> "Bookmarked to Library"
                isOnline && !nextBookmarked -> "Removed from Library"
                nextBookmarked -> "Bookmarked"
                else -> "Bookmark removed"
            }
            _notices.tryEmit(ReaderNoticeEvent(msg))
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
        libraryRepository.updateReadingProgress(id, progress, firstVisibleIndex, deltaChars)
    }

    fun speakWord(text: String, pinyin: String? = null) {
        val s = uiState.value.settings
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, s.ttsSystemVoiceName)
        ttsManager.speakWord(text, pinyin)
    }

    fun togglePlayPause() {
        val state = uiState.value
        if (state.ttsState.isPlaying) {
            ttsManager.pause()
        } else {
            val startIdx = if (state.ttsState.activeSentenceIndex >= 0) state.ttsState.activeSentenceIndex else 0
            val s = state.settings
            ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, s.ttsSystemVoiceName)
            ttsManager.startReadingSentences(state.sentences, startIdx)
        }
    }

    fun stepSentence(delta: Int) {
        val s = uiState.value.settings
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, s.ttsSystemVoiceName)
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
        settingsStore.updateTtsSpeechRate(next)
    }

    fun updateTheme(themeId: String) = settingsStore.updateReaderTheme(themeId)
    fun updateFontSize(sizeSp: Float) = settingsStore.updateFontSize(sizeSp)
    fun updateLineSpacing(multiplier: Float) = settingsStore.updateLineSpacing(multiplier)
    fun updatePinyinMode(mode: PinyinMode) = settingsStore.updatePinyinMode(mode)
    fun updateShowHskUnderlines(enabled: Boolean) = settingsStore.updateShowHskUnderlines(enabled)
    fun toggleUnderlineHskLevel(level: Int) = settingsStore.toggleUnderlineHskLevel(level)
    fun updateShowCommonFreqUnderlines(enabled: Boolean) = settingsStore.updateShowCommonFreqUnderlines(enabled)
    fun updateToneColorPinyin(enabled: Boolean) = settingsStore.updateToneColorPinyin(enabled)
    fun updatePinyinSolidColor(argb: Long) = settingsStore.updatePinyinSolidColor(argb)
    fun updatePinyinToneColor(tone: Int, argb: Long) = settingsStore.updatePinyinToneColor(tone, argb)
    fun resetPinyinColors() = settingsStore.resetPinyinColors()
    fun updateWordSpacingDp(spacingDp: Float) = settingsStore.updateWordSpacingDp(spacingDp)

    override fun onCleared() {
        super.onCleared()
        prefetchJob?.cancel()
        switchJob?.cancel()
        touchReadJob?.cancel()
        aiExplainJob?.cancel()
        flushPendingProgress()
        ttsManager.stop()
    }

    companion object {
        const val TITLE_SENTENCE_INDEX = -100
        const val BOOK_TITLE_SENTENCE_INDEX = -200

        private val segmentCacheLock = Any()
        private val segmentCache = object : LinkedHashMap<SegmentCacheKey, SegmentedChapterData>(48, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SegmentCacheKey, SegmentedChapterData>?): Boolean {
                return size > 36
            }
        }

        private val articleEntityCacheLock = Any()
        private val articleEntityCache = object : LinkedHashMap<Long, ArticleEntity>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ArticleEntity>?): Boolean {
                return size > 12
            }
        }
    }
}
