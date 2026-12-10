package com.learn.deutsch.features.conversation.exam

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.ai.GenExamSection
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.uiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.speech.SpeechListener
import com.learn.deutsch.utils.tts.Speaker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

enum class ExamScreen { DASHBOARD, SETUP, PREPARING, SESSION, MARKING, RESULT, REVIEW, HISTORY }

data class ExamUiState(
    val screen: ExamScreen = ExamScreen.DASHBOARD,
    /** Dashboard: which language's exams are listed. */
    val language: Language = Language.GERMAN,
    /** The exam being set up. */
    val config: ExamConfig? = null,
    /** The exam being taken (also kept while on the dashboard, to continue it). */
    val session: ExamSession? = null,
    val remainingMs: Long = 0,
    /** Preparing: the section being written, and how many are done. */
    val preparing: Skill? = null,
    val prepared: Int = 0,
    val confirmSubmit: Boolean = false,
    /** The result on screen (result, review). */
    val result: ExamResult? = null,
    val results: List<ExamResult> = emptyList(),
    val recording: Boolean = false,
    val error: UiText? = null,
)

/**
 * Test & Exam: choose an exam → set it up → the AI writes it (checked, with built-in tasks when it
 * fails) → a timed exam (saved after every answer; the time keeps running while the app is closed;
 * submitted by itself at zero) → marked (objective answers here, writing and speaking by the AI
 * examiner) → result, review and history.
 */
