package com.example.ui.reader

import android.webkit.CookieManager
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ChineseTtsManager
import com.example.audio.TtsState
import com.example.data.dictionary.CachedSegmentationPayload
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.ClauseDiscourseSplitter
import com.example.data.dictionary.DictionaryEntry
import com.example.data.dictionary.DiscourseClause
import com.example.data.dictionary.PinyinUtils
import com.example.data.dictionary.SentenceSyntaxAnalysis
import com.example.data.dictionary.SentenceSyntaxAnalyzer
import com.example.data.dictionary.TextToken
import com.example.data.local.ArticleEntity
import com.example.data.local.ChapterGrouping
import com.example.data.local.GroupedChapterItem
import com.example.data.local.PinyinMode
import com.example.data.local.PreferencesRepository
import com.example.data.local.ReaderSettings
import com.example.data.local.SavedWordEntity
import com.example.data.local.SeriesChapterEntity
import com.example.data.remote.ArticleFetcher
import com.example.data.remote.SentenceTranslator
import com.example.data.remote.SeriesDownloadProgress
import com.example.data.remote.SeriesDownloader
import com.example.data.repository.HanScrollRepository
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

data class CharacterBreakdownItem(
    val char: String,
    val pinyin: String,
    val shortGloss: String,
    val fullDefinition: String,
    val hskLevel: Int,
    val frequencyTier: Int = 0
)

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
    val isDetectedName: Boolean = false,
    val characterBreakdown: List<CharacterBreakdownItem> = emptyList(),
    val parentWord: SelectedWordDetail? = null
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
    val syntaxAnalysis: SentenceSyntaxAnalysis = SentenceSyntaxAnalysis(),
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

data class ReaderNoticeEvent(
    val message: String,
    val browserFallbackUrl: String? = null
)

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

private data class SegmentCacheKey(
    val articleId: Long,
    val bodyHash: Int,
    val dictVersion: Int
)

private data class ChapterNavStatus(
    val isSwitching: Boolean = false,
    val switchingDirection: Int = 0, // -1 prev, +1 next, 0 idle
    val bufferedNextArticleId: Long? = null
)

