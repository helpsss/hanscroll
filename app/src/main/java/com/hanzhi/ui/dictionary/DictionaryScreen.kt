package com.hanzhi.ui.dictionary

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hanzhi.R
import com.hanzhi.ai.AiExplainMode
import com.hanzhi.ai.AiExplainState
import com.hanzhi.data.dictionary.DictionaryEntry
import com.hanzhi.data.dictionary.ExampleSentence
import com.hanzhi.data.dictionary.ExampleSentenceProvider
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.ui.components.AddToDeckIconButton
import com.hanzhi.ui.components.AiExplainInlinePanel
import com.hanzhi.ui.components.AppIcons
import com.hanzhi.ui.components.FrequencyBadge
import com.hanzhi.ui.components.HskBadge
import com.hanzhi.ui.components.ToneColoredPinyinText
import com.hanzhi.util.PlecoLauncher

@Composable
fun DictionaryScreen(
    viewModel: DictionaryViewModel,
    focusSearchTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        DictionaryContent(
            viewModel = viewModel,
            showHeader = true,
            inSheetMode = false,
            focusSearchTrigger = focusSearchTrigger,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionaryContent(
    viewModel: DictionaryViewModel,
    showHeader: Boolean = true,
    inSheetMode: Boolean = false,
    focusSearchTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val queryText by viewModel.query.collectAsStateWithLifecycle()
    val isDark = MaterialTheme.colorScheme.background.red < 0.3f
    val listState = rememberLazyListState()
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(focusSearchTrigger) {
        if (focusSearchTrigger > 0) {
            if (uiState.selectedEntry != null) {
                viewModel.closeEntryDetail()
            }
            listState.scrollToItem(0)
            withFrameNanos { }
            runCatching { searchFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    if (inSheetMode && uiState.selectedEntry != null) {
        val entry = uiState.selectedEntry!!
        BackHandler(enabled = uiState.canPopDetailHistory) {
            viewModel.popDetailHistory()
        }
        Column(modifier = modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (uiState.canPopDetailHistory) {
                            viewModel.popDetailHistory()
                        } else {
                            viewModel.closeEntryDetail()
                        }
                    },
                    modifier = Modifier.testTag("in_reader_dict_detail_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
                    )
                }
                Text(
                    text = uiState.parentEntryHanzi?.let { "Back to $it" } ?: "Back to search",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            WordDetailSheetContent(
                entry = entry,
                examples = uiState.selectedExamples,
                charTiles = uiState.selectedCharTiles,
                parentEntryHanzi = null,
                editableDecks = uiState.editableDecks,
                isSaved = uiState.savedHanziSet.contains(entry.hanzi),
                savedDeckId = uiState.savedDeckByHanzi[entry.hanzi],
                isDark = isDark,
                translatingSentence = uiState.translatingSentence,
                translatedSentences = uiState.translatedSentences,
                aiExplainMode = uiState.aiExplainMode,
                aiExplainState = uiState.aiExplainState,
                onSpeak = viewModel::speak,
                onTranslate = viewModel::translateExample,
                onAiExplain = viewModel::explainSelectedEntry,
                onRetryAiExplain = viewModel::retryAiExplain,
                onInspectCharacter = viewModel::inspectCharacterFromDetail,
                onPopHistory = viewModel::popDetailHistory,
                onAddToDeck = { deckId, ex ->
                    viewModel.addEntryToDeck(entry, deckId, ex)
                },
                onRemove = {
                    viewModel.removeEntry(entry)
                }
            )
        }
        return
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(
                top = if (showHeader) 12.dp else 4.dp,
                bottom = 32.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (showHeader) {
                item(key = "dict_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.dictionary_title),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val countLabel = java.text.NumberFormat.getIntegerInstance().format(uiState.totalLexiconSize)
                        Text(
                            text = if (uiState.isDictionaryLoaded && uiState.totalLexiconSize > 0) {
                                "$countLabel entries"
                            } else {
                                "Loading dictionary…"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

                item(key = "dict_feedback") {
                    AnimatedVisibility(visible = uiState.feedbackBanner != null) {
                        uiState.feedbackBanner?.let { msg ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = viewModel::dismissFeedback) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Dismiss",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "dict_search") {
                    OutlinedTextField(
                        value = queryText,
                        onValueChange = viewModel::updateQuery,
                        placeholder = { Text(stringResource(R.string.dictionary_search_hint)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (queryText.isNotEmpty()) {
                                IconButton(onClick = { viewModel.updateQuery("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_search))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .testTag("dictionary_search_input")
                    )
                }

                item(key = "dict_hsk_filters", contentType = "filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = uiState.selectedHsk == null,
                            onClick = { viewModel.selectHsk(null) },
                            label = { Text("All") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("dict_filter_all")
                        )
                        for (level in 1..7) {
                            FilterChip(
                                selected = uiState.selectedHsk == level,
                                onClick = { viewModel.selectHsk(level) },
                                label = { Text(if (level == 7) "HSK 7–9" else "HSK $level") },
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }
                }

                if (uiState.results.isEmpty()) {
                    item(key = "dict_empty", contentType = "empty") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("No matches found", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Search by Hanzi, pinyin, or English.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = uiState.results,
                        key = { it.hanzi },
                        contentType = { "entry" }
                    ) { entry ->
                        DictionaryResultRow(
                            entry = entry,
                            isSaved = uiState.savedHanziSet.contains(entry.hanzi),
                            savedDeckId = uiState.savedDeckByHanzi[entry.hanzi],
                            editableDecks = uiState.editableDecks,
                            isDark = isDark,
                            onTap = viewModel::openEntryDetail,
                            onSpeak = viewModel::speak,
                            onSaveToDeck = { targetEntry, deckId ->
                                viewModel.addEntryToDeck(targetEntry, deckId, null)
                            },
                            onRemoveSaved = viewModel::removeEntry
                        )
                    }
                }
            }
        }

    if (!inSheetMode) {
        uiState.selectedEntry?.let { entry ->
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = {
                    if (uiState.canPopDetailHistory) {
                        viewModel.popDetailHistory()
                    } else {
                        viewModel.closeEntryDetail()
                    }
                },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                BackHandler(enabled = uiState.canPopDetailHistory) {
                    viewModel.popDetailHistory()
                }
                WordDetailSheetContent(
                    entry = entry,
                    examples = uiState.selectedExamples,
                    charTiles = uiState.selectedCharTiles,
                    parentEntryHanzi = uiState.parentEntryHanzi,
                    editableDecks = uiState.editableDecks,
                    isSaved = uiState.savedHanziSet.contains(entry.hanzi),
                    savedDeckId = uiState.savedDeckByHanzi[entry.hanzi],
                    isDark = isDark,
                    translatingSentence = uiState.translatingSentence,
                    translatedSentences = uiState.translatedSentences,
                    aiExplainMode = uiState.aiExplainMode,
                    aiExplainState = uiState.aiExplainState,
                    onSpeak = viewModel::speak,
                    onTranslate = viewModel::translateExample,
                    onAiExplain = viewModel::explainSelectedEntry,
                    onRetryAiExplain = viewModel::retryAiExplain,
                    onInspectCharacter = viewModel::inspectCharacterFromDetail,
                    onPopHistory = viewModel::popDetailHistory,
                    onAddToDeck = { deckId, ex ->
                        viewModel.addEntryToDeck(entry, deckId, ex)
                    },
                    onRemove = {
                        viewModel.removeEntry(entry)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DictionaryResultRow(
    entry: DictionaryEntry,
    isSaved: Boolean,
    savedDeckId: String?,
    editableDecks: List<FlashcardDeckEntity>,
    isDark: Boolean,
    onTap: (DictionaryEntry) -> Unit,
    onSpeak: (String, String?) -> Unit,
    onSaveToDeck: (DictionaryEntry, String) -> Unit,
    onRemoveSaved: (DictionaryEntry) -> Unit
) {
    val snippet = remember(entry.hanzi) {
        ExampleSentenceProvider.quickSnippetFor(entry.hanzi)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onTap(entry) },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val isLongHeadword = entry.hanzi.length > 4
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entry.hanzi,
                        fontSize = if (isLongHeadword) 19.sp else 22.sp,
                        lineHeight = if (isLongHeadword) 26.sp else 28.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    ToneColoredPinyinText(
                        pinyin = entry.pinyin,
                        style = if (isLongHeadword) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                        useToneColors = true,
                        isDark = isDark,
                        fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                    if (entry.hskLevel in 1..7) {
                        HskBadge(level = entry.hskLevel, compact = true)
                    } else if (entry.frequencyTier in 1..3) {
                        FrequencyBadge(tier = entry.frequencyTier, compact = true)
                    }
                }
                Text(
                    text = entry.definition,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (snippet != null) {
                    Text(
                        text = snippet.chinese,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(onClick = { onSpeak(entry.hanzi, entry.pinyin) }) {
                Icon(
                    imageVector = AppIcons.VolumeUp,
                    contentDescription = stringResource(R.string.cd_speak_word),
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            AddToDeckIconButton(
                isSaved = isSaved,
                savedDeckId = savedDeckId,
                decks = editableDecks,
                onSelectDeck = { deckId -> onSaveToDeck(entry, deckId) },
                onRemove = { onRemoveSaved(entry) },
                buttonTestTag = "dict_row_save_${entry.hanzi}"
            )
        }
    }
}

@Composable
private fun WordDetailSheetContent(
    entry: DictionaryEntry,
    examples: List<ExampleSentence>,
    charTiles: List<DictionaryCharacterTile>,
    parentEntryHanzi: String?,
    editableDecks: List<FlashcardDeckEntity>,
    isSaved: Boolean,
    savedDeckId: String?,
    isDark: Boolean,
    translatingSentence: String?,
    translatedSentences: Map<String, String>,
    aiExplainMode: AiExplainMode?,
    aiExplainState: AiExplainState,
    onSpeak: (String, String?) -> Unit,
    onTranslate: (String) -> Unit,
    onAiExplain: (AiExplainMode) -> Unit,
    onRetryAiExplain: () -> Unit,
    onInspectCharacter: (String) -> Unit,
    onPopHistory: () -> Unit,
    onAddToDeck: (String, ExampleSentence?) -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    var selectedDeckId by remember(entry.hanzi, savedDeckId, editableDecks) {
        mutableStateOf(
            savedDeckId?.takeIf { DeckIds.isEditableDeckId(it) }
                ?: editableDecks.firstOrNull { it.id == DeckIds.SAVED }?.id
                ?: editableDecks.firstOrNull()?.id
                ?: DeckIds.SAVED
        )
    }
    val primaryExample = examples.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!parentEntryHanzi.isNullOrBlank()) {
            FilterChip(
                selected = false,
                onClick = onPopHistory,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to $parentEntryHanzi",
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("Back to $parentEntryHanzi") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("dict_detail_back_to_parent")
            )
        }
        val headwordFontSize = when {
            entry.hanzi.length <= 4 -> 38.sp
            entry.hanzi.length <= 7 -> 30.sp
            else -> 26.sp
        }
        val headwordLineHeight = when {
            entry.hanzi.length <= 4 -> 48.sp
            entry.hanzi.length <= 7 -> 40.sp
            else -> 36.sp
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = entry.hanzi,
                fontSize = headwordFontSize,
                lineHeight = headwordLineHeight,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            )
            ToneColoredPinyinText(
                pinyin = entry.pinyin,
                style = MaterialTheme.typography.titleLarge,
                useToneColors = true,
                isDark = isDark,
                fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { onSpeak(entry.hanzi, entry.pinyin) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("dict_detail_speak_button")
                ) {
                    Icon(
                        imageVector = AppIcons.VolumeUp,
                        contentDescription = stringResource(R.string.cd_speak_word),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Listen", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { PlecoLauncher.openDefinition(context, entry.hanzi, entry.pinyin) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("dict_detail_pleco_button")
                ) {
                    Text("Pleco", maxLines = 1)
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = AppIcons.OpenInNew,
                        contentDescription = "Open in Pleco",
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                if (entry.hskLevel in 1..7) {
                    HskBadge(level = entry.hskLevel)
                } else if (entry.frequencyTier in 1..3) {
                    FrequencyBadge(tier = entry.frequencyTier)
                }
            }
        }

        Text(
            text = entry.definition,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        if (charTiles.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Characters · Tap to inspect",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = charTiles.mapIndexed { idx, tile -> idx to tile },
                        key = { (idx, tile) -> "${idx}_${tile.char}" }
                    ) { (_, tile) ->
                        Surface(
                            onClick = { onInspectCharacter(tile.char) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .widthIn(min = 78.dp, max = 120.dp)
                                .testTag("dict_char_tile_${tile.char}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = tile.char,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                ToneColoredPinyinText(
                                    pinyin = tile.pinyin,
                                    style = MaterialTheme.typography.labelMedium,
                                    useToneColors = true,
                                    isDark = isDark,
                                    fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    text = tile.shortGloss,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        AiExplainInlinePanel(
            activeMode = aiExplainMode,
            state = aiExplainState,
            onSelectMode = onAiExplain,
            onRetry = onRetryAiExplain
        )

        if (examples.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text("Example Sentences", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

            examples.forEach { ex ->
                val translated = ex.english.ifBlank { translatedSentences[ex.chinese].orEmpty() }
                val isTranslating = translatingSentence == ex.chinese
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                            Text(ex.sourceLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Row {
                                if (translated.isBlank()) {
                                    TextButton(
                                        onClick = { onTranslate(ex.chinese) },
                                        enabled = !isTranslating
                                    ) {
                                        if (isTranslating) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(AppIcons.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Translate")
                                        }
                                    }
                                }
                                IconButton(onClick = { onSpeak(ex.chinese, null) }) {
                                    Icon(
                                        AppIcons.VolumeUp,
                                        contentDescription = "Speak example sentence",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Text(ex.chinese, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        if (ex.pinyin.isNotBlank()) {
                            ToneColoredPinyinText(
                                pinyin = ex.pinyin,
                                style = MaterialTheme.typography.bodySmall,
                                useToneColors = true,
                                isDark = isDark,
                                fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4
                            )
                        }
                        if (translated.isNotBlank()) {
                            Text(translated, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text("Add to Flashcard Deck", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(editableDecks, key = { it.id }) { d ->
                FilterChip(
                    selected = selectedDeckId == d.id,
                    onClick = { selectedDeckId = d.id },
                    label = { Text(d.name) },
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { onAddToDeck(selectedDeckId, primaryExample) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("dict_detail_add_flashcard_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isSaved) "Update Flashcard" else "Add to Flashcards")
            }
            if (isSaved) {
                OutlinedButton(
                    onClick = onRemove,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Remove")
                }
            }
        }
    }
}
