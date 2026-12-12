package com.learn.deutsch.features.conversation

import androidx.annotation.StringRes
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
import kotlinx.coroutines.job
import kotlin.time.Duration.Companion.milliseconds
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
    /** Coach: sentences the user could say next (tap to hear them). */
    val suggestions: List<String> = emptyList(),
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
    /** Coach: the learner's CEFR level and what they practise. */
    val level: String = "A1",
    val mode: CoachMode = CoachMode.FREE,
)

/** What the Coach practises; [topic] tells the AI. */
enum class CoachMode(@param:StringRes val label: Int, val topic: String) {
    FREE(R.string.coach_mode_free, "free conversation about anything the learner likes"),
    DAILY(R.string.coach_mode_daily, "everyday life: family, home, food, shopping, work, hobbies"),
    TRAVEL(R.string.coach_mode_travel, "travel: tickets, hotel, directions, restaurant, sightseeing"),
    INTERVIEW(R.string.coach_mode_interview, "a job interview; you are the interviewer, ask typical interview questions"),
    EXAM(R.string.coach_mode_exam, "Goethe-Zertifikat-style speaking exam tasks at the learner's level: introduce yourself, ask and answer questions, plan something together"),
}

val COACH_LEVELS = listOf("A1", "A2", "B1", "B2", "C1", "C2")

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
    fun setLevel(level: String) = _state.update { it.copy(level = level) }
    fun setMode(mode: CoachMode) = _state.update { it.copy(mode = mode) }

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
            val request = coroutineContext.job
            val onReply = { text: String, complete: Boolean ->
                viewModelScope.launch {
                    if (finished || !request.isActive) return@launch // done, or interrupted by the user
                    if (text.isNotBlank()) updateMessage(aiMsgId) { it.copy(text = text, loading = false) }
                    if (complete && !spoken && _state.value.autoSpeak && text.isNotBlank()) {
                        spoken = true
                        speak(AiChatMessage(id = aiMsgId, fromUser = false, text = text, language = s.practiceLanguage))
                    }
                }
                Unit
            }
            catchingNonCancel {
                assistant.converse(history, s.practiceLanguage, input, coach, s.level, s.mode.topic, onReply)
            }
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
                            suggestions = reply.suggestions.filter(String::isNotBlank).take(3),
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

    /** Reads a suggested reply aloud (tap again to stop), so the user can hear and repeat it. */
    fun speakSuggestion(text: String) = speak(
        AiChatMessage(id = -1L - (text.hashCode().toLong() and 0xFFFFFFFFL), fromUser = false, text = text, language = _state.value.practiceLanguage)
    )

    // --- Hands-free conversation (like a voice chat): one tap starts it, it runs until stopped. ---

    private var sessionJob: Job? = null

    /** The mic button in hands-free mode: starts the conversation, or stops it. */
    fun toggleVoiceSession() = if (_state.value.voiceSession) endVoiceSession() else startVoiceSession()

    /**
     * Listens all the time, like a real conversation: whatever the user says is sent, also while
     * the answer is still written, which it then replaces. While the app talks, the loudspeaker
     * would reach the mic, so it pauses; with headphones it keeps listening and the user can cut
     * the answer off. Silence just keeps listening. It ends on [endVoiceSession] (mic tapped, screen or tab left, app in the
     * background) or on a mic error, which is shown.
     */
    private fun startVoiceSession() {
        speaker.stop()
        speech.clearError()
        _state.update { it.copy(voiceSession = true) }
        sessionJob = viewModelScope.launch {
            try {
                while (_state.value.voiceSession) {
                    if (!speech.headphones) speaker.state.first { it.speakingId == null }
                    val heard = listenOnce()
                    if (heard == null) {
                        if (speech.state.value.error != null) break // mic or recognizer problem: stop, show it
                        continue // nothing said: keep listening
                    }
                    interrupt()
                    send(heard)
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
        // The app starts talking (an answer, a tapped suggestion): on the loudspeaker, stop listening.
        val talking = if (speech.headphones) null else viewModelScope.launch {
            speaker.state.first { it.speakingId != null }
            heard.complete(null)
        }
        return try {
            heard.await()
        } finally {
            ended.cancel()
            talking?.cancel()
            if (speech.state.value.listening != null) speech.stop() // cancelled while listening
            _state.update { it.copy(listening = false, partial = "") }
        }
    }

    /** The user spoke again: drop the answer still being read aloud or written. */
    private fun interrupt() {
        speaker.stop()
        if (!_state.value.sending) return
        requestJob?.cancel()
        _state.update { s -> s.copy(sending = false, messages = s.messages.filterNot { it.loading }) }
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