@HiltViewModel
class ExamViewModel @Inject constructor(
    private val assistant: AiAssistant,
    private val store: ExamStore,
    private val speech: SpeechInput,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ExamUiState())
    val state: StateFlow<ExamUiState> = _state.asStateFlow()
    val ttsState = speaker.state
    val speechState = speech.state

    private var timer: Job? = null
    private var saving: Job? = null
    private var work: Job? = null

    init {
        viewModelScope.launch {
            val session = store.loadSession()
            _state.update { it.copy(results = store.loadResults(), session = session) }
            // Closed during an exam whose time ran out meanwhile: hand it in now, as the exam would.
            if (session != null && session.deadline <= System.currentTimeMillis()) submit(auto = true)
        }
    }

    // --- Dashboard and setup ---------------------------------------------------------------

    fun chooseLanguage(language: Language) = _state.update { it.copy(language = language) }

    fun chooseExam(kind: ExamKind) {
        val mode = ExamMode.FULL
        val previous = _state.value.config?.candidate.orEmpty()
        val config = ExamConfig(
            kind = kind,
            level = kind.levels.firstOrNull { it == "B1" } ?: kind.levels.firstOrNull().orEmpty(),
            difficulty = Difficulty.MEDIUM,
            mode = mode,
            minutes = mode.minutes.first(),
            candidate = previous,
        )
        _state.update { it.copy(screen = ExamScreen.SETUP, config = config, error = null) }
    }

    /** Setup changes; a new mode also gets that mode's default time and (section) skill. */
    fun updateConfig(change: (ExamConfig) -> ExamConfig) = _state.update { s ->
        val old = s.config ?: return@update s
        var new = change(old)
        if (new.mode != old.mode) {
            new = new.copy(
                minutes = new.mode.minutes.first(),
                section = if (new.mode == ExamMode.SECTION) new.section ?: new.kind.sections.first() else null,
            )
        }
        s.copy(config = new)
    }

    fun showHistory() = _state.update { it.copy(screen = ExamScreen.HISTORY) }
    fun openResult(result: ExamResult) = _state.update { it.copy(screen = ExamScreen.RESULT, result = result) }
    fun review() = _state.update { it.copy(screen = ExamScreen.REVIEW) }

    fun deleteResult(result: ExamResult) = viewModelScope.launch {
        val results = store.deleteResult(result.id)
        _state.update { it.copy(results = results) }
    }

    /** Back: one screen up; an exam in progress is left as it is (Continue on the dashboard). */
    fun back() {
        stopVoice()
        _state.update {
            it.copy(
                screen = when (it.screen) {
                    ExamScreen.REVIEW -> ExamScreen.RESULT
                    else -> ExamScreen.DASHBOARD
                },
                error = null,
            )
        }
    }

    /** Same exam again, newly written. */
    fun retake(result: ExamResult) = _state.update { it.copy(screen = ExamScreen.SETUP, config = result.config) }

    /** Section practice of the weakest section of [result]. */
    fun practiseWeakest(result: ExamResult) {
        val weakest = result.sections.minByOrNull { it.percent }?.skill ?: return
        val mode = ExamMode.SECTION
        _state.update {
            it.copy(screen = ExamScreen.SETUP, config = result.config.copy(mode = mode, section = weakest, minutes = mode.minutes.first()))
        }
    }

    // --- Writing the exam --------------------------------------------------------------------

    fun start() {
        val config = _state.value.config ?: return
        if (work?.isActive == true) return
        _state.update { it.copy(screen = ExamScreen.PREPARING, preparing = null, prepared = 0, error = null) }
        work = viewModelScope.launch {
            var usedBackup = false
            val questions = config.skills.flatMapIndexed { i, skill ->
                _state.update { it.copy(preparing = skill, prepared = i) }
                val count = config.count(skill)
                val prefix = "${skill.name.first()}${i + 1}-"
                val generated = catchingNonCancel {
                    assistant.examSection(
                        language = config.kind.language,
                        style = config.kind.style,
                        level = config.levelForAi,
                        skill = skill.name.lowercase(),
                        count = count,
                        types = typesFor(skill).joinToString { it.name },
                        topic = TOPICS.random(),
                    )
                }.getOrNull() ?: GenExamSection()
                val valid = validQuestions(generated, skill, count, config.kind.language, prefix)
                val missing = count - valid.size
                if (missing > 0) usedBackup = true
                // Top up with built-in tasks, numbered after the AI's.
                valid + backupQuestions(config.kind.language, skill, missing, "${prefix}b")
            }
            if (questions.isEmpty()) {
                _state.update { it.copy(screen = ExamScreen.SETUP, error = uiText(R.string.error_ai_failed)) }
                return@launch
            }
            val now = System.currentTimeMillis()
            val session = ExamSession(
                id = UUID.randomUUID().toString(),
                config = config,
                questions = questions,
                startedAt = now,
                deadline = now + config.minutes * 60_000L,
                usedBackup = usedBackup,
            )
            store.saveSession(session)
            _state.update { it.copy(session = session, screen = ExamScreen.SESSION, preparing = null) }
            runTimer()
        }
    }

    // --- Taking the exam ----------------------------------------------------------------------

    /** Back to the exam in progress (from the dashboard). */
    fun continueExam() {
        if (_state.value.session == null) return
        _state.update { it.copy(screen = ExamScreen.SESSION) }
        runTimer()
    }

    fun answer(questionId: String, text: String) = updateSession { it.copy(answers = it.answers + (questionId to text)) }

    fun toggleMark(questionId: String) = updateSession {
        it.copy(marked = if (questionId in it.marked) it.marked - questionId else it.marked + questionId)
    }

    fun goTo(index: Int) {
        stopVoice()
        updateSession { it.copy(current = index.coerceIn(0, it.questions.lastIndex)) }
    }

    /** Plays a listening text, at most [MAX_PLAYS] times, as in the exams. */
    fun play(question: ExamQuestion) {
        val s = _state.value.session ?: return
        val plays = s.plays[question.id] ?: 0
        if (plays >= MAX_PLAYS || question.passage.isBlank()) return
        updateSession { it.copy(plays = it.plays + (question.id to plays + 1)) }
        viewModelScope.launch {
            speaker.speak(question.passage, s.config.kind.language, settings.settings.first().speechRate.rate, PLAY_ID)
        }
    }

    /** Speaking: listens until the candidate stops; the transcript is the answer. Again: stops. */
    fun toggleRecording(question: ExamQuestion) {
        val s = _state.value.session ?: return
        if (_state.value.recording) {
            speech.stop()
            _state.update { it.copy(recording = false) }
            return
        }
        speaker.stop()
        _state.update { it.copy(recording = true) }
        viewModelScope.launch {
            val before = s.answers[question.id].orEmpty()
            speech.start(s.config.kind.language, object : SpeechListener {
                override fun onPartial(text: String) = answer(question.id, join(before, text))
                override fun onFinal(text: String) {
                    answer(question.id, join(before, text))
                    _state.update { it.copy(recording = false) }
                }
            }, settings.settings.first().speechRate.silenceMs)
            // Ends without words (silence, error): no onFinal, just stops listening.
            speech.state.first { it.listening == null }
            _state.update { it.copy(recording = false) }
        }
    }

    private fun join(before: String, more: String) = listOf(before, more).filter { it.isNotBlank() }.joinToString(" ")

    fun clearAnswer(questionId: String) = updateSession { it.copy(answers = it.answers - questionId) }

    fun requestSubmit() = _state.update { it.copy(confirmSubmit = true) }
    fun cancelSubmit() = _state.update { it.copy(confirmSubmit = false) }

    /** Stops the voice and microphone (tab switch, leaving the screen, next question). */
    fun stopVoice() {
        if (_state.value.recording) speech.stop()
        speaker.stop()
        _state.update { it.copy(recording = false) }
    }

    private fun updateSession(change: (ExamSession) -> ExamSession) {
        val s = _state.value.session ?: return
        if (_state.value.screen != ExamScreen.SESSION) return // handed in: answers are final
        val new = change(s)
        _state.update { it.copy(session = new) }
        // Saved shortly after the last change (typing writes once, not per letter).
        saving?.cancel()
        saving = viewModelScope.launch {
            delay(400.milliseconds)
            store.saveSession(new)
        }
    }

    private fun runTimer() {
        timer?.cancel()
        timer = viewModelScope.launch {
            while (true) {
                val session = _state.value.session ?: return@launch
                val left = session.deadline - System.currentTimeMillis()
                _state.update { it.copy(remainingMs = left.coerceAtLeast(0)) }
                if (left <= 0) {
                    submit(auto = true) // time is up: handed in as it is
                    return@launch
                }
                delay(500.milliseconds)
            }
        }
    }

    // --- Marking ------------------------------------------------------------------------------

    /** Hands in the exam: answers become final, then they are marked. */
    fun submit(auto: Boolean = false) {
        val session = _state.value.session ?: return
        if (_state.value.screen == ExamScreen.MARKING) return
        timer?.cancel()
        saving?.cancel()
        stopVoice()
        _state.update { it.copy(screen = ExamScreen.MARKING, confirmSubmit = false) }
        work = viewModelScope.launch {
            val submittedAt = minOf(System.currentTimeMillis(), session.deadline)
            val objective = session.questions.filter { it.objective }.map { markObjective(it, session.answers[it.id]) }
            val result = assess(
                ExamResult(
                    id = session.id,
                    config = session.config,
                    date = submittedAt,
                    durationMs = submittedAt - session.startedAt,
                    questions = session.questions,
                    answers = session.answers,
                    marks = objective,
                    autoSubmitted = auto,
                ),
            )
            store.saveSession(null)
            val results = store.saveResult(result)
            _state.update { it.copy(session = null, result = result, results = results, screen = ExamScreen.RESULT) }
        }
    }

    /** Writing and speaking marks after a failed assessment (\"Assess again\" on the result). */
    fun assessAgain(result: ExamResult) {
        if (work?.isActive == true) return
        _state.update { it.copy(screen = ExamScreen.MARKING) }
        work = viewModelScope.launch {
            val again = assess(result.copy(marks = result.marks.filter { m -> result.questions.first { it.id == m.questionId }.objective }))
            val results = store.saveResult(again)
            _state.update { it.copy(result = again, results = results, screen = ExamScreen.RESULT) }
        }
    }

    /**
     * [result] with marks for the writing and speaking answers and the AI report. Empty answers
     * get 0 without asking. When the AI fails, they get 0 for now, marked as not assessed.
     */
    private suspend fun assess(result: ExamResult): ExamResult {
        val subjective = result.questions.filter { !it.objective }
        val answered = subjective.filter { !result.answers[it.id].isNullOrBlank() }
        val config = result.config
        val assessment = catchingNonCancel {
            assistant.examAssessment(
                language = config.kind.language,
                style = config.kind.style,
                level = config.levelForAi,
                answers = answered.joinToString("\n") { q ->
                    "id: ${q.id} | section: ${q.skill.name.lowercase()} | task: ${q.prompt} | criteria: ${q.criteria} | " +
                        "max marks: ${q.maxMarks} | answer: «${result.answers[q.id]}»"
                }.ifEmpty { "(none)" },
                objective = objectiveSummary(result),
            )
        }
        val ai = assessment.getOrNull()
        val subjectiveMarks = subjective.map { q ->
            val item = ai?.items?.firstOrNull { it.id.trim() == q.id }
            when {
                result.answers[q.id].isNullOrBlank() -> QuestionMark(q.id, 0.0, q.maxMarks, feedback = NO_ANSWER)
                item == null -> QuestionMark(q.id, 0.0, q.maxMarks, feedback = NOT_ASSESSED)
                else -> QuestionMark(
                    q.id,
                    (item.marks.coerceIn(0.0, q.maxMarks.toDouble()) * 2).roundToInt() / 2.0, // half marks
                    q.maxMarks,
                    feedback = item.feedback.trim(),
                    correction = item.correction.trim(),
                    criteria = item.criteria.mapValues { it.value.roundToInt().coerceIn(0, 10) },
                )
            }
        }
        val report = ai?.report?.let {
            ExamReport(it.summary, it.strengths, it.improvements, it.vocabulary, it.grammar, it.study)
        }
        val ordered = (result.marks + subjectiveMarks).sortedBy { m -> result.questions.indexOfFirst { it.id == m.questionId } }
        return result.copy(marks = ordered, report = report, aiAssessed = answered.isEmpty() || ai != null)
    }

    /** "Listening 3/4, Reading 2/4. Wrong: …" for the AI's report. */
    private fun objectiveSummary(result: ExamResult): String {
        val bySkill = result.marks.groupBy { m -> result.questions.first { it.id == m.questionId }.skill }
        val scores = bySkill.entries.joinToString { (skill, ms) -> "${skill.name.lowercase()} ${ms.count { it.correct == true }}/${ms.size}" }
        val wrong = result.marks.filter { it.correct == false }.take(8).joinToString("; ") { m ->
            val q = result.questions.first { it.id == m.questionId }
            "\"${q.prompt}\" answered «${result.answers[q.id].orEmpty()}», correct «${q.answer}»"
        }
        return if (wrong.isEmpty()) scores else "$scores. Wrong: $wrong"
    }

    override fun onCleared() {
        stopVoice()
        // An open exam is saved on every change; one last time for a pending save.
        _state.value.session?.let { s -> if (_state.value.screen == ExamScreen.SESSION) runBlocking { store.saveSession(s) } }
    }

    companion object {
        const val PLAY_ID = "exam"
        /** Shown as feedback (English like the AI's): these marks weren't given by the examiner. */
        const val NO_ANSWER = "No answer was given."
        const val NOT_ASSESSED = "Not assessed yet: the AI examiner could not be reached. Use “Assess again”."

        private val TOPICS = listOf(
            "work", "travel", "health", "environment", "technology", "education", "city life", "shopping",
            "family", "free time", "food", "housing", "media", "sport", "culture", "science", "transport",
        )
    }
}
