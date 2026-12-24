package com.example.ui.wordbook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DeckIds
import com.example.ui.components.HskBadge
import com.example.ui.theme.Hsk1Color
import com.example.ui.theme.Hsk3Color
import com.example.ui.theme.Hsk6Color
import com.example.ui.theme.hskBadgeColor

@Composable
fun WordbookDecksView(
    uiState: WordbookUiState,
    onStudyDeck: (String) -> Unit,
    onAddHskDeck: (Int) -> Unit,
    onRemoveHskDeck: (Int) -> Unit,
    onDeleteCustomDeck: (String) -> Unit,
    onCreateDeckClick: () -> Unit,
    onOpenDeckOptions: (String?) -> Unit,
    onOpenDictionary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalNew = uiState.decks.sumOf { it.newDueToday }
    val totalLearn = uiState.decks.sumOf { it.learningCount }
    val totalReview = uiState.decks.sumOf { it.dueReviewCount }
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
            // Today's FSRS Summary & 7-Day Forecast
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
                                    text = "FSRS Spaced Repetition",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (totalDueAll > 0) "$totalDueAll cards ready" else "Caught up for today",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = { onOpenDeckOptions(DeckIds.ALL) },
                                modifier = Modifier.testTag("fsrs_options_button")
                            ) {
                                Icon(
                                    Icons.Filled.Tune,
                                    contentDescription = "FSRS settings",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Anki queue pills
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QueueCountPill("New", totalNew, Hsk3Color, Modifier.weight(1f))
                            QueueCountPill("Learn", totalLearn, Hsk6Color, Modifier.weight(1f))
                            QueueCountPill("Due", totalReview, Hsk1Color, Modifier.weight(1f))
                        }

                        // 7-day forecast mini bar chart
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

            // Your Decks Section Header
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
                            summary.deck.hskLevel in 1..6 -> onRemoveHskDeck(summary.deck.hskLevel)
                            summary.deck.id != DeckIds.SAVED -> onDeleteCustomDeck(summary.deck.id)
                        }
                    }
                )
            }

            // HSK Word Lists Section
            item(key = "hsk_section_header") {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Official HSK Word Lists",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Add any offline HSK level deck directly into FSRS review with example sentences.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(uiState.hskPacks.chunked(2), key = { row -> row.joinToString("_") { "hsk_${it.level}" } }) { rowPacks ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowPacks.forEach { pack ->
                        HskPackCard(
                            pack = pack,
                            isImporting = uiState.isImportingHskLevel == pack.level,
                            onAdd = { onAddHskDeck(pack.level) },
                            onStudy = { onStudyDeck(DeckIds.hsk(pack.level)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowPacks.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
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
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = summary.deck.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (summary.deck.hskLevel in 1..6) {
                            HskBadge(level = summary.deck.hskLevel, compact = true)
                        }
                    }
                    Text(
                        text = "${summary.totalCount} cards · ${summary.masteredCount} mature",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Compact Anki counts
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Text("${summary.newDueToday}", style = MaterialTheme.typography.labelLarge, color = Hsk3Color)
                    Text("${summary.learningCount}", style = MaterialTheme.typography.labelLarge, color = Hsk6Color)
                    Text("${summary.dueReviewCount}", style = MaterialTheme.typography.labelLarge, color = Hsk1Color)
                }

                IconButton(onClick = onOptions) {
                    Icon(
                        Icons.Filled.Tune,
                        contentDescription = "Deck options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (summary.deck.id != DeckIds.SAVED) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Filled.DeleteOutline,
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
                    text = "Offline deck + examples",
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
