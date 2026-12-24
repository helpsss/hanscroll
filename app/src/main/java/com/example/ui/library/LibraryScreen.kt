package com.example.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.data.local.SeriesEntity
import com.example.data.remote.SeriesDownloadProgress
import com.example.ui.components.HskBadge
import com.example.ui.components.StoryCoverImage
import com.example.ui.theme.NewsreaderFontFamily

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenArticle: (Long) -> Unit,
    onOpenUrlInBrowser: (String) -> Unit = {    val activeSeries = uiState.selectedSeries
    if (activeSeries != null) {
        SeriesDetailSheet(
            series = activeSeries,
            chapters = uiState.selectedSeriesChapters,
            isDownloading = uiState.downloadProgress != null && !uiState.downloadProgress!!.isFinished,
            onDownloadUnread = { viewModel.downloadUnreadForSeries(activeSeries.id) },
            onDownloadAllFree = { viewModel.downloadAllFreeForSeries(activeSeries.id) },
            onOpenCatalogInBrowser = {
                viewModel.closeSeriesDetail()
                onOpenUrlInBrowser(activeSeries.catalogUrl.ifBlank { activeSeries.sourceUrl })
            },
            onOpenDownloadedChapter = { articleId -> onOpenArticle(articleId) },
            onOpenChapterUrlInBrowser = { url -> onOpenUrlInBrowser(url) },
            onDeleteSeries = { viewModel.deleteSeries(activeSeries.id) },
            onDismiss = viewModel::closeSeriesDetail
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
private fun SeriesDownloadBanner(
    progress: SeriesDownloadProgress,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (progress.isFinished) {
                        "Downloaded ${progress.succeeded} chapters (${progress.skippedVip} VIP, ${progress.failed} failed)"
                    } else {
                        "Downloading ${progress.seriesTitle} (${progress.current}/${progress.total})"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = if (progress.isFinished) onDismiss else onCancel) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = if (progress.isFinished) "Dismiss" else "Cancel download",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (!progress.isFinished) {
                val frac = if (progress.total > 0) progress.current.toFloat() / progress.total.toFloat() else 0f
                LinearProgressIndicator(
                    progress = { frac.coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary
                )
                if (progress.currentChapterTitle.isNotBlank()) {
                    Text(
                        text = progress.currentChapterTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
    val unread = (series.totalChapters - series.readChapters).coerceAtLeast(0)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .width(230.dp)
            .clickable(onClick = onOpen)
            .testTag("series_card_${series.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StoryCoverImage(
                    coverKey = series.coverKey,
                    contentDescription = series.title,
                    cornerRadius = 10.dp,
                    modifier = Modifier
                        .width(48.dp)
                        .aspectRatio(3f / 4f)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = series.siteName.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                    Text(
                        text = series.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${series.downloadedChapters}/${series.totalChapters} offline · $unread unread",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            Button(
                onClick = onDownloadUnread,
                enabled = !isDownloading,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("series_card_dl_${series.id}")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isDownloading) "Downloading…" else "Download Unread",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
            }
        }
    }
},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showImportSheet by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }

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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 104.dp, start = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Brand Editorial Header
                item(key = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Traditional red seal stamp badge
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "读",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.library_title),
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = stringResource(R.string.library_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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
                }

                // Expandable Search Bar
                item(key = "search_bar") {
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
                }

                // Active / completed download progress banner
                val dl = uiState.downloadProgress
                if (dl != null) {
                    item(key = "download_banner") {
                        SeriesDownloadBanner(
                            progress = dl,
                            onCancel = viewModel::cancelDownload,
                            onDismiss = viewModel::clearDownloadNotice
                        )
                    }
                }

                // Saved Series Shelf (from Qidian / Web Browser)
                if (uiState.series.isNotEmpty() && uiState.searchQuery.isBlank() && uiState.selectedFilter == LibraryFilter.ALL) {
                    item(key = "series_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Saved Series",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${uiState.series.size} series",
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
                            items(uiState.series, key = { it.id }) { item ->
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

                // Active / completed download progress banner
                val dl = uiState.downloadProgress
                if (dl != null) {
                    item(key = "download_banner") {
                        SeriesDownloadBanner(
                            progress = dl,
                            onCancel = viewModel::cancelDownload,
                            onDismiss = viewModel::clearDownloadNotice
                        )
                    }
                }

                // Saved Series Shelf (from Qidian / Web Browser)
                if (uiState.series.isNotEmpty() && uiState.searchQuery.isBlank() && uiState.selectedFilter == LibraryFilter.ALL) {
                    item(key = "series_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Saved Series",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${uiState.series.size} series",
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
                            items(uiState.series, key = { it.id }) { item ->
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

                // Continue Reading Hero Card
                val hero = uiState.continueArticle
                if (hero != null && uiState.searchQuery.isBlank() && uiState.selectedFilter == LibraryFilter.ALL) {
                    item(key = "continue_hero") {
                        ContinueReadingCard(
                            article = hero,
                            savedWordCount = uiState.savedWordCount,
                            onClick = { onOpenArticle(hero.id) }
                        )
                    }
                }

                // Filter Chips
                item(key = "filters") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(LibraryFilter.entries, key = { it.name }) { filter ->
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

                // Section Title
                item(key = "section_title") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (uiState.selectedFilter == LibraryFilter.ALL) "Reading Shelf" else uiState.selectedFilter.label,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${uiState.filteredArticles.size} texts",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Empty State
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
                                    text = "No stories match this filter yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tap Import to paste a Chinese chapter or fetch an article URL.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
    savedWordCount: Int,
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
                StoryCoverImage(
                    coverKey = article.coverKey,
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.continue_reading).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        HskBadge(level = article.hskLevel, compact = true)
                    }

                    Text(
                        text = article.title,
                        fontFamily = NewsreaderFontFamily,
                        fontSize = 24.sp,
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$progressPct% read · ${article.characterCount} chars",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "$savedWordCount words",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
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
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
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
                    Text(
                        text = article.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (article.sourceUrl.isNotBlank()) {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = "Web article",
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.secondary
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${article.characterCount} chars",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (progressPct > 0) {
                        Text(
                            text = "$progressPct%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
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
