package com.example.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import com.example.ui.components.AppIcons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.HskBadge
import com.example.ui.theme.NewsreaderFontFamily
import com.example.ui.theme.readerPaletteFor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
    onOpenArticle: (Long) -> Unit = {},
    onOpenChapterUrl: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isAppDark = MaterialTheme.colorScheme.background.red < 0.3f
    val palette = readerPaletteFor(uiState.settings.readerThemeId, isAppDark)
    val density = LocalDensity.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showChrome by remember { mutableStateOf(true) }
    var showAudioBar by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showFullEditSheet by remember { mutableStateOf(false) }
    var showOfflineSheet by remember { mutableStateOf(false) }

    val rootCoordsRef = remember { CoordsRef() }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var readerWidthPx by remember { mutableStateOf(0f) }
    val horizontalPaddingPx = with(density) { 44.dp.toPx() }
    val scaledDensity = density.fontScale * density.density

    val bodyPaintSet = remember(uiState.settings.fontSizeSp, density.density, density.fontScale, palette.isDark, uiState.settings.pinyinColors) {
        val pySp = (uiState.settings.fontSizeSp * 0.42f).coerceIn(9.5f, 14f)
        ReaderPaintSet(
            density = density.density,
            scaledDensity = scaledDensity,
            bodyFontSizeSp = uiState.settings.fontSizeSp,
            pinyinFontSizeSp = pySp,
            isDark = palette.isDark,
            pinyinColors = uiState.settings.pinyinColors
        )
    }
    val titlePaintSet = remember(uiState.settings.fontSizeSp, density.density, density.fontScale, palette.isDark, uiState.settings.pinyinColors) {
        val tSp = (uiState.settings.fontSizeSp + 8f).coerceAtMost(34f)
        val pySp = (tSp * 0.40f).coerceIn(10f, 14f)
        ReaderPaintSet(
            density = density.density,
            scaledDensity = scaledDensity,
            bodyFontSizeSp = tSp,
            pinyinFontSizeSp = pySp,
            isDark = palette.isDark,
            pinyinColors = uiState.settings.pinyinColors
        ).apply {
            hanziPaint.typeface = android.graphics.Typeface.DEFAULT_BOLD
            savedHanziPaint.typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }
    val bookTitlePaintSet = remember(density.density, density.fontScale, palette.isDark, uiState.settings.pinyinColors) {
        ReaderPaintSet(
            density = density.density,
            scaledDensity = scaledDensity,
            bodyFontSizeSp = 17f,
            pinyinFontSizeSp = 10f,
            isDark = palette.isDark,
            pinyinColors = uiState.settings.pinyinColors
        )
    }

    val listState = rememberLazyListState()
    var lastRestoredArticleId by remember { mutableStateOf<Long?>(null) }

    BackHandler {
        when {
            showOfflineSheet -> showOfflineSheet = false
            showFullEditSheet -> showFullEditSheet = false
            uiState.selectedWord != null || uiState.selectedSentence != null -> viewModel.dismissAllPopups()
            else -> {
                viewModel.flushPendingProgress()
                viewModel.stopAudio()
                onBack()
            }
        }
    }

    // Collect reader navigation notices (e.g., VIP chapter fallback) without kicking user out of Reader
    LaunchedEffect(viewModel) {
        viewModel.notices.collect { notice ->
            val fallbackUrl = notice.browserFallbackUrl
            val result = snackbarHostState.showSnackbar(
                message = notice.message,
                actionLabel = if (!fallbackUrl.isNullOrBlank()) "Open in Browser" else null,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && !fallbackUrl.isNullOrBlank()) {
                viewModel.flushPendingProgress()
                viewModel.stopAudio()
                onOpenChapterUrl(fallbackUrl)
            }
        }
    }

    // Dismiss floating anchored popovers when the user scrolls (only when one is open)
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && !showFullEditSheet &&
            (uiState.selectedWord != null || uiState.selectedSentence != null)
        ) {
            viewModel.dismissAllPopups()
        }
    }

    // Restore saved paragraph position (or reset to top) whenever the active chapter switches in-place
    LaunchedEffect(uiState.article?.id, uiState.paragraphs.size) {
        val article = uiState.article
        if (article != null && uiState.paragraphs.isNotEmpty() && lastRestoredArticleId != article.id) {
            lastRestoredArticleId = article.id
            val targetIdx = article.currentParagraphIndex.coerceIn(0, uiState.paragraphs.lastIndex)
            if (targetIdx > 0) {
                listState.scrollToItem(targetIdx + 1)
            } else {
                listState.scrollToItem(0)
            }
        }
    }

    // Track and persist scroll progress smoothly
    LaunchedEffect(uiState.article?.id, uiState.paragraphs.size) {
        val total = uiState.paragraphs.size
        if (total > 0) {
            snapshotFlow { listState.firstVisibleItemIndex }
                .distinctUntilChanged()
                .collect { idx ->
                    val paraIdx = (idx - 1).coerceAtLeast(0)
                    viewModel.reportScrollProgress(paraIdx, total)
                }
        }
    }

    // Track scrollPercent inside its own child composable to avoid recomposing the whole ReaderScreen

    val hasChapterNav = uiState.canGoPrev ||
        uiState.canGoNext ||
        uiState.catalogUrl.isNotBlank() ||
        uiState.offlineBookChapters.size > 1
    val showChapterNavBar = showChrome && !showAudioBar && hasChapterNav

    val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val safeTopPx = statusTopPx + with(density) { (if (showChrome) 66.dp else 8.dp).toPx() }
    val safeBottomPx = navBottomPx + with(density) {
        when {
            showAudioBar -> 96.dp
            showChapterNavBar -> 74.dp
            else -> 12.dp
        }.toPx()
    }

    val onBlankTap: () -> Unit = {
        if (uiState.selectedWord != null || uiState.selectedSentence != null) {
            viewModel.dismissAllPopups()
        } else {
            showChrome = !showChrome
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .onGloballyPositioned { rootCoordsRef.coords = it }
            .onSizeChanged { rootSize = it }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onBlankTap
            )
    ) {
        val article = uiState.article
        if (uiState.isLoading && article == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary
            )
        } else if (article == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Story not found", style = MaterialTheme.typography.headlineSmall, color = palette.text)
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = palette.text)
                }
            }
        } else {
            // Main Reading Canvas
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .onSizeChanged { size ->
                            val inner = (size.width.toFloat() - horizontalPaddingPx).coerceAtLeast(1f)
                            if (kotlin.math.abs(inner - readerWidthPx) > 1f) {
                                readerWidthPx = inner
                            }
                        },
                    contentPadding = PaddingValues(
                        top = 104.dp,
                        bottom = if (showAudioBar) 148.dp else 116.dp,
                        start = 22.dp,
                        end = 22.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // Chapter Title Header
                    item(key = "reader_title") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HskBadge(level = article.hskLevel)
                                val chBadge = if (uiState.currentChapterNumberLabel.isNotBlank()) "${uiState.currentChapterNumberLabel} · " else ""
                                Text(
                                    text = "$chBadge${article.category} · ${article.characterCount} chars",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.secondaryText
                                )
                            }
                            val effectiveWidthPx = if (readerWidthPx > 1f) readerWidthPx else (rootSize.width.toFloat() - horizontalPaddingPx).coerceAtLeast(1f)
                            val clauseStart = uiState.selectedSentence?.highlightStartOffset ?: 0
                            val clauseEnd = uiState.selectedSentence?.highlightEndOffset ?: 0
                            if (uiState.titleParagraph != null) {
                                RubyTextParagraph(
                                    paragraph = uiState.titleParagraph!!,
                                    maxWidthPx = effectiveWidthPx,
                                    paintSet = titlePaintSet,
                                    settings = uiState.settings,
                                    palette = palette,
                                    savedHanziSet = uiState.savedHanziSet,
                                    activeSentenceIndex = uiState.ttsState.activeSentenceIndex,
                                    selectedHanzi = uiState.selectedWord?.hanzi,
                                    selectedSentenceIndex = uiState.selectedWord?.sentenceIndex,
                                    translatedSentenceIndex = uiState.selectedSentence?.sentenceIndex,
                                    translatedClauseStart = clauseStart,
                                    translatedClauseEnd = clauseEnd,
                                    rootCoordsRef = rootCoordsRef,
                                    onWordTap = viewModel::onWordTapped,
                                    onSentenceDoubleTap = viewModel::onSentenceDoubleTapped,
                                    onEmptyTap = onBlankTap,
                                    textColorOverride = palette.text,
                                    isTitle = true,
                                    modifier = Modifier.testTag("reader_title_interactive")
                                )
                            } else {
                                val titleFontSizeSp = (uiState.settings.fontSizeSp + 10f).coerceAtMost(38f)
                                Text(
                                    text = article.title,
                                    fontSize = titleFontSizeSp.sp,
                                    lineHeight = (titleFontSizeSp * 1.25f).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.text
                                )
                            }
                            if (uiState.bookTitleParagraph != null) {
                                RubyTextParagraph(
                                    paragraph = uiState.bookTitleParagraph!!,
                                    maxWidthPx = effectiveWidthPx,
                                    paintSet = bookTitlePaintSet,
                                    settings = uiState.settings,
                                    palette = palette,
                                    savedHanziSet = uiState.savedHanziSet,
                                    activeSentenceIndex = uiState.ttsState.activeSentenceIndex,
                                    selectedHanzi = uiState.selectedWord?.hanzi,
                                    selectedSentenceIndex = uiState.selectedWord?.sentenceIndex,
                                    translatedSentenceIndex = uiState.selectedSentence?.sentenceIndex,
                                    translatedClauseStart = clauseStart,
                                    translatedClauseEnd = clauseEnd,
                                    rootCoordsRef = rootCoordsRef,
                                    onWordTap = viewModel::onWordTapped,
                                    onSentenceDoubleTap = viewModel::onSentenceDoubleTapped,
                                    onEmptyTap = onBlankTap,
                                    textColorOverride = palette.secondaryText,
                                    forceHidePinyin = true,
                                    isTitle = true,
                                    modifier = Modifier.testTag("reader_book_title_interactive")
                                )
                            } else if (article.englishTitle.isNotBlank()) {
                                Text(
                                    text = article.englishTitle,
                                    fontFamily = NewsreaderFontFamily,
                                    fontSize = 18.sp,
                                    lineHeight = 25.sp,
                                    color = palette.secondaryText
                                )
                            }
                            if (article.author.isNotBlank()) {
                                Text(
                                    text = "by ${article.author}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.secondaryText
                                )
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(top = 8.dp),
                                color = palette.secondaryText.copy(alpha = 0.2f)
                            )
                        }
                    }

                    // Segmented Interactive Paragraphs
                    itemsIndexed(
                        items = uiState.paragraphs,
                        key = { idx, _ -> "para_$idx" },
                        contentType = { _, _ -> "paragraph" }
                    ) { _, preparedPara ->
                        val effectiveWidthPx = if (readerWidthPx > 1f) readerWidthPx else (rootSize.width.toFloat() - horizontalPaddingPx).coerceAtLeast(1f)
                        RubyTextParagraph(
                            paragraph = preparedPara,
                            maxWidthPx = effectiveWidthPx,
                            paintSet = bodyPaintSet,
                            settings = uiState.settings,
                            palette = palette,
                            savedHanziSet = uiState.savedHanziSet,
                            activeSentenceIndex = uiState.ttsState.activeSentenceIndex,
                            selectedHanzi = uiState.selectedWord?.hanzi,
                            selectedSentenceIndex = uiState.selectedWord?.sentenceIndex,
                            translatedSentenceIndex = uiState.selectedSentence?.sentenceIndex,
                            translatedClauseStart = uiState.selectedSentence?.highlightStartOffset ?: 0,
                            translatedClauseEnd = uiState.selectedSentence?.highlightEndOffset ?: 0,
                            rootCoordsRef = rootCoordsRef,
                            onWordTap = viewModel::onWordTapped,
                            onSentenceDoubleTap = viewModel::onSentenceDoubleTapped,
                            onEmptyTap = onBlankTap
                        )
                    }

                    // End of chapter footer
                    item(key = "reader_end") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp, bottom = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.width(64.dp),
                                color = palette.secondaryText.copy(alpha = 0.35f)
                            )
                            Text(
                                text = "完 · End of chapter",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.secondaryText
                            )
                            if (hasChapterNav) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (uiState.canGoPrev) {
                                        OutlinedButton(
                                            onClick = { viewModel.navigateAdjacentChapter(isNext = false) },
                                            enabled = !uiState.isSwitchingChapter,
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("reader_prev_chapter_button")
                                        ) {
                                            if (uiState.isSwitchingChapter && uiState.switchingDirection < 0) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = palette.text
                                                )
                                            } else {
                                                Text("← Prev", color = palette.text, maxLines = 1)
                                            }
                                        }
                                    }
                                    if (uiState.catalogUrl.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.flushPendingProgress()
                                                viewModel.stopAudio()
                                                onOpenChapterUrl(uiState.catalogUrl)
                                            },
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("reader_catalog_button")
                                        ) {
                                            Text("Catalog", color = palette.text, maxLines = 1)
                                        }
                                    }
                                    if (uiState.canGoNext) {
                                        Button(
                                            onClick = { viewModel.navigateAdjacentChapter(isNext = true) },
                                            enabled = !uiState.isSwitchingChapter,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("reader_next_chapter_button")
                                        ) {
                                            if (uiState.isSwitchingChapter && uiState.switchingDirection > 0) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = MaterialTheme.colorScheme.onPrimary
                                                )
                                            } else {
                                                Text("Next Chapter →", maxLines = 1)
                                            }
                                        }
                                    }
                                }
                                if (uiState.canGoNext || uiState.seriesChapters.isNotEmpty() || uiState.offlineBookChapters.size > 1) {
                                    OutlinedButton(
                                        onClick = { showOfflineSheet = true },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("reader_end_download_ahead_button")
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Download,
                                            contentDescription = null,
                                            tint = palette.text,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Offline Chapters", color = palette.text, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Collapsible Top Bar
            AnimatedVisibility(
                visible = showChrome,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Surface(
                    color = palette.surface.copy(alpha = 0.96f),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    viewModel.flushPendingProgress()
                                    viewModel.stopAudio()
                                    onBack()
                                },
                                modifier = Modifier.testTag("reader_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back),
                                    tint = palette.text
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = article.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                ScrollPercentLabel(
                                    listState = listState,
                                    totalParagraphs = uiState.paragraphs.size,
                                    color = palette.secondaryText
                                )
                            }
                            val webViewUrl = article.sourceUrl.ifBlank { uiState.catalogUrl }
                            val isOnlineChapter = webViewUrl.isNotBlank() ||
                                article.seriesId != null ||
                                uiState.nextChapterUrl.isNotBlank()
                            if (webViewUrl.isNotBlank()) {
                                IconButton(
                                    onClick = {
                                        viewModel.flushPendingProgress()
                                        viewModel.stopAudio()
                                        onOpenChapterUrl(webViewUrl)
                                    },
                                    modifier = Modifier.testTag("reader_open_webview_button")
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Public,
                                        contentDescription = "Open chapter in WebView",
                                        tint = palette.text
                                    )
                                }
                            }
                            if (isOnlineChapter) {
                                val dlRunning = uiState.downloadProgress?.isFinished == false
                                IconButton(
                                    onClick = { showOfflineSheet = true },
                                    modifier = Modifier.testTag("reader_download_button")
                                ) {
                                    if (dlRunning) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = AppIcons.Download,
                                            contentDescription = "Offline chapters and download ahead",
                                            tint = palette.text
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = viewModel::toggleBookmark,
                                modifier = Modifier.testTag("reader_bookmark_button")
                            ) {
                                Icon(
                                    imageVector = if (article.isBookmarked) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                                    contentDescription = stringResource(R.string.cd_bookmark),
                                    tint = if (article.isBookmarked) MaterialTheme.colorScheme.primary else palette.text
                                )
                            }
                            IconButton(
                                onClick = { showAudioBar = !showAudioBar },
                                modifier = Modifier.testTag("reader_audio_toggle")
                            ) {
                                Icon(
                                    imageVector = AppIcons.VolumeUp,
                                    contentDescription = stringResource(R.string.cd_toggle_audio),
                                    tint = if (showAudioBar || uiState.ttsState.isPlaying) MaterialTheme.colorScheme.primary else palette.text
                                )
                            }
                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.testTag("reader_settings_button")
                            ) {
                                Icon(
                                    imageVector = AppIcons.TextFields,
                                    contentDescription = stringResource(R.string.cd_reader_settings),
                                    tint = palette.text
                                )
                            }
                        }
                        ScrollProgressBar(
                            listState = listState,
                            totalParagraphs = uiState.paragraphs.size,
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = palette.secondaryText.copy(alpha = 0.14f)
                        )
                    }
                }
            }

            // Always-accessible Chapter Navigation Bar (Prev / Catalog / Next) when chrome is visible
            AnimatedVisibility(
                visible = showChapterNavBar,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
                    color = palette.surface.copy(alpha = 0.96f),
                    shadowElevation = 4.dp,
                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.secondaryText.copy(alpha = 0.16f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.navigateAdjacentChapter(isNext = false) },
                            enabled = uiState.canGoPrev && !uiState.isSwitchingChapter,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reader_bar_prev_chapter")
                        ) {
                            if (uiState.isSwitchingChapter && uiState.switchingDirection < 0) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("← Prev", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (uiState.offlineBookChapters.size > 1) {
                            OutlinedButton(
                                onClick = { showOfflineSheet = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("reader_bar_chapters")
                            ) {
                                Text(
                                    text = uiState.currentChapterNumberLabel.ifBlank { "Chapters" },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else if (uiState.catalogUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.flushPendingProgress()
                                    viewModel.stopAudio()
                                    onOpenChapterUrl(uiState.catalogUrl)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("reader_bar_catalog")
                            ) {
                                Text("Catalog", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Button(
                            onClick = { viewModel.navigateAdjacentChapter(isNext = true) },
                            enabled = uiState.canGoNext && !uiState.isSwitchingChapter,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reader_bar_next_chapter")
                        ) {
                            if (uiState.isSwitchingChapter && uiState.switchingDirection > 0) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text("Next →", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // Bottom Audio Mini-Player
            AnimatedVisibility(
                visible = showAudioBar,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = palette.surface,
                    shadowElevation = 6.dp,
                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.secondaryText.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { viewModel.cycleSpeechRate() }
                                    .testTag("tts_speed_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${String.format("%.2f", uiState.settings.ttsSpeechRate).trimEnd('0').trimEnd('.')}×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.text,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { viewModel.stepSentence(-1) },
                                    modifier = Modifier.testTag("tts_prev_button")
                                ) {
                                    Icon(AppIcons.SkipPrevious, contentDescription = stringResource(R.string.cd_prev_sentence), tint = palette.text)
                                }
                                IconButton(
                                    onClick = viewModel::togglePlayPause,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .testTag("tts_play_pause_button")
                                ) {
                                    Icon(
                                        imageVector = if (uiState.ttsState.isPlaying) AppIcons.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(R.string.cd_play_pause),
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.stepSentence(1) },
                                    modifier = Modifier.testTag("tts_next_button")
                                ) {
                                    Icon(AppIcons.SkipNext, contentDescription = stringResource(R.string.cd_next_sentence), tint = palette.text)
                                }
                            }

                            IconButton(
                                onClick = {
                                    viewModel.stopAudio()
                                    showAudioBar = false
                                }
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close), tint = palette.secondaryText)
                            }
                        }

                        if (uiState.ttsState.statusMessage != null) {
                            Text(
                                text = uiState.ttsState.statusMessage ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }
            }

            // Floating Word Lookup Popover (attached directly above/below tapped word — zero dimming)
            val selectedWord = uiState.selectedWord
            if (selectedWord != null && !showFullEditSheet && rootSize.width > 0 && rootSize.height > 0) {
                val anchor = selectedWord.anchorRect ?: Rect(
                    left = rootSize.width * 0.4f,
                    top = rootSize.height * 0.48f,
                    right = rootSize.width * 0.6f,
                    bottom = rootSize.height * 0.52f
                )
                WordAnchorPopover(
                    word = selectedWord,
                    anchorRect = anchor,
                    containerSize = rootSize,
                    safeTopPx = safeTopPx,
                    safeBottomPx = safeBottomPx,
                    palette = palette,
                    useToneColors = uiState.settings.toneColorPinyin,
                    onSpeak = { viewModel.speakWord(selectedWord.hanzi) },
                    onToggleSave = { viewModel.toggleSaveSelectedWord() },
                    onEditDetails = { showFullEditSheet = true },
                    onInspectCharacter = viewModel::inspectCharacter,
                    onReturnToParent = viewModel::returnToParentWord
                )
            }

            // Floating Sentence Translation Popover (shown on double-tap — attached above/below sentence)
            val selectedSentence = uiState.selectedSentence
            if (selectedSentence != null && rootSize.width > 0 && rootSize.height > 0) {
                val anchor = selectedSentence.anchorRect ?: Rect(
                    left = rootSize.width * 0.35f,
                    top = rootSize.height * 0.48f,
                    right = rootSize.width * 0.65f,
                    bottom = rootSize.height * 0.52f
                )
                SentenceAnchorPopover(
                    sentence = selectedSentence,
                    anchorRect = anchor,
                    containerSize = rootSize,
                    safeTopPx = safeTopPx,
                    safeBottomPx = safeBottomPx,
                    palette = palette,
                    useToneColors = uiState.settings.toneColorPinyin,
                    onSpeakSentence = { viewModel.speakWord(selectedSentence.chineseText) },
                    onStepClause = viewModel::stepSelectedClause,
                    onToggleExpandFull = viewModel::toggleExpandFullSentence,
                    onCopyTranslation = { text ->
                        clipboard.setText(AnnotatedString(text))
                    }
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = if (showAudioBar) 92.dp else 16.dp)
            )
        }
    }

    // Full Edit / Note Bottom Sheet — opens ONLY when user taps the Edit icon inside the floating popover
    val editWord = uiState.selectedWord
    if (showFullEditSheet && editWord != null) {
        WordLookupSheet(
            word = editWord,
            useToneColors = uiState.settings.toneColorPinyin,
            onSpeak = { viewModel.speakWord(editWord.hanzi) },
            onToggleSave = { viewModel.toggleSaveSelectedWord() },
            onSaveNote = viewModel::saveWordNote,
            onDismiss = { showFullEditSheet = false }
        )
    }

    // Reader Settings Bottom Sheet
    if (showSettingsSheet) {
        ReaderSettingsSheet(
            settings = uiState.settings,
            isAppDark = isAppDark,
            onSelectTheme = viewModel::updateTheme,
            onFontSizeChange = viewModel::updateFontSize,
            onLineSpacingChange = viewModel::updateLineSpacing,
            onWordSpacingChange = viewModel::updateWordSpacingDp,
            onPinyinModeChange = viewModel::updatePinyinMode,
            onToggleHskUnderlines = viewModel::updateShowHskUnderlines,
            onToggleUnderlineHskLevel = viewModel::toggleUnderlineHskLevel,
            onToggleCommonFreqUnderlines = viewModel::updateShowCommonFreqUnderlines,
            onToggleToneColors = viewModel::updateToneColorPinyin,
            onSelectSolidPinyinColor = viewModel::updatePinyinSolidColor,
            onSelectTonePinyinColor = viewModel::updatePinyinToneColor,
            onResetPinyinColors = viewModel::resetPinyinColors,
            onDismiss = { showSettingsSheet = false }
        )
    }

    // Offline Chapters & Download Ahead Bottom Sheet
    val currentArticle = uiState.article
    if (showOfflineSheet && currentArticle != null) {
        ReaderOfflineSheet(
            currentArticle = currentArticle,
            canDownloadAhead = uiState.canGoNext || uiState.seriesChapters.isNotEmpty(),
            catalogUrl = uiState.catalogUrl,
            downloadProgress = uiState.downloadProgress,
            seriesChapters = uiState.seriesChapters,
            offlineBookChapters = uiState.offlineBookChapters,
            onDownloadAhead = viewModel::downloadChaptersAhead,
            onCancelDownload = viewModel::cancelDownload,
            onClearNotice = viewModel::clearDownloadNotice,
            onOpenArticle = { id ->
                viewModel.switchToArticle(id)
                onOpenArticle(id)
            },
            onOpenUrl = { url ->
                viewModel.flushPendingProgress()
                viewModel.stopAudio()
                onOpenChapterUrl(url)
            },
            onDismiss = { showOfflineSheet = false }
        )
    }
}

private fun computeScrollPercent(listState: LazyListState, totalParagraphs: Int): Int {
    if (totalParagraphs <= 0) return 0
    if (!listState.canScrollForward && listState.firstVisibleItemIndex > 0) return 100
    val paraIdx = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
    return (((paraIdx + 1).toFloat() / totalParagraphs.toFloat()) * 100f)
        .toInt()
        .coerceIn(0, 100)
}

@Composable
private fun ScrollPercentLabel(
    listState: LazyListState,
    totalParagraphs: Int,
    color: Color
) {
    val percent by remember(listState, totalParagraphs) {
        derivedStateOf { computeScrollPercent(listState, totalParagraphs) }
    }
    Text(
        text = "$percent% · $totalParagraphs paragraphs",
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun ScrollProgressBar(
    listState: LazyListState,
    totalParagraphs: Int,
    color: Color,
    trackColor: Color
) {
    val percent by remember(listState, totalParagraphs) {
        derivedStateOf { computeScrollPercent(listState, totalParagraphs) }
    }
    LinearProgressIndicator(
        progress = { percent / 100f },
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp),
        color = color,
        trackColor = trackColor
    )
}

