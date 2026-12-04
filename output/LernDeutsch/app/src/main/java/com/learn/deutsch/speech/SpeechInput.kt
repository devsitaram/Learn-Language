package com.learn.deutsch.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import androidx.annotation.RequiresApi
import com.learn.deutsch.core.hasInternet
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.learn.deutsch.R
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.uiText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** [listening] is the language being recorded right now; [error] is the last problem to show. */
data class SpeechState(val listening: Language? = null, val error: UiText? = null)

interface SpeechListener {
    fun onPartial(text: String)
    fun onFinal(text: String)
}

/** Speech-to-text. An interface so that ViewModels can be unit-tested with a fake. */
interface SpeechInput {
    val state: StateFlow<SpeechState>
    val isAvailable: Boolean

    /**
     * Must be called on the main thread after RECORD_AUDIO is granted.
     *
     * With [silenceMs] ("listen until silence"), short pauses don't end the input: listening goes
     * on, the words are joined, and [SpeechListener.onFinal] comes only after [silenceMs] without
     * speech. Nothing heard at all ends quietly, without an error and without onFinal. Without it,
     * one sentence is recognized, ending at the recognizer's own pause.
     */
    fun start(language: Language, listener: SpeechListener, silenceMs: Long? = null)
    fun stop()
    fun clearError()
}

// API 31+ error codes. Named here because using the SpeechRecognizer constants on minSdk 24
// raises an InlinedApi lint warning, although the compiler inlines them anyway.
private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
private const val ERROR_LANGUAGE_UNAVAILABLE = 13

/** Errors that, without internet, mean "this phone has no on-device speech pack for the language (yet)". */
private val OFFLINE_ERRORS = setOf(
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER,
    ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE,
)

/**
 * Maps a SpeechRecognizer error code to a message that tells the user what to do next. [offline]:
 * there was no internet, so network / language errors mean the on-device speech pack is missing.
 */
fun speechErrorMessage(code: Int, language: Language, offline: Boolean = false): UiText = when {
    offline && code in OFFLINE_ERRORS -> uiText(R.string.speech_error_offline, uiText(language.nameRes))
    else -> onlineSpeechErrorMessage(code, language)
}

private fun onlineSpeechErrorMessage(code: Int, language: Language): UiText = when (code) {
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> uiText(R.string.speech_error_no_match)
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> uiText(R.string.speech_error_permission)
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> uiText(R.string.speech_error_network)
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> uiText(R.string.speech_error_busy)
    SpeechRecognizer.ERROR_AUDIO -> uiText(R.string.speech_error_audio)
    ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE ->
        uiText(R.string.speech_error_language, uiText(language.nameRes))
    else -> uiText(R.string.speech_error_generic, code)
}

/**
 * [SpeechInput] backed by the platform [SpeechRecognizer]. A new recognizer is created per
 * session and destroyed when it ends, so no microphone stays open in the background.
 * The recognizer delivers its callbacks on the main thread.
 */
@Singleton
class AndroidSpeechInput @Inject constructor(@ApplicationContext private val context: Context) : SpeechInput {
    private val _state = MutableStateFlow(SpeechState())
    override val state: StateFlow<SpeechState> = _state.asStateFlow()
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())

    /** Pending "user went silent" check of an untilSilence session. */
    private var silenceCheck: Runnable? = null

    override val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    override fun start(language: Language, listener: SpeechListener, silenceMs: Long?) {
        val untilSilence = silenceMs != null
        val silence = silenceMs ?: 0L
        stop()
        if (!isAvailable) {
            _state.value = SpeechState(error = uiText(R.string.speech_unavailable))
            return
        }
        // The default recognizer is usually Google's cloud service, which fails without internet.
        // Offline: Android's on-device recognizer (Android 12+), using the downloaded speech pack.
        val offline = !context.hasInternet()
        val onDevice = offline && Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        val r = if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.locale.toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline)
            // Hints only: many recognizers ignore them, which is why untilSilence also restarts.
            .apply {
                if (untilSilence) {
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silence)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silence)
                }
            }
        // Online: make sure this language's on-device pack is downloaded, for the next time offline.
        if (!offline && Build.VERSION.SDK_INT >= 33) prepareOffline(language, intent)

        // untilSilence: text of the finished recognizer sessions, joined.
        var heard = ""
        fun withHeard(more: String) = listOf(heard, more).filter { it.isNotBlank() }.joinToString(" ")
        fun complete() {
            if (recognizer !== r) return // stopped or restarted meanwhile
            val text = heard
            finish(null)
            if (text.isNotBlank()) listener.onFinal(text)
        }
        val check = Runnable { complete() }

        r.setRecognitionListener(object : RecognitionListener {
            // Bundles are declared nullable: some recognizer services pass null here.
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.firstResult() ?: return
                main.removeCallbacks(check) // still talking
                listener.onPartial(if (untilSilence) withHeard(text) else text)
            }

            override fun onBeginningOfSpeech() {
                main.removeCallbacks(check)
            }

            override fun onResults(results: Bundle?) {
                val text = results?.firstResult()
                if (!untilSilence) {
                    text?.let(listener::onFinal)
                    finish(null)
                    return
                }
                // The recognizer stopped at a short pause: keep listening, and complete only
                // if no new speech starts within silenceMs.
                if (text != null) heard = withHeard(text)
                listener.onPartial(heard)
                r.startListening(intent)
                main.postDelayed(check, silence)
            }

            override fun onError(error: Int) {
                main.removeCallbacks(check)
                val silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                // untilSilence: silence (or a hiccup after some words) completes quietly; nothing
                // heard at all just ends, without "Didn't catch that".
                if (untilSilence && (silence || heard.isNotBlank())) complete()
                else finish(speechErrorMessage(error, language, offline))
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        silenceCheck = check
        _state.value = SpeechState(listening = language)
        r.startListening(intent)
    }

    private fun finish(error: UiText?) {
        silenceCheck?.let(main::removeCallbacks)
        silenceCheck = null
        recognizer?.destroy()
        recognizer = null
        _state.value = SpeechState(error = error)
    }

    override fun stop() {
        silenceCheck?.let(main::removeCallbacks)
        silenceCheck = null
        recognizer?.let {
            it.stopListening()
            it.destroy()
        }
        recognizer = null
        _state.value = _state.value.copy(listening = null)
    }

    override fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    /** Languages whose on-device pack was already checked in this app session. */
    private val prepared = mutableSetOf<Language>()

    /**
     * Asks Android to download [language]'s on-device speech pack when the phone supports it but
     * doesn't have it yet, so voice input also works without internet later. Silent when it
     * can't (older phones, unsupported language such as Nepali on many phones).
     */
    @RequiresApi(33)
    private fun prepareOffline(language: Language, intent: Intent) {
        if (!prepared.add(language) || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) return
        val tag = language.locale.toLanguageTag()
        val checker = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        checker.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) {
                val have = support.installedOnDeviceLanguages + support.pendingOnDeviceLanguages
                if (have.none { it.equals(tag, ignoreCase = true) }) checker.triggerModelDownload(intent)
                // Let the request reach the speech service before the client goes away.
                main.postDelayed({ checker.destroy() }, 5_000)
            }

            override fun onError(error: Int) = checker.destroy()
        })
    }

    private fun Bundle.firstResult(): String? =
        getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
}
