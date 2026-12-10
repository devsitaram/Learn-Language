package com.learn.deutsch.features.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.ChatMessage
import com.learn.deutsch.utils.speech.SpeechInput
import com.learn.deutsch.utils.speech.SpeechListener
import com.learn.deutsch.utils.tts.Speaker
import com.learn.deutsch.utils.tts.toggle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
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
    /** Hands-free conversation running (Coach): listen → answer aloud → listen, until stopped. */
    val voiceSession: Boolean = false,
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

    // --- Hands-free conversation (like a voice chat): one tap starts it, it runs until stopped. ---

    private var sessionJob: Job? = null

    /** The mic button in hands-free mode: starts the conversation, or stops it. */
    fun toggleVoiceSession() = if (_state.value.voiceSession) endVoiceSession() else startVoiceSession()

    /**
     * Listens until the user stops talking, sends it, waits for the answer to be read aloud, and
     * listens again, over and over. Silence just keeps listening. It ends on [endVoiceSession]
     * (mic tapped, screen or tab left, app in the background) or on a mic / AI error, which is shown.
     */
    private fun startVoiceSession() {
        speaker.stop()
        speech.clearError()
        _state.update { it.copy(voiceSession = true) }
        sessionJob = viewModelScope.launch {
            try {
                while (_state.value.voiceSession) {
                    val heard = listenOnce()
                    if (heard == null) {
                        if (speech.state.value.error != null) break // mic or recognizer problem: stop, show it
                        continue // nothing said: keep listening
                    }
                    send(heard)
                    _state.first { !it.sending }
                    val answer = _state.value.messages.lastOrNull()
                    if (answer == null || answer.fromUser || answer.error != null) break // AI error: shown in the bubble
                    if (_state.value.autoSpeak) awaitSpoken(answer)
                }
            } finally {
                _state.update { it.copy(voiceSession = false, listening = false, partial = "") }
            }
        }
    }

    /** Stops the hands-free conversation: microphone, any answer being read aloud, and the loop. */
    fun endVoiceSession() {
        val job = sessionJob ?: return
        sessionJob = null
        job.cancel()
        speech.stop()
        speaker.stop()
        _state.update { it.copy(voiceSession = false, listening = false, partial = "") }
    }

    /** One turn of listening until silence; the words, or null when nothing was said or it failed. */
    private suspend fun listenOnce(): String? {
        val silenceMs = settings.settings.first().speechRate.silenceMs
        val heard = CompletableDeferred<String?>()
        _state.update { it.copy(listening = true, partial = "") }
        speech.start(_state.value.micLanguage, object : SpeechListener {
            override fun onPartial(text: String) = _state.update { it.copy(partial = text) }
            override fun onFinal(text: String) { heard.complete(text) }
        }, silenceMs)
        // Without words (silence, error) SpeechInput just stops listening, with no onFinal. Its
        // "stopped" comes just before onFinal, so the null waits a moment for the words to win.
        val ended = viewModelScope.launch {
            speech.state.first { it.listening == null }
            delay(300.milliseconds)
            heard.complete(null)
        }
        return try {
            heard.await()
        } finally {
            ended.cancel()
            if (speech.state.value.listening != null) speech.stop() // cancelled while listening
            _state.update { it.copy(listening = false, partial = "") }
        }
    }

    /** Waits while [message] is read aloud, so the microphone never hears the app's own voice. */
    private suspend fun awaitSpoken(message: AiChatMessage) {
        val id = speakId(message)
        // Reading starts a moment after the answer arrives (or already while it was written).
        withTimeoutOrNull(3.seconds) { speaker.state.first { it.speakingId == id } } ?: return
        speaker.state.first { it.speakingId != id }
    }

    /** Stops the microphone and speaker, which are shared with the interpreter tab, whoever started them. */
    fun stopActiveVoice() {
        endVoiceSession()
        speech.stop()
        speaker.pause() // whichever tab was reading; its ▶ button continues it later
        _state.update { it.copy(listening = false, partial = "") }
    }

    fun clear() {
        endVoiceSession()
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
        sessionJob?.cancel()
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
