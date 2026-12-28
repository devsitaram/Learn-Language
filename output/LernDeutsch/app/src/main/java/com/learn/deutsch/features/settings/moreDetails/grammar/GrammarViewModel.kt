package com.learn.deutsch.features.settings.moreDetails.grammar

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

/**
 * One run through a lesson's exercises. Practice allows retries; the final quiz does not and
 * completes the lesson at [PASS_SCORE]%. Only the first answer to each exercise is scored.
 */
data class GrammarSession(
    val lessonId: String,
    val quiz: Boolean,
    val exercises: List<Exercise>,
    val index: Int = 0,
    /** Typed text, the chosen option, or the arranged words joined by spaces. */
    val input: String = "",
    /** ARRANGE: indexes of the tapped words, in order. */
    val picked: List<Int> = emptyList(),
    /** null until checked. */
    val result: Boolean? = null,
    /** The current exercise was already answered wrong once (retries are not scored). */
    val retried: Boolean = false,
    val correct: Int = 0,
    val mistakes: List<Exercise> = emptyList(),
    val finished: Boolean = false,
) {
    val current: Exercise get() = exercises[index]
    val score: Int get() = if (exercises.isEmpty()) 0 else correct * 100 / exercises.size
    val passed: Boolean get() = score >= PASS_SCORE
}

data class GrammarUiState(
    val loading: Boolean = true,
    val lessons: Map<GrammarLevel, List<GrammarLesson>> = emptyMap(),
    val progress: GrammarProgress = GrammarProgress(),
    val level: GrammarLevel? = null,
    val open: GrammarLesson? = null,
    val session: GrammarSession? = null,
    val bookmarksOpen: Boolean = false,
    val today: Long = epochDay(),
) {
    val order: List<GrammarLesson> get() = ordered(lessons)
    val total: Int get() = order.size
    val done: Int get() = order.count { it.id in progress.completed }
    val percent: Int get() = if (total == 0) 0 else done * 100 / total
    val streak: Int get() = streak(progress.days, today)
    val current: GrammarLevel get() = currentLevel(lessons, progress.completed)

    fun levelDone(level: GrammarLevel) = lessons[level].orEmpty().count { it.id in progress.completed }

    /** The last opened unfinished lesson, else the first lesson not done yet. */
    val continueLesson: GrammarLesson?
        get() = order.firstOrNull { it.id == progress.last && it.id !in progress.completed && it.ready }
            ?: order.firstOrNull { it.ready && it.id !in progress.completed }
}

