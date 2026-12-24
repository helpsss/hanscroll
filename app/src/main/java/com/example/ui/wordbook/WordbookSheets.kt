package com.example.ui.wordbook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.CardState
import com.example.data.local.DeckIds
import com.example.data.local.FlashcardDeckEntity
import com.example.data.local.FlashcardStudyMode
import com.example.data.local.ReaderSettings
import com.example.data.local.SavedWordEntity
import com.example.data.srs.FsrsScheduler
import kotlin.math.roundToInt

@Composable
fun DeckOptionsDialog(
    activeDeckId: String,
    activeDeckName: String,
    settings: ReaderSettings,
    currentDeck: FlashcardDeckEntity?,
    onDismiss: () -> Unit,
    onSave: (
        newPerDay: Int,
        maxReviews: Int,
        retention: Float,
        autoPlayAudio: Boolean,
        showExampleOnFront: Boolean,
        studyMode: FlashcardStudyMode
    ) -> Unit
) {
    var newPerDay by remember { mutableFloatStateOf((currentDeck?.newCardsPerDay ?: settings.flashcardNewCardsPerDay).toFloat()) }
    var maxReviews by remember { mutableFloatStateOf((currentDeck?.maxReviewsPerDay ?: settings.flashcardMaxReviewsPerDay).toFloat()) }
    var retention by remember { mutableFloatStateOf(currentDeck?.desiredRetention ?: settings.fsrsDesiredRetention) }
    var autoAudio by remember { mutableStateOf(settings.flashcardAutoPlayAudio) }
    var exampleFront by remember { mutableStateOf(settings.flashcardShowExampleOnFront) }
    var studyMode by remember { mutableStateOf(settings.flashcardStudyMode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("FSRS & Study Options")
                Text(
                    text = if (activeDeckId == DeckIds.ALL) "Global defaults" else activeDeckName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Study Mode", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FlashcardStudyMode.entries.forEach { mode ->
                        FilterChip(
                            selected = studyMode == mode,
                            onClick = { studyMode = mode },
                            label = { Text(mode.shortLabel) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("FSRS Target Retention", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${(retention * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = retention,
                        onValueChange = { retention = it },
                        valueRange = 0.75f..0.97f
                    )
                    Text(
                        "Higher retention schedules reviews sooner for stronger memory.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("New cards / day", style = MaterialTheme.typography.bodyMedium)
                        Text("${newPerDay.roundToInt()}", style = MaterialTheme.typography.labelLarge)
                    }
                    Slider(
                        value = newPerDay,
                        onValueChange = { newPerDay = it },
                        valueRange = 5f..100f
                    )
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Max reviews / day", style = MaterialTheme.typography.bodyMedium)
                        Text("${maxReviews.roundToInt()}", style = MaterialTheme.typography.labelLarge)
                    }
                    Slider(
                        value = maxReviews,
                        onValueChange = { maxReviews = it },
                        valueRange = 20f..300f
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Auto-play audio", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = autoAudio, onCheckedChange = { autoAudio = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show cloze example on front", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Masks the target word inside its example sentence",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = exampleFront, onCheckedChange = { exampleFront = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        newPerDay.roundToInt(),
                        maxReviews.roundToInt(),
                        retention,
                        autoAudio,
                        exampleFront,
                        studyMode
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CardStatsDialog(
    card: SavedWordEntity,
    onDismiss: () -> Unit
) {
    val stateLabel = when (card.cardState) {
        CardState.NEW -> "New"
        CardState.LEARNING -> "Learning"
        CardState.RELEARNING -> "Relearning"
        else -> if (card.intervalDays >= 21) "Mature Review" else "Young Review"
    }
    val retrievability = FsrsScheduler.currentRetrievability(card)
    val rText = if (card.lastReviewedAt > 0L && card.fsrsStability > 0.0) {
        "${(retrievability * 100.0).roundToInt()}%"
    } else "—"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Card Info · ${card.hanzi}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatRow("State", stateLabel)
                StatRow("Deck", card.deckId)
                StatRow("Stability (S)", if (card.fsrsStability > 0) String.format("%.2f days", card.fsrsStability) else "—")
                StatRow("Difficulty (D)", if (card.fsrsDifficulty > 0) String.format("%.2f / 10", card.fsrsDifficulty) else "—")
                StatRow("Retrievability (R)", rText)
                StatRow("Current interval", if (card.intervalDays > 0) FsrsScheduler.formatDays(card.intervalDays) else "Learning step")
                StatRow("Total reviews", "${card.repetitions}")
                StatRow("Lapses", "${card.lapses}")
                StatRow("Suspended", if (card.suspended) "Yes" else "No")
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun CardEditorDialog(
    card: SavedWordEntity,
    decks: List<FlashcardDeckEntity>,
    onDismiss: () -> Unit,
    onSave: (
        pinyin: String,
        definition: String,
        example: String,
        examplePinyin: String,
        exampleTranslation: String,
        note: String,
        deckId: String
    ) -> Unit
) {
    var pinyin by remember { mutableStateOf(card.pinyin) }
    var definition by remember { mutableStateOf(card.definition) }
    var example by remember { mutableStateOf(card.contextSentence) }
    var examplePinyin by remember { mutableStateOf(card.examplePinyin) }
    var exampleEn by remember { mutableStateOf(card.exampleTranslation) }
    var note by remember { mutableStateOf(card.personalNote) }
    var deckId by remember { mutableStateOf(card.deckId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Card · ${card.hanzi}") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(value = pinyin, onValueChange = { pinyin = it }, label = { Text("Pinyin") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = definition, onValueChange = { definition = it }, label = { Text("English meaning") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = example, onValueChange = { example = it }, label = { Text("Example sentence (Chinese)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = examplePinyin, onValueChange = { examplePinyin = it }, label = { Text("Example pinyin") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = exampleEn, onValueChange = { exampleEn = it }, label = { Text("Example translation") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Personal note") }, modifier = Modifier.fillMaxWidth())
                if (decks.isNotEmpty()) {
                    Text("Deck", style = MaterialTheme.typography.labelLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        decks.chunked(3).forEach { rowDecks ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowDecks.forEach { d ->
                                    FilterChip(
                                        selected = deckId == d.id,
                                        onClick = { deckId = d.id },
                                        label = { Text(d.name, maxLines = 1) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(pinyin, definition, example, examplePinyin, exampleEn, note, deckId) },
                enabled = definition.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CreateDeckDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Flashcard Deck") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Deck name") },
                    placeholder = { Text("e.g. Qidian Chapter Words") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(name, description) }, enabled = name.isNotBlank()) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddCustomWordDialog(
    decks: List<FlashcardDeckEntity>,
    onDismiss: () -> Unit,
    onAdd: (
        hanzi: String,
        pinyin: String,
        definition: String,
        hskLevel: Int,
        example: String,
        exampleTranslation: String,
        note: String,
        deckId: String
    ) -> Unit
) {
    var hanzi by remember { mutableStateOf("") }
    var pinyin by remember { mutableStateOf("") }
    var definition by remember { mutableStateOf("") }
    var example by remember { mutableStateOf("") }
    var exampleEn by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var hsk by remember { mutableIntStateOf(3) }
    var deckId by remember { mutableStateOf(DeckIds.SAVED) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Flashcard") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(value = hanzi, onValueChange = { hanzi = it }, label = { Text("Hanzi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = pinyin, onValueChange = { pinyin = it }, label = { Text("Pinyin (auto if blank)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = definition, onValueChange = { definition = it }, label = { Text("English meaning") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = example, onValueChange = { example = it }, label = { Text("Example sentence (optional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = exampleEn, onValueChange = { exampleEn = it }, label = { Text("Example English (optional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth())
                if (decks.isNotEmpty()) {
                    Text("Target Deck", style = MaterialTheme.typography.labelLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        decks.chunked(3).forEach { rowDecks ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowDecks.forEach { d ->
                                    FilterChip(
                                        selected = deckId == d.id,
                                        onClick = { deckId = d.id },
                                        label = { Text(d.name, maxLines = 1) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(hanzi, pinyin, definition, hsk, example, exampleEn, note, deckId) },
                enabled = hanzi.isNotBlank() && definition.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
