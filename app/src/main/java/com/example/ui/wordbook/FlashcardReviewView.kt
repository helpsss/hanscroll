package com.example.ui.wordbook

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.example.data.local.SavedWordEntity
import com.example.data.repository.ReviewGrade
import com.example.ui.components.HskBadge
import com.example.ui.components.ToneColoredPinyinText
import com.example.ui.theme.Hsk1Color
import com.example.ui.theme.Hsk3Color
import com.example.ui.theme.Hsk4Color
import com.example.ui.theme.Hsk6Color

@Composable
fun FlashcardReviewView(
    dueWords: List<SavedWordEntity>,
    reviewedThisSession: Int,
    onSpeak: (String) -> Unit,
    onGrade: (SavedWordEntity, ReviewGrade) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.red < 0.3f
    val currentCard = dueWords.firstOrNull()
    var isFlipped by remember(currentCard?.hanzi) { mutableStateOf(false) }
    var showHintPinyin by remember(currentCard?.hanzi) { mutableStateOf(false) }

    val rotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "card_flip"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (currentCard == null) {
            Spacer(Modifier.height(48.dp))
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "All caught up",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = if (reviewedThisSession > 0) {
                            "You reviewed $reviewedThisSession card${if (reviewedThisSession == 1) "" else "s"} this session."
                        } else {
                            "No flashcards are due right now. Tap words while reading to add more!"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            // Due counter pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${dueWords.size} due now",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "$reviewedThisSession reviewed today",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Flip Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .height(340.dp)
                    .graphicsLayer {
                        rotationY = rotation
                        cameraDistance = 12f * density
                    }
                    .clickable { isFlipped = !isFlipped }
                    .testTag("flashcard_surface"),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = androidx.compose.foundation.BorderStroke(1.2.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 4.dp
            ) {
                if (rotation <= 90f) {
                    // FRONT FACE
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (currentCard.hskLevel in 1..6) {
                                HskBadge(level = currentCard.hskLevel)
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }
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

                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = currentCard.hanzi,
                                fontSize = 56.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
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
                                text = "Tap card to reveal answer",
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
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = currentCard.hanzi,
                                fontSize = 36.sp,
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
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text(
                            text = currentCard.definition,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (currentCard.contextSentence.isNotBlank()) {
                                Text(
                                    text = currentCard.contextSentence,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                            if (currentCard.personalNote.isNotBlank()) {
                                Text(
                                    text = "Note: ${currentCard.personalNote}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            // Grade Buttons
            if (!isFlipped) {
                Button(
                    onClick = { isFlipped = true },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 480.dp)
                        .height(52.dp)
                        .testTag("reveal_flashcard_button")
                ) {
                    Text("Reveal Definition", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 480.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GradeButton(
                        label = "Again",
                        subLabel = "2m",
                        containerColor = Hsk6Color,
                        onClick = { onGrade(currentCard, ReviewGrade.AGAIN) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("grade_again_button")
                    )
                    GradeButton(
                        label = "Hard",
                        subLabel = "1d",
                        containerColor = Hsk4Color,
                        onClick = { onGrade(currentCard, ReviewGrade.HARD) },
                        modifier = Modifier.weight(1f)
                    )
                    GradeButton(
                        label = "Good",
                        subLabel = if (currentCard.repetitions == 0) "1d" else "${(currentCard.intervalDays * currentCard.easeFactor).toInt().coerceAtLeast(2)}d",
                        containerColor = Hsk3Color,
                        onClick = { onGrade(currentCard, ReviewGrade.GOOD) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("grade_good_button")
                    )
                    GradeButton(
                        label = "Easy",
                        subLabel = if (currentCard.repetitions == 0) "4d" else "${(currentCard.intervalDays * currentCard.easeFactor * 1.3f).toInt().coerceAtLeast(4)}d",
                        containerColor = Hsk1Color,
                        onClick = { onGrade(currentCard, ReviewGrade.EASY) },
                        modifier = Modifier.weight(1f)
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
        modifier = modifier.height(58.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(subLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