data class ReaderUiState(
    val article: ArticleEntity? = null,
    val currentChapterNumberLabel: String = "",
    val titleParagraph: PreparedParagraph? = null,
    val bookTitleParagraph: PreparedParagraph? = null,
    val paragraphs: List<PreparedParagraph> = emptyList(),
    val sentences: List<String> = emptyList(),
    val prevChapterUrl: String = "",
    val nextChapterUrl: String = "",
    val catalogUrl: String = "",
    val canGoPrev: Boolean = false,
    val canGoNext: Boolean = false,
    val isSwitchingChapter: Boolean = false,
    val switchingDirection: Int = 0,
    val isNextChapterBuffered: Boolean = false,
    val settings: ReaderSettings = ReaderSettings(),
    val savedWordsMap: Map<String, SavedWordEntity> = emptyMap(),
    val savedHanziSet: Set<String> = emptySet(),
    val ttsState: TtsState = TtsState(),
    val selectedWord: SelectedWordDetail? = null,
    val selectedSentence: SelectedSentenceDetail? = null,
    val downloadProgress: SeriesDownloadProgress? = null,
    val seriesChapters: List<SeriesChapterEntity> = emptyList(),
    val offlineBookChapters: List<GroupedChapterItem> = emptyList(),
    val isLoading: Boolean = true
)

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    initialArticleId: Long,
    private val repository: HanScrollRepository,
    private val preferences: PreferencesRepository,
    private val ttsManager: ChineseTtsManager,
    private val sentenceTranslator: SentenceTranslator,
    private val seriesDownloader: SeriesDownloader,
    private val articleFetcher: ArticleFetcher
) : ViewModel() {

    private val _currentArticleId = MutableStateFlow(initialArticleId)
    private val _instantArticle = MutableStateFlow<ArticleEntity?>(null)
    private val _selectedWord = MutableStateFlow<SelectedWordDetail?>(null)
    private val _selectedSentence = MutableStateFlow<SelectedSentenceDetail?>(null)
    private val _chapterNavStatus = MutableStateFlow(ChapterNavStatus())
    private val _notices = MutableSharedFlow<ReaderNoticeEvent>(extraBufferCapacity = 4)
    val notices: SharedFlow<ReaderNoticeEvent> = _notices.asSharedFlow()

    private var translateJob: Job? = null
    private var syntaxJob: Job? = null
    private var wordLookupJob: Job? = null
    private var progressWriteJob: Job? = null
    private var touchReadJob: Job? = null
    private var prefetchJob: Job? = null
    private var switchJob: Job? = null
    private var pendingProgress: Triple<Long, Float, Int>? = null
    private var maxParagraphLogged = -1
    private var lastPrefetchedSourceKey: String = ""

    // Generous in-memory LRU cache (36 chapters) so moving backward or forward through saved chapters renders in 0ms
    private val segmentCacheLock = Any()
    private val segmentCache = object : LinkedHashMap<SegmentCacheKey, SegmentedChapterData>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SegmentCacheKey, SegmentedChapterData>?): Boolean {
            return size > 36
        }
    }

    private fun peekCachedSegment(article: ArticleEntity, dictVersion: Int): SegmentedChapterData? {
        val bodyHash = (article.title.hashCode() * 31) + (article.englishTitle.hashCode() * 17) + article.body.hashCode()
        val key = SegmentCacheKey(article.id, bodyHash, dictVersion)
        return synchronized(segmentCacheLock) { segmentCache[key] }
    }

    private val _selectionState = combine(_selectedWord, _selectedSentence, _chapterNavStatus) { w, s, nav ->
        Triple(w, s, nav)
    }

    private val currentArticleFlow = _currentArticleId.flatMapLatest { id ->
        val instant = _instantArticle.value?.takeIf { it.id == id }
        repository.observeArticle(id).onStart {
            if (instant != null) emit(instant)
        }
    }

    // Emit only when the actual text / navigation fields change — NEVER on scroll progress writes!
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

    // Decoupled saved words map — saving/unsaving a word is O(1) and NEVER re-segments the chapter!
    private val savedWordsMapFlow = repository.savedWords
        .map { list -> list.associateBy { it.hanzi } }
        .flowOn(Dispatchers.Default)

    private val _offlineBundleFlow = combine(
        articleTextFlow,
        repository.articles.distinctUntilChanged { old, new ->
            old.size == new.size && old.map { Triple(it.id, it.title, it.nextChapterUrl) } ==
                new.map { Triple(it.id, it.title, it.nextChapterUrl) }
        },
        repository.series,
        seriesDownloader.progress
    ) { currentArticle, allArticles, allSeries, dlProgress ->
        val bookChapters = if (currentArticle == null) {
            emptyList()
        } else {
            ChapterGrouping.findOrderedBookChaptersFor(currentArticle, allArticles, allSeries)
        }
        Triple(currentArticle?.seriesId, bookChapters, dlProgress)
    }.flatMapLatest { (seriesId, bookChapters, dlProgress) ->
        if (seriesId != null) {
            combine(repository.observeSeriesChapters(seriesId), flowOf(bookChapters), flowOf(dlProgress)) { chs, arts, dl ->
                Triple(chs, arts, dl)
            }
        } else {
            flowOf(Triple(emptyList<SeriesChapterEntity>(), bookChapters, dlProgress))
        }
    }

    // Heavy segmentation & name detection runs ONCE per chapter on Dispatchers.Default, cached in LRU.
    private val segmentedChapterFlow = combine(
        articleTextFlow,
        ChineseDictionary.readyVersion
    ) { article, dictVersion ->
        if (article == null) {
            SegmentedChapterData()
        } else {
            val seg = getOrSegmentArticle(article, dictVersion)
            scheduleAdjacentChapterWarmup(
                currentArticle = article,
                resolvedPrevUrl = seg.resolvedPrevUrl,
                resolvedNextUrl = seg.resolvedNextUrl,
                offlineChapters = uiState.value.offlineBookChapters,
                dictVersion = dictVersion
            )
            seg
        }
    }.flowOn(Dispatchers.Default)

    private val chapterWithSavedFlow = combine(
        currentArticleFlow,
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
    ) { (article, segmented, savedMap), settings, ttsState, (selectedWord, selectedSentence, navStatus), (seriesChapters, offlineChapters, dlProgress) ->
        if (article != null && maxParagraphLogged < 0) {
            maxParagraphLogged = article.currentParagraphIndex
        }

        // Fast-path synchronous LRU lookup: if user just switched chapters and it's already warm in RAM,
        // emit the pre-segmented paragraphs on the very first frame (zero blank flicker, zero thread hop!).
        val dictVersion = ChineseDictionary.readyVersion.value
        val effectiveSegmented = when {
            article == null -> segmented
            segmented.articleId == article.id -> segmented
            else -> peekCachedSegment(article, dictVersion) ?: segmented
        }

        if (article != null && offlineChapters.size > 1) {
            scheduleAdjacentChapterWarmup(
                currentArticle = article,
                resolvedPrevUrl = effectiveSegmented.resolvedPrevUrl,
                resolvedNextUrl = effectiveSegmented.resolvedNextUrl,
                offlineChapters = offlineChapters,
                dictVersion = dictVersion
            )
        }

        val syncedSelectedWord = selectedWord?.let { current ->
            val saved = savedMap[current.hanzi]
            current.copy(
                isSaved = saved != null,
                personalNote = saved?.personalNote ?: current.personalNote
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
            ttsState = ttsState,
            selectedWord = syncedSelectedWord,
            selectedSentence = selectedSentence,
            downloadProgress = dlProgress,
            seriesChapters = seriesChapters,
            offlineBookChapters = offlineChapters,
            isLoading = !segMatchesArticle && article == null
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = ReaderUiState()
    )

    private suspend fun getOrSegmentArticle(
        article: ArticleEntity,
        dictVersion: Int
    ): SegmentedChapterData {
        val bodyHash = (article.title.hashCode() * 31) + (article.englishTitle.hashCode() * 17) + article.body.hashCode()
        val key = SegmentCacheKey(article.id, bodyHash, dictVersion)
        synchronized(segmentCacheLock) {
            segmentCache[key]?.let { cached ->
                return cached
            }
        }

        // Fast path 2: Persisted Room segmentation cache (~3 ms hydration, zero HanLP recomputation on cold start!)
        if (ChineseDictionary.isDictionaryLoaded) {
            val persisted = repository.getCachedSegmentation(
                articleId = article.id,
                bodyHash = bodyHash,
                segmenterVersion = ChineseDictionary.SEGMENTER_VERSION
            )
            if (persisted != null) {
                val (prevUrl, nextUrl, catalogUrl) = repository.getAdjacentSeriesChapterUrls(article)
                val hydrated = SegmentedChapterData(
                    articleId = article.id,
                    titleParagraph = persisted.titleTokens?.let { PreparedParagraph.from(it) },
                    bookTitleParagraph = persisted.bookTitleTokens?.let { PreparedParagraph.from(it) },
                    paragraphs = persisted.paragraphTokens.map { PreparedParagraph.from(it) },
                    sentences = persisted.sentences,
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
                detectedNames = detectedNames
            ).first.map { it.copy(sentenceIndex = TITLE_SENTENCE_INDEX) }
        } else null
        val titleParagraph = titleTokens?.let { PreparedParagraph.from(it) }

        val bookTitleTokens = if (article.englishTitle.any { PinyinUtils.isCjkChar(it) }) {
            ChineseDictionary.segmentParagraph(
                paragraph = article.englishTitle,
                sentenceOffset = BOOK_TITLE_SENTENCE_INDEX,
                detectedNames = detectedNames
            ).first.map { it.copy(sentenceIndex = BOOK_TITLE_SENTENCE_INDEX) }
        } else null
        val bookTitleParagraph = bookTitleTokens?.let { PreparedParagraph.from(it) }

        val rawParagraphs = PinyinUtils.splitParagraphs(article.body)
        val rawParagraphTokens = ArrayList<List<TextToken>>(rawParagraphs.size)
        val preparedParagraphs = ArrayList<PreparedParagraph>(rawParagraphs.size)
        var offset = 0
        for (para in rawParagraphs) {
            val (tokens, nextOffset) = ChineseDictionary.segmentParagraph(
                paragraph = para,
                sentenceOffset = offset,
                detectedNames = detectedNames
            )
            rawParagraphTokens.add(tokens)
            preparedParagraphs.add(PreparedParagraph.from(tokens))
            offset = nextOffset
        }

        val allSentences = PinyinUtils.splitSentences(article.body)
        val (prevUrl, nextUrl, catalogUrl) = repository.getAdjacentSeriesChapterUrls(article)

        val result = SegmentedChapterData(
            articleId = article.id,
            titleParagraph = titleParagraph,
            bookTitleParagraph = bookTitleParagraph,
            paragraphs = preparedParagraphs,
            sentences = allSentences,
            resolvedPrevUrl = prevUrl,
            resolvedNextUrl = nextUrl,
            resolvedCatalogUrl = catalogUrl
        )
        synchronized(segmentCacheLock) {
            segmentCache[key] = result
        }
        // Only persist once both CC-CEDICT and HanLP have finished initializing so cached segmentation is full-quality
        if (ChineseDictionary.isDictionaryLoaded && dictVersion >= 2) {
            repository.saveCachedSegmentation(
                articleId = article.id,
                bodyHash = bodyHash,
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

    /**
     * Quietly warms BOTH previous and next saved chapters in the LRU segment cache
     * (alternating -1, +1, -2, +2, -3, +3) AND prefetches the next web chapter if not yet downloaded,
     * so paging rapidly backward or forward through chapters renders in 0ms.
     */
    private fun scheduleAdjacentChapterWarmup(
        currentArticle: ArticleEntity,
        resolvedPrevUrl: String,
        resolvedNextUrl: String,
        offlineChapters: List<GroupedChapterItem>,
        dictVersion: Int
    ) {
        val sourceKey = "${currentArticle.id}:$resolvedPrevUrl:$resolvedNextUrl:${offlineChapters.size}:$dictVersion"
        if (sourceKey == lastPrefetchedSourceKey) return
        lastPrefetchedSourceKey = sourceKey

        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                // 1. Pre-segment surrounding offline chapters in alternating distance order (-1, +1, -2, +2, -3, +3)
                val curIdx = offlineChapters.indexOfFirst { it.article.id == currentArticle.id }
                val warmQueue = ArrayList<ArticleEntity>(8)
                val seenIds = HashSet<Long>().apply { add(currentArticle.id) }
                if (curIdx >= 0) {
                    val offsets = intArrayOf(-1, 1, -2, 2, -3, 3)
                    for (delta in offsets) {
                        val candidate = offlineChapters.getOrNull(curIdx + delta)?.article ?: continue
                        if (seenIds.add(candidate.id)) {
                            warmQueue.add(candidate)
                        }
                    }
                }

                // Also resolve immediate prev/next by URL in case they aren't in offlineChapters yet
                val prevByUrl = if (resolvedPrevUrl.isNotBlank()) {
                    withContext(Dispatchers.IO) { repository.getArticleBySourceUrl(resolvedPrevUrl) }
                } else null
                if (prevByUrl != null && seenIds.add(prevByUrl.id)) {
                    warmQueue.add(0, prevByUrl)
                }

                var nextArticle = if (curIdx >= 0 && curIdx + 1 < offlineChapters.size) {
                    offlineChapters[curIdx + 1].article
                } else if (resolvedNextUrl.isNotBlank()) {
                    withContext(Dispatchers.IO) { repository.getArticleBySourceUrl(resolvedNextUrl) }
                } else null
                if (nextArticle != null && seenIds.add(nextArticle.id)) {
                    warmQueue.add(nextArticle)
                }

                // Segment all already-downloaded neighbor chapters right away
                for (neighbor in warmQueue) {
                    if (peekCachedSegment(neighbor, dictVersion) == null) {
                        getOrSegmentArticle(neighbor, dictVersion)
                    }
                }

                // 2. If the next chapter isn't downloaded yet and we have a valid next URL, fetch & store it quietly
                if (nextArticle == null && ChapterGrouping.isValidChapterUrl(resolvedNextUrl, currentArticle.sourceUrl)) {
                    val fetchedId = fetchAndStoreChapter(
                        targetUrl = resolvedNextUrl,
                        referenceArticle = currentArticle,
                        isNextFromReference = true,
                        markAsReadNow = false
                    ).getOrNull()
                    if (fetchedId != null) {
                        nextArticle = withContext(Dispatchers.IO) { repository.getArticleById(fetchedId) }
                        if (nextArticle != null && nextArticle.id != currentArticle.id) {
                            getOrSegmentArticle(nextArticle, dictVersion)
                        }
                    }
                }

                if (nextArticle != null && nextArticle.id != currentArticle.id) {
                    _chapterNavStatus.value = _chapterNavStatus.value.copy(
                        bufferedNextArticleId = nextArticle.id
                    )
                }
            } catch (_: Throwable) {
                // Silent background warmup — never interrupt the reader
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
        val newId = repository.importArticle(
            title = fetched.title,
            englishTitle = referenceArticle.englishTitle.ifBlank { fetched.bookTitle },
            author = referenceArticle.author,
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
            markAsReadNow = markAsReadNow
        )
        Result.success(newId)
    }

    /**
     * Switches directly to another downloaded chapter in-place in 0ms without tearing down ReaderScreen.
     * Uses the already-loaded in-memory ArticleEntity and debounces the SQLite lastReadAt touch so
     * rapid back/next taps never block on Room queries or trigger cascading table invalidations.
     */
    fun switchToArticle(targetArticleId: Long) {
        if (targetArticleId <= 0L || targetArticleId == _currentArticleId.value) return
        if (pendingProgress != null) flushPendingProgress()
        if (ttsManager.state.value.isPlaying) stopAudio()
        if (_selectedWord.value != null || _selectedSentence.value != null) dismissAllPopups()

        val inMemoryTarget = uiState.value.offlineBookChapters
            .firstOrNull { it.article.id == targetArticleId }
            ?.article
        _instantArticle.value = inMemoryTarget
        maxParagraphLogged = inMemoryTarget?.currentParagraphIndex ?: -1
        _chapterNavStatus.value = ChapterNavStatus()
        _currentArticleId.value = targetArticleId

        touchReadJob?.cancel()
        touchReadJob = viewModelScope.launch(Dispatchers.IO) {
            delay(650L)
            if (_currentArticleId.value != targetArticleId) return@launch
            val art = repository.getArticleById(targetArticleId)
            if (art != null) {
                repository.updateReadingProgress(
                    articleId = art.id,
                    progress = art.scrollProgress,
                    paragraphIndex = art.currentParagraphIndex,
                    charsDelta = 0
                )
            }
        }
    }

    /**
     * Seamless Previous / Next chapter navigation that ALWAYS keeps the user in Reader view:
     * 1. Instant in-place switch if already stored locally (via grouped story order OR normalized URL).
     * 2. Otherwise fetches & stores the chapter right inside Reader view and switches in-place.
     * 3. Never kicks the user back to Browser unexpectedly — only shows a snackbar with an optional
     *    "Browser" action if the chapter is VIP-locked or fails to fetch headlessly.
     */
    fun navigateAdjacentChapter(isNext: Boolean) {
        val state = uiState.value
        val currentArticle = state.article ?: return
        if (state.isSwitchingChapter) return

        // 1. Check ordered local chapters of this story first (handles missing/mismatched prev/next URLs!)
        val bookChapters = state.offlineBookChapters
        val curIdx = bookChapters.indexOfFirst { it.article.id == currentArticle.id }
        val localAdjacentIdx = if (curIdx >= 0) curIdx + (if (isNext) 1 else -1) else -1
        val localAdjacent = bookChapters.getOrNull(localAdjacentIdx)
        val targetUrl = if (isNext) state.nextChapterUrl else state.prevChapterUrl

        // If targetUrl is blank and we have a local adjacent chapter, jump right to it!
        // If targetUrl is present and matches localAdjacent (or localAdjacent is the only link), jump immediately!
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
            // Fall back to localAdjacent if present, otherwise stay calmly in Reader view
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
            // 2. Normalized DB lookup (instant if already downloaded via any URL variant)
            val downloadedId = withContext(Dispatchers.IO) {
                repository.getArticleIdByUrl(targetUrl)
            }
            if (downloadedId != null && downloadedId != currentArticle.id) {
                switchToArticle(downloadedId)
                return@launch
            }

            // 3. Not downloaded yet -> fetch & store in-place while staying in Reader view!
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
                    // Fallback to local adjacent if available before showing error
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
        val baseEntry: DictionaryEntry? = token.entry
            ?: ChineseDictionary.lookupBase(token.text)
                ?.let { ChineseDictionary.resolveContextualReading(token.text, contextSentence, it) }
        val saved = state.savedWordsMap[token.text]
        val hasCustomSavedDef = saved != null &&
            !saved.deckId.startsWith("hsk_") &&
            saved.definition.isNotBlank() &&
            baseEntry != null &&
            saved.definition != baseEntry.primaryDefinition &&
            saved.definition != baseEntry.definition &&
            !baseEntry.definition.contains(saved.definition, ignoreCase = true)

        val isAutoName = token.isDetectedName && saved == null && baseEntry == null
        val charBreakdown = if (saved == null && baseEntry == null && token.text.length >= 2) {
            ChineseDictionary.characterBreakdown(token.text, state.savedWordsMap)
        } else {
            ""
        }
        val hasLocalDefinition = saved != null || baseEntry != null || isAutoName

        val breakdownItems = buildCharacterBreakdown(token.text, state.savedWordsMap)

        val resolvedPinyin = when {
            hasCustomSavedDef && !saved?.pinyin.isNullOrBlank() -> saved!!.pinyin
            baseEntry != null -> baseEntry.pinyin
            saved != null && saved.pinyin.isNotBlank() -> saved.pinyin
            else -> ChineseDictionary.fallbackPinyin(token.text)
        }
        val resolvedDefinition = when {
            hasCustomSavedDef -> saved!!.definition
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
            personalNote = saved?.personalNote ?: "",
            sentenceIndex = token.sentenceIndex,
            anchorRect = anchorRect,
            isLookingUpDefinition = !hasLocalDefinition,
            isLiveTranslation = false,
            isDetectedName = isAutoName,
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
                            definition = charBreakdown.ifEmpty {
                                "No definition available."
                            },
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
        val state = uiState.value
        val saved = state.savedWordsMap[item.char]
        _selectedWord.value = SelectedWordDetail(
            hanzi = item.char,
            pinyin = item.pinyin,
            definition = item.fullDefinition,
            hskLevel = saved?.hskLevel?.takeIf { it > 0 } ?: item.hskLevel,
            frequencyTier = item.frequencyTier,
            contextSentence = parent.contextSentence,
            isSaved = saved != null,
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
        syntaxJob?.cancel()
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
            syntaxAnalysis = SentenceSyntaxAnalysis(),
            anchorRect = anchorRect
        )
        _selectedSentence.value = initialDetail
        analyzeActiveSelection(initialDetail, state.savedWordsMap)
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
            syntaxAnalysis = SentenceSyntaxAnalysis()
        )
        _selectedSentence.value = updated
        analyzeActiveSelection(updated, uiState.value.savedWordsMap)
        translateActiveSelection(updated)
    }

    fun toggleExpandFullSentence() {
        val current = _selectedSentence.value ?: return
        if (!current.isMultiClause) return
        val nextExpanded = !current.isExpandedFullSentence
        val updated = current.copy(
            isExpandedFullSentence = nextExpanded,
            translatedText = null,
            isTranslating = true,
            errorMessage = null,
            syntaxAnalysis = SentenceSyntaxAnalysis()
        )
        _selectedSentence.value = updated
        analyzeActiveSelection(updated, uiState.value.savedWordsMap)
        translateActiveSelection(updated)
    }

    private fun analyzeActiveSelection(
        selection: SelectedSentenceDetail,
        savedMap: Map<String, SavedWordEntity>
    ) {
        syntaxJob?.cancel()
        val targetText = selection.chineseText
        val sentIdx = selection.sentenceIndex
        val clauseIdx = selection.activeClauseIndex
        val expanded = selection.isExpandedFullSentence
        syntaxJob = viewModelScope.launch {
            val analysis = withContext(Dispatchers.Default) {
                SentenceSyntaxAnalyzer.analyze(targetText, savedMap)
            }
            val current = _selectedSentence.value ?: return@launch
            if (current.sentenceIndex != sentIdx ||
                current.activeClauseIndex != clauseIdx ||
                current.isExpandedFullSentence != expanded
            ) return@launch
            _selectedSentence.value = current.copy(syntaxAnalysis = analysis)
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
                        errorMessage = err.message ?: "Offline — check Syntax tab for breakdown."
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
        syntaxJob?.cancel()
        _selectedSentence.value = null
    }

    fun dismissAllPopups() {
        wordLookupJob?.cancel()
        _selectedWord.value = null
        translateJob?.cancel()
        syntaxJob?.cancel()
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
        ttsManager.applySettings(s.ttsSpeechRate, s.ttsPitch, s.ttsSystemVoiceName)
        ttsManager.speakWord(text)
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

    fun toggleUnderlineHskLevel(level: Int) {
        viewModelScope.launch { preferences.toggleUnderlineHskLevel(level) }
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
        prefetchJob?.cancel()
        switchJob?.cancel()
        touchReadJob?.cancel()
        flushPendingProgress()
        ttsManager.stop()
    }

    companion object {
        const val TITLE_SENTENCE_INDEX = -100
        const val BOOK_TITLE_SENTENCE_INDEX = -200
    }
}
