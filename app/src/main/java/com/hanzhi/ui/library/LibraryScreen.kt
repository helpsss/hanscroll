package com.hanzhi.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hanzhi.R
import com.hanzhi.ui.components.AppIcons
import kotlinx.coroutines.flow.distinctUntilChanged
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
    val smoothSpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 1100f
        )
    }
    val innerFlingBehavior = PagerDefaults.flingBehavior(
        state = sectionPagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapAnimationSpec = smoothSpring,
        snapPositionalThreshold = 0.25f
    )

    LaunchedEffect(sectionPagerState) {
        snapshotFlow { sectionPagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                viewModel.selectSection(LibrarySection.entries[settled])
            }
    }

    LaunchedEffect(uiState.selectedSection) {
        val target = uiState.selectedSection.ordinal
        if (sectionPagerState.currentPage != target && !sectionPagerState.isScrollInProgress) {
            sectionPagerState.scrollToPage(target)
        }
    }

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
                            text = "涵",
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

                LibrarySectionSwitcher(
                    sectionPagerState = sectionPagerState,
                    localCount = uiState.localCount,
                    onlineCount = uiState.onlineCount,
                    onSelectSection = { index, section ->
                        viewModel.selectSection(section)
                        scope.launch {
                            sectionPagerState.animateScrollToPage(index, animationSpec = smoothSpring)
                        }
                    }
                )

                val dl = uiState.downloadProgress
                if (dl != null) {
                    SeriesDownloadBanner(
                        progress = dl,
                        onCancel = viewModel::cancelDownload,
                        onDismiss = viewModel::clearDownloadNotice
                    )
                }
            }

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
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val hero = uiState.continueArticle
                        val showHero = hero != null &&
                            uiState.searchQuery.isBlank() &&
                            uiState.selectedFilter == LibraryFilter.ALL &&
                            ((pageSection == LibrarySection.LOCAL && !isOnlineArticle(hero)) ||
                                (pageSection == LibrarySection.ONLINE && isOnlineArticle(hero)))
                        if (showHero) {
                            item(key = "continue_hero_${pageSection.name}") {
                                ContinueReadingCard(
                                    article = hero,
                                    chapterLabel = uiState.continueChapterLabel,
                                    bookTitleOverride = uiState.continueBookTitle,
                                    coverKeyOverride = uiState.continueCoverKey,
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
                                                    imageVector = AppIcons.Public,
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
                                                    Text(
                                                        text = "Bookmark any web story while reading to save it here for offline access.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                                    )
                                                    Spacer(Modifier.height(4.dp))
                                                    Button(
                                                        onClick = { onOpenUrlInBrowser("https://m.qidian.com") },
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier
                                                            .height(48.dp)
                                                            .testTag("empty_online_open_browser_button")
                                                    ) {
                                                        Icon(
                                                            imageVector = AppIcons.Public,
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
                                                imageVector = AppIcons.MenuBook,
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
