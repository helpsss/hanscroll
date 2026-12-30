package com.hanzhi.ui.wordbook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hanzhi.data.dictionary.ChineseDictionary
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.DeckCardOrder
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardAutoPlayMode
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.ReaderSettings
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.srs.FsrsConfig
import com.hanzhi.data.srs.FsrsScheduler
import com.hanzhi.ui.components.AppIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class DeckOptionsTab(val label: String) {
    GENERAL("General"),
    ADVANCED("Advanced")
}

@Composable
fun DeckOptionsDialog(
    activeDeckId: String,
    activeDeckName: String,
    settings: ReaderSettings,
    currentDeck: FlashcardDeckEntity?,
    defaultCardOrder: DeckCardOrder = currentDeck?.resolvedCardOrder ?: DeckCardOrder.SEQUENTIAL,
    onDismiss: () -> Unit,
    onSave: (
        newPerDay: Int,
        maxReviews: Int,
        retention: Float,
        autoPlayMode: FlashcardAutoPlayMode,
        hideHanziBeforeReveal: Boolean,
        includeInOverallReview: Boolean,
        cardOrder: DeckCardOrder,
        reshuffleNow: Boolean,
        learningStepsMinutes: String,
        relearningStepsMinutes: String,
        maxIntervalDays: Int,
        enableFuzz: Boolean,
        leechThreshold: Int
    ) -> Unit
) {
    val isSingleDeck = activeDeckId != DeckIds.ALL
    val initialNew = currentDeck?.newCardsPerDay ?: settings.flashcardNewCardsPerDay
    val initialMax = currentDeck?.maxReviewsPerDay ?: settings.flashcardMaxReviewsPerDay
    val initialRetention = currentDeck?.desiredRetention ?: settings.fsrsDesiredRetention
    val initialIncludeInAll = currentDeck?.includeInOverallReview ?: true
    val initialCardOrder = currentDeck?.resolvedCardOrder ?: defaultCardOrder
    val initialLearningSteps = currentDeck?.learningStepsMinutes ?: settings.fsrsLearningSteps
    val initialRelearningSteps = currentDeck?.relearningStepsMinutes ?: settings.fsrsRelearningSteps
    val initialMaxInterval = currentDeck?.maxIntervalDays ?: settings.fsrsMaxIntervalDays
    val initialEnableFuzz = currentDeck?.enableFuzz ?: settings.fsrsEnableFuzz
    val initialLeechThreshold = currentDeck?.leechThreshold ?: settings.fsrsLeechThreshold

    var selectedTab by remember(activeDeckId) { mutableStateOf(DeckOptionsTab.GENERAL) }
    var newPerDayText by remember(activeDeckId, initialNew) { mutableStateOf(initialNew.toString()) }
    var maxReviewsText by remember(activeDeckId, initialMax) { mutableStateOf(initialMax.toString()) }
    var retention by remember(activeDeckId, initialRetention) { mutableFloatStateOf(initialRetention) }
    var autoAudioMode by remember(settings.flashcardAutoPlayMode) { mutableStateOf(settings.flashcardAutoPlayMode) }
    var hideHanziBeforeReveal by remember(settings.flashcardHideHanziBeforeReveal) {
        mutableStateOf(settings.flashcardHideHanziBeforeReveal)
    }
    var includeInOverallReview by remember(activeDeckId, initialIncludeInAll) {
        mutableStateOf(initialIncludeInAll)
    }
    var cardOrder by remember(activeDeckId, initialCardOrder) {
        mutableStateOf(initialCardOrder)
    }
    var reshuffleNow by remember(activeDeckId) { mutableStateOf(false) }

    var learningStepsText by remember(activeDeckId, initialLearningSteps) { mutableStateOf(initialLearningSteps) }
    var relearningStepsText by remember(activeDeckId, initialRelearningSteps) { mutableStateOf(initialRelearningSteps) }
    var maxIntervalText by remember(activeDeckId, initialMaxInterval) { mutableStateOf(initialMaxInterval.toString()) }
    var enableFuzz by remember(activeDeckId, initialEnableFuzz) { mutableStateOf(initialEnableFuzz) }
    var leechThresholdText by remember(activeDeckId, initialLeechThreshold) {
        mutableStateOf(initialLeechThreshold.toString())
    }

    val parsedNew = newPerDayText.toIntOrNull()
    val parsedMax = maxReviewsText.toIntOrNull()
    val parsedMaxInterval = maxIntervalText.toIntOrNull()
    val parsedLeech = leechThresholdText.toIntOrNull()
    val newInputError = newPerDayText.isNotEmpty() && (parsedNew == null || parsedNew !in 0..999)
    val maxInputError = maxReviewsText.isNotEmpty() && (parsedMax == null || parsedMax !in 0..9999)
    val maxIntervalError = maxIntervalText.isNotEmpty() &&
        (parsedMaxInterval == null || parsedMaxInterval !in 7..FsrsConfig.DEFAULT_MAX_INTERVAL_DAYS)
    val leechError = leechThresholdText.isNotEmpty() && (parsedLeech == null || parsedLeech !in 0..99)
    val hideHanziEnabled = autoAudioMode == FlashcardAutoPlayMode.BEFORE_REVEAL

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Deck Options")
                Text(
                    text = if (isSingleDeck) activeDeckName else "Study All · Combined daily caps",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    DeckOptionsTab.entries.forEachIndexed { idx, tab ->
                        SegmentedButton(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = {},
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = DeckOptionsTab.entries.size
                            ),
                            modifier = Modifier.testTag("deck_options_tab_${tab.name.lowercase()}")
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .heightIn(max = 390.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (selectedTab == DeckOptionsTab.GENERAL) {
                        // 1. New cards / day
                        OutlinedTextField(
                            value = newPerDayText,
                            onValueChange = { raw ->
                                newPerDayText = raw.filter { it.isDigit() }.take(3)
                            },
                            label = {
                                Text(if (isSingleDeck) "New cards / day" else "Combined new cards / day")
                            },
                            placeholder = { Text("20") },
                            singleLine = true,
                            isError = newInputError,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("fsrs_new_cards_input")
                        )

                        // 2. Auto-play audio directly under New cards / day, with always-visible Hide character toggle
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Auto-play audio", style = MaterialTheme.typography.bodyMedium)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                FlashcardAutoPlayMode.entries.forEachIndexed { idx, mode ->
                                    val shortLabel = when (mode) {
                                        FlashcardAutoPlayMode.NEVER -> "Never"
                                        FlashcardAutoPlayMode.BEFORE_REVEAL -> "Before"
                                        FlashcardAutoPlayMode.AFTER_REVEAL -> "After"
                                    }
                                    SegmentedButton(
                                        selected = autoAudioMode == mode,
                                        onClick = { autoAudioMode = mode },
                                        icon = {},
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = FlashcardAutoPlayMode.entries.size
                                        ),
                                        modifier = Modifier.testTag("fsrs_audio_${mode.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = shortLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Text(
                                text = when (autoAudioMode) {
                                    FlashcardAutoPlayMode.NEVER -> "Play audio only when you tap the speaker."
                                    FlashcardAutoPlayMode.BEFORE_REVEAL -> "Plays automatically when the card appears."
                                    FlashcardAutoPlayMode.AFTER_REVEAL -> "Plays automatically after revealing the answer."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (hideHanziEnabled) 1f else 0.42f)
                                    .testTag("fsrs_hide_hanzi_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Hide character before reveal",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = if (hideHanziEnabled) {
                                            "Practice listening recall from audio alone."
                                        } else {
                                            "Enable 'Before' auto-play to hide characters."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = hideHanziBeforeReveal,
                                    onCheckedChange = { hideHanziBeforeReveal = it },
                                    enabled = hideHanziEnabled,
                                    modifier = Modifier.testTag("fsrs_hide_hanzi_switch")
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // 3. Max reviews / day
                        OutlinedTextField(
                            value = maxReviewsText,
                            onValueChange = { raw ->
                                maxReviewsText = raw.filter { it.isDigit() }.take(4)
                            },
                            label = {
                                Text(if (isSingleDeck) "Max reviews / day" else "Combined max reviews / day")
                            },
                            placeholder = { Text("100") },
                            singleLine = true,
                            isError = maxInputError,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("fsrs_max_reviews_input")
                        )

                        // 4. FSRS Target Retention
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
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
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // 5. Deck inclusion or Study All parent-cap explanation
                        if (isSingleDeck) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Include in Study All",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Turn off to study this deck separately from your combined daily review.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = includeInOverallReview,
                                    onCheckedChange = { includeInOverallReview = it },
                                    modifier = Modifier.testTag("deck_include_overall_switch")
                                )
                            }
                        } else {
                            Text(
                                text = "Study All caps your combined daily session like an Anki parent deck without overwriting individual deck settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        // Advanced tab: FSRS steps, max interval, fuzz, leech threshold, and card order
                        OutlinedTextField(
                            value = learningStepsText,
                            onValueChange = { raw ->
                                learningStepsText = raw.filter { it.isDigit() || it == ' ' || it == ',' }.take(24)
                            },
                            label = { Text("Learning steps (minutes)") },
                            placeholder = { Text(FsrsConfig.DEFAULT_LEARNING_STEPS) },
                            supportingText = { Text("Space-separated minutes for new cards, e.g. 1 10") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("fsrs_learning_steps_input")
                        )

                        OutlinedTextField(
                            value = relearningStepsText,
                            onValueChange = { raw ->
                                relearningStepsText = raw.filter { it.isDigit() || it == ' ' || it == ',' }.take(24)
                            },
                            label = { Text("Relearning steps (minutes)") },
                            placeholder = { Text(FsrsConfig.DEFAULT_RELEARNING_STEPS) },
                            supportingText = { Text("Steps after pressing Again on a review card, e.g. 10") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("fsrs_relearning_steps_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = maxIntervalText,
                                onValueChange = { raw ->
                                    maxIntervalText = raw.filter { it.isDigit() }.take(5)
                                },
                                label = { Text("Max interval (d)") },
                                placeholder = { Text("36500") },
                                singleLine = true,
                                isError = maxIntervalError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("fsrs_max_interval_input")
                            )
                            OutlinedTextField(
                                value = leechThresholdText,
                                onValueChange = { raw ->
                                    leechThresholdText = raw.filter { it.isDigit() }.take(2)
                                },
                                label = { Text("Leech (0=off)") },
                                placeholder = { Text("8") },
                                singleLine = true,
                                isError = leechError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("fsrs_leech_threshold_input")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Interval fuzz (±5%)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Slightly varies long intervals so cards don't bunch up on the same day.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = enableFuzz,
                                onCheckedChange = { enableFuzz = it },
                                modifier = Modifier.testTag("fsrs_fuzz_switch")
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("New card order", style = MaterialTheme.typography.bodyMedium)
                            if (isSingleDeck) {
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    DeckCardOrder.entries.forEachIndexed { idx, order ->
                                        SegmentedButton(
                                            selected = cardOrder == order,
                                            onClick = {
                                                cardOrder = order
                                                if (order != DeckCardOrder.RANDOM) reshuffleNow = false
                                            },
                                            icon = {},
                                            shape = SegmentedButtonDefaults.itemShape(
                                                index = idx,
                                                count = DeckCardOrder.entries.size
                                            ),
                                            modifier = Modifier.testTag("deck_order_${order.name.lowercase()}")
                                        ) {
                                            Text(
                                                text = order.shortLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = when (cardOrder) {
                                        DeckCardOrder.SEQUENTIAL -> "Shows new cards in their original deck order."
                                        DeckCardOrder.RANDOM -> "Shuffles new cards daily so decks aren't studied A–Z."
                                        DeckCardOrder.FREQUENCY -> "Prioritizes the most common everyday words first."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (cardOrder == DeckCardOrder.RANDOM) {
                                    FilterChip(
                                        selected = reshuffleNow,
                                        onClick = { reshuffleNow = !reshuffleNow },
                                        label = {
                                            Text(if (reshuffleNow) "Will reshuffle on save" else "Reshuffle card order")
                                        },
                                        modifier = Modifier.testTag("deck_reshuffle_chip")
                                    )
                                }
                            } else {
                                Text(
                                    text = "Each deck keeps its own card order. Study All interleaves new cards across included decks.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !newInputError && !maxInputError && !maxIntervalError && !leechError,
                onClick = {
                    val finalNew = (newPerDayText.toIntOrNull() ?: initialNew).coerceIn(0, 999)
                    val finalMax = (maxReviewsText.toIntOrNull() ?: initialMax).coerceIn(0, 9999)
                    val finalLearning = FsrsConfig.normalizeStepsText(
                        learningStepsText,
                        FsrsConfig.DEFAULT_LEARNING_STEPS
                    )
                    val finalRelearning = FsrsConfig.normalizeStepsText(
                        relearningStepsText,
                        FsrsConfig.DEFAULT_RELEARNING_STEPS
                    )
                    val finalMaxInterval = (maxIntervalText.toIntOrNull() ?: initialMaxInterval)
                        .coerceIn(7, FsrsConfig.DEFAULT_MAX_INTERVAL_DAYS)
                    val finalLeech = (leechThresholdText.toIntOrNull() ?: initialLeechThreshold)
                        .coerceIn(0, 99)
                    onSave(
                        finalNew,
                        finalMax,
                        retention,
                        autoAudioMode,
                        hideHanziBeforeReveal,
                        includeInOverallReview,
                        cardOrder,
                        reshuffleNow,
                        finalLearning,
                        finalRelearning,
                        finalMaxInterval,
                        enableFuzz,
                        finalLeech
                    )
                },
                modifier = Modifier.testTag("fsrs_options_save_button")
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
        else -> if (card.isMature) "Mature Review" else "Young Review"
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
                StatRow(
                    "Current interval",
                    if (card.fsrsScheduledDays > 0) FsrsScheduler.formatDays(card.fsrsScheduledDays) else "Learning step"
                )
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
    onAutoFill: (suspend (String) -> CardAutoFillResult)? = null,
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
    var isAutoFilling by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Card · ${card.hanzi}") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onAutoFill != null) {
                    OutlinedButton(
                        onClick = {
                            if (isAutoFilling) return@OutlinedButton
                            scope.launch {
                                isAutoFilling = true
                                val res = onAutoFill(card.hanzi)
                                if (res.pinyin.isNotBlank()) pinyin = res.pinyin
                                if (res.definition.isNotBlank()) definition = res.definition
                                if (res.exampleChinese.isNotBlank()) example = res.exampleChinese
                                if (res.examplePinyin.isNotBlank()) examplePinyin = res.examplePinyin
                                if (res.exampleTranslation.isNotBlank()) exampleEn = res.exampleTranslation
                                statusNote = res.statusNote
                                isAutoFilling = false
                            }
                        },
                        enabled = !isAutoFilling,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_card_autofill_button")
                    ) {
                        if (isAutoFilling) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(AppIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAutoFilling) "Generating…" else "Auto-fill meaning & example")
                    }
                    if (!statusNote.isNullOrBlank()) {
                        Text(
                            text = statusNote.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
                OutlinedTextField(value = pinyin, onValueChange = { pinyin = it }, label = { Text("Pinyin") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = definition, onValueChange = { definition = it }, label = { Text("English meaning") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = example, onValueChange = { example = it }, label = { Text("Example sentence (Chinese)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = examplePinyin, onValueChange = { examplePinyin = it }, label = { Text("Example pinyin") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = exampleEn, onValueChange = { exampleEn = it }, label = { Text("Example translation") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Personal note") }, modifier = Modifier.fillMaxWidth())
                val selectableDecks = remember(decks, card.deckId) {
                    decks.filter { it.isEditableDeck || it.id == card.deckId }
                }
                if (selectableDecks.isNotEmpty()) {
                    Text("Deck", style = MaterialTheme.typography.labelLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        selectableDecks.chunked(3).forEach { rowDecks ->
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
    onAutoFill: (suspend (String) -> CardAutoFillResult)? = null,
    onDismiss: () -> Unit,
    onAdd: (
        hanzi: String,
        pinyin: String,
        definition: String,
        hskLevel: Int,
        example: String,
        examplePinyin: String,
        exampleTranslation: String,
        note: String,
        deckId: String
    ) -> Unit
) {
    var hanzi by remember { mutableStateOf("") }
    var pinyin by remember { mutableStateOf("") }
    var definition by remember { mutableStateOf("") }
    var example by remember { mutableStateOf("") }
    var examplePinyin by remember { mutableStateOf("") }
    var exampleEn by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var hsk by remember { mutableIntStateOf(0) }
    var deckId by remember { mutableStateOf(DeckIds.SAVED) }
    var isAutoFilling by remember { mutableStateOf(false) }
    var statusNote by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(hanzi) {
        val clean = hanzi.trim()
        if (clean.isEmpty()) {
            statusNote = null
            return@LaunchedEffect
        }
        val hit = ChineseDictionary.lookup(clean)
        if (hit != null) {
            if (pinyin.isBlank()) pinyin = hit.pinyin
            if (definition.isBlank()) definition = hit.definition
            if (hsk == 0 && hit.hskLevel in 1..7) hsk = hit.hskLevel
            statusNote = "Found in offline dictionary"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Flashcard") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = hanzi,
                    onValueChange = { hanzi = it },
                    label = { Text("Hanzi") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_word_hanzi_input")
                )

                if (onAutoFill != null) {
                    OutlinedButton(
                        onClick = {
                            if (hanzi.isBlank() || isAutoFilling) return@OutlinedButton
                            scope.launch {
                                isAutoFilling = true
                                statusNote = null
                                val res = onAutoFill(hanzi)
                                if (res.pinyin.isNotBlank()) pinyin = res.pinyin
                                if (res.definition.isNotBlank()) definition = res.definition
                                if (res.hskLevel in 1..7) hsk = res.hskLevel
                                if (res.exampleChinese.isNotBlank()) example = res.exampleChinese
                                if (res.examplePinyin.isNotBlank()) examplePinyin = res.examplePinyin
                                if (res.exampleTranslation.isNotBlank()) exampleEn = res.exampleTranslation
                                statusNote = res.statusNote
                                isAutoFilling = false
                            }
                        },
                        enabled = hanzi.isNotBlank() && !isAutoFilling,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_word_autofill_button")
                    ) {
                        if (isAutoFilling) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(AppIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAutoFilling) "Generating…" else "Auto-fill pinyin, English & example")
                    }
                }

                if (!statusNote.isNullOrBlank()) {
                    Text(
                        text = statusNote.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                OutlinedTextField(
                    value = pinyin,
                    onValueChange = { pinyin = it },
                    label = { Text("Pinyin (auto if blank)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = definition,
                    onValueChange = { definition = it },
                    label = { Text("English meaning (auto if blank)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = example,
                    onValueChange = { example = it },
                    label = { Text("Example sentence (auto if blank)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = exampleEn,
                    onValueChange = { exampleEn = it },
                    label = { Text("Example English (auto if blank)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                val editableDecks = remember(decks) {
                    decks.filter { it.isEditableDeck }
                }
                if (editableDecks.isNotEmpty()) {
                    Text("Target Deck", style = MaterialTheme.typography.labelLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        editableDecks.chunked(3).forEach { rowDecks ->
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
                onClick = { onAdd(hanzi, pinyin, definition, hsk, example, examplePinyin, exampleEn, note, deckId) },
                enabled = hanzi.isNotBlank() && !isAutoFilling,
                modifier = Modifier.testTag("add_word_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
