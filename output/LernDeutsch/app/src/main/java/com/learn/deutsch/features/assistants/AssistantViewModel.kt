package com.learn.deutsch.features.assistants

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAnswer
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.speech.SpeechListener
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.tts.toggle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * [target] is the language picked for the next question. [answerLanguage] is the language the
 * current [answer] was written in; it is kept separately because [target] can change afterward,
 * and the answer must still be labeled and read aloud in its own language.
 */
data class AssistantUiState(
    val question: String = "",
    val target: Language = Language.GERMAN,
    val loading: Boolean = false,
    /** True when the current [loading] was started by pull-to-refresh (spinner, no skeleton). */
    val refreshing: Boolean = false,
    val answer: AiAnswer? = null,
    val answerLanguage: Language = Language.GERMAN,
    val error: UiText? = null,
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

    fun ask(refresh: Boolean = false) {
        val s = _state.value
        if (s.question.isBlank() || s.loading) return
        _state.update { it.copy(loading = true, refreshing = refresh, error = null) }
        job = viewModelScope.launch {
            catchingNonCancel { assistant.ask(s.question.trim(), s.target) }
                .onSuccess { a -> _state.update { it.copy(loading = false, answer = a, answerLanguage = s.target) } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.toUiText(R.string.error_ai_failed)) } }
        }
    }

    fun cancel() {
        job?.cancel()
        _state.update { it.copy(loading = false) }
    }

    fun speakTranslation() {
        val s = _state.value
        val text = s.answer?.translation ?: return
        speaker.toggle(SPEAK_ID, text) {
            viewModelScope.launch { speaker.speak(text, s.answerLanguage, settings.settings.first().speechRate.rate, SPEAK_ID) }
        }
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
