package com.learn.deutsch.features.whiteboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.data.SpeechRate
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.tts.toggle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/** The three reading speeds the Whiteboard offers. */
val WHITEBOARD_RATES = listOf(SpeechRate.NORMAL, SpeechRate.SLOW, SpeechRate.VERY_SLOW)

data class WhiteboardUiState(
    val loaded: Boolean = false,
    /** Keyboard instead of handwriting. Both keep their content when switching. */
    val keyboard: Boolean = false,
    val strokes: List<InkStroke> = emptyList(),
    val undo: List<List<InkStroke>> = emptyList(),
    val redo: List<List<InkStroke>> = emptyList(),
    val penColor: Long = DEFAULT_INK,
    val penWidth: Float = 5f,
    val eraser: Boolean = false,
    /** The German text: typed, or handwriting accepted from [candidates]. */
    val text: String = "",
    /** Handwriting guesses for the user to pick from; nothing is inserted unasked. */
    val candidates: List<String> = emptyList(),
    val recognizing: Boolean = false,
    val checking: Boolean = false,
    val check: WritingCheck? = null,
    /** Mistake index → accepted (true) or rejected (false); missing: not decided yet. */
    val decided: Map<Int, Boolean> = emptyMap(),
    /** The mistake shown in the proofreading panel (null: panel closed on phones). */
    val selected: Int? = null,
    /** Mistakes already put in the Mistake Notebook by "Save to Mistake Book". */
    val saved: Set<Int> = emptySet(),
    /** When the last automatic check finished (ms), for "Auto-checked 2 s ago". */
    val checkedAt: Long = 0L,
    val noteId: Long? = null,
    val title: String = "",
    val rate: SpeechRate = SpeechRate.NORMAL,
    val error: UiText? = null,
    val notice: UiText? = null,
)

/**
 * The German Learning Whiteboard: handwriting / keyboard page, AI correction (suggestions only,
 * shown right under the writing as the learner pauses; one tap takes a suggestion), reading aloud
 * and saved notes. The AI runs online, or on the phone's offline model (see [Proofreader]).
 */
