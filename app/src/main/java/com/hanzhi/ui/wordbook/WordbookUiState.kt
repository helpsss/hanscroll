package com.hanzhi.ui.wordbook

import androidx.compose.runtime.Immutable
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.ReaderSettings
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.srs.FsrsRating
import com.hanzhi.data.srs.FsrsSchedule

@Immutable
data class CardAutoFillResult(
    val pinyin: String,
    val definition: String,
    val hskLevel: Int,
    val exampleChinese: String,
    val examplePinyin: String,
    val exampleTranslation: String,
    val statusNote: String
)

enum class WordbookTab(val label: String) {
    DECKS("Decks"),
    REVIEW("Study"),
    LIST("Cards")
}

enum class WordFilter(val label: String) {
    ALL("All"),
    DUE("Due"),
    NEW("New"),
    LEARNING("Learning"),
    MATURE("Mature"),
    SUSPENDED("Suspended")
}

@Immutable
data class DeckSummary(
    val deck: FlashcardDeckEntity,
    val totalCount: Int,
    val newCount: Int,
    val learningCount: Int,
    val dueReviewCount: Int,
    val masteredCount: Int,
    val studiedNewToday: Int,
    val studiedReviewToday: Int
) {
    val newDueToday: Int
        get() = (deck.newCardsPerDay - studiedNewToday).coerceAtLeast(0).coerceAtMost(newCount)
    val reviewDueToday: Int
        get() = (deck.maxReviewsPerDay - studiedReviewToday).coerceAtLeast(0).coerceAtMost(dueReviewCount)
    val totalDueNow: Int
        get() = learningCount + reviewDueToday + newDueToday
}

@Immutable
data class HskPackStatus(
    val level: Int,
    val availableCount: Int,
    val isInstalled: Boolean,
    val addedCount: Int,
    val dueCount: Int,
    val masteredCount: Int
)

@Immutable
data class RadicalsPackStatus(
    val availableCount: Int = 214,
    val isInstalled: Boolean = false,
    val addedCount: Int = 0,
    val dueCount: Int = 0,
    val masteredCount: Int = 0
)

@Immutable
data class StudyStatsSummary(
    val reviewedToday: Int = 0,
    val retentionPercent: Int = 0,
    val totalReviews30d: Int = 0,
    val forecast7Days: List<Int> = List(7) { 0 },
    val forecastLabels: List<String> = List(7) { "" }
)

@Immutable
data class WordbookUiState(
    val activeTab: WordbookTab = WordbookTab.DECKS,
    val activeDeckId: String = DeckIds.ALL,
    val activeDeckName: String = "All Decks",
    val browseDeckId: String = DeckIds.ALL,
    val filter: WordFilter = WordFilter.ALL,
    val searchQuery: String = "",
    val decks: List<DeckSummary> = emptyList(),
    val hskPacks: List<HskPackStatus> = emptyList(),
    val radicalsPack: RadicalsPackStatus = RadicalsPackStatus(),
    val allWords: List<SavedWordEntity> = emptyList(),
    val filteredWords: List<SavedWordEntity> = emptyList(),
    val studyQueue: List<SavedWordEntity> = emptyList(),
    val nextLearningWaitMinutes: Int? = null,
    val queueNewCount: Int = 0,
    val queueLearnCount: Int = 0,
    val queueReviewCount: Int = 0,
    val studyAllNewDue: Int = 0,
    val studyAllLearnDue: Int = 0,
    val studyAllReviewDue: Int = 0,
    val currentCardPreviews: Map<FsrsRating, FsrsSchedule> = emptyMap(),
    val canUndo: Boolean = false,
    val isGrading: Boolean = false,
    val reviewedThisSession: Int = 0,
    val stats: StudyStatsSummary = StudyStatsSummary(),
    val settings: ReaderSettings = ReaderSettings(),
    val isImportingHskLevel: Int? = null,
    val isImportingRadicals: Boolean = false,
    val statusBanner: String? = null
)
