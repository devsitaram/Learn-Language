package com.learn.deutsch.presentation.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.catchingNonCancel
import com.learn.deutsch.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.ChatMessage
import com.learn.deutsch.speech.SpeechInput
import com.learn.deutsch.speech.SpeechListener
import com.learn.deutsch.tts.Speaker
import com.learn.deutsch.tts.toggle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

data class AiChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val language: Language,
    val translation: String = "",
    val correction: String = "",
    /** Speaking Coach feedback on the user's previous turn (empty / null in Talk with AI). */
    val better: String = "",
    val pronunciationTips: List<String> = emptyList(),
    val fluency: Int? = null,
    val pronunciationScore: Int? = null,
    /** Answered by the on-device model (no internet). */
    val offline: Boolean = false,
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
)

@HiltViewModel
open class AiConversationViewModel @Inject constructor(
    private val assistant: AiAssistant,
    private val speech: SpeechInput,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(AiConversationUiState())
    val state: StateFlow<AiConversationUiState> = _state.asStateFlow()
    val speechState = speech.state
    val ttsState = speaker.state

    /** Speaking Coach mode: the AI also scores and corrects every spoken turn. */
    protected open val coach = false
    private var requestJob: Job? = null

    fun setPracticeLanguage(language: Language) = _state.update {
        it.copy(practiceLanguage = language, micLanguage = language)
    }

    fun setMicLanguage(language: Language) = _state.update { it.copy(micLanguage = language) }

    fun setAutoSpeak(enabled: Boolean) = _state.update { it.copy(autoSpeak = enabled) }

    /**
     * Voice turn: listens until the user has been silent for a moment (1.5 s at Fast listening
     * speed, 2 s at Normal and Slow; short pauses mid-sentence are fine), then sends everything
     * that was said. Tapping stop sends what was heard so far; silence alone sends nothing.
     */
    fun toggleListening() {
        val s = _state.value
        if (speech.state.value.listening != null && s.listening) {
            val heard = s.partial
            speech.stop()
            _state.update { it.copy(listening = false, partial = "") }
            send(heard)
            return
        }
        if (s.sending) return
        speaker.stop()
        speech.clearError()
        _state.update { it.copy(listening = true, partial = "") }
        viewModelScope.launch {
            val silenceMs = settings.settings.first().speechRate.silenceMs
            speech.start(s.micLanguage, object : SpeechListener {
                override fun onPartial(text: String) = _state.update { it.copy(partial = text) }
                override fun onFinal(text: String) {
                    _state.update { it.copy(listening = false, partial = "") }
                    send(text)
                }
            }, silenceMs)
        }
    }

    fun send(text: String) {
        val input = text.trim()
        val s = _state.value
        if (input.isEmpty() || s.sending) return

        speaker.stop()
        val history = s.messages
            .filter { !it.loading && it.error == null && it.text.isNotBlank() }
            .map { m -> ChatMessage(if (m.fromUser) "user" else "assistant", m.text) }

        val userMsg = AiChatMessage(
            id = nextId(),
            fromUser = true,
            text = input,
            language = s.micLanguage,
        )
        val aiMsgId = nextId()
        val pendingAiMsg = AiChatMessage(
            id = aiMsgId,
            fromUser = false,
            text = "",
            language = s.practiceLanguage,
            loading = true,
        )
        _state.update { it.copy(messages = it.messages + userMsg + pendingAiMsg, sending = true) }

        requestJob = viewModelScope.launch {
            // On-device model: the reply appears while it is written and is read aloud as soon as
            // it is complete, instead of after the translation and tips are written too.
            var spoken = false
            var finished = false
            val onReply = { text: String, complete: Boolean ->
                viewModelScope.launch {
                    if (finished) return@launch
                    if (text.isNotBlank()) updateMessage(aiMsgId) { it.copy(text = text, loading = false) }
                    if (complete && !spoken && _state.value.autoSpeak && text.isNotBlank()) {
                        spoken = true
                        speak(AiChatMessage(id = aiMsgId, fromUser = false, text = text, language = s.practiceLanguage))
                    }
                }
                Unit
            }
            catchingNonCancel { assistant.converse(history, s.practiceLanguage, input, coach, onReply) }
                .onSuccess { reply ->
                    finished = true
                    updateMessage(aiMsgId) {
                        it.copy(
                            text = reply.reply,
                            translation = reply.translation,
                            correction = reply.correction,
                            better = reply.better,
                            pronunciationTips = reply.pronunciation.filter(String::isNotBlank),
                            fluency = reply.fluency?.coerceIn(0, 100),
                            pronunciationScore = reply.pronunciationScore?.coerceIn(0, 100),
                            offline = reply.offline,
                            loading = false,
                        )
                    }
                    _state.update { it.copy(sending = false) }
                    if (!spoken && _state.value.autoSpeak && reply.reply.isNotBlank()) {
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
                    finished = true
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
        speaker.toggle(id, message.text) {
            viewModelScope.launch {
                speaker.speak(message.text, message.language, settings.settings.first().speechRate.rate, id)
            }
        }
    }

    /** Stops the microphone and speaker, which are shared with the interpreter tab, whoever started them. */
    fun stopActiveVoice() {
        speech.stop()
        speaker.pause() // whichever tab was reading; its ▶ button continues it later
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

    private fun updateMessage(id: Long, transform: (AiChatMessage) -> AiChatMessage) =
        _state.update { s -> s.copy(messages = s.messages.map { if (it.id == id) transform(it) else it }) }

    override fun onCleared() {
        requestJob?.cancel()
        speech.stop()
        speaker.stop()
    }

    companion object {
        fun speakId(m: AiChatMessage) = "ai_chat:${m.id}"

        /** Shared by Talk with AI and the Coach, so their read-aloud ids never collide. */
        private val ids = AtomicLong()
        private fun nextId() = ids.getAndIncrement()
    }
}

/** Speaking Coach: the same voice conversation, but every turn is corrected and scored. */
@HiltViewModel
class CoachViewModel @Inject constructor(
    assistant: AiAssistant,
    speech: SpeechInput,
    speaker: Speaker,
    settings: SettingsRepository,
) : AiConversationViewModel(assistant, speech, speaker, settings) {
    override val coach = true
}
