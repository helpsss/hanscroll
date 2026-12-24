package com.example.ui.wordbook

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.dictionary.ExampleSentenceProvider
import com.example.data.local.FlashcardStudyMode
import com.example.data.local.SavedWordEntity
import com.example.data.srs.FsrsRating
import com.example.data.srs.FsrsSchedule
import com.example.data.srs.FsrsScheduler
import com.example.ui.components.HskBadge
import com.example.ui.components.ToneColoredPinyinText
import com.example.ui.theme.Hsk1Color
import com.example.ui.theme.Hsk3Color
import com.example.ui.theme.Hsk4Color
import com.example.ui.theme.Hsk6Color
import kotlin.math.roundToInt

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
    studyMode: FlashcardStudyMode,
    autoPlayAudio: Boolean,
    showExampleOnFront: Boolean,
    onSpeak: (String) -> Unit,
    onGrade: (SavedWordEntity, FsrsRating) -> Unit,
    onUndo: () -> Unit,
    onChangeStudyMode: (FlashcardStudyMode) -> Unit,
    onOpenOptions: () -> Unit,
    onEditCard: (SavedWordEntity) -> Unit,
    onInspectStats: (SavedWordEntity) -> Unit,
    onBuryCard: (SavedWordEntity) -> Unit,
    onSuspendCard: (SavedWordEntity) -> Unit,
    onResetCard: (SavedWordEntity) -> Unit,
    onDeleteCard: (SavedWordEntity) -> Unit,
    onBackToDecks: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.red < 0.3f
    val currentCard = dueWords.firstOrNull()
    var isFlipped by remember(currentCard?.hanzi, studyMode) { mutableStateOf(false) }
    var showHintPinyin by remember(currentCard?.hanzi) { mutableStateOf(false) }
    var showListeningHanziHint by remember(currentCard?.hanzi) { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    LaunchedEffect(currentCard?.hanzi, autoPlayAudio, studyMode) {
        if (currentCard != null && (autoPlayAudio || studyMode == FlashcardStudyMode.LISTENING)) {
            onSpeak(currentCard.hanzi)
        }
    }

    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
        label = "card_flip"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Session control bar (Deck + Anki queue counts + Undo + Options)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 500.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = deckName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("New $queueNewCount", style = MaterialTheme.typography.labelSmall, color = Hsk3Color)
                    Text("Learn $queueLearnCount", style = MaterialTheme.typography.labelSmall, color = Hsk6Color)
                    Text("Due $queueReviewCount", style = MaterialTheme.typography.labelSmall, color = Hsk1Color)
                }
            }
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.testTag("flashcard_undo_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo last review",
                    tint = if (canUndo) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                )
            }
            IconButton(
                onClick = onOpenOptions,
                modifier = Modifier.testTag("flashcard_options_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = "Study options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Card FSRS info") },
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
            Spacer(Modifier.height(36.dp))
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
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
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "Deck complete for now",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    val msg = buildString {
                        if (reviewedThisSession > 0) {
                            append("Reviewed $reviewedThisSession card${if (reviewedThisSession == 1) "" else "s"} this session. ")
                        }
                        if (nextLearningWaitMinutes != null) {
                            append("Next learning card returns in ~$nextLearningWaitMinutes min.")
                        } else {
                            append("Add an HSK deck or search the dictionary to learn more words.")
                        }
                    }
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(onClick = onBackToDecks, shape = RoundedCornerShape(14.dp)) {
                        Text("Back to Decks")
                    }
                }
            }
        } else {
            // Study mode pills (Read / Recall / Listen)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlashcardStudyMode.entries.forEach { mode ->
                    FilterChip(
                        selected = studyMode == mode,
                        onClick = { onChangeStudyMode(mode) },
                        label = { Text(mode.shortLabel) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            val example = remember(currentCard.hanzi, currentCard.contextSentence, currentCard.examplePinyin, currentCard.exampleTranslation) {
                ExampleSentenceProvider.exampleForCard(currentCard)
            }

            // 3D Flip Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp)
                    .weight(1f, fill = false)
                    .heightIn(min = 310.dp, max = 420.dp)
                    .graphicsLayer {
                        rotationY = rotation
                        cameraDistance = 12f * density
                    }
                    .clickable { isFlipped = !isFlipped }
                    .testTag("flashcard_surface"),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 3.dp
            ) {
                if (rotation <= 90f) {
                    // FRONT FACE
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(22.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (currentCard.hskLevel in 1..6) {
                                    HskBadge(level = currentCard.hskLevel)
                                }
                                if (currentCard.lapses >= 4) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Hsk6Color.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            "Leech",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Hsk6Color,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            if (studyMode != FlashcardStudyMode.RECALL) {
                                IconButton(
                                    onClick = { onSpeak(currentCard.hanzi) },
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = stringResource(R.string.cd_speak_word),
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            when (studyMode) {
                                FlashcardStudyMode.RECOGNITION -> {
                                    Text(
                                        text = currentCard.hanzi,
                                        fontSize = if (currentCard.hanzi.length <= 2) 60.sp else 46.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    if (showHintPinyin) {
                                        ToneColoredPinyinText(
                                            pinyin = currentCard.pinyin,
                                            style = MaterialTheme.typography.titleLarge,
                                            useToneColors = true,
                                            isDark = isDark,
                                            fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        TextButton(onClick = { showHintPinyin = true }) {
                                            Text("Show pinyin hint")
                                        }
                                    }
                                    if (showExampleOnFront && example != null) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow
                                        ) {
                                            Text(
                                                text = ExampleSentenceProvider.maskWord(example.chinese, currentCard.hanzi),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }

                                FlashcardStudyMode.RECALL -> {
                                    Text(
                                        text = currentCard.definition,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    if (example != null) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = ExampleSentenceProvider.maskWord(example.chinese, currentCard.hanzi),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    textAlign = TextAlign.Center
                                                )
                                                if (example.english.isNotBlank()) {
                                                    Text(
                                                        text = example.english,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        textAlign = TextAlign.Center
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (showHintPinyin) {
                                        ToneColoredPinyinText(
                                            pinyin = currentCard.pinyin,
                                            style = MaterialTheme.typography.titleMedium,
                                            useToneColors = true,
                                            isDark = isDark,
                                            fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        TextButton(onClick = { showHintPinyin = true }) {
                                            Text("Show pinyin hint")
                                        }
                                    }
                                }

                                FlashcardStudyMode.LISTENING -> {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .size(84.dp)
                                            .clickable { onSpeak(currentCard.hanzi) }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                                contentDescription = "Replay audio",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(38.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Listen & recall meaning",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (showListeningHanziHint) {
                                        Text(
                                            text = currentCard.hanzi,
                                            fontSize = 32.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    } else {
                                        TextButton(onClick = { showListeningHanziHint = true }) {
                                            Text("Peek Hanzi")
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.align(Alignment.BottomCenter),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TouchApp,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Tap card to show answer",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    // BACK FACE (un-mirrored)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationY = 180f }
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (currentCard.hskLevel in 1..6) {
                                HskBadge(level = currentCard.hskLevel, compact = true)
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }
                            IconButton(
                                onClick = { onSpeak(currentCard.hanzi) },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = stringResource(R.string.cd_speak_word),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Text(
                            text = currentCard.hanzi,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        ToneColoredPinyinText(
                            pinyin = currentCard.pinyin,
                            style = MaterialTheme.typography.titleLarge,
                            useToneColors = true,
                            isDark = isDark,
                            fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text(
                            text = currentCard.definition,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )

                        if (example != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = example.sourceLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(onClick = { onSpeak(example.chinese) }) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                                contentDescription = "Speak example sentence",
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = example.chinese,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (example.pinyin.isNotBlank()) {
                                        ToneColoredPinyinText(
                                            pinyin = example.pinyin,
                                            style = MaterialTheme.typography.bodySmall,
                                            useToneColors = true,
                                            isDark = isDark,
                                            fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 3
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
                        }

                        if (currentCard.personalNote.isNotBlank()) {
                            Text(
                                text = "Note: ${currentCard.personalNote}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center
                            )
                        }

                        // Subtle FSRS memory state badge
                        val retrievability = FsrsScheduler.currentRetrievability(currentCard)
                        val memSummary = if (currentCard.fsrsStability > 0.0) {
                            "S ${String.format("%.1f", currentCard.fsrsStability)}d · D ${String.format("%.1f", currentCard.fsrsDifficulty)} · R ${(retrievability * 100.0).roundToInt()}%"
                        } else {
                            "New card · FSRS-5"
                        }
                        Text(
                            text = memSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    }
                }
            }

            // Bottom Grading Controls
            if (!isFlipped) {
                Button(
                    onClick = { isFlipped = true },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 500.dp)
                        .height(54.dp)
                        .testTag("reveal_flashcard_button")
                ) {
                    Text("Show Answer", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 500.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GradeButton(
                        label = "Again",
                        subLabel = previews[FsrsRating.AGAIN]?.label ?: "1m",
                        containerColor = Hsk6Color,
                        onClick = { onGrade(currentCard, FsrsRating.AGAIN) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("grade_again_button")
                    )
                    GradeButton(
                        label = "Hard",
                        subLabel = previews[FsrsRating.HARD]?.label ?: "6m",
                        containerColor = Hsk4Color,
                        onClick = { onGrade(currentCard, FsrsRating.HARD) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("grade_hard_button")
                    )
                    GradeButton(
                        label = "Good",
                        subLabel = previews[FsrsRating.GOOD]?.label ?: "10m",
                        containerColor = Hsk3Color,
                        onClick = { onGrade(currentCard, FsrsRating.GOOD) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("grade_good_button")
                    )
                    GradeButton(
                        label = "Easy",
                        subLabel = previews[FsrsRating.EASY]?.label ?: "4d",
                        containerColor = Hsk1Color,
                        onClick = { onGrade(currentCard, FsrsRating.EASY) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("grade_easy_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun GradeButton(
    label: String,
    subLabel: String,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor.copy(alpha = 0.14f),
            contentColor = containerColor
        ),
        modifier = modifier.height(60.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(subLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
