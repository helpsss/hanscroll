package com.hanzhi.ui.wordbook

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hanzhi.R
import com.hanzhi.data.dictionary.ExampleSentenceProvider
import com.hanzhi.data.local.FlashcardAutoPlayMode
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.srs.FsrsRating
import com.hanzhi.data.srs.FsrsSchedule
import com.hanzhi.ui.components.AppIcons
import com.hanzhi.ui.components.ToneColoredHanziText
import com.hanzhi.ui.components.ToneColoredPinyinText
import com.hanzhi.ui.theme.Hsk1Color
import com.hanzhi.ui.theme.Hsk3Color
import com.hanzhi.ui.theme.Hsk4Color
import com.hanzhi.ui.theme.Hsk6Color

/**
 * Focused Anki-style Recognition flashcard reviewer.
 * Anchors Hanzi at an identical fixed position and size on both front and back faces,
 * clips ripple feedback strictly inside rounded card corners, disables tap-to-reveal once revealed,
 * and pins the active card so cooldown ticks never replace a card the user is viewing.
 */
@Composable
fun FlashcardReviewView(
    deckName: String,
    dueWords: List<SavedWordEntity>,
    queueNewCount: Int,
    queueLearnCount: Int,
    queueReviewCount: Int,
    nextLearningWaitMinutes: Int?,
    previews: Map<FsrsRating, FsrsSchedule>,
    reviewedThisSession: Int,
    canUndo: Boolean,
    isGrading: Boolean = false,
    isReviewVisible: Boolean = true,
    autoPlayMode: FlashcardAutoPlayMode,
    hideHanziBeforeReveal: Boolean = false,
    useToneColors: Boolean = true,
    onSpeak: (String, String?) -> Unit,
    onGrade: (SavedWordEntity, FsrsRating) -> Unit,
    onUndo: () -> Unit,
    onOpenOptions: () -> Unit,
    onEditCard: (SavedWordEntity) -> Unit,
    onInspectStats: (SavedWordEntity) -> Unit,
    onBuryCard: (SavedWordEntity) -> Unit,
    onSuspendCard: (SavedWordEntity) -> Unit,
    onResetCard: (SavedWordEntity) -> Unit,
    onDeleteCard: (SavedWordEntity) -> Unit,
    onBackToDecks: () -> Unit,
    modifier: Modifier = Modifier,
    onPinCard: (String) -> Unit = {},
    onEnsureExampleTranslation: (SavedWordEntity) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background.red < 0.3f
    val currentCard = dueWords.firstOrNull()
    var isRevealed by remember(currentCard?.hanzi, reviewedThisSession) { mutableStateOf(false) }
    var showHintHanzi by remember(currentCard?.hanzi, reviewedThisSession) { mutableStateOf(false) }
    var showHintPinyin by remember(currentCard?.hanzi, reviewedThisSession) { mutableStateOf(false) }
    var showHintExample by remember(currentCard?.hanzi, reviewedThisSession) { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    // Gate auto-play strictly on actual visibility transitions and card advances.
    // Never key on autoPlayMode so saving Deck Options cannot unexpectedly speak the active card,
    // and never speak on cold-start offscreen pager warm-up.
    val latestAutoPlayMode by rememberUpdatedState(autoPlayMode)
    val latestOnSpeak by rememberUpdatedState(onSpeak)
    val latestOnEnsureTranslation by rememberUpdatedState(onEnsureExampleTranslation)
    var hasHydratedVisibility by remember { mutableStateOf(false) }
    var wasReviewVisible by remember { mutableStateOf(isReviewVisible) }
    var lastFrontCardKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isReviewVisible, currentCard?.hanzi, reviewedThisSession) {
        if (!isReviewVisible) {
            wasReviewVisible = false
            hasHydratedVisibility = true
            return@LaunchedEffect
        }
        val card = currentCard ?: run {
            wasReviewVisible = true
            hasHydratedVisibility = true
            return@LaunchedEffect
        }
        val cardKey = "${card.hanzi}|$reviewedThisSession"
        val isColdInitialFrame = !hasHydratedVisibility && wasReviewVisible
        val enteredFromHidden = !wasReviewVisible
        val isNewCard = lastFrontCardKey != cardKey
        wasReviewVisible = true
        hasHydratedVisibility = true
        lastFrontCardKey = cardKey

        if (!isColdInitialFrame &&
            !isRevealed &&
            latestAutoPlayMode == FlashcardAutoPlayMode.BEFORE_REVEAL &&
            (enteredFromHidden || isNewCard)
        ) {
            latestOnSpeak(card.hanzi, card.pinyin)
        }
    }

    var lastAfterRevealHandledKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isReviewVisible, currentCard?.hanzi, reviewedThisSession, isRevealed) {
        if (isReviewVisible && currentCard != null && isRevealed) {
            val cardKey = "${currentCard.hanzi}|$reviewedThisSession"
            onPinCard(currentCard.hanzi)
            if (lastAfterRevealHandledKey != cardKey) {
                lastAfterRevealHandledKey = cardKey
                if (latestAutoPlayMode == FlashcardAutoPlayMode.AFTER_REVEAL) {
                    latestOnSpeak(currentCard.hanzi, currentCard.pinyin)
                }
            }
            if (currentCard.contextSentence.isNotBlank() && currentCard.exampleTranslation.isBlank()) {
                latestOnEnsureTranslation(currentCard)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = deckName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text("$queueNewCount", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Hsk3Color)
                Text("$queueLearnCount", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Hsk6Color)
                Text("$queueReviewCount", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Hsk1Color)
            }
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.testTag("flashcard_undo_button")
            ) {
                Icon(
                    imageVector = AppIcons.Undo,
                    contentDescription = "Undo last review",
                    tint = if (canUndo) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onOpenOptions,
                modifier = Modifier.testTag("flashcard_options_button")
            ) {
                Icon(
                    imageVector = AppIcons.Tune,
                    contentDescription = "Deck options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (currentCard != null) {
                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier.testTag("flashcard_more_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Card actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Card info") },
                            onClick = {
                                showMoreMenu = false
                                onInspectStats(currentCard)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit card") },
                            onClick = {
                                showMoreMenu = false
                                onEditCard(currentCard)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Bury until tomorrow") },
                            onClick = {
                                showMoreMenu = false
                                onBuryCard(currentCard)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Suspend card") },
                            onClick = {
                                showMoreMenu = false
                                onSuspendCard(currentCard)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Reset progress") },
                            onClick = {
                                showMoreMenu = false
                                onResetCard(currentCard)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete card", color = Hsk6Color) },
                            onClick = {
                                showMoreMenu = false
                                onDeleteCard(currentCard)
                            }
                        )
                    }
                }
            }
        }

        if (currentCard == null) {
            Spacer(Modifier.height(32.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "Session complete",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val msg = buildString {
                        if (reviewedThisSession > 0) {
                            append("Reviewed $reviewedThisSession card${if (reviewedThisSession == 1) "" else "s"}.")
                        } else if (nextLearningWaitMinutes != null) {
                            append("Next review in ~$nextLearningWaitMinutes min.")
                        } else {
                            append("No cards due right now.")
                        }
                    }
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(onClick = onBackToDecks, shape = RoundedCornerShape(12.dp)) {
                        Text("Decks")
                    }
                }
            }
        } else {
            val hanziFontSize = when {
                currentCard.hanzi.length <= 2 -> 64.sp
                currentCard.hanzi.length <= 4 -> 50.sp
                else -> 38.sp
            }
            val hanziLineHeight = when {
                currentCard.hanzi.length <= 2 -> 74.sp
                currentCard.hanzi.length <= 4 -> 60.sp
                else -> 48.sp
            }
            val hanziTextStyle = MaterialTheme.typography.displayLarge.copy(
                fontSize = hanziFontSize,
                lineHeight = hanziLineHeight,
                fontWeight = FontWeight.Medium
            )
            val example = remember(
                currentCard.hanzi,
                currentCard.contextSentence,
                currentCard.examplePinyin,
                currentCard.exampleTranslation
            ) {
                ExampleSentenceProvider.exampleForCard(currentCard)
            }
            val cardScrollState = rememberScrollState()
            LaunchedEffect(currentCard.hanzi, reviewedThisSession) {
                cardScrollState.scrollTo(0)
            }

            val cardShape = RoundedCornerShape(22.dp)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .weight(1f)
                    .testTag("flashcard_surface"),
                shape = cardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(cardShape)
                        .then(
                            if (!isRevealed) {
                                Modifier.clickable { isRevealed = true }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(cardScrollState)
                            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.height(34.dp))

                        val isListeningHidden = !isRevealed && hideHanziBeforeReveal && !showHintHanzi

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 36.dp)
                                .heightIn(min = 78.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isListeningHidden) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.testTag("flashcard_listening_prompt")
                                ) {
                                    Surface(
                                        onClick = { onSpeak(currentCard.hanzi, currentCard.pinyin) },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .size(68.dp)
                                            .testTag("flashcard_listening_replay_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = AppIcons.VolumeUp,
                                                contentDescription = stringResource(R.string.cd_speak_word),
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Listen & recall",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else if (!isRevealed) {
                                Text(
                                    text = currentCard.hanzi,
                                    style = hanziTextStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                            } else {
                                ToneColoredHanziText(
                                    hanzi = currentCard.hanzi,
                                    pinyin = currentCard.pinyin,
                                    style = hanziTextStyle,
                                    useToneColors = useToneColors,
                                    isDark = isDark,
                                    fallbackColor = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .heightIn(min = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRevealed || showHintPinyin) {
                                ToneColoredPinyinText(
                                    pinyin = currentCard.pinyin,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                                    useToneColors = useToneColors,
                                    isDark = isDark,
                                    fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            } else {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isListeningHidden) {
                                        TextButton(
                                            onClick = { showHintHanzi = true },
                                            modifier = Modifier.testTag("flashcard_hanzi_hint_button")
                                        ) {
                                            Text(
                                                "Character",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    TextButton(onClick = { showHintPinyin = true }) {
                                        Text(
                                            "Pinyin",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (!isRevealed) {
                            if (example != null) {
                                Spacer(Modifier.height(10.dp))
                                if (!showHintExample) {
                                    TextButton(
                                        onClick = { showHintExample = true },
                                        modifier = Modifier.testTag("flashcard_example_hint_button")
                                    ) {
                                        Text(
                                            text = "Example hint",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = example.chinese,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(onClick = { onSpeak(example.chinese, null) }) {
                                                Icon(
                                                    imageVector = AppIcons.VolumeUp,
                                                    contentDescription = "Speak example sentence",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(12.dp))

                            Text(
                                text = currentCard.definition,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )

                            if (example != null) {
                                Spacer(Modifier.height(14.dp))
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = example.chinese,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = { onSpeak(example.chinese, null) }) {
                                            Icon(
                                                imageVector = AppIcons.VolumeUp,
                                                contentDescription = "Speak example sentence",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (example.pinyin.isNotBlank()) {
                                        ToneColoredPinyinText(
                                            pinyin = example.pinyin,
                                            style = MaterialTheme.typography.bodySmall,
                                            useToneColors = useToneColors,
                                            isDark = isDark,
                                            fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = Int.MAX_VALUE
                                        )
                                    }
                                    if (example.english.isNotBlank()) {
                                        Text(
                                            text = example.english,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (currentCard.personalNote.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = currentCard.personalNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    if (cardScrollState.canScrollForward) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(34.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            MaterialTheme.colorScheme.surfaceContainerLowest
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Text(
                                text = "Scroll for more",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .width(80.dp)
                            .height(76.dp)
                            .clip(RoundedCornerShape(bottomStart = 24.dp))
                            .clickable { onSpeak(currentCard.hanzi, currentCard.pinyin) }
                            .padding(top = 18.dp, end = 18.dp)
                            .testTag(if (isRevealed) "flashcard_back_audio_button" else "flashcard_front_audio_button"),
                        contentAlignment = Alignment.TopEnd
                    ) {
                        Icon(
                            imageVector = AppIcons.VolumeUp,
                            contentDescription = stringResource(R.string.cd_speak_word),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            if (!isRevealed) {
                Button(
                    onClick = { isRevealed = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .height(52.dp)
                        .testTag("flashcard_reveal_button")
                ) {
                    Text("Show Answer", style = MaterialTheme.typography.labelLarge)
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FsrsRatingButton(
                        label = "Again",
                        interval = previews[FsrsRating.AGAIN]?.label ?: "1m",
                        accent = Hsk6Color,
                        enabled = !isGrading,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("flashcard_again_button"),
                        onClick = { onGrade(currentCard, FsrsRating.AGAIN) }
                    )
                    FsrsRatingButton(
                        label = "Hard",
                        interval = previews[FsrsRating.HARD]?.label ?: "5m",
                        accent = Hsk4Color,
                        enabled = !isGrading,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("flashcard_hard_button"),
                        onClick = { onGrade(currentCard, FsrsRating.HARD) }
                    )
                    FsrsRatingButton(
                        label = "Good",
                        interval = previews[FsrsRating.GOOD]?.label ?: "10m",
                        accent = Hsk1Color,
                        enabled = !isGrading,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("flashcard_good_button"),
                        onClick = { onGrade(currentCard, FsrsRating.GOOD) }
                    )
                    FsrsRatingButton(
                        label = "Easy",
                        interval = previews[FsrsRating.EASY]?.label ?: "4d",
                        accent = Hsk3Color,
                        enabled = !isGrading,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("flashcard_easy_button"),
                        onClick = { onGrade(currentCard, FsrsRating.EASY) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FsrsRatingButton(
    label: String,
    interval: String,
    accent: Color,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(vertical = 10.dp, horizontal = 4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accent.copy(alpha = 0.14f),
            contentColor = accent
        ),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier.height(54.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = interval,
                style = MaterialTheme.typography.labelSmall,
                color = accent.copy(alpha = 0.85f),
                maxLines = 1
            )
        }
    }
}
