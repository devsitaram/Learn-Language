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
 * [mode] null = Random mix (a different game type each round). [correct] is null until the
 * current round is answered. [roundNo] counts from 1 to [ROUNDS_PER_GAME]; [finished] after that.
 * [heard] is what the microphone heard for a "Say it" round. [pictures]: downloaded photos by URL.
 */
data class QuizUiState(
    val mode: GameType? = null,
    val round: Round = newRound(GameType.entries.random()),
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

    /** Words and sentences for the rounds: the built-in ones until the AI sends some of a random topic. */
    private var nouns = NOUNS
    private var sentences = SENTENCES
    private var fetch: Job? = null

    /** Questions already asked in this game, so none comes twice. */
    private val asked = mutableSetOf(_state.value.round.key)

    init { fetchNouns() }

    /** A round of [type] not asked yet in this game (after 20 tries a repeat is allowed). */
    private fun freshRound(type: GameType): Round {
        repeat(20) {
            val r = newRound(type, nouns = nouns, sentences = sentences)
            if (asked.add(r.key)) return r
        }
        return newRound(type, nouns = nouns, sentences = sentences)
    }

    /**
     * Asks the AI for words and sentences of a new topic; on error (offline, limit) the current ones stay.
     * A noun without emoji gets a Wikipedia photo of its English word, or no picture at all.
     */
    private fun fetchNouns() {
        fetch?.cancel()
        fetch = viewModelScope.launch {
            val got = runCatching { assistant.quizNouns(TOPICS.random()) }.getOrNull() ?: return@launch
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
            // Keep only the current round's photo from the old words, so memory doesn't grow.
            _state.update { s ->
                s.copy(pictures = s.pictures.filterKeys { it == s.round.picture } + withPhotos.mapNotNull { it.second })
            }
        }
    }

    /** Picks a game (null = Random mix) and starts a new session with words of a new topic. */
    fun setMode(mode: GameType?) {
        stopVoice()
        asked.clear()
        _state.value = QuizUiState(mode = mode, round = freshRound(mode ?: GameType.entries.random()), pictures = _state.value.pictures)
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
        if (s.roundNo >= ROUNDS_PER_GAME) {
            _state.value = s.copy(finished = true)
            return
        }
        _state.value = s.copy(
            // Random mix never repeats the game just played.
            round = freshRound(s.mode ?: (GameType.entries - s.round.type).random()),
            roundNo = s.roundNo + 1,
            correct = null,
            heard = "",
        )
        speakIfListening()
    }

    /** Reads [text] aloud in German (Listen rounds, and the 🔊 on answers). */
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
        (_state.value.round as? Round.Choice)?.spoken?.let(::speak)
    }

    override fun onCleared() = stopVoice()

    companion object {
        const val SPEAK_ID = "quiz"
    }
}
