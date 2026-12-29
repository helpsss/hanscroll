package com.hanzhi.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hanzhi.R
import com.hanzhi.audio.TtsState
import com.hanzhi.data.local.ArticleEntity
import com.hanzhi.ui.components.AppIcons
import com.hanzhi.ui.theme.ReaderPalette
import java.util.Locale

@Composable
internal fun ReaderTopChrome(
    article: ArticleEntity,
    uiState: ReaderUiState,
    listState: LazyListState,
    palette: ReaderPalette,
    showAudioBar: Boolean,
    onBack: () -> Unit,
    onOpenWebView: (String) -> Unit,
    onShowDictionarySheet: () -> Unit,
    onShowSeriesNamesSheet: () -> Unit,
    onShowOfflineSheet: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleAudioBar: () -> Unit,
    onShowSettingsSheet: () -> Unit
) {
    var showOverflowMenu by remember { mutableStateOf(false) }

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
                    onClick = onBack,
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
                IconButton(
                    onClick = onShowDictionarySheet,
                    modifier = Modifier.testTag("reader_dictionary_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Open Dictionary",
                        tint = palette.text
                    )
                }
                IconButton(
                    onClick = onToggleBookmark,
                    modifier = Modifier.testTag("reader_bookmark_button")
                ) {
                    Icon(
                        imageVector = if (article.isBookmarked) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                        contentDescription = stringResource(R.string.cd_bookmark),
                        tint = if (article.isBookmarked) MaterialTheme.colorScheme.primary else palette.text
                    )
                }
                IconButton(
                    onClick = onToggleAudioBar,
                    modifier = Modifier.testTag("reader_audio_toggle")
                ) {
                    Icon(
                        imageVector = AppIcons.VolumeUp,
                        contentDescription = stringResource(R.string.cd_toggle_audio),
                        tint = if (showAudioBar || uiState.ttsState.isPlaying) MaterialTheme.colorScheme.primary else palette.text
                    )
                }
                IconButton(
                    onClick = onShowSettingsSheet,
                    modifier = Modifier.testTag("reader_settings_button")
                ) {
                    Icon(
                        imageVector = AppIcons.TextFields,
                        contentDescription = stringResource(R.string.cd_reader_settings),
                        tint = palette.text
                    )
                }
                Box {
                    val dlRunning = uiState.downloadProgress?.isFinished == false
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("reader_more_menu_button")
                    ) {
                        if (dlRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More reader tools",
                                tint = palette.text
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Character Names") },
                            onClick = {
                                showOverflowMenu = false
                                onShowSeriesNamesSheet()
                            },
                            modifier = Modifier.testTag("reader_menu_character_names")
                        )
                        if (isOnlineChapter) {
                            DropdownMenuItem(
                                text = { Text(if (dlRunning) "Downloading chapters…" else "Offline Chapters") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = AppIcons.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onShowOfflineSheet()
                                },
                                modifier = Modifier.testTag("reader_download_button")
                            )
                        }
                        if (webViewUrl.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Open in Browser") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = AppIcons.Public,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenWebView(webViewUrl)
                                },
                                modifier = Modifier.testTag("reader_open_webview_button")
                            )
                        }
                    }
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

@Composable
internal fun ReaderChapterNavBar(
    uiState: ReaderUiState,
    palette: ReaderPalette,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onOpenChaptersSheet: () -> Unit,
    onOpenCatalogUrl: (String) -> Unit
) {
    Surface(
        color = palette.surface.copy(alpha = 0.96f),
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, palette.secondaryText.copy(alpha = 0.16f)),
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
                onClick = onPrevChapter,
                enabled = uiState.canGoPrev && !uiState.isSwitchingChapter,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("reader_bar_prev_chapter")
            ) {
                if (uiState.isSwitchingChapter && uiState.switchingDirection < 0) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("← Prev", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (uiState.offlineBookChapters.size > 1) {
                OutlinedButton(
                    onClick = onOpenChaptersSheet,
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
                    onClick = { onOpenCatalogUrl(uiState.catalogUrl) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("reader_bar_catalog")
                ) {
                    Text("Catalog", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Button(
                onClick = onNextChapter,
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

@Composable
internal fun ReaderAudioMiniPlayer(
    ttsSpeechRate: Float,
    ttsState: TtsState,
    palette: ReaderPalette,
    onCycleSpeed: () -> Unit,
    onPrevSentence: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextSentence: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, palette.secondaryText.copy(alpha = 0.2f)),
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
                        .clickable(onClick = onCycleSpeed)
                        .testTag("tts_speed_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${String.format(Locale.US, "%.2f", ttsSpeechRate).trimEnd('0').trimEnd('.')}×",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.text,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPrevSentence,
                        modifier = Modifier.testTag("tts_prev_button")
                    ) {
                        Icon(AppIcons.SkipPrevious, contentDescription = stringResource(R.string.cd_prev_sentence), tint = palette.text)
                    }
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("tts_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (ttsState.isPlaying) AppIcons.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play_pause),
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(
                        onClick = onNextSentence,
                        modifier = Modifier.testTag("tts_next_button")
                    ) {
                        Icon(AppIcons.SkipNext, contentDescription = stringResource(R.string.cd_next_sentence), tint = palette.text)
                    }
                }

                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close), tint = palette.secondaryText)
                }
            }

            if (ttsState.statusMessage != null) {
                Text(
                    text = ttsState.statusMessage,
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
