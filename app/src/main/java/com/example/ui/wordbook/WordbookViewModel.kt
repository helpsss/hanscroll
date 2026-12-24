package com.example.ui.wordbook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ChineseTtsManager
import com.example.data.local.SavedWordEntity
import com.example.data.local.WordStatus
import com.example.data.repository.HanScrollRepository
import com.example.data.repository.ReviewGrade
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class WordbookTab(val label: String) {
    LIST("Words"),
    REVIEW("Review")
}

enum class WordFilter(val label: String) {
    ALL("All"),
    DUE("Due"),
    LEARNING("Learning"),
    MASTERED("Mastered")
}

data class WordbookUiState(
    val activeTab: WordbookTab = WordbookTab.LIST,
    val filter: WordFilter = WordFilter.ALL,
    val searchQuery: String = "",
    val allWords: List<SavedWordEntity> = emptyList(),
    val filteredWords: List<SavedWordEntity> = emptyList(),
    val dueWords: List<SavedWordEntity> = emptyList(),
    val reviewedThisSession: Int = 0
)

class WordbookViewModel(
    private val repository: HanScrollRepository,
    private val ttsManager: ChineseTtsManager
) : ViewModel() {

    private val _activeTab = MutableStateFlow(WordbookTab.LIST)
    private val _filter = MutableStateFlow(WordFilter.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _reviewedThisSession = MutableStateFlow(0)

    val uiState: StateFlow<WordbookUiState> = combine(
        repository.savedWords,
        _activeTab,
        _filter,
        _searchQuery,
        _reviewedThisSession
    ) { words, tab, filter, query, reviewed ->
        val now = System.currentTimeMillis()
        val due = words.filter { it.nextReviewAt <= now }.sortedBy { it.nextReviewAt }
        val trimmed = query.trim().lowercase()
        val filtered = words.filter { word ->
            val matchesFilter = when (filter) {
                WordFilter.ALL -> true
                WordFilter.DUE -> word.nextReviewAt <= now
                WordFilter.LEARNING -> word.status == WordStatus.LEARNING || word.status == WordStatus.REVIEWING
                WordFilter.MASTERED -> word.status == WordStatus.MASTERED
            }
            val matchesQuery = trimmed.isEmpty() ||
                word.hanzi.contains(trimmed) ||
                word.pinyin.lowercase().contains(trimmed) ||
                word.pinyinPlain.contains(trimmed) ||
                word.definition.lowercase().contains(trimmed)
            matchesFilter && matchesQuery
        }

        WordbookUiState(
            activeTab = tab,
            filter = filter,
            searchQuery = query,
            allWords = words,
            filteredWords = filtered,
            dueWords = due,
            reviewedThisSession = reviewed
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = WordbookUiState()
    )

    fun selectTab(tab: WordbookTab) {
        _activeTab.value = tab
    }

    fun selectFilter(filter: WordFilter) {
        _filter.value = filter
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun speak(hanzi: String) {
        ttsManager.speakWord(hanzi)
    }

    fun addCustomWord(hanzi: String, pinyin: String, definition: String, hskLevel: Int, note: String) {
        if (hanzi.isBlank()) return
        viewModelScope.launch {
            repository.saveWord(
                hanzi = hanzi,
                pinyin = pinyin,
                definition = definition,
                hskLevel = hskLevel,
                personalNote = note
            )
        }
    }

    fun updateNote(hanzi: String, note: String) {
        viewModelScope.launch {
            repository.updateWordNote(hanzi, note)
        }
    }

    fun deleteWord(hanzi: String) {
        viewModelScope.launch {
            repository.deleteWord(hanzi)
        }
    }

    fun gradeWord(word: SavedWordEntity, grade: ReviewGrade) {
        viewModelScope.launch {
            repository.gradeFlashcard(word, grade)
            _reviewedThisSession.value += 1
        }
    }

    fun exportText(): String = repository.formatWordsForExport(uiState.value.allWords)
}
