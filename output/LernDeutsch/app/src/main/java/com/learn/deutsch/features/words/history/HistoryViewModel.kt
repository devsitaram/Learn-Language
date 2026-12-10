package com.learn.deutsch.features.words.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.database.HistoryDao
import com.learn.deutsch.database.HistoryEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Saved translations with search and a favourites filter.
 *
 * [entries] is null until the first database result arrives, so the screen can tell "still
 * loading" apart from "empty". flatMapLatest drops the query that is still running whenever the
 * search text changes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(private val dao: HistoryDao) : ViewModel() {
    val query = MutableStateFlow("")
    val favoritesOnly = MutableStateFlow(false)

    init {
        // Copies saved by older versions of the app; new saves never duplicate (TranslateViewModel).
        viewModelScope.launch { runCatching { dao.removeDuplicates() } }
    }

    val entries: StateFlow<List<HistoryEntry>?> = combine(query, favoritesOnly, ::Pair)
        .flatMapLatest { (q, fav) -> dao.search(q.trim(), fav) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun toggleFavorite(id: Long) = viewModelScope.launch { dao.toggleFavorite(id) }
    fun delete(id: Long) = viewModelScope.launch { dao.delete(id) }
    fun deleteAll() = viewModelScope.launch { dao.deleteAll() }
}