@HiltViewModel
class WhiteboardViewModel @Inject constructor(
    private val proofreader: Proofreader,
    private val ink: InkRecognizer,
    private val repo: WhiteboardRepository,
    private val speaker: Speaker,
) : ViewModel() {
    private val _state = MutableStateFlow(WhiteboardUiState())
    val state: StateFlow<WhiteboardUiState> = _state.asStateFlow()
    val data = repo.data
    val ttsState = speaker.state

    private var checkJob: Job? = null
    private var inkJob: Job? = null
    private var draftJob: Job? = null
    /** The page before "Clear all", for its Undo. */
    private var cleared: Pair<String, List<InkStroke>>? = null
    /** The AI error shown last: a lasting problem (offline) is told once, not after every pause. */
    private var shownError: UiText? = null

    /** Suggestions the learner rejected ("original→corrected"): they stay rejected when the text is checked again. */
    private val rejected = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            val d = repo.load()
            val draft = d.draft
            _state.update {
                it.copy(
                    loaded = true,
                    text = draft?.text.orEmpty(),
                    strokes = draft?.strokes.orEmpty(),
                    title = draft?.title.orEmpty(),
                    noteId = draft?.id?.takeIf { id -> d.notes.any { n -> n.id == id } },
                )
            }
        }
    }

    // ---- writing ----
    fun setKeyboard(on: Boolean) = _state.update { it.copy(keyboard = on, eraser = false) }
    fun setPen(color: Long) = _state.update { it.copy(penColor = color, eraser = false) }
    fun setWidth(width: Float) = _state.update { it.copy(penWidth = width) }
    fun setEraser(on: Boolean) = _state.update { it.copy(eraser = on) }
    fun setTitle(title: String) { _state.update { it.copy(title = title) }; saveDraftSoon() }

    /** A finished stroke; once the pen rests, the handwriting is read by itself (no button). */
    fun addStroke(stroke: InkStroke) {
        changeStrokes { it + stroke }
        inkJob?.cancel()
        inkJob = viewModelScope.launch {
            delay(INK_DELAY.milliseconds)
            recognize()
        }
    }

    /** Removes every stroke within the eraser's reach of (x, y). */
    fun erase(x: Float, y: Float) {
        val s = _state.value.strokes
        if (s.any { it.touches(x, y, ERASER_RADIUS) }) changeStrokes { list -> list.filterNot { it.touches(x, y, ERASER_RADIUS) } }
    }

    fun clearInk() { if (_state.value.strokes.isNotEmpty()) changeStrokes { emptyList() } }

    fun undo() = _state.update {
        val last = it.undo.lastOrNull() ?: return@update it
        it.copy(strokes = last, undo = it.undo.dropLast(1), redo = it.redo + listOf(it.strokes), candidates = emptyList())
    }.also { saveDraftSoon() }

    fun redo() = _state.update {
        val next = it.redo.lastOrNull() ?: return@update it
        it.copy(strokes = next, redo = it.redo.dropLast(1), undo = it.undo + listOf(it.strokes), candidates = emptyList())
    }.also { saveDraftSoon() }

    private fun changeStrokes(change: (List<InkStroke>) -> List<InkStroke>) {
        _state.update {
            it.copy(
                strokes = change(it.strokes),
                undo = (it.undo + listOf(it.strokes)).takeLast(MAX_UNDO),
                redo = emptyList(),
                candidates = emptyList(),
            )
        }
        saveDraftSoon()
    }

    /** Reads the handwriting (ML Kit, offline after a one-time model download) and offers the guesses. */
    fun recognize() {
        val strokes = _state.value.strokes
        if (strokes.isEmpty() || _state.value.recognizing) return
        _state.update { it.copy(recognizing = true, error = null) }
        viewModelScope.launch {
            catchingNonCancel { ink.recognize(strokes) }
                .onSuccess { c ->
                    _state.update {
                        it.copy(recognizing = false, candidates = c, notice = if (c.isEmpty()) UiText.Res(R.string.wb_nothing_read) else null)
                    }
                }
                .onFailure { e -> _state.update { it.copy(recognizing = false, error = e.toUiText(R.string.wb_ink_failed)) } }
        }
    }

    /** Puts the chosen guess into the text and clears the page for the next words (undo brings them back). */
    fun acceptCandidate(word: String) {
        changeStrokes { emptyList() }
        setText(appendWords(_state.value.text, word))
    }

    fun dismissCandidates() = _state.update { it.copy(candidates = emptyList()) }

    /**
     * Typing: saves a draft and checks the text by itself once the learner pauses (no button):
     * suggestions appear under the writing. Typing again cancels the check for the older text.
     */
    fun setText(text: String) {
        checkJob?.cancel()
        _state.update { it.copy(text = text, checking = false, check = if (wordCount(text) == 0) null else it.check) }
        saveDraftSoon()
        if (wordCount(text) == 0) return
        checkJob = viewModelScope.launch {
            // A finished sentence is checked sooner than a pause in the middle of one.
            delay((if (text.trimEnd().lastOrNull() in SENTENCE_END) 600 else AUTO_CHECK_DELAY).milliseconds)
            runCheck(text)
        }
    }

    /**
     * Proofreads [text] (only new or changed sentences reach the AI). When the AI can't be reached the
     * app's own rules still run, and the problem is shown once (not after every pause).
     */
    private suspend fun runCheck(text: String) {
        _state.update { it.copy(checking = true) }
        val r = proofreader.check(text, repo.data.value.level)
        val error = r.error?.toUiText(R.string.error_ai_failed)
        val newError = error?.takeIf { it != shownError }
        shownError = error
        val decided = r.check.mistakes.withIndex().filter { suggestionKey(it.value) in rejected }.associate { it.index to false }
        _state.update { s ->
            s.copy(
                checking = false,
                check = r.check,
                decided = decided,
                saved = emptySet(),
                selected = r.check.mistakes.indices.firstOrNull { it !in decided },
                checkedAt = System.currentTimeMillis(),
                error = newError ?: s.error,
            )
        }
    }

    /** Shows a mistake in the proofreading panel (null closes it). */
    fun select(index: Int?) = _state.update { it.copy(selected = index) }

    /** Keeps the mistake in the Mistake Notebook without deciding it yet. */
    fun saveMistake(index: Int) {
        val s = _state.value
        val m = s.check?.mistakes?.getOrNull(index) ?: return
        if (index in s.saved) return
        _state.update { it.copy(saved = it.saved + index, notice = UiText.Res(R.string.wb_mistake_saved)) }
        viewModelScope.launch { repo.addMistake(m, accepted = false) }
    }

    /** One tap empties the page (text, handwriting, suggestions); [undoClear] brings it back. */
    fun clearAll() {
        val s = _state.value
        if (s.text.isEmpty() && s.strokes.isEmpty()) return
        checkJob?.cancel()
        cleared = s.text to s.strokes
        _state.update {
            it.copy(
                text = "", strokes = emptyList(), undo = (it.undo + listOf(it.strokes)).takeLast(MAX_UNDO), redo = emptyList(),
                candidates = emptyList(), check = null, decided = emptyMap(), checking = false, selected = null,
            )
        }
        saveDraftSoon()
    }

    fun undoClear() {
        val [text, strokes] = cleared ?: return
        cleared = null
        _state.update { it.copy(strokes = strokes) }
        setText(text)
    }

    /**
     * Accepting replaces exactly that mistake (at its position) and moves the later ones along;
     * rejecting keeps the text. Real mistakes go to the mistake notebook (History), style tips don't.
     */
    fun decide(index: Int, accept: Boolean, replacement: String? = null) {
        val s = _state.value
        val c = s.check ?: return
        // [replacement]: one of the mistake's other options the learner tapped instead of the first suggestion.
        val m = c.mistakes.getOrNull(index)?.let { if (replacement != null) it.copy(corrected = replacement) else it } ?: return
        if (index in s.decided) return
        var text = s.text
        var mistakes = c.mistakes
        if (accept) {
            val at = findMistake(text, m)
            if (at >= 0) {
                text = text.replaceRange(at, at + m.original.length, m.corrected)
                val delta = m.corrected.length - m.original.length
                mistakes = mistakes.mapIndexed { i, o -> if (i != index && o.start > at) o.copy(start = o.start + delta) else o }
            }
        } else {
            rejected += suggestionKey(m)
        }
        val decided = s.decided + (index to accept)
        // The panel moves on to the next open mistake.
        val next = (mistakes.indices.filter { it > index } + mistakes.indices.filter { it < index }).firstOrNull { it !in decided }
        _state.update { it.copy(text = text, check = c.copy(mistakes = mistakes), decided = decided, selected = next) }
        saveDraftSoon()
        if (!m.optional && index !in s.saved) viewModelScope.launch { repo.addMistake(m, accept) }
    }

    /** Accepts every open real mistake (style tips stay open), each at its own position. */
    fun acceptAll() {
        val s = _state.value
        val c = s.check ?: return
        val open = c.mistakes.indices.filter { it !in s.decided && !c.mistakes[it].optional }
        val located = open.map { c.mistakes[it].let { m -> m.copy(start = findMistake(s.text, m)) } }.filter { it.start >= 0 }
        val decided = s.decided + open.associateWith { true }
        _state.update { st ->
            st.copy(text = applyAll(s.text, located), decided = decided, selected = c.mistakes.indices.firstOrNull { it !in decided })
        }
        saveDraftSoon()
        viewModelScope.launch { open.filter { it !in s.saved }.forEach { repo.addMistake(c.mistakes[it], true) } }
    }

    private fun suggestionKey(m: WritingMistake) = "${m.original}→${m.corrected}"

    // ---- reading aloud ----
    fun setRate(rate: SpeechRate) = _state.update { it.copy(rate = rate) }

    /** Reads [text] (from character [from]); the same [id] again pauses / resumes. */
    fun speak(text: String, id: String, from: Int = 0) {
        if (text.isBlank()) return
        if (from > 0) { speaker.speak(text, Language.GERMAN, _state.value.rate.rate, id, from); return }
        speaker.toggle(id, text) { speaker.speak(text, Language.GERMAN, _state.value.rate.rate, id) }
    }

    fun stopSpeaking() = speaker.stop()

    // ---- notes & level ----
    fun setLevel(level: String) = viewModelScope.launch { repo.setLevel(level) }

    fun save() = viewModelScope.launch {
        val s = _state.value
        if (s.text.isBlank() && s.strokes.isEmpty()) return@launch
        val id = s.noteId ?: System.currentTimeMillis()
        val title = s.title.trim().ifEmpty { defaultTitle(s.text) }
        repo.saveNote(WhiteboardNote(id, title, s.text, s.strokes))
        _state.update { it.copy(noteId = id, title = title, notice = UiText.Res(R.string.wb_saved)) }
        saveDraftNow()
    }

    /** Opens a saved note on the Write page (the current page is saved first, so nothing is lost). */
    fun open(note: WhiteboardNote) = viewModelScope.launch {
        saveIfChanged()
        _state.update {
            it.copy(
                noteId = note.id, title = note.title, text = note.text, strokes = note.strokes,
                undo = emptyList(), redo = emptyList(), candidates = emptyList(), check = null, decided = emptyMap(),
            )
        }
        saveDraftNow()
    }

    /** A blank page; the current one is saved first when it has anything on it. */
    fun newPage() = viewModelScope.launch {
        saveIfChanged()
        checkJob?.cancel()
        _state.update {
            it.copy(
                noteId = null, title = "", text = "", strokes = emptyList(), undo = emptyList(), redo = emptyList(),
                candidates = emptyList(), check = null, decided = emptyMap(),
            )
        }
        saveDraftNow()
    }

    private suspend fun saveIfChanged() {
        val s = _state.value
        if (s.text.isBlank() && s.strokes.isEmpty()) return
        val saved = repo.data.value.notes.firstOrNull { it.id == s.noteId }
        if (saved != null && saved.text == s.text && saved.strokes == s.strokes && saved.title == s.title) return
        val id = s.noteId ?: System.currentTimeMillis()
        repo.saveNote(WhiteboardNote(id, s.title.trim().ifEmpty { defaultTitle(s.text) }, s.text, s.strokes))
    }

    fun rename(id: Long, title: String) = viewModelScope.launch {
        repo.renameNote(id, title)
        if (_state.value.noteId == id) _state.update { it.copy(title = title.trim().ifEmpty { it.title }) }
    }

    fun delete(id: Long) = viewModelScope.launch {
        repo.deleteNote(id)
        if (_state.value.noteId == id) _state.update { it.copy(noteId = null) }
    }

    fun dismissMessages() {
        _state.update { it.copy(error = null, notice = null) }
        speaker.clearNotice()
    }

    /** The unfinished page is kept (debounced) so leaving the screen or the app loses nothing. */
    private fun saveDraftSoon() {
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            delay(DRAFT_DELAY.milliseconds)
            saveDraftNow()
        }
    }

    private suspend fun saveDraftNow() {
        val s = _state.value
        if (!s.loaded) return
        repo.saveDraft(
            if (s.text.isBlank() && s.strokes.isEmpty()) null
            else WhiteboardNote(s.noteId ?: 0L, s.title, s.text, s.strokes),
        )
    }

    override fun onCleared() = speaker.stop()

    companion object {
        const val ERASER_RADIUS = 24f
        const val AUTO_CHECK_DELAY = 1_500L
        /** Pen resting this long: the handwriting is read. */
        const val INK_DELAY = 1_200L
        const val DRAFT_DELAY = 500L
        const val MAX_UNDO = 100
        private val SENTENCE_END = setOf('.', '!', '?')
        const val SPEAK_TEXT = "wb_text"
        const val SPEAK_CORRECTED = "wb_corrected"
    }
}

