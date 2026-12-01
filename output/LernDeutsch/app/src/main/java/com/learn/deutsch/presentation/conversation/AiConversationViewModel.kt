package com.learn.deutsch.presentation.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.ai.AiException
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.catchingNonCancel
import com.learn.deutsch.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.ChatMessage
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
import kotlin.time.Duration.Companion.seconds

data class AiChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val language: Language,
    val translation: String = "",
    val correction: String = "",
    val loading: Boolean = false,
    val error: UiText? = null,
)

data class AiConversationUiState(
    val practiceLanguage: Language = Language.GERMAN,
    val micLanguage: Language = Language.GERMAN,
    val messages: List<AiChatMessage> = emptyList(),
    val partial: String = "",
    val listening: Boolean = false,
    val autoSpeak: Boolean = true,
    val sending: Boolean = false,
    val cooldownSeconds: Int = 0,
)

@HiltViewModel
class AiConversationViewModel @Inject constructor(
    private val assistant: AiAssistant,
    private val speech: SpeechInput,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AiConversationUiState())
    val state: StateFlow<AiConversationUiState> = _state.asStateFlow()
    val speechState = speech.state
    val ttsState = speaker.state

    private var nextId = 0L
    private var requestJob: Job? = null
    private var cooldownJob: Job? = null

    fun setPracticeLanguage(language: Language) = _state.update {
        it.copy(practiceLanguage = language, micLanguage = language)
    }

    fun setMicLanguage(language: Language) = _state.update { it.copy(micLanguage = language) }

    fun setAutoSpeak(enabled: Boolean) = _state.update { it.copy(autoSpeak = enabled) }

    fun toggleListening() {
        val s = _state.value
        if (speech.state.value.listening != null && s.listening) {
            speech.stop()
            _state.update { it.copy(listening = false, partial = "") }
            return
        }
        if (s.sending || s.cooldownSeconds > 0) return
        speaker.stop()
        speech.clearError()
        _state.update { it.copy(listening = true, partial = "") }
        speech.start(s.micLanguage, object : SpeechListener {
            override fun onPartial(text: String) = _state.update { it.copy(partial = text) }
            override fun onFinal(text: String) {
                _state.update { it.copy(listening = false, partial = "") }
                send(text)
            }
        })
    }

    fun send(text: String) {
        val input = text.trim()
        val s = _state.value
        if (input.isEmpty() || s.sending || s.cooldownSeconds > 0) return

        speaker.stop()
        val history = s.messages
            .filter { !it.loading && it.error == null && it.text.isNotBlank() }
            .map { m -> ChatMessage(if (m.fromUser) "user" else "assistant", m.text) }

        val userMsg = AiChatMessage(
            id = nextId++,
            fromUser = true,
            text = input,
            language = s.micLanguage,
        )
        val aiMsgId = nextId++
        val pendingAiMsg = AiChatMessage(
            id = aiMsgId,
            fromUser = false,
            text = "",
            language = s.practiceLanguage,
            loading = true,
        )
        _state.update { it.copy(messages = it.messages + userMsg + pendingAiMsg, sending = true) }

        requestJob = viewModelScope.launch {
            catchingNonCancel { assistant.converse(history, s.practiceLanguage, input) }
                .onSuccess { reply ->
                    updateMessage(aiMsgId) {
                        it.copy(
                            text = reply.reply,
                            translation = reply.translation,
                            correction = reply.correction,
                            loading = false,
                        )
                    }
                    _state.update { it.copy(sending = false) }
                    if (_state.value.autoSpeak && reply.reply.isNotBlank()) {
                        speak(
                            AiChatMessage(
                                id = aiMsgId,
                                fromUser = false,
                                text = reply.reply,
                                language = s.practiceLanguage,
                            )
                        )
                    }
                }
                .onFailure { e ->
                    val retrySeconds = (e as? AiException)?.retryAfterSeconds
                    if (retrySeconds != null && retrySeconds > 0) {
                        startCooldown(retrySeconds)
                    }
                    updateMessage(aiMsgId) {
                        it.copy(
                            loading = false,
                            error = e.toUiText(R.string.error_ai_failed),
                        )
                    }
                    _state.update { it.copy(sending = false) }
                }
        }
    }

    fun speak(message: AiChatMessage) {
        if (message.text.isBlank()) return
        val id = speakId(message)
        if (speaker.state.value.speakingId == id) {
            speaker.stop()
            return
        }
        viewModelScope.launch {
            speaker.speak(message.text, message.language, settings.settings.first().speechRate.rate, id)
        }
    }

    /** Stops the microphone and speaker, which are shared with the interpreter tab, whoever started them. */
    fun stopActiveVoice() {
        speech.stop()
        speaker.stop()
        _state.update { it.copy(listening = false, partial = "") }
    }

    fun clear() {
        requestJob?.cancel()
        speech.stop()
        speaker.stop()
        _state.update { it.copy(messages = emptyList(), partial = "", listening = false, sending = false) }
    }

    fun dismissMessages() {
        speech.clearError()
        speaker.clearNotice()
    }

    private fun startCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            for (remaining in seconds downTo 1) {
                _state.update { it.copy(cooldownSeconds = remaining) }
                delay(1.seconds)
            }
            _state.update { it.copy(cooldownSeconds = 0) }
        }
    }

    private fun updateMessage(id: Long, transform: (AiChatMessage) -> AiChatMessage) =
        _state.update { s -> s.copy(messages = s.messages.map { if (it.id == id) transform(it) else it }) }

    override fun onCleared() {
        requestJob?.cancel()
        cooldownJob?.cancel()
        speech.stop()
        speaker.stop()
    }

    companion object {
        fun speakId(m: AiChatMessage) = "ai_chat:${m.id}"
    }
}
