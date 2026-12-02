package com.learn.deutsch.presentation.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAnswer
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.catchingNonCancel
import com.learn.deutsch.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.speech.SpeechInput
import com.learn.deutsch.speech.SpeechListener
import com.learn.deutsch.tts.Speaker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

/**
 * [target] is the language picked for the next question. [answerLanguage] is the language the
 * current [answer] was written in; it is kept separately because [target] can change afterward,
 * and the answer must still be labeled and read aloud in its own language.
 */
data class AssistantUiState(
    val question: String = "",
    val target: Language = Language.GERMAN,
    val loading: Boolean = false,
    val answer: AiAnswer? = null,
    val answerLanguage: Language = Language.GERMAN,
    val error: UiText? = null,
    val cooldownSeconds: Int = 0,
    /** Language the microphone listens in; the spoken words fill [question]. */
    val micLanguage: Language = Language.ENGLISH,
)

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val assistant: AiAssistant,
    private val speech: SpeechInput,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()
    val ttsState = speaker.state
    val speechState = speech.state
    private var job: Job? = null
    private var cooldownJob: Job? = null

    fun setQuestion(q: String) = _state.update { it.copy(question = q) }
    fun setTarget(l: Language) = _state.update { it.copy(target = l) }
    fun setMicLanguage(l: Language) = _state.update { it.copy(micLanguage = l) }

    /** Voice input: what is heard replaces the question as it is spoken. Tap again to stop. */
    fun toggleMic() {
        if (speech.state.value.listening != null) {
            speech.stop()
            return
        }
        speaker.stop()
        speech.start(_state.value.micLanguage, object : SpeechListener {
            override fun onPartial(text: String) = setQuestion(text)
            override fun onFinal(text: String) = setQuestion(text)
        })
    }

    fun ask() {
        val s = _state.value
        if (s.question.isBlank() || s.loading || s.cooldownSeconds > 0) return
        _state.update { it.copy(loading = true, error = null) }
        job = viewModelScope.launch {
            catchingNonCancel { assistant.ask(s.question.trim(), s.target) }
                .onSuccess { a -> _state.update { it.copy(loading = false, answer = a, answerLanguage = s.target) } }
                .onFailure { e ->
                    val retrySeconds = (e as? com.learn.deutsch.ai.AiException)?.retryAfterSeconds
                    if (retrySeconds != null && retrySeconds > 0) {
                        startCooldown(retrySeconds)
                    }
                    _state.update { it.copy(loading = false, error = e.toUiText(R.string.error_ai_failed)) }
                }
        }
    }

    private fun startCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            for (remaining in seconds downTo 1) {
                _state.update { it.copy(cooldownSeconds = remaining) }
                delay(1000.milliseconds)
            }
            _state.update { it.copy(cooldownSeconds = 0) }
        }
    }

    fun cancel() {
        job?.cancel()
        _state.update { it.copy(loading = false) }
    }

    fun speakTranslation() {
        val s = _state.value
        val text = s.answer?.translation ?: return
        if (speaker.state.value.speakingId == SPEAK_ID) {
            speaker.stop()
            return
        }
        viewModelScope.launch { speaker.speak(text, s.answerLanguage, settings.settings.first().speechRate.rate, SPEAK_ID) }
    }

    /** Dismisses the banner, whichever message it shows (AI error or speech notice). */
    fun dismissMessages() {
        _state.update { it.copy(error = null) }
        speech.clearError()
        speaker.clearNotice()
    }

    override fun onCleared() = speech.stop()

    companion object {
        const val SPEAK_ID = "assistant"
    }
}
