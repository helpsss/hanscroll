package com.example.ui.dictionary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ChineseTtsManager
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.DictionaryEntry
import com.example.data.local.SavedWordEntity
import com.example.data.repository.HanScrollRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DictionaryUiState(
    val query: String = "",
    val selectedHsk: Int? = null,
    val results: List<DictionaryEntry> = emptyList(),
    val savedHanziSet: Set<String> = emptySet(),
    val totalLexiconSize: Int = 0
)

class DictionaryViewModel(
    private val repository: HanScrollRepository,
    private val ttsManager: ChineseTtsManager
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _selectedHsk = MutableStateFlow<Int?>(null)

    val uiState: StateFlow<DictionaryUiState> = combine(
        _query,
        _selectedHsk,
        repository.savedWords
    ) { query, hsk, saved ->
        DictionaryUiState(
            query = query,
            selectedHsk = hsk,
            results = ChineseDictionary.search(query, hsk),
            savedHanziSet = saved.map(SavedWordEntity::hanzi).toSet(),
            totalLexiconSize = ChineseDictionary.allEntries.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = DictionaryUiState(
            results = ChineseDictionary.search("", null),
            totalLexiconSize = ChineseDictionary.allEntries.size
        )
    )

    fun updateQuery(value: String) {
        _query.value = value
    }

    fun selectHsk(level: Int?) {
        _selectedHsk.value = if (_selectedHsk.value == level) null else level
    }

    fun speak(hanzi: String) {
        ttsManager.speakWord(hanzi)
    }

    fun toggleSave(entry: DictionaryEntry) {
        viewModelScope.launch {
            if (uiState.value.savedHanziSet.contains(entry.hanzi)) {
                repository.deleteWord(entry.hanzi)
            } else {
                repository.saveWord(
                    hanzi = entry.hanzi,
                    pinyin = entry.pinyin,
                    definition = entry.definition,
                    hskLevel = entry.hskLevel
                )
            }
        }
    }
}
