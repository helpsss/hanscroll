package com.example.ui.wordbook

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.dictionary.ExampleSentenceProvider
import com.example.data.local.FlashcardStudyMode
import com.example.data.local.SavedWordEntity
import com.example.data.srs.FsrsRating
import com.example.data.srs.FsrsSchedule
import com.example.ui.components.ToneColoredHanziText
import com.example.ui.components.ToneColoredPinyinText
import com.example.ui.theme.Hsk1Color
import com.example.ui.theme.Hsk3Color
import com.example.ui.theme.Hsk4Color
import com.example.ui.theme.Hsk6Color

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
    useToneColors: Boolean = true,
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
    var isRevealed by remember(currentCard?.hanzi, studyMode) { mutableStateOf(false) }
    var showHintPinyin by remember(currentCard?.hanzi) { mutableStateOf(false) }
    var showListeningHanziHint by remember(currentCard?.hanzi) { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    LaunchedEffect(currentCard?.hanzi, autoPlayAudio, studyMode) {
        if (currentCard != null && (autoPlayAudio || studyMode == FlashcardStudyMode.LISTENING)) {
            onSpeak(currentCard.hanzi)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Minimal session header: deck + compact counts + undo/options/more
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
                    imageVector = Icons.AutoMirrored.Filled.Undo,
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
                    imageVector = Icons.Filled.Tune,
                    contentDescription = "Study options",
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
                        text = "All caught up",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val msg = buildString {
                        if (reviewedThisSession > 0) {
                            append("Reviewed $reviewedThisSession card${if (reviewedThisSession == 1) "" else "s"}. ")
                        }
                        if (nextLearningWaitMinutes != null) {
                            append("Next card in ~$nextLearningWaitMinutes min.")
                        } else {
                            append("Add an HSK deck or search the dictionary to study more.")
                        }
                    }
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    OutlinedButton(onClick = onBackToDecks, shape = RoundedCornerShape(12.dp)) {
                        Text("Back to Decks")
                    }
                }
            }
        } else {
            // Compact quiet mode selector
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
            ) {
                FlashcardStudyMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = studyMode == mode,
                        onClick = { onChangeStudyMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(idx, FlashcardStudyMode.entries.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            activeContentColor = MaterialTheme.colorScheme.onSurface,
                            inactiveContainerColor = Color.Transparent,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(mode.shortLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }

            val example = remember(
                currentCard.hanzi,
                currentCard.contextSentence,
                currentCard.examplePinyin,
                currentCard.exampleTranslation
            ) {
                ExampleSentenceProvider.exampleForCard(currentCard)
            }

            // No-frills, zero-animation card that fills space cleanly so examples fit without scrolling
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .weight(1f)
                    .clickable { if (!isRevealed) isRevealed = true }
                    .testTag("flashcard_surface"),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                if (!isRevealed) {
                    // FRONT FACE — clean, quiet prompt
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp)
                    ) {
                        if (studyMode != FlashcardStudyMode.RECALL) {
                            IconButton(
                                onClick = { onSpeak(currentCard.hanzi) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .testTag("flashcard_front_audio_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = stringResource(R.string.cd_speak_word),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                                        fontSize = when {
                                            currentCard.hanzi.length <= 2 -> 64.sp
                                            currentCard.hanzi.length <= 4 -> 50.sp
                                            else -> 38.sp
                                        },
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    if (showHintPinyin) {
                                        ToneColoredPinyinText(
                                            pinyin = currentCard.pinyin,
                                            style = MaterialTheme.typography.titleLarge,
                                            useToneColors = useToneColors,
                                            isDark = isDark,
                                            fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        TextButton(onClick = { showHintPinyin = true }) {
                                            Text(
                                                "Hint",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (showExampleOnFront && example != null) {
                                        Text(
                                            text = ExampleSentenceProvider.maskWord(example.chinese, currentCard.hanzi),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 12.dp)
                                        )
                                    }
                                }

                                FlashcardStudyMode.RECALL -> {
                                    Text(
                                        text = currentCard.definition,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    if (example != null) {
                                        Text(
                                            text = ExampleSentenceProvider.maskWord(example.chinese, currentCard.hanzi),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )
                                    }
                                    if (showHintPinyin) {
                                        ToneColoredPinyinText(
                                            pinyin = currentCard.pinyin,
                                            style = MaterialTheme.typography.titleMedium,
                                            useToneColors = useToneColors,
                                            isDark = isDark,
                                            fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        TextButton(onClick = { showHintPinyin = true }) {
                                            Text(
                                                "Hint",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                FlashcardStudyMode.LISTENING -> {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .size(80.dp)
                                            .clickable { onSpeak(currentCard.hanzi) }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                                contentDescription = "Replay audio",
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                    }
                                    if (showListeningHanziHint) {
                                        Text(
                                            text = currentCard.hanzi,
                                            fontSize = 36.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    } else {
                                        TextButton(onClick = { showListeningHanziHint = true }) {
                                            Text(
                                                "Peek",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // BACK FACE — instant reveal, Hanzi colored to match Pinyin, example immediately visible without scrolling
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Hanzi + Pinyin in exact matching color(s), speaker inline
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 44.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                ToneColoredHanziText(
                                    hanzi = currentCard.hanzi,
                                    pinyin = currentCard.pinyin,
                                    style = MaterialTheme.typography.displayLarge.copy(
                                        fontSize = when {
                                            currentCard.hanzi.length <= 2 -> 64.sp
                                            currentCard.hanzi.length <= 4 -> 50.sp
                                            else -> 38.sp
                                        },
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    useToneColors = useToneColors,
                                    isDark = isDark,
                                    fallbackColor = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                                ToneColoredPinyinText(
                                    pinyin = currentCard.pinyin,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                                    useToneColors = useToneColors,
                                    isDark = isDark,
                                    fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            IconButton(
                                onClick = { onSpeak(currentCard.hanzi) },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .testTag("flashcard_back_audio_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = stringResource(R.string.cd_speak_word),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Concise English meaning
                        Text(
                            text = currentCard.definition,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Example sentence always visible right below meaning
                        if (example != null) {
                            Spacer(Modifier.height(2.dp))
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
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = example.chinese,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onSpeak(example.chinese) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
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
                                        maxLines = 2
                                    )
                                }
                                if (example.english.isNotBlank()) {
                                    Text(
                                        text = example.english,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (currentCard.personalNote.isNotBlank()) {
                            Text(
                                text = currentCard.personalNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // Bottom Controls
            if (!isRevealed) {
                Button(
                    onClick = { isRevealed = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .height(52.dp)
                        .testTag("reveal_flashcard_button")
                ) {
                    Text("Show Answer", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp),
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
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor.copy(alpha = 0.14f),
            contentColor = containerColor
        ),
        modifier = modifier.height(56.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(subLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
