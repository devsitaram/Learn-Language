package com.learn.deutsch.presentation.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.learn.deutsch.R
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.catchingNonCancel
import com.learn.deutsch.core.toUiText
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.speech.SpeechInput
import com.learn.deutsch.speech.SpeechListener
import com.learn.deutsch.translation.TranslationRepository
import com.learn.deutsch.tts.Speaker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The two people talking. They have no on-screen name: each is identified by their language
 * (flag + name), which always differs, and A's messages sit on the left, B's on the right.
 */
enum class Person { A, B }

/** One spoken or typed line. [translated] stays null while the translation is still running. */
data class ConversationMessage(
    val id: Long,
    val speaker: Person,
    val original: String,
    val from: Language,
    val to: Language,
    val translated: String? = null,
    val error: UiText? = null,
)

/** [partial] is the live speech-recognition text while someone is still talking. */
data class ConversationUiState(
    val languageA: Language = Language.ENGLISH,
    val languageB: Language = Language.GERMAN,
    val messages: List<ConversationMessage> = emptyList(),
    val partial: String = "",
    val autoSpeak: Boolean = true,
    val listeningFor: Person? = null,
) {
    fun languageOf(p: Person) = if (p == Person.A) languageA else languageB
    fun partnerOf(p: Person) = if (p == Person.A) languageB else languageA
}

/**
 * Two-person interpreter: what A says is translated into B's language (and read aloud), and
 * the other way round. The conversation lives in memory only; neither text nor audio is stored.
 */
@HiltViewModel
class ConversationViewModel @Inject constructor(
    private val repository: TranslationRepository,
    private val speech: SpeechInput,
    private val speaker: Speaker,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ConversationUiState())
    val state: StateFlow<ConversationUiState> = _state.asStateFlow()
    val speechState = speech.state
    val ttsState = speaker.state
    private var nextId = 0L

    /** Picking the partner's language swaps the two, so A and B always speak different languages. */
    fun setLanguage(person: Person, language: Language) = _state.update { s ->
        val other = s.partnerOf(person)
        val (a, b) = when {
            person == Person.A -> language to (if (other == language) s.languageA else other)
            else -> (if (other == language) s.languageB else other) to language
        }
        s.copy(languageA = a, languageB = b)
    }

    fun setAutoSpeak(enabled: Boolean) = _state.update { it.copy(autoSpeak = enabled) }

    fun toggleListening(person: Person) {
        if (speech.state.value.listening != null && _state.value.listeningFor == person) {
            speech.stop()
            return
        }
        speaker.stop()
        _state.update { it.copy(listeningFor = person, partial = "") }
        speech.start(_state.value.languageOf(person), object : SpeechListener {
            override fun onPartial(text: String) = _state.update { it.copy(partial = text) }
            override fun onFinal(text: String) {
                _state.update { it.copy(partial = "") }
                send(person, text)
            }
        })
    }

    fun send(person: Person, text: String) {
        val input = text.trim()
        if (input.isEmpty()) return
        val s = _state.value
        val msg = ConversationMessage(nextId++, person, input, s.languageOf(person), s.partnerOf(person))
        _state.update { it.copy(messages = it.messages + msg) }
        viewModelScope.launch {
            catchingNonCancel { repository.translate(input, msg.from, msg.to) }
                .onSuccess { r ->
                    update(msg.id) { it.copy(translated = r.text) }
                    if (_state.value.autoSpeak) speak(msg.copy(translated = r.text))
                }
                .onFailure { e -> update(msg.id) { it.copy(error = e.toUiText(R.string.error_translation_failed)) } }
        }
    }

    fun speak(message: ConversationMessage) {
        val text = message.translated ?: return
        val id = speakId(message)
        if (speaker.state.value.speakingId == id) {
            speaker.stop()
            return
        }
        viewModelScope.launch { speaker.speak(text, message.to, settings.settings.first().speechRate.rate, id) }
    }

    fun clear() {
        speech.stop()
        speaker.stop()
        _state.update { it.copy(messages = emptyList(), partial = "") }
    }

    fun dismissMessages() {
        speech.clearError()
        speaker.clearNotice()
    }

    private fun update(id: Long, transform: (ConversationMessage) -> ConversationMessage) =
        _state.update { s -> s.copy(messages = s.messages.map { if (it.id == id) transform(it) else it }) }

    override fun onCleared() {
        speech.stop()
        speaker.stop()
    }

    companion object {
        fun speakId(m: ConversationMessage) = "conversation:${m.id}"
    }
}
