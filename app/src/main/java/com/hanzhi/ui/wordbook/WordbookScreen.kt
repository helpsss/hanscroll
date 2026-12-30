package com.hanzhi.ui.wordbook

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hanzhi.R
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.DeckCardOrder
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.srs.FsrsScheduler
import com.hanzhi.ui.components.AppIcons
import com.hanzhi.ui.components.HskBadge
import com.hanzhi.ui.components.ToneColoredPinyinText
import com.hanzhi.ui.theme.Hsk1Color
import com.hanzhi.ui.theme.Hsk3Color
import com.hanzhi.ui.theme.Hsk6Color
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun WordbookScreen(
    viewModel: WordbookViewModel,
    isScreenVisible: Boolean = true,
    onOpenDictionary: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.red < 0.3f

    val tabPagerState = rememberPagerState(
        initialPage = uiState.activeTab.ordinal
    ) { WordbookTab.entries.size }
    val scope = rememberCoroutineScope()
    val smoothSpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 1100f
        )
    }
    val innerFlingBehavior = PagerDefaults.flingBehavior(
        state = tabPagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapAnimationSpec = smoothSpring,
        snapPositionalThreshold = 0.25f
    )

    val selectTab: (WordbookTab) -> Unit = remember(viewModel, scope, tabPagerState, smoothSpring) {
        { tab ->
            viewModel.selectTab(tab)
            scope.launch {
                tabPagerState.animateScrollToPage(tab.ordinal, animationSpec = smoothSpring)
            }
        }
    }

    LaunchedEffect(tabPagerState) {
        snapshotFlow { tabPagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                viewModel.selectTab(WordbookTab.entries[settled])
            }
    }

    LaunchedEffect(uiState.activeTab) {
        val target = uiState.activeTab.ordinal
        if (tabPagerState.currentPage != target && !tabPagerState.isScrollInProgress) {
            tabPagerState.animateScrollToPage(target, animationSpec = smoothSpring)
        }
    }

    var showAddDialog by remember { mutableStateOf(false) }
    var showCreateDeckDialog by remember { mutableStateOf(false) }
    var optionsDeckId by remember { mutableStateOf<String?>(null) }
    var editingCard by remember { mutableStateOf<SavedWordEntity?>(null) }
    var statsCard by remember { mutableStateOf<SavedWordEntity?>(null) }

    LaunchedEffect(uiState.statusBanner) {
        if (uiState.statusBanner != null) {
            delay(2800L)
            viewModel.dismissBanner()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            WordbookAddCardFab(
                tabPagerState = tabPagerState,
                onClick = { showAddDialog = true }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Flashcards",
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${uiState.allWords.size} cards · ${uiState.studyQueue.size} queued",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                val exportIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Hánzhì (涵帙) Anki Export")
                                    putExtra(Intent.EXTRA_TEXT, viewModel.exportText())
                                }
                                context.startActivity(Intent.createChooser(exportIntent, "Export Anki TSV"))
                            },
                            modifier = Modifier.testTag("export_wordbook_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "Export flashcards to Anki TSV",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }

                    WordbookTabSwitcher(
                        tabPagerState = tabPagerState,
                        queuedCount = uiState.studyQueue.size,
                        onSelectTab = selectTab
                    )
                }

                HorizontalPager(
                    state = tabPagerState,
                    beyondViewportPageCount = WordbookTab.entries.size - 1,
                    flingBehavior = innerFlingBehavior,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("wordbook_tab_pager")
                ) { pageIndex ->
                    when (WordbookTab.entries[pageIndex]) {
                        WordbookTab.DECKS -> {
                            WordbookDecksView(
                                uiState = uiState,
                                onStudyDeck = { deckId ->
                                    viewModel.studyDeck(deckId)
                                    scope.launch {
                                        tabPagerState.animateScrollToPage(
                                            WordbookTab.REVIEW.ordinal,
                                            animationSpec = smoothSpring
                                        )
                                    }
                                },
                                onAddHskDeck = viewModel::addHskDeck,
                                onRemoveHskDeck = { level -> viewModel.removeHskDeck(level, deleteAllCards = false) },
                                onAddRadicalsDeck = viewModel::addRadicalsDeck,
                                onRemoveRadicalsDeck = { viewModel.removeRadicalsDeck(deleteAllCards = false) },
                                onDeleteCustomDeck = viewModel::deleteCustomDeck,
                                onCreateDeckClick = { showCreateDeckDialog = true },
                                onOpenDeckOptions = { deckId -> optionsDeckId = deckId ?: DeckIds.ALL },
                                onOpenDictionary = onOpenDictionary,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        WordbookTab.REVIEW -> {
                            val isReviewVisible by remember(isScreenVisible, tabPagerState) {
                                derivedStateOf {
                                    isScreenVisible &&
                                        tabPagerState.currentPage == WordbookTab.REVIEW.ordinal &&
                                        !tabPagerState.isScrollInProgress
                                }
                            }
                            FlashcardReviewView(
                                deckName = uiState.activeDeckName,
                                dueWords = uiState.studyQueue,
                                queueNewCount = uiState.queueNewCount,
                                queueLearnCount = uiState.queueLearnCount,
                                queueReviewCount = uiState.queueReviewCount,
                                nextLearningWaitMinutes = uiState.nextLearningWaitMinutes,
                                previews = uiState.currentCardPreviews,
                                reviewedThisSession = uiState.reviewedThisSession,
                                canUndo = uiState.canUndo,
                                isGrading = uiState.isGrading,
                                isReviewVisible = isReviewVisible,
                                autoPlayMode = uiState.settings.flashcardAutoPlayMode,
                                hideHanziBeforeReveal = uiState.settings.flashcardAutoPlayMode == com.hanzhi.data.local.FlashcardAutoPlayMode.BEFORE_REVEAL &&
                                    uiState.settings.flashcardHideHanziBeforeReveal,
                                useToneColors = uiState.settings.toneColorPinyin,
                                onSpeak = viewModel::speak,
                                onGrade = viewModel::gradeCardFsrs,
                                onUndo = viewModel::undoLastReview,
                                onOpenOptions = { optionsDeckId = uiState.activeDeckId },
                                onEditCard = { editingCard = it },
                                onInspectStats = { statsCard = it },
                                onBuryCard = { viewModel.buryCard(it.hanzi) },
                                onSuspendCard = viewModel::toggleSuspendCard,
                                onResetCard = { viewModel.resetCard(it.hanzi) },
                                onDeleteCard = { viewModel.deleteWord(it.hanzi) },
                                onBackToDecks = { selectTab(WordbookTab.DECKS) },
                                onPinCard = viewModel::pinActiveCard,
                                onEnsureExampleTranslation = viewModel::ensureExampleTranslationForCard,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        WordbookTab.LIST -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .widthIn(max = 760.dp),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    item(key = "word_search") {
                                        OutlinedTextField(
                                            value = uiState.searchQuery,
                                            onValueChange = viewModel::updateSearchQuery,
                                            placeholder = { Text("Search cards, pinyin, examples…") },
                                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                            trailingIcon = {
                                                if (uiState.searchQuery.isNotEmpty()) {
                                                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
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
                                                .testTag("wordbook_search_input")
                                        )
                                    }

                                    item(key = "word_filters") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            WordFilter.entries.forEach { filter ->
                                                FilterChip(
                                                    selected = uiState.filter == filter,
                                                    onClick = { viewModel.selectFilter(filter) },
                                                    label = { Text(filter.label) },
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (uiState.decks.size > 1) {
                                        item(key = "deck_filters") {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                FilterChip(
                                                    selected = uiState.browseDeckId == DeckIds.ALL,
                                                    onClick = { viewModel.selectBrowseDeck(DeckIds.ALL) },
                                                    label = { Text("All decks") },
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                                uiState.decks.forEach { ds ->
                                                    FilterChip(
                                                        selected = uiState.browseDeckId == ds.deck.id,
                                                        onClick = { viewModel.selectBrowseDeck(ds.deck.id) },
                                                        label = { Text(ds.deck.name) },
                                                        shape = RoundedCornerShape(12.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (uiState.filteredWords.isEmpty()) {
                                        item(key = "empty_words") {
                                            Surface(
                                                shape = RoundedCornerShape(18.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(24.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text("No matching cards", style = MaterialTheme.typography.titleMedium)
                                                }
                                            }
                                        }
                                    } else {
                                        items(uiState.filteredWords, key = { it.hanzi }) { word ->
                                            SavedWordCard(
                                                word = word,
                                                isDark = isDark,
                                                useToneColors = uiState.settings.toneColorPinyin,
                                                onTap = { statsCard = word },
                                                onEdit = { editingCard = word },
                                                onToggleSuspend = { viewModel.toggleSuspendCard(word) },
                                                onSpeak = { viewModel.speak(word.hanzi, word.pinyin) },
                                                onDelete = { viewModel.deleteWord(word.hanzi) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = uiState.statusBanner != null,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp, start = 20.dp, end = 20.dp)
            ) {
                uiState.statusBanner?.let { banner ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .widthIn(max = 420.dp)
                            .testTag("wordbook_status_toast")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            IconButton(onClick = viewModel::dismissBanner) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Dismiss message",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.inverseOnSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomWordDialog(
            decks = uiState.decks.map { it.deck },
            onAutoFill = viewModel::autoFillFromHanzi,
            onDismiss = { showAddDialog = false },
            onAdd = { hanzi, pinyin, def, hsk, example, examplePy, exampleEn, note, deckId ->
                viewModel.addCustomWord(hanzi, pinyin, def, hsk, example, examplePy, exampleEn, note, deckId)
                showAddDialog = false
            }
        )
    }

    if (showCreateDeckDialog) {
        CreateDeckDialog(
            onDismiss = { showCreateDeckDialog = false },
            onCreate = { name, desc ->
                viewModel.createCustomDeck(name, desc)
                showCreateDeckDialog = false
            }
        )
    }

    optionsDeckId?.let { targetDeckId ->
        val deckObj = uiState.decks.firstOrNull { it.deck.id == targetDeckId }?.deck
        val defaultOrder = deckObj?.resolvedCardOrder
            ?: uiState.decks.firstOrNull { it.deck.includeInOverallReview }?.deck?.resolvedCardOrder
            ?: DeckCardOrder.SEQUENTIAL
        DeckOptionsDialog(
            activeDeckId = targetDeckId,
            activeDeckName = deckObj?.name ?: "Study All",
            settings = uiState.settings,
            currentDeck = deckObj,
            defaultCardOrder = defaultOrder,
            onDismiss = { optionsDeckId = null },
            onSave = { newPerDay, maxReviews, retention, autoAudioMode, hideHanzi, includeInAll, cardOrder, reshuffleNow, learningSteps, relearningSteps, maxIntervalDays, enableFuzz, leechThreshold ->
                viewModel.updateDeckAndFsrsOptions(
                    deckId = targetDeckId,
                    newPerDay = newPerDay,
                    maxReviews = maxReviews,
                    desiredRetention = retention,
                    autoPlayMode = autoAudioMode,
                    hideHanziBeforeReveal = hideHanzi,
                    includeInOverallReview = includeInAll,
                    cardOrder = cardOrder,
                    reshuffleNow = reshuffleNow,
                    learningStepsMinutes = learningSteps,
                    relearningStepsMinutes = relearningSteps,
                    maxIntervalDays = maxIntervalDays,
                    enableFuzz = enableFuzz,
                    leechThreshold = leechThreshold
                )
                optionsDeckId = null
            }
        )
    }

    editingCard?.let { card ->
        CardEditorDialog(
            card = card,
            decks = uiState.decks.map { it.deck },
            onAutoFill = viewModel::autoFillFromHanzi,
            onDismiss = { editingCard = null },
            onSave = { pinyin, def, ex, exPy, exEn, note, deckId ->
                viewModel.updateCard(card.hanzi, pinyin, def, ex, exPy, exEn, note, deckId)
                editingCard = null
            }
        )
    }

    statsCard?.let { card ->
        CardStatsDialog(
            card = card,
            onDismiss = { statsCard = null }
        )
    }
}

@Composable
private fun WordbookTabSwitcher(
    tabPagerState: PagerState,
    queuedCount: Int,
    onSelectTab: (WordbookTab) -> Unit
) {
    val currentPage by remember(tabPagerState) {
        derivedStateOf { tabPagerState.currentPage }
    }
    val currentTab = WordbookTab.entries[currentPage]
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        WordbookTab.entries.forEachIndexed { idx, tab ->
            SegmentedButton(
                selected = currentTab == tab,
                onClick = { onSelectTab(tab) },
                icon = {},
                shape = SegmentedButtonDefaults.itemShape(index = idx, count = WordbookTab.entries.size),
                modifier = Modifier.testTag("wordbook_tab_${tab.name.lowercase()}")
            ) {
                val label = if (tab == WordbookTab.REVIEW && queuedCount > 0) {
                    "${tab.label} ($queuedCount)"
                } else {
                    tab.label
                }
                Text(label, maxLines = 1)
            }
        }
    }
}

@Composable
private fun WordbookAddCardFab(
    tabPagerState: PagerState,
    onClick: () -> Unit
) {
    val showFab by remember(tabPagerState) {
        derivedStateOf { tabPagerState.currentPage == WordbookTab.LIST.ordinal }
    }
    if (showFab) {
        FloatingActionButton(
            onClick = onClick,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.testTag("add_word_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_add_word))
        }
    }
}

@Composable
private fun SavedWordCard(
    word: SavedWordEntity,
    isDark: Boolean,
    useToneColors: Boolean,
    onTap: () -> Unit,
    onEdit: () -> Unit,
    onToggleSuspend: () -> Unit,
    onSpeak: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap),
        shape = RoundedCornerShape(16.dp),
        color = if (word.suspended) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = word.hanzi,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        ToneColoredPinyinText(
                            pinyin = word.pinyin,
                            style = MaterialTheme.typography.titleSmall,
                            useToneColors = useToneColors,
                            isDark = isDark,
                            fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        if (word.hskLevel in 1..7) {
                            HskBadge(level = word.hskLevel, compact = true)
                        }
                    }
                    Text(
                        text = word.definition,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onSpeak) {
                    Icon(
                        imageVector = AppIcons.VolumeUp,
                        contentDescription = stringResource(R.string.cd_speak_word),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit card",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onToggleSuspend) {
                    Icon(
                        imageVector = if (word.suspended) AppIcons.PlayCircleOutline else AppIcons.PauseCircleOutline,
                        contentDescription = if (word.suspended) "Unsuspend card" else "Suspend card",
                        tint = if (word.suspended) Hsk1Color else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = AppIcons.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_item),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (word.contextSentence.isNotBlank()) {
                Text(
                    text = word.contextSentence,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val statusLabel = when {
                word.suspended -> "Suspended"
                word.cardState == CardState.NEW && word.repetitions == 0 -> "New"
                word.cardState == CardState.LEARNING || word.cardState == CardState.RELEARNING -> "Learning"
                word.isMature -> "Mature · ${FsrsScheduler.formatDays(word.fsrsScheduledDays)}"
                else -> "Review · ${FsrsScheduler.formatDays(word.fsrsScheduledDays)}"
            }
            val statusColor = when {
                word.suspended -> MaterialTheme.colorScheme.onSurfaceVariant
                word.cardState == CardState.NEW && word.repetitions == 0 -> Hsk3Color
                word.cardState == CardState.LEARNING || word.cardState == CardState.RELEARNING -> Hsk6Color
                else -> Hsk1Color
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(statusLabel, style = MaterialTheme.typography.labelSmall, color = statusColor)
                if (word.fsrsStability > 0.0) {
                    Text(
                        "S ${String.format("%.1f", word.fsrsStability)}d · D ${String.format("%.1f", word.fsrsDifficulty)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
                if (word.lapses > 0) {
                    Text(
                        "${word.lapses} lapse${if (word.lapses == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Hsk6Color.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}
