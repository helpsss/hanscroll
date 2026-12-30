package com.hanzhi.ui.wordbook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hanzhi.data.local.DeckCardOrder
import com.hanzhi.data.local.DeckIds
import com.hanzhi.ui.components.AppIcons
import com.hanzhi.ui.components.HskBadge
import com.hanzhi.ui.theme.Hsk1Color
import com.hanzhi.ui.theme.Hsk3Color
import com.hanzhi.ui.theme.Hsk6Color
import com.hanzhi.ui.theme.hskBadgeColor

@Composable
fun WordbookDecksView(
    uiState: WordbookUiState,
    onStudyDeck: (String) -> Unit,
    onAddHskDeck: (Int) -> Unit,
    onRemoveHskDeck: (Int) -> Unit,
    onAddRadicalsDeck: () -> Unit,
    onRemoveRadicalsDeck: () -> Unit,
    onDeleteCustomDeck: (String) -> Unit,
    onCreateDeckClick: () -> Unit,
    onOpenDeckOptions: (String?) -> Unit,
    onOpenDictionary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val includedDecks = uiState.decks.filter { it.deck.includeInOverallReview }
    val excludedDeckCount = uiState.decks.size - includedDecks.size
    val totalNew = includedDecks.sumOf { it.newDueToday }
    val totalLearn = includedDecks.sumOf { it.learningCount }
    val totalReview = includedDecks.sumOf { it.reviewDueToday }
    val totalDueAll = totalNew + totalLearn + totalReview

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "study_hero") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Today",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (totalDueAll > 0) "$totalDueAll cards ready" else "Caught up",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (excludedDeckCount > 0) {
                                    Text(
                                        text = "$excludedDeckCount ${if (excludedDeckCount == 1) "deck" else "decks"} studied separately",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onOpenDeckOptions(DeckIds.ALL) },
                                modifier = Modifier.testTag("fsrs_options_button")
                            ) {
                                Icon(
                                    AppIcons.Tune,
                                    contentDescription = "FSRS settings",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QueueCountPill("New", totalNew, Hsk3Color, Modifier.weight(1f))
                            QueueCountPill("Learn", totalLearn, Hsk6Color, Modifier.weight(1f))
                            QueueCountPill("Due", totalReview, Hsk1Color, Modifier.weight(1f))
                        }

                        ForecastMiniChart(
                            counts = uiState.stats.forecast7Days,
                            labels = uiState.stats.forecastLabels,
                            retentionPercent = uiState.stats.retentionPercent,
                            reviewedToday = uiState.stats.reviewedToday
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onStudyDeck(DeckIds.ALL) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("study_all_due_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (totalDueAll > 0) "Study All ($totalDueAll)" else "Open Study")
                            }
                            OutlinedButton(
                                onClick = onOpenDictionary,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("open_dictionary_from_decks")
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Dict")
                            }
                        }
                    }
                }
            }

            item(key = "your_decks_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Your Decks",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    TextButton(
                        onClick = onCreateDeckClick,
                        modifier = Modifier.testTag("create_deck_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Deck")
                    }
                }
            }

            items(uiState.decks, key = { it.deck.id }) { summary ->
                DeckCard(
                    summary = summary,
                    onStudy = { onStudyDeck(summary.deck.id) },
                    onOptions = { onOpenDeckOptions(summary.deck.id) },
                    onDelete = {
                        when {
                            summary.deck.hskLevel in 1..7 -> onRemoveHskDeck(summary.deck.hskLevel)
                            summary.deck.id == DeckIds.RADICALS -> onRemoveRadicalsDeck()
                            summary.deck.id != DeckIds.SAVED -> onDeleteCustomDeck(summary.deck.id)
                        }
                    }
                )
            }

            item(key = "hsk_section_header") {
                Text(
                    text = "HSK 3.0 & Radical Decks",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            val starterPacks: List<StarterPackItem> =
                uiState.hskPacks.map { StarterPackItem.Hsk(it) } +
                    StarterPackItem.Radicals(uiState.radicalsPack)

            items(
                starterPacks.chunked(2),
                key = { row -> row.joinToString("_") { it.itemKey } }
            ) { rowPacks ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowPacks.forEach { item ->
                        when (item) {
                            is StarterPackItem.Hsk -> HskPackCard(
                                pack = item.pack,
                                isImporting = uiState.isImportingHskLevel == item.pack.level,
                                onAdd = { onAddHskDeck(item.pack.level) },
                                onStudy = { onStudyDeck(DeckIds.hsk(item.pack.level)) },
                                modifier = Modifier.weight(1f)
                            )
                            is StarterPackItem.Radicals -> RadicalsPackCard(
                                pack = item.pack,
                                isImporting = uiState.isImportingRadicals,
                                onAdd = onAddRadicalsDeck,
                                onStudy = { onStudyDeck(DeckIds.RADICALS) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (rowPacks.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private sealed interface StarterPackItem {
    val itemKey: String
    data class Hsk(val pack: HskPackStatus) : StarterPackItem {
        override val itemKey: String get() = "hsk_${pack.level}"
    }
    data class Radicals(val pack: RadicalsPackStatus) : StarterPackItem {
        override val itemKey: String get() = "radicals_214"
    }
}

@Composable
private fun QueueCountPill(
    label: String,
    count: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.11f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color.copy(alpha = 0.9f)
            )
        }
    }
}

@Composable
private fun ForecastMiniChart(
    counts: List<Int>,
    labels: List<String>,
    retentionPercent: Int,
    reviewedToday: Int
) {
    val barColor = MaterialTheme.colorScheme.secondary
    val todayColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val maxCount = (counts.maxOrNull() ?: 1).coerceAtLeast(1)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "7-Day Review Forecast",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "$reviewedToday today · ${if (retentionPercent > 0) "$retentionPercent% retention" else "new"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
        ) {
            val n = counts.size.coerceAtLeast(1)
            val slotW = size.width / n
            val barW = (slotW * 0.56f).coerceAtMost(32f)
            for (i in 0 until n) {
                val x = slotW * i + (slotW - barW) / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barW, size.height),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                val frac = (counts[i].toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)
                val h = if (counts[i] > 0) (size.height * frac).coerceAtLeast(6f) else 0f
                if (h > 0f) {
                    drawRoundRect(
                        color = if (i == 0) todayColor else barColor,
                        topLeft = Offset(x, size.height - h),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            labels.forEachIndexed { idx, lbl ->
                val count = counts.getOrElse(idx) { 0 }
                Text(
                    text = if (count > 0) "$lbl ($count)" else lbl,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun DeckCard(
    summary: DeckSummary,
    onStudy: () -> Unit,
    onOptions: () -> Unit,
    onDelete: () -> Unit
) {
    val progress = if (summary.totalCount > 0) {
        (summary.masteredCount.toFloat() / summary.totalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onStudy)
            .testTag("deck_card_${summary.deck.id}")
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = summary.deck.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (summary.deck.hskLevel in 1..7) {
                            HskBadge(level = summary.deck.hskLevel, compact = true)
                        } else if (summary.deck.id == DeckIds.RADICALS) {
                            RadicalsBadge(compact = true)
                        }
                        if (!summary.deck.includeInOverallReview) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.testTag("deck_separate_badge_${summary.deck.id}")
                            ) {
                                Text(
                                    text = "Separate",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    val orderSuffix = when (summary.deck.resolvedCardOrder) {
                        DeckCardOrder.RANDOM -> " · Random"
                        DeckCardOrder.FREQUENCY -> " · Common first"
                        DeckCardOrder.SEQUENTIAL -> ""
                    }
                    Text(
                        text = "${summary.totalCount} cards · ${summary.masteredCount} mature$orderSuffix",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Text("${summary.newDueToday}", style = MaterialTheme.typography.labelLarge, color = Hsk3Color)
                    Text("${summary.learningCount}", style = MaterialTheme.typography.labelLarge, color = Hsk6Color)
                    Text("${summary.reviewDueToday}", style = MaterialTheme.typography.labelLarge, color = Hsk1Color)
                }

                IconButton(
                    onClick = onOptions,
                    modifier = Modifier.testTag("deck_options_${summary.deck.id}")
                ) {
                    Icon(
                        AppIcons.Tune,
                        contentDescription = "Deck options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (summary.deck.id != DeckIds.SAVED) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            AppIcons.DeleteOutline,
                            contentDescription = "Remove deck",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (summary.totalCount > 0) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 10.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
        }
    }
}

@Composable
private fun HskPackCard(
    pack: HskPackStatus,
    isImporting: Boolean,
    onAdd: () -> Unit,
    onStudy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = hskBadgeColor(pack.level)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = if (pack.isInstalled) 1.2.dp else 1.dp,
            color = if (pack.isInstalled) accent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HskBadge(level = pack.level)
                Text(
                    text = "${pack.availableCount} words",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (pack.isInstalled) {
                Text(
                    text = "${pack.dueCount} due · ${pack.masteredCount} mature",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                FilledTonalButton(
                    onClick = onStudy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("hsk_study_button_${pack.level}")
                ) {
                    Text("Study")
                }
            } else {
                Text(
                    text = "HSK 3.0",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                OutlinedButton(
                    onClick = onAdd,
                    enabled = !isImporting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("hsk_add_button_${pack.level}")
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Deck")
                    }
                }
            }
        }
    }
}

@Composable
private fun RadicalsBadge(compact: Boolean = false) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.45f))
    ) {
        Text(
            text = if (compact) "部首" else "Radicals",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(
                horizontal = if (compact) 7.dp else 9.dp,
                vertical = if (compact) 2.dp else 3.dp
            )
        )
    }
}

@Composable
private fun RadicalsPackCard(
    pack: RadicalsPackStatus,
    isImporting: Boolean,
    onAdd: () -> Unit,
    onStudy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = if (pack.isInstalled) 1.2.dp else 1.dp,
            color = if (pack.isInstalled) accent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadicalsBadge()
                Text(
                    text = "${pack.availableCount} total",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (pack.isInstalled) {
                Text(
                    text = "${pack.dueCount} due · ${pack.masteredCount} mature",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                FilledTonalButton(
                    onClick = onStudy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("radicals_study_button")
                ) {
                    Text("Study")
                }
            } else {
                Text(
                    text = "Kangxi 214",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                OutlinedButton(
                    onClick = onAdd,
                    enabled = !isImporting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("radicals_add_button")
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Deck")
                    }
                }
            }
        }
    }
}
