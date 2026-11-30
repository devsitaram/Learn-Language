package com.learn.deutsch.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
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

    /** Must be called on the main thread after RECORD_AUDIO is granted. */
    fun start(language: Language, listener: SpeechListener)
    fun stop()
    fun clearError()
}

// API 31+ error codes. Named here because using the SpeechRecognizer constants on minSdk 24
// raises an InlinedApi lint warning, although the compiler inlines them anyway.
private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
private const val ERROR_LANGUAGE_UNAVAILABLE = 13

/** Maps a SpeechRecognizer error code to a message that tells the user what to do next. */
fun speechErrorMessage(code: Int, language: Language): UiText = when (code) {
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

    override val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    override fun start(language: Language, listener: SpeechListener) {
        stop()
        if (!isAvailable) {
            _state.value = SpeechState(error = uiText(R.string.speech_unavailable))
            return
        }
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            // Bundles are declared nullable: some recognizer services pass null here.
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.firstResult()?.let(listener::onPartial)
            }

            override fun onResults(results: Bundle?) {
                results?.firstResult()?.let(listener::onFinal)
                finish(null)
            }

            override fun onError(error: Int) = finish(speechErrorMessage(error, language))
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.locale.toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        _state.value = SpeechState(listening = language)
        r.startListening(intent)
    }

    private fun finish(error: UiText?) {
        recognizer?.destroy()
        recognizer = null
        _state.value = SpeechState(error = error)
    }

    override fun stop() {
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

    private fun Bundle.firstResult(): String? =
        getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
}
