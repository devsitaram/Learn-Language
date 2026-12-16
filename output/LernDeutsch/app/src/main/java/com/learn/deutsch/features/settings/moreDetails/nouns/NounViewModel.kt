package com.learn.deutsch.features.settings.moreDetails.nouns

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.tts.Speaker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NounUiState(
    val loading: Boolean = true,
    /** Practise the learner's saved Vocabulary nouns instead of the built-in list. */
    val mine: Boolean = false,
    val nouns: List<LearnNoun> = emptyList(),
    val topic: NounTopic? = null,
    val current: LearnNoun? = null,
    /** The tapped article; null until answered. */
    val picked: String? = null,
    val progress: NounProgress = NounProgress(),
    /** Correct answers in a row (this visit). */
    val streak: Int = 0,
) {
    val pool: List<LearnNoun> get() = topic?.let { t -> nouns.filter { it.topic == t.name } } ?: nouns
    val seenInPool: Int get() = pool.count { it.word in progress.seen }
}

/** Vocabulary Learning: a random noun each time with der/die/das, no repeats until every noun was seen. */
@HiltViewModel
class NounViewModel @Inject constructor(
    private val repo: NounRepository,
    private val settings: SettingsRepository,
    private val speaker: Speaker,
) : ViewModel() {
    private val _state = MutableStateFlow(NounUiState())
    val state: StateFlow<NounUiState> = _state.asStateFlow()

    init {
        open(false)
    }

    /** Switch between the built-in list and the saved Vocabulary nouns. */
    fun open(mine: Boolean) {
        if (!_state.value.loading && _state.value.mine == mine) return
        viewModelScope.launch {
            val nouns = if (mine) repo.saved() else repo.builtIn()
            _state.update { it.copy(loading = false, mine = mine, nouns = nouns, topic = null, progress = repo.load()) }
            next()
        }
    }

    fun setTopic(topic: NounTopic?) {
        _state.update { it.copy(topic = topic) }
        next()
    }

    fun answer(article: String) {
        val s = _state.value
        val noun = s.current ?: return
        if (s.picked != null) return
        val right = article == noun.article
        val p = s.progress.copy(
            correct = s.progress.correct + if (right) 1 else 0,
            wrong = s.progress.wrong + if (right) 0 else 1,
            missed = if (right) s.progress.missed - noun.word else s.progress.missed + noun.word,
        )
        _state.update { it.copy(picked = article, progress = p, streak = if (right) it.streak + 1 else 0) }
        save(p)
        speak(noun.full)
    }

    fun next() {
        val s = _state.value
        val [noun, seen] = nextNoun(s.pool, s.progress.seen)
        val p = s.progress.copy(seen = seen)
        _state.update { it.copy(current = noun, picked = null, progress = p) }
        save(p)
    }

    fun speak(text: String) {
        viewModelScope.launch { speaker.speak(text, Language.GERMAN, settings.settings.first().speechRate.rate, "noun") }
    }

    private fun save(p: NounProgress) {
        viewModelScope.launch { catchingNonCancel { repo.save(p) } }
    }
}
