package com.hanzhi.ui.reader

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import com.hanzhi.ai.AiExplainRequest
import com.hanzhi.ai.AiExplainState
import com.hanzhi.audio.TtsState
import com.hanzhi.data.dictionary.DiscourseClause
import com.hanzhi.data.local.ArticleEntity
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.GroupedChapterItem
import com.hanzhi.data.local.ReaderSettings
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.local.SeriesChapterEntity
import com.hanzhi.data.remote.SeriesDownloadProgress

@Immutable
data class CharacterBreakdownItem(
    val char: String,
    val pinyin: String,
    val shortGloss: String,
    val fullDefinition: String,
    val hskLevel: Int,
    val frequencyTier: Int = 0
)

@Immutable
data class SelectedWordDetail(
    val hanzi: String,
    val pinyin: String,
    val definition: String,
    val hskLevel: Int,
    val frequencyTier: Int = 0,
    val contextSentence: String,
    val isSaved: Boolean,
    val savedDeckId: String? = null,
    val personalNote: String,
    val sentenceIndex: Int = -1,
    val anchorRect: Rect? = null,
    val isLookingUpDefinition: Boolean = false,
    val isLiveTranslation: Boolean = false,
    val isDetectedName: Boolean = false,
    val isCustomName: Boolean = false,
    val characterBreakdown: List<CharacterBreakdownItem> = emptyList(),
    val parentWord: SelectedWordDetail? = null
)

@Immutable
data class SelectedSentenceDetail(
    val sentenceIndex: Int,
    val fullSentenceText: String,
    val clauses: List<DiscourseClause> = emptyList(),
    val activeClauseIndex: Int = 0,
    val isExpandedFullSentence: Boolean = false,
    val translatedText: String? = null,
    val isTranslating: Boolean = false,
    val errorMessage: String? = null,
    val anchorRect: Rect? = null
) {
    val isMultiClause: Boolean get() = clauses.size > 1

    val activeClause: DiscourseClause?
        get() = clauses.getOrNull(activeClauseIndex.coerceIn(0, (clauses.size - 1).coerceAtLeast(0)))

    val chineseText: String
        get() = if (isExpandedFullSentence || !isMultiClause) {
            fullSentenceText
        } else {
            activeClause?.text ?: fullSentenceText
        }

    val highlightStartOffset: Int
        get() = if (isExpandedFullSentence || !isMultiClause) 0 else (activeClause?.startOffset ?: 0)

    val highlightEndOffset: Int
        get() = if (isExpandedFullSentence || !isMultiClause) 0 else (activeClause?.endOffset ?: 0)
}

@Immutable
data class ReaderNoticeEvent(
    val message: String,
    val browserFallbackUrl: String? = null
)

@Immutable
data class ReaderUiState(
    val article: ArticleEntity? = null,
    val currentChapterNumberLabel: String = "",
    val titleParagraph: PreparedParagraph? = null,
    val bookTitleParagraph: PreparedParagraph? = null,
    val paragraphs: List<PreparedParagraph> = emptyList(),
    val sentences: List<String> = emptyList(),
    val prevChapterUrl: String = "",
    val nextChapterUrl: String = "",
    val catalogUrl: String = "",
    val canGoPrev: Boolean = false,
    val canGoNext: Boolean = false,
    val isSwitchingChapter: Boolean = false,
    val switchingDirection: Int = 0,
    val isNextChapterBuffered: Boolean = false,
    val settings: ReaderSettings = ReaderSettings(),
    val savedWordsMap: Map<String, SavedWordEntity> = emptyMap(),
    val savedHanziSet: Set<String> = emptySet(),
    val editableDecks: List<FlashcardDeckEntity> = emptyList(),
    val ttsState: TtsState = TtsState(),
    val selectedWord: SelectedWordDetail? = null,
    val selectedSentence: SelectedSentenceDetail? = null,
    val downloadProgress: SeriesDownloadProgress? = null,
    val seriesChapters: List<SeriesChapterEntity> = emptyList(),
    val offlineBookChapters: List<GroupedChapterItem> = emptyList(),
    val seriesNameKey: String = "",
    val seriesDisplayName: String = "",
    val autoDetectedNames: List<String> = emptyList(),
    val customSeriesNames: List<String> = emptyList(),
    val excludedSeriesNames: List<String> = emptyList(),
    val aiExplainRequest: AiExplainRequest? = null,
    val aiExplainState: AiExplainState = AiExplainState.Idle,
    val isLoading: Boolean = true
)
