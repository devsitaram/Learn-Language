package com.learn.deutsch.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.learn.deutsch.R
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.uiText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Text-to-speech state. [speakingId] identifies the UI element being read aloud, so it can be
 * highlighted; [notice] is a message for the user, e.g. that a fallback voice is used.
 */
data class TtsState(val ready: Boolean = false, val speakingId: String? = null, val notice: UiText? = null)

interface Speaker {
    val state: StateFlow<TtsState>
    fun speak(text: String, language: Language, rate: Float, id: String)
    fun stop()
    fun clearNotice()

    /** Voice availability per language, shown in Settings. */
    fun voiceStatus(): Map<Language, VoiceChoice>
}

sealed interface VoiceChoice {
    data class Native(val locale: Locale) : VoiceChoice
    data class Fallback(val locale: Locale, val note: UiText) : VoiceChoice
    data class Unavailable(val reason: UiText) : VoiceChoice
}

/**
 * Picks the best installed voice for [language]. [availability] is
 * `TextToSpeech.isLanguageAvailable`, passed in so this logic can be unit-tested.
 *
 * Nepali voices are rare. Hindi voices read Devanagari, so a Hindi voice is used as a clearly
 * labelled approximation instead of staying silent.
 */
fun resolveVoice(language: Language, availability: (Locale) -> Int): VoiceChoice {
    val available = { l: Locale -> availability(l) >= TextToSpeech.LANG_AVAILABLE }
    val native = when (language) {
        Language.ENGLISH -> listOf(language.locale, Locale.US, Locale.ENGLISH)
        Language.GERMAN -> listOf(language.locale, Locale.GERMAN)
        Language.NEPALI -> listOf(language.locale, Locale.forLanguageTag("ne"))
    }
    native.firstOrNull(available)?.let { return VoiceChoice.Native(it) }
    if (language == Language.NEPALI) {
        val hindi = Locale.forLanguageTag("hi-IN")
        if (available(hindi)) return VoiceChoice.Fallback(hindi, uiText(R.string.tts_fallback_hindi))
    }
    return VoiceChoice.Unavailable(uiText(R.string.tts_voice_missing, uiText(language.nameRes)))
}

/**
 * [Speaker] backed by the platform [TextToSpeech]. The engine binds asynchronously, so a request
 * made before it is ready is kept in [pending] and played as soon as the engine is up.
 */
@Singleton
class AndroidSpeaker @Inject constructor(@ApplicationContext context: Context) : Speaker {
    private val _state = MutableStateFlow(TtsState())
    override val state: StateFlow<TtsState> = _state.asStateFlow()
    private var pending: (() -> Unit)? = null

    /** True when the device has no usable TTS engine; every speak() then explains that again. */
    private var engineMissing = false

    private val tts: TextToSpeech = TextToSpeech(context) { status ->
        if (status == TextToSpeech.SUCCESS) {
            _state.update { it.copy(ready = true) }
            pending?.invoke()
        } else {
            engineMissing = true
            _state.update { it.copy(notice = uiText(R.string.tts_no_engine)) }
        }
        pending = null
    }.apply {
        // These callbacks arrive on a binder thread; MutableStateFlow.update is thread-safe.
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = _state.update { it.copy(speakingId = utteranceId) }
            override fun onDone(utteranceId: String?) = clearIfCurrent(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = clearIfCurrent(utteranceId)

            override fun onError(utteranceId: String?, errorCode: Int) {
                clearIfCurrent(utteranceId)
                _state.update { it.copy(notice = uiText(R.string.tts_play_failed)) }
            }

            /** Still abstract in the platform class, but since API 21 only the overload above is called. */
            @Deprecated("Deprecated in Java", ReplaceWith("onError(utteranceId, TextToSpeech.ERROR)"))
            override fun onError(utteranceId: String?) = onError(utteranceId, TextToSpeech.ERROR)
        })
    }

    private fun clearIfCurrent(id: String?) = _state.update { if (it.speakingId == id) it.copy(speakingId = null) else it }

    override fun speak(text: String, language: Language, rate: Float, id: String) {
        if (text.isBlank()) return
        if (!_state.value.ready) {
            if (engineMissing) _state.update { it.copy(notice = uiText(R.string.tts_no_engine)) }
            else pending = { speak(text, language, rate, id) }
            return
        }
        when (val voice = resolveVoice(language, tts::isLanguageAvailable)) {
            is VoiceChoice.Unavailable -> {
                _state.update { it.copy(notice = voice.reason) }
                return
            }
            is VoiceChoice.Fallback -> {
                _state.update { it.copy(notice = voice.note) }
                tts.language = voice.locale
            }
            is VoiceChoice.Native -> tts.language = voice.locale
        }
        tts.setSpeechRate(rate)
        _state.update { it.copy(speakingId = id) }
        // speak() rejects text above the engine limit and then sends no callback at all, which
        // would leave "Speaking…" stuck on screen. Cap the length, and reset the state on failure.
        val result = tts.speak(text.take(TextToSpeech.getMaxSpeechInputLength()), TextToSpeech.QUEUE_FLUSH, null, id)
        if (result != TextToSpeech.SUCCESS) {
            _state.update { it.copy(speakingId = null, notice = uiText(R.string.tts_play_failed)) }
        }
    }

    override fun stop() {
        tts.stop()
        _state.update { it.copy(speakingId = null) }
    }

    override fun clearNotice() = _state.update { it.copy(notice = null) }

    override fun voiceStatus(): Map<Language, VoiceChoice> = when {
        engineMissing -> Language.entries.associateWith { VoiceChoice.Unavailable(uiText(R.string.tts_no_engine)) }
        !_state.value.ready -> Language.entries.associateWith { VoiceChoice.Unavailable(uiText(R.string.tts_starting)) }
        else -> Language.entries.associateWith { resolveVoice(it, tts::isLanguageAvailable) }
    }
}
