package com.learn.deutsch.utils.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.learn.deutsch.R
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.uiText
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
 * highlighted; [spokenRange] is the word being spoken right now, as character positions in that
 * text (Android 8+, when the voice engine reports it). [pausedId] is the text paused by
 * [Speaker.pause]; [spokenRange] then keeps the word it will continue from. [notice] is a message
 * for the user, e.g. that a fallback voice is used.
 */
data class TtsState(
    val ready: Boolean = false,
    val speakingId: String? = null,
    val spokenRange: IntRange? = null,
    val pausedId: String? = null,
    val notice: UiText? = null,
)

interface Speaker {
    val state: StateFlow<TtsState>

    /** Reads [text] aloud, starting at character [from] (e.g. a word the user tapped). */
    fun speak(text: String, language: Language, rate: Float, id: String, from: Int = 0)

    /** Pauses the text being read; [resume] continues from the word it had reached. */
    fun pause()
    fun resume()

    /** True when [text] under [id] is paused, unchanged since, so [resume] would continue it. */
    fun canResume(id: String, text: String): Boolean

    /** Stops reading and forgets any paused text. */
    fun stop()
    fun clearNotice()

    /** Voice availability per language, shown in Settings. */
    fun voiceStatus(): Map<Language, VoiceChoice>
}

/**
 * A read-aloud button for [id] showing [text]: pauses it while it is spoken, resumes it when
 * paused, else [start]s it. A paused text that was edited since starts over instead.
 */
fun Speaker.toggle(id: String, text: String, start: () -> Unit) = when {
    state.value.speakingId == id -> pause()
    canResume(id, text) -> resume()
    else -> start()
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

    /** The text being read, or paused; [from] is where the engine's part of it starts. */
    private data class Utterance(val text: String, val language: Language, val rate: Float, val id: String, val from: Int)
    @Volatile private var current: Utterance? = null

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

            /** Android 8+: the engine is about to speak text[start, end). Never called on older versions. */
            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                // The engine counts from the start of the part it was given; the UI wants the full text.
                val from = current?.takeIf { it.id == utteranceId }?.from ?: 0
                _state.update { if (it.speakingId == utteranceId) it.copy(spokenRange = from + start until from + end) else it }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                clearIfCurrent(utteranceId)
                _state.update { it.copy(notice = uiText(R.string.tts_play_failed)) }
            }

            /** Still abstract in the platform class, but since API 21 only the overload above is called. */
            @Deprecated("Deprecated in Java", ReplaceWith("onError(utteranceId, TextToSpeech.ERROR)"))
            override fun onError(utteranceId: String?) = onError(utteranceId, TextToSpeech.ERROR)
        })
    }

    private fun clearIfCurrent(id: String?) =
        _state.update { if (it.speakingId == id) it.copy(speakingId = null, spokenRange = null) else it }

    override fun speak(text: String, language: Language, rate: Float, id: String, from: Int) {
        val start = from.coerceIn(0, text.length)
        if (text.substring(start).isBlank()) return
        if (!_state.value.ready) {
            if (engineMissing) _state.update { it.copy(notice = uiText(R.string.tts_no_engine)) }
            else pending = { speak(text, language, rate, id, start) }
            return
        }
        when (val voice = resolveVoice(language, tts::isLanguageAvailable)) {
            is VoiceChoice.Unavailable -> {
                _state.update { it.copy(notice = voice.reason) }
                return
            }
            is VoiceChoice.Fallback -> {
                _state.update { it.copy(notice = voice.note) }
                useBestVoice(voice.locale)
            }
            is VoiceChoice.Native -> useBestVoice(voice.locale)
        }
        tts.setSpeechRate(rate)
        current = Utterance(text, language, rate, id, start)
        _state.update { it.copy(speakingId = id, spokenRange = null, pausedId = null) }
        // speak() rejects text above the engine limit and then sends no callback at all, which
        // would leave "Speaking…" stuck on screen. Cap the length, and reset the state on failure.
        val part = text.substring(start).take(TextToSpeech.getMaxSpeechInputLength())
        val result = tts.speak(part, TextToSpeech.QUEUE_FLUSH, null, id)
        if (result != TextToSpeech.SUCCESS) {
            _state.update { it.copy(speakingId = null, notice = uiText(R.string.tts_play_failed)) }
        }
    }

    /**
     * Sets [locale] and its most natural installed voice: the engine default is often a plain,
     * robotic one, while e.g. Google's engine also ships "very high" quality voices.
     */
    private fun useBestVoice(locale: Locale) {
        tts.language = locale
        val best = runCatching { tts.voices }.getOrNull().orEmpty().filter {
            it.locale.language == locale.language && (locale.country.isEmpty() || it.locale.country == locale.country) &&
                !it.isNetworkConnectionRequired && it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
        }.maxByOrNull { it.quality } ?: return
        if (tts.voice != best) tts.voice = best
    }

    override fun pause() {
        val u = current ?: return
        val s = _state.value
        if (s.speakingId != u.id) return
        // Continue from the start of the word being spoken (or where this part began).
        current = u.copy(from = s.spokenRange?.first ?: u.from)
        _state.update { it.copy(speakingId = null, pausedId = u.id) } // spokenRange stays: shows where it stopped
        tts.stop()
    }

    override fun resume() {
        val u = current ?: return
        if (_state.value.pausedId == u.id) speak(u.text, u.language, u.rate, u.id, u.from)
    }

    override fun canResume(id: String, text: String) =
        _state.value.pausedId == id && current?.let { it.id == id && it.text == text } == true

    override fun stop() {
        tts.stop()
        current = null
        _state.update { it.copy(speakingId = null, spokenRange = null, pausedId = null) }
    }

    override fun clearNotice() = _state.update { it.copy(notice = null) }

    override fun voiceStatus(): Map<Language, VoiceChoice> = when {
        engineMissing -> Language.entries.associateWith { VoiceChoice.Unavailable(uiText(R.string.tts_no_engine)) }
        !_state.value.ready -> Language.entries.associateWith { VoiceChoice.Unavailable(uiText(R.string.tts_starting)) }
        else -> Language.entries.associateWith { resolveVoice(it, tts::isLanguageAvailable) }
    }
}