@HiltViewModel
class GrammarViewModel @Inject constructor(
    private val repo: GrammarRepository,
    private val settings: SettingsRepository,
    val speaker: Speaker,
) : ViewModel() {
    private val _state = MutableStateFlow(GrammarUiState())
    val state: StateFlow<GrammarUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val lessons = repo.lessons()
            _state.update { it.copy(loading = false, lessons = lessons, progress = repo.load()) }
        }
    }

    /** Re-reads progress saved by another screen (Home after a lesson). */
    fun reload() {
        viewModelScope.launch { val p = repo.load(); _state.update { it.copy(progress = p) } }
    }

    private fun saveProgress(change: (GrammarProgress) -> GrammarProgress) {
        _state.update { it.copy(progress = change(it.progress)) }
        val p = _state.value.progress
        viewModelScope.launch { catchingNonCancel { repo.save(p) } }
    }

    // ---------------------------------------------------------------- navigation

    fun openLevel(level: GrammarLevel?) = _state.update { it.copy(level = level) }

    fun openBookmarks(open: Boolean) = _state.update { it.copy(bookmarksOpen = open) }

    fun openLesson(lesson: GrammarLesson) {
        val s = _state.value
        if (!lesson.ready) return
        val level = GrammarLevel.entries.first { lesson in s.lessons[it].orEmpty() }
        _state.update { it.copy(open = lesson, level = level, bookmarksOpen = false) }
        saveProgress { it.copy(last = lesson.id) }
    }

    fun closeLesson() {
        speaker.stop()
        _state.update { it.copy(open = null) }
    }

    /** Back: session → lesson → level → home. Returns false when already home (leave the screen). */
    fun back(): Boolean {
        val s = _state.value
        when {
            s.session != null -> _state.update { it.copy(session = null) }
            s.open != null -> closeLesson()
            s.bookmarksOpen -> openBookmarks(false)
            s.level != null -> openLevel(null)
            else -> return false
        }
        return true
    }

    fun toggleBookmark(key: String) = saveProgress {
        it.copy(bookmarks = if (key in it.bookmarks) it.bookmarks - key else it.bookmarks + key)
    }

    fun speak(text: String, id: String) {
        viewModelScope.launch { speaker.speak(text, Language.GERMAN, settings.settings.first().speechRate.rate, id) }
    }

    // exercises

    /** Practice keeps the authored easy → hard order; the final quiz shuffles it. */
    fun start(quiz: Boolean) {
        val lesson = _state.value.open ?: return
        val exercises = if (quiz) lesson.exercises.shuffled() else lesson.exercises
        val list = exercises.map { e -> e.withShuffledOptions() }
        _state.update { it.copy(session = GrammarSession(lesson.id, quiz, list, input = list.first().startInput())) }
    }

    fun type(text: String) = updateSession { if (it.result == null) it.copy(input = text) else it }

    fun choose(option: String) = updateSession { if (it.result == null) it.copy(input = option) else it }

    /** ARRANGE: tap a word to add it; tap an added word to take it back. */
    fun pick(wordIndex: Int) = updateSession { s ->
        if (s.result != null) return@updateSession s
        val picked = if (wordIndex in s.picked) s.picked - wordIndex else s.picked + wordIndex
        s.copy(picked = picked, input = picked.joinToString(" ") { s.current.options[it] })
    }

    fun check() {
        val s = _state.value.session ?: return
        if (s.result != null || s.input.isBlank()) return
        val ok = isCorrect(s.current, s.input)
        val first = !s.retried
        updateSession {
            it.copy(
                result = ok,
                correct = it.correct + if (ok && first) 1 else 0,
                mistakes = if (!ok && first) it.mistakes + it.current else it.mistakes,
            )
        }
        if (first) saveProgress { p ->
            p.copy(
                correct = p.correct + if (ok) 1 else 0,
                wrong = p.wrong + if (ok) 0 else 1,
                mistakes = if (ok) p.mistakes else p.mistakes + (s.lessonId to (p.mistakes[s.lessonId] ?: 0) + 1),
                days = p.days + _state.value.today,
            )
        }
    }

    /** Practice only: clear the wrong answer and try the same exercise again (not scored). */
    fun retry() = updateSession {
        if (!it.quiz && it.result == false) it.copy(input = it.current.startInput(), picked = emptyList(), result = null, retried = true) else it
    }

    fun next() {
        val s = _state.value.session ?: return
        if (s.index + 1 < s.exercises.size) {
            updateSession {
                it.copy(index = it.index + 1, input = it.exercises[it.index + 1].startInput(), picked = emptyList(), result = null, retried = false)
            }
            return
        }
        updateSession { it.copy(finished = true) }
        if (s.quiz) saveProgress { p ->
            p.copy(
                scores = p.scores + (s.lessonId to maxOf(p.scores[s.lessonId] ?: 0, s.score)),
                completed = if (s.passed) p.completed + s.lessonId else p.completed,
            )
        }
    }

    fun endSession() = _state.update { it.copy(session = null) }

    /** After passing: open the next lesson if it is written. */
    fun openNext() {
        val s = _state.value
        val i = s.order.indexOfFirst { it.id == s.open?.id }
        _state.update { it.copy(session = null) }
        s.order.getOrNull(i + 1)?.takeIf { it.ready }?.let(::openLesson) ?: closeLesson()
    }

    private fun updateSession(change: (GrammarSession) -> GrammarSession) =
        _state.update { st -> st.session?.let { st.copy(session = change(it)) } ?: st }

    /** "Correct the mistake" starts with the wrong sentence, ready to edit. */
    private fun Exercise.startInput() = if (type == ExerciseType.CORRECT) prompt else ""

    private fun Exercise.withShuffledOptions() = if (options.isEmpty()) this else copy(options = options.shuffled())

    override fun onCleared() = speaker.stop()
}