/** Adds [word] after [text] with one space between (none before punctuation). */
fun appendWords(text: String, word: String): String = when {
    text.isBlank() -> word
    word.firstOrNull() in setOf('.', ',', '!', '?', ';', ':') || text.endsWith(" ") || text.endsWith("\n") -> text + word
    else -> "$text $word"
}

/**
 * Where the mistake is in [text] now: at its checked position if still there, else the occurrence
 * nearest to it (the text was edited since), -1 when the words are gone.
 */
fun findMistake(text: String, m: WritingMistake): Int {
    if (m.original.isEmpty()) return -1
    if (m.start >= 0 && text.regionMatches(m.start, m.original, 0, m.original.length)) return m.start
    return generateSequence(text.indexOf(m.original).takeIf { it >= 0 }) { i -> text.indexOf(m.original, i + 1).takeIf { it >= 0 } }
        .minByOrNull { kotlin.math.abs(it - m.start) } ?: -1
}

/** Replaces the mistake's words (see [findMistake]); unchanged text when they are gone. */
fun applyCorrection(text: String, m: WritingMistake): String {
    val i = findMistake(text, m)
    return if (i < 0) text else text.replaceRange(i, i + m.original.length, m.corrected)
}

/** A note's title from its first words, e.g. "Ich wohne in Berlin…". */
fun defaultTitle(text: String): String {
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return "Whiteboard"
    return words.take(5).joinToString(" ") + if (words.size > 5) "…" else ""
}
