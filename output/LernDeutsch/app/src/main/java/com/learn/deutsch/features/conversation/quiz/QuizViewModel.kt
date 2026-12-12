package com.learn.deutsch.features.conversation.quiz

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.presentation.automate.TOPICS
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.TopicPhotos
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.speech.SpeechListener
import com.learn.deutsch.utils.tts.Speaker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * [mode] null = Random mix (a different quiz type each round). [correct] is null until the
 * current round is answered. [roundNo] counts from 1 to [ROUNDS_PER_QUIZ]; [finished] after that.
 * [heard] is what the microphone heard for a "Say it" round. [pictures]: downloaded photos by URL.
 */
data class QuizUiState(
    val mode: QuizType? = null,
    val round: Round = newRound(QuizType.entries.random()),
    val roundNo: Int = 1,
    val score: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val correct: Boolean? = null,
    val finished: Boolean = false,
    val heard: String = "",
    val pictures: Map<String, ImageBitmap> = emptyMap(),
)

@HiltViewModel
class QuizViewModel @Inject constructor(
    private val speech: SpeechInput,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
    private val assistant: AiAssistant,
    private val photos: TopicPhotos,
) : ViewModel() {
    private val _state = MutableStateFlow(QuizUiState())
    val state: StateFlow<QuizUiState> = _state.asStateFlow()
    val speechState = speech.state

    /**
     * The AI's words and sentences of a random topic, fetched together ([fetchNouns] →
     * [AiAssistant.quizNouns]). Empty until then (offline, AI error): only then do rounds use the
     * built-in [NOUNS] / [SENTENCES].
     */
    private var nouns = emptyList<Noun>()
    private var sentences = emptyList<Pair<String, String>>()
    private var fetch: Job? = null

    /** Questions already asked in this quiz, so none comes twice. */
    private val asked = mutableSetOf(_state.value.round.key)

    /**
     * German words and sentences ever asked (saved across app starts), oldest first: rounds skip
     * them, and the AI is told to avoid them, so each quiz brings new ones.
     */
    private val used = linkedSetOf<String>().apply { addAll(_state.value.round.asked) }

    init {
        viewModelScope.launch {
            val now = used.toList()
            used.clear()
            used += settings.quizSeen()
            used.removeAll(now.toSet())
            used += now
            fetchNouns() // after loading, so the AI avoids them too
        }
    }

    /** A round of [type] not asked yet in this quiz (after 20 tries a repeat is allowed). */
    private fun freshRound(type: QuizType): Round {
        val r = (1..20).asSequence()
            .map { newRound(type, nouns = nouns, sentences = sentences, exclude = used) }
            .firstOrNull { asked.add(it.key) }
            ?: newRound(type, nouns = nouns, sentences = sentences, exclude = used)
        used.removeAll(r.asked.toSet()) // re-added at the end: the newest last
        used += r.asked
        val seen = used.toList()
        viewModelScope.launch { settings.setQuizSeen(seen) }
        // Ask for more before the new words or sentences run out, instead of repeating old ones.
        val low = nouns.count { it.word !in used } < 4 || sentences.count { it.first !in used } < 2
        if (low && fetch?.isActive != true) fetchNouns()
        return r
    }

    /**
     * Asks the AI for words and sentences of a new topic; on error (offline, limit) the current ones stay.
     * A noun without emoji gets a Wikipedia photo of its English word, or no picture at all.
     */
    private fun fetchNouns() {
        fetch?.cancel()
        fetch = viewModelScope.launch {
            val avoid = used.toList().takeLast(AVOID_MAX)
            val got = runCatching { assistant.quizNouns(TOPICS.random(), avoid) }.getOrNull() ?: return@launch
            if (got.sentences.size >= 3) sentences = got.sentences.map { it.german to it.english }
            if (got.nouns.size < 4) return@launch
            val withPhotos = got.nouns.map { n ->
                async {
                    val pic = n.urlOrEmoji
                    if (pic.isNotBlank() && !pic.startsWith("http")) return@async n to null // an emoji
                    val url = pic.ifBlank { photos.firstPhotoUrl(n.english) ?: "" }
                    val bitmap = url.takeIf { it.isNotBlank() }?.let { photos.bitmap(it) }?.asImageBitmap()
                    if (bitmap == null) n.copy(urlOrEmoji = "") to null else n.copy(urlOrEmoji = url) to (url to bitmap)
                }
            }.awaitAll()
            nouns = withPhotos.map { it.first }
            // A first round still untouched was made from the old words: swap it for a new one.
            val s0 = _state.value
            val swap = s0.roundNo == 1 && s0.correct == null && !s0.finished
            val round = if (swap) freshRound(s0.mode ?: QuizType.entries.random()) else s0.round
            // Keep only the current round's photo from the old words, so memory doesn't grow.
            _state.update { s ->
                s.copy(
                    round = round,
                    heard = if (swap) "" else s.heard,
                    pictures = s.pictures.filterKeys { it == round.picture } + withPhotos.mapNotNull { it.second },
                )
            }
            if (swap) speakIfListening()
        }
    }

    /** Picks a quiz type (null = Random mix) and starts a new session with words of a new topic. */
    fun setMode(mode: QuizType?) {
        stopVoice()
        asked.clear()
        _state.value = QuizUiState(mode = mode, round = freshRound(mode ?: QuizType.entries.random()), pictures = _state.value.pictures)
        fetchNouns()
        speakIfListening()
    }

    fun restart() = setMode(_state.value.mode)

    /** Records the answer of the current round (only the first one counts). */
    fun answer(correct: Boolean) {
        if (_state.value.correct != null) return
        stopVoice()
        _state.update {
            val streak = if (correct) it.streak + 1 else 0
            it.copy(
                correct = correct,
                score = it.score + if (correct) 1 else 0,
                streak = streak,
                bestStreak = maxOf(it.bestStreak, streak),
            )
        }
    }

    fun next() {
        val s = _state.value
        if (s.roundNo >= ROUNDS_PER_QUIZ) {
            _state.value = s.copy(finished = true)
            return
        }
        _state.value = s.copy(
            // Random mix never repeats the quiz type just played.
            round = freshRound(s.mode ?: (QuizType.entries - s.round.type).random()),
            roundNo = s.roundNo + 1,
            correct = null,
            heard = "",
        )
        speakIfListening()
    }

    /** Reads [text] aloud in German (Listen and Write rounds, and the 🔊 on answers). */
    fun speak(text: String) = viewModelScope.launch {
        speaker.speak(text, Language.GERMAN, settings.settings.first().speechRate.rate, SPEAK_ID)
    }

    /** "Say it": listens in German; what is heard fills [QuizUiState.heard]. Tap again to stop. */
    fun toggleMic() {
        if (speech.state.value.listening != null) return speech.stop()
        speaker.stop()
        speech.start(Language.GERMAN, object : SpeechListener {
            override fun onPartial(text: String) = _state.update { it.copy(heard = text) }
            override fun onFinal(text: String) = _state.update { it.copy(heard = text) }
        })
    }

    fun setHeard(text: String) = _state.update { it.copy(heard = text) }

    /** Called when leaving the tab: the microphone and speaker are shared with other screens. */
    fun stopVoice() {
        speech.stop()
        speaker.stop()
    }

    private fun speakIfListening() {
        _state.value.round.audio?.let(::speak)
    }

    override fun onCleared() = stopVoice()

    companion object {
        const val SPEAK_ID = "quiz"

        /** Most recent words sent to the AI to avoid (keeps the prompt short). */
        const val AVOID_MAX = 80
    }
}
