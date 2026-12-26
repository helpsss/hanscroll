package com.example.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.ArticleEntity
import com.example.data.local.ChapterGrouping
import com.example.data.local.SeriesEntity
import com.example.data.remote.SeriesDownloadProgress
import com.example.ui.components.HskBadge
import com.example.ui.components.StoryCoverImage
import com.example.ui.theme.NewsreaderFontFamily
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenArticle: (Long) -> Unit,
    onOpenUrlInBrowser: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showImportSheet by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }

    val sectionPagerState = rememberPagerState(
        initialPage = uiState.selectedSection.ordinal
    ) { LibrarySection.entries.size }
    val scope = rememberCoroutineScope()
    val snappySpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 1800f
        )
    }
    val innerFlingBehavior = PagerDefaults.flingBehavior(
        state = sectionPagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapAnimationSpec = snappySpring,
        snapPositionalThreshold = 0.22f
    )

    // Keep ViewModel synced when the user finishes swiping between Online and Local
    LaunchedEffect(sectionPagerState.settledPage) {
        val settledSection = LibrarySection.entries[sectionPagerState.settledPage]
        if (uiState.selectedSection != settledSection) {
            viewModel.selectSection(settledSection)
        }
    }

    // Reflect initial or external ViewModel section changes without fighting an active drag
    LaunchedEffect(uiState.selectedSection) {
        val target = uiState.selectedSection.ordinal
        if (sectionPagerState.currentPage != target && !sectionPagerState.isScrollInProgress) {
            sectionPagerState.scrollToPage(target)
        }
    }

    val activeSection = LibrarySection.entries[sectionPagerState.currentPage]

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showImportSheet = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.import_article)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("import_article_fab")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pinned top chrome: brand header, search, Online/Local switcher, and download banner
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "册",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) viewModel.updateSearchQuery("")
                        },
                        modifier = Modifier.testTag("library_search_toggle")
                    ) {
                        Icon(
                            imageVector = if (showSearchBar) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = stringResource(R.string.cd_search),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                AnimatedVisibility(visible = showSearchBar) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = viewModel::updateSearchQuery,
                        placeholder = { Text("Search titles, authors, genres…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_search))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_search_input")
                    )
                }

                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_section_switcher")
                ) {
                    LibrarySection.entries.forEachIndexed { index, section ->
                        val selected = activeSection == section
                        val count = if (section == LibrarySection.LOCAL) uiState.localCount else uiState.onlineCount
                        val label = "${section.label} ($count)"
                        SegmentedButton(
                            selected = selected,
                            onClick = {
                                viewModel.selectSection(section)
                                scope.launch {
                                    sectionPagerState.animateScrollToPage(index, animationSpec = snappySpring)
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = LibrarySection.entries.size
                            ),
                            icon = {
                                Icon(
                                    imageVector = if (section == LibrarySection.LOCAL) {
                                        Icons.Filled.FolderOpen
                                    } else {
                                        Icons.Filled.Public
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = if (section == LibrarySection.LOCAL) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                activeContentColor = if (section == LibrarySection.LOCAL) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("library_section_${section.name.lowercase()}")
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val dl = uiState.downloadProgress
                if (dl != null) {
                    SeriesDownloadBanner(
                        progress = dl,
                        onCancel = viewModel::cancelDownload,
                        onDismiss = viewModel::clearDownloadNotice
                    )
                }
            }

            // Inner pager: slides ONLY the shelf content beneath the pinned header;
            // swiping past Local flows naturally into the outer pager's Browser tab.
            HorizontalPager(
                state = sectionPagerState,
                beyondViewportPageCount = 1,
                flingBehavior = innerFlingBehavior,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("library_section_pager")
            ) { pageIndex ->
                val pageSection = LibrarySection.entries[pageIndex]
                val dl = uiState.downloadProgress
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 104.dp, start = 16.dp, end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        val hero = uiState.continueArticle
                        val showHero = hero != null &&
                            uiState.searchQuery.isBlank() &&
                            uiState.selectedFilter == LibraryFilter.ALL &&
                            ((pageSection == LibrarySection.LOCAL && !isOnlineArticle(hero)) ||
                                (pageSection == LibrarySection.ONLINE && isOnlineArticle(hero)))
                        if (showHero && hero != null) {
                            item(key = "continue_hero_${pageSection.name}") {
                                ContinueReadingCard(
                                    article = hero,
                                    chapterLabel = uiState.continueChapterLabel,
                                    onClick = { onOpenArticle(hero.id) }
                                )
                            }
                        }

                        val availableFilters = if (pageSection == LibrarySection.ONLINE) {
                            LibraryFilter.entries.filter { it != LibraryFilter.PASTED }
                        } else {
                            LibraryFilter.entries
                        }
                        item(key = "filters_${pageSection.name}") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                availableFilters.forEach { filter ->
                                    val selected = uiState.selectedFilter == filter
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.selectFilter(filter) },
                                        label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = MaterialTheme.colorScheme.outlineVariant,
                                            selectedBorderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                                        ),
                                        modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        if (pageSection == LibrarySection.ONLINE) {
                            if (uiState.filteredSeries.isNotEmpty() && uiState.selectedFilter == LibraryFilter.ALL) {
                                item(key = "series_header") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Saved Web Series",
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        Text(
                                            text = "${uiState.filteredSeries.size} series",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                item(key = "series_shelf") {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        contentPadding = PaddingValues(vertical = 2.dp)
                                    ) {
                                        items(uiState.filteredSeries, key = { it.id }) { item ->
                                            SeriesShelfCard(
                                                series = item,
                                                isDownloading = dl != null && !dl.isFinished && dl.seriesId == item.id,
                                                onOpen = { viewModel.openSeriesDetail(item.id) },
                                                onDownloadUnread = { viewModel.downloadUnreadForSeries(item.id) }
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "online_section_title") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (uiState.selectedFilter == LibraryFilter.ALL) {
                                            "Online Stories"
                                        } else {
                                            "Online · ${uiState.selectedFilter.label}"
                                        },
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    val totalCh = uiState.filteredOnlineGroups.sumOf { it.chapterCount }
                                    Text(
                                        text = if (uiState.filteredOnlineGroups.size == 1) {
                                            "1 story · $totalCh ch"
                                        } else {
                                            "${uiState.filteredOnlineGroups.size} stories · $totalCh ch"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (uiState.filteredOnlineGroups.isEmpty()) {
                                if (uiState.filteredSeries.isEmpty() || uiState.selectedFilter != LibraryFilter.ALL) {
                                    item(key = "empty_online_shelf") {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(20.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            tonalElevation = 1.dp
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(28.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Public,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(36.dp),
                                                    tint = MaterialTheme.colorScheme.secondary
                                                )
                                                Text(
                                                    text = if (uiState.selectedFilter == LibraryFilter.ALL) {
                                                        "No online stories saved"
                                                    } else {
                                                        "No matching online stories"
                                                    },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (uiState.selectedFilter == LibraryFilter.ALL && uiState.searchQuery.isBlank()) {
                                                    Spacer(Modifier.height(4.dp))
                                                    Button(
                                                        onClick = { onOpenUrlInBrowser("https://m.qidian.com") },
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier
                                                            .height(48.dp)
                                                            .testTag("empty_online_open_browser_button")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Public,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text("Open Browser")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(uiState.filteredOnlineGroups, key = { it.groupKey }) { group ->
                                    val latestArt = group.latestChapter.article
                                    val groupDownloading = dl != null && !dl.isFinished && (
                                        (group.seriesId != null && dl.seriesId == group.seriesId) ||
                                            group.articleIds.any { dl.seriesId == -it }
                                        )
                                    OnlineBookGroupCard(
                                        group = group,
                                        isDownloading = groupDownloading,
                                        onOpenActiveChapter = { onOpenArticle(group.activeChapter.article.id) },
                                        onOpenChaptersList = { viewModel.openBookGroupChapters(group.groupKey) },
                                        onToggleBookmark = { viewModel.toggleBookmarkForGroup(group) },
                                        onDownloadAhead = if (latestArt.nextChapterUrl.isNotBlank() || group.seriesId != null) {
                                            { viewModel.downloadAheadFromArticle(latestArt.id, count = 10) }
                                        } else null,
                                        onDeleteGroup = { viewModel.deleteBookGroup(group) }
                                    )
                                }
                            }
                        } else {
                            item(key = "local_section_title") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (uiState.selectedFilter == LibraryFilter.ALL) {
                                            "Local Stories"
                                        } else {
                                            "Local · ${uiState.selectedFilter.label}"
                                        },
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = "${uiState.filteredArticles.size} stories",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (uiState.filteredArticles.isEmpty()) {
                                item(key = "empty_shelf") {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        tonalElevation = 1.dp
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(28.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                                contentDescription = null,
                                                modifier = Modifier.size(36.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "No matching local stories",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            } else {
                                items(uiState.filteredArticles, key = { it.id }) { article ->
                                    ArticleShelfCard(
                                        article = article,
                                        onClick = { onOpenArticle(article.id) },
                                        onToggleBookmark = { viewModel.toggleBookmark(article) },
                                        onDelete = if (article.isImported) {
                                            { viewModel.deleteArticle(article.id) }
                                        } else null
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportSheet) {
        ImportArticleSheet(
            isFetchingUrl = uiState.isFetchingUrl,
            fetchError = uiState.fetchError,
            fetchedPreview = uiState.fetchedPreview,
            onFetchUrl = viewModel::fetchUrl,
            onClearFetch = viewModel::clearFetchState,
            onDismiss = {
                viewModel.clearFetchState()
                showImportSheet = false
            },
            onSaveAndRead = { title, engTitle, body, hsk, sourceUrl ->
                showImportSheet = false
                viewModel.importText(
                    title = title,
                    englishTitle = engTitle,
                    body = body,
                    hskLevel = hsk,
                    sourceUrl = sourceUrl,
                    onCreated = onOpenArticle
                )
            }
        )
    }

    val activeSeries = uiState.selectedSeries
    if (activeSeries != null) {
        val dl = uiState.downloadProgress
        SeriesDetailSheet(
            series = activeSeries,
            chapters = uiState.selectedSeriesChapters,
            isDownloading = dl != null && !dl.isFinished && dl.seriesId == activeSeries.id,
            onDownloadUnread = { viewModel.downloadUnreadForSeries(activeSeries.id) },
            onDownloadAllFree = { viewModel.downloadAllFreeForSeries(activeSeries.id) },
            onOpenCatalogInBrowser = {
                val url = activeSeries.catalogUrl.ifBlank { activeSeries.sourceUrl }
                viewModel.closeSeriesDetail()
                if (url.isNotBlank()) onOpenUrlInBrowser(url)
            },
            onOpenDownloadedChapter = { articleId ->
                viewModel.closeSeriesDetail()
                onOpenArticle(articleId)
            },
            onOpenChapterUrlInBrowser = { url ->
                viewModel.closeSeriesDetail()
                onOpenUrlInBrowser(url)
            },
            onDeleteSeries = { viewModel.deleteSeries(activeSeries.id) },
            onDismiss = viewModel::closeSeriesDetail
        )
    }

    val activeBookGroup = uiState.selectedBookGroup
    if (activeBookGroup != null) {
        val dl = uiState.downloadProgress
        val groupDownloading = dl != null && !dl.isFinished && (
            (activeBookGroup.seriesId != null && dl.seriesId == activeBookGroup.seriesId) ||
                activeBookGroup.articleIds.any { dl.seriesId == -it }
            )
        OnlineBookChaptersSheet(
            group = activeBookGroup,
            isDownloading = groupDownloading,
            onOpenChapter = { articleId ->
                viewModel.closeBookGroupChapters()
                onOpenArticle(articleId)
            },
            onDownloadAhead = {
                viewModel.downloadAheadFromArticle(activeBookGroup.latestChapter.article.id, count = 10)
            },
            onDeleteChapter = { articleId -> viewModel.deleteArticle(articleId) },
            onDismiss = viewModel::closeBookGroupChapters
        )
    }
}

@Composable
private fun SeriesDownloadBanner(
    progress: SeriesDownloadProgress,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("series_download_banner"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (progress.isFinished) {
                            "Finished: ${progress.seriesTitle}"
                        } else {
                            "Downloading ${progress.seriesTitle} (${progress.current}/${progress.total})"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = if (progress.isFinished) {
                        buildString {
                            append("${progress.succeeded} saved offline")
                            if (progress.skippedVip > 0) append(" · ${progress.skippedVip} VIP skipped")
                            if (progress.failed > 0) append(" · ${progress.failed} failed")
                        }
                    } else {
                        progress.currentChapterTitle.ifBlank { "Fetching chapter content…" }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = if (progress.isFinished) onDismiss else onCancel,
                    modifier = Modifier.testTag(if (progress.isFinished) "dismiss_download_button" else "cancel_download_button")
                ) {
                    Text(
                        text = if (progress.isFinished) "Done" else "Cancel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            if (!progress.isFinished && progress.total > 0) {
                LinearProgressIndicator(
                    progress = { (progress.current.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                )
            }
        }
    }
}

@Composable
private fun SeriesShelfCard(
    series: SeriesEntity,
    isDownloading: Boolean,
    onOpen: () -> Unit,
    onDownloadUnread: () -> Unit
) {
    val unreadCount = (series.totalChapters - series.readChapters).coerceAtLeast(0)
    Surface(
        modifier = Modifier
            .width(204.dp)
            .clickable(onClick = onOpen)
            .testTag("series_card_${series.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = series.siteName.ifBlank { "Web" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (unreadCount > 0) {
                    Text(
                        text = "$unreadCount unread",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1
                    )
                }
            }

            Text(
                text = series.title,
                fontFamily = NewsreaderFontFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (series.author.isNotBlank()) {
                Text(
                    text = series.author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val fraction = if (series.totalChapters > 0) {
                    series.downloadedChapters.toFloat() / series.totalChapters.toFloat()
                } else 0f
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant
                )
                Text(
                    text = "${series.downloadedChapters}/${series.totalChapters} offline · ${series.readChapters} read",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onDownloadUnread,
                enabled = !isDownloading && series.downloadedChapters < series.totalChapters,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("download_series_unread_${series.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isDownloading) "Downloading…" else "Save Unread",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(
    article: ArticleEntity,
    chapterLabel: String = "",
    onClick: () -> Unit
) {
    val progressPct = (article.scrollProgress * 100).toInt().coerceIn(0, 100)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("continue_reading_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceContainer,
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    )
                )
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val heroCoverKey = ChapterGrouping.resolveCoverKey(
                    sourceUrl = article.sourceUrl,
                    existingCoverKey = article.coverKey
                )
                StoryCoverImage(
                    coverKey = heroCoverKey,
                    contentDescription = stringResource(R.string.cd_hero_cover),
                    cornerRadius = 16.dp,
                    modifier = Modifier
                        .width(102.dp)
                        .aspectRatio(3f / 4f)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HskBadge(level = article.hskLevel, compact = true)
                        val isOnline = isOnlineArticle(article)
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isOnline) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ) {
                            Text(
                                text = if (isOnline) onlineSourceLabel(article) else "Local",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOnline) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (chapterLabel.isNotBlank()) {
                            Text(
                                text = chapterLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Text(
                        text = article.title,
                        fontFamily = NewsreaderFontFamily,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (article.englishTitle.isNotBlank()) {
                        Text(
                            text = article.englishTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { article.scrollProgress.coerceIn(0.05f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = MaterialTheme.colorScheme.secondary,
                            trackColor = MaterialTheme.colorScheme.outlineVariant
                        )
                        Text(
                            text = "$progressPct% read · ${article.characterCount} chars",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = onClick,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("resume_reading_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Resume", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArticleShelfCard(
    article: ArticleEntity,
    isDownloading: Boolean = false,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onDownloadAhead: (() -> Unit)? = null,
    onDelete: (() -> Unit)?
) {
    val progressPct = (article.scrollProgress * 100).toInt().coerceIn(0, 100)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("article_card_${article.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StoryCoverImage(
                coverKey = article.coverKey,
                contentDescription = article.englishTitle.ifBlank { article.title },
                cornerRadius = 12.dp,
                modifier = Modifier
                    .width(64.dp)
                    .aspectRatio(3f / 4f)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HskBadge(level = article.hskLevel, compact = true)
                    val isOnline = isOnlineArticle(article)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isOnline) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (isOnline) Icons.Filled.Public else Icons.Filled.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(11.dp),
                                tint = if (isOnline) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                text = if (isOnline) onlineSourceLabel(article) else "Local",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOnline) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    val sourceLabel = onlineSourceLabel(article)
                    if (!isOnline || (article.category != "Web" && !article.category.equals(sourceLabel, ignoreCase = true))) {
                        Text(
                            text = article.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Text(
                    text = article.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (article.englishTitle.isNotBlank()) {
                    Text(
                        text = article.englishTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "${article.estimatedMinutes} min",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Text(
                        text = "${article.characterCount} chars",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (progressPct > 0) {
                        Text(
                            text = "$progressPct%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (onDownloadAhead != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = onDownloadAhead,
                        enabled = !isDownloading,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("download_ahead_article_${article.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isDownloading) "Downloading…" else "Download +10 ahead",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = onToggleBookmark,
                    modifier = Modifier.testTag("bookmark_button_${article.id}")
                ) {
                    Icon(
                        imageVector = if (article.isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = stringResource(R.string.cd_bookmark),
                        tint = if (article.isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_article_${article.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_item),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
