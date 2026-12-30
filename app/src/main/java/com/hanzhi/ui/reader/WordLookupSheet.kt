package com.hanzhi.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hanzhi.R
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.ui.components.AppIcons
import com.hanzhi.ui.components.DeckPickerPopup
import com.hanzhi.ui.components.FrequencyBadge
import com.hanzhi.ui.components.HskBadge
import com.hanzhi.ui.components.ToneColoredPinyinText
import com.hanzhi.util.PlecoLauncher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordLookupSheet(
    word: SelectedWordDetail,
    useToneColors: Boolean,
    editableDecks: List<FlashcardDeckEntity>,
    onSpeak: () -> Unit,
    onSaveToDeck: (deckId: String) -> Unit,
    onRemoveSaved: () -> Unit,
    onSaveNote: (hanzi: String, note: String, definition: String, pinyin: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showNoteEditor by remember(word.hanzi) { mutableStateOf(false) }
    var showDeckPicker by remember(word.hanzi) { mutableStateOf(false) }
    var noteDraft by remember(word.hanzi, word.personalNote) { mutableStateOf(word.personalNote) }
    var defDraft by remember(word.hanzi, word.definition) { mutableStateOf(word.definition) }
    var pinyinDraft by remember(word.hanzi, word.pinyin) { mutableStateOf(word.pinyin) }
    val isDark = MaterialTheme.colorScheme.background.red < 0.3f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val lookupFontSize = when {
                word.hanzi.length <= 4 -> 36.sp
                word.hanzi.length <= 7 -> 28.sp
                else -> 24.sp
            }
            val lookupLineHeight = when {
                word.hanzi.length <= 4 -> 46.sp
                word.hanzi.length <= 7 -> 38.sp
                else -> 34.sp
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = word.hanzi,
                        fontSize = lookupFontSize,
                        lineHeight = lookupLineHeight,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    ToneColoredPinyinText(
                        pinyin = word.pinyin,
                        style = MaterialTheme.typography.titleLarge,
                        useToneColors = useToneColors,
                        isDark = isDark,
                        fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4
                    )
                    if (word.hskLevel in 1..7) {
                        HskBadge(level = word.hskLevel)
                    } else if (word.frequencyTier in 1..3) {
                        FrequencyBadge(tier = word.frequencyTier)
                    }
                }

                IconButton(
                    onClick = onSpeak,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .testTag("lookup_speak_button")
                ) {
                    Icon(
                        imageVector = AppIcons.VolumeUp,
                        contentDescription = stringResource(R.string.cd_speak_word),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = word.definition,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(14.dp)
                )
            }

            if (word.contextSentence.isNotBlank()) {
                val primaryColor = MaterialTheme.colorScheme.primary
                val annotated = remember(word.contextSentence, word.hanzi, primaryColor) {
                    buildAnnotatedString {
                        val idx = word.contextSentence.indexOf(word.hanzi)
                        if (idx >= 0) {
                            append(word.contextSentence.substring(0, idx))
                            withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold)) {
                                append(word.hanzi)
                            }
                            append(word.contextSentence.substring(idx + word.hanzi.length))
                        } else {
                            append(word.contextSentence)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "IN CONTEXT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = annotated,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.88f)
                    )
                }
            }

            if (word.personalNote.isNotBlank() && !showNoteEditor) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Note: ${word.personalNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (showNoteEditor) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pinyinDraft,
                        onValueChange = { pinyinDraft = it },
                        label = { Text("Pinyin") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = defDraft,
                        onValueChange = { defDraft = it },
                        label = { Text("Definition") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        label = { Text("Personal note or mnemonic") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onSaveNote(word.hanzi, noteDraft, defDraft, pinyinDraft)
                            showNoteEditor = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Save Entry & Note")
                    }
                }
            }

            OutlinedButton(
                onClick = { PlecoLauncher.openDefinition(context, word.hanzi, word.pinyin) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("lookup_pleco_button")
            ) {
                Icon(AppIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open in Pleco Dictionary")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showNoteEditor = !showNoteEditor },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("lookup_edit_note_button")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (showNoteEditor) "Cancel" else "Edit / Note")
                }

                Box(modifier = Modifier.weight(1.2f)) {
                    Button(
                        onClick = { showDeckPicker = !showDeckPicker },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (word.isSaved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            contentColor = if (word.isSaved) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("lookup_save_word_button")
                    ) {
                        Icon(
                            imageVector = if (word.isSaved) Icons.Filled.Check else Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (word.isSaved) "Saved" else "Add to Deck")
                    }

                    if (showDeckPicker) {
                        DeckPickerPopup(
                            isSaved = word.isSaved,
                            savedDeckId = word.savedDeckId,
                            decks = editableDecks,
                            onSelectDeck = { deckId ->
                                showDeckPicker = false
                                onSaveToDeck(deckId)
                            },
                            onRemove = {
                                showDeckPicker = false
                                onRemoveSaved()
                            },
                            onDismiss = { showDeckPicker = false }
                        )
                    }
                }
            }
        }
    }
}
