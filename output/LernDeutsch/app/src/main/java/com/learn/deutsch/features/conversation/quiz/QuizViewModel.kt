package com.learn.deutsch.features.conversation.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.speech.SpeechListener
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
 * [mode] null = Random mix (a different game type each round). [correct] is null until the
 * current round is answered. [roundNo] counts from 1 to [ROUNDS_PER_GAME]; [finished] after that.
 * [heard] is what the microphone heard for a "Say it" round.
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
)

@HiltViewModel
class QuizViewModel @Inject constructor(
    private val speech: SpeechInput,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(QuizUiState())
    val state: StateFlow<QuizUiState> = _state.asStateFlow()
    val speechState = speech.state

    /** Picks a game (null = Random mix) and starts a new session. */
    fun setMode(mode: GameType?) {
        stopVoice()
        _state.value = QuizUiState(mode = mode, round = newRound(mode ?: GameType.entries.random()))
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
            round = newRound(s.mode ?: (GameType.entries - s.round.type).random()),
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
        const val SPEAK_ID = "game"
    }
}
