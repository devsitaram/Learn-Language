package com.learn.deutsch.utils.speech

import android.content.Context
import android.content.Intent
import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import androidx.annotation.RequiresApi
import com.learn.deutsch.utils.core.hasInternet
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.learn.deutsch.R
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.uiText
import dagger.hilt.android.qualifiers.ApplicationContext
import com.learn.deutsch.utils.tts.Speaker
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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

    /** True when sound plays on headphones, so the mic can listen while the app talks without hearing it. */
    val headphones: Boolean get() = false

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

    /** Asks the phone to download [language]'s offline speech pack (needs internet; Android 13+). */
    fun downloadOffline(language: Language) {}
}

/**
 * The variant of [language] in [tags]: the exact one ("en-GB") or else any with the same
 * language ("en-US"). Null when none.
 */
internal fun matching(language: Language, tags: List<String>): String? {
    val wanted = language.locale.toLanguageTag()
    return tags.firstOrNull { it.equals(wanted, ignoreCase = true) }
        ?: tags.firstOrNull { it.substringBefore('-').substringBefore('_').equals(language.tag, ignoreCase = true) }
}

// API 31+ error codes. Named here because using the SpeechRecognizer constants on minSdk 24
// raises an InlinedApi lint warning, although the compiler inlines them anyway.
private const val ERROR_SERVER_DISCONNECTED = 11
private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
private const val ERROR_LANGUAGE_UNAVAILABLE = 13

/** The recognizer service dropped or wasn't ready (often right after a restart): a hiccup, not a real failure. */
private val HICCUP_ERRORS = setOf(ERROR_SERVER_DISCONNECTED, SpeechRecognizer.ERROR_CLIENT)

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
class AndroidSpeechInput @Inject constructor(
    @ApplicationContext private val context: Context,
    private val speaker: Speaker,
) : SpeechInput {
    private val _state = MutableStateFlow(SpeechState())
    override val state: StateFlow<SpeechState> = _state.asStateFlow()
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private val audioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    /** Streams muteChimes muted (and only those, so a stream the user muted stays muted). */
    private val mutedStreams = mutableListOf<Int>()
    private val unmute = Runnable { unmuteChimes() }

    /** The app's own voice (its reading aloud) is on: media must stay audible. */
    private val appSpeaking get() = speaker.state.value.speakingId != null

    init {
        // Reading starts right after the mic stops (a fast answer), inside a beep's mute: unmute
        // media at once, so its first words are never lost.
        MainScope().launch {
            speaker.state.map { it.speakingId != null }.distinctUntilChanged().filter { it }.collect {
                if (mutedStreams.remove(AudioManager.STREAM_MUSIC)) {
                    runCatching { audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) }
                }
            }
        }
    }

    /** Pending "user went silent" check of an untilSilence session. */
    private var silenceCheck: Runnable? = null

    override val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    override val headphones: Boolean
        get() = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty().any { it.type in HEADPHONE_TYPES }

    /**
     * One listening attempt: the recognizer ([onDevice] = Android's on-device recognizer, else the
     * phone's default speech service, e.g. Google's) and the exact language [tag] it gets.
     */
    private data class Attempt(val tag: String, val onDevice: Boolean, val offline: Boolean)

    /** Bumped by every start / stop, so an offline lookup still running can't start listening later. */
    private var session = 0

    override fun start(language: Language, listener: SpeechListener, silenceMs: Long?) {
        stop()
        if (!isAvailable) {
            _state.value = SpeechState(error = uiText(R.string.speech_unavailable))
            return
        }
        val id = ++session
        _state.value = SpeechState(listening = language)
        if (context.hasInternet()) {
            listen(id, language, Attempt(language.locale.toLanguageTag(), onDevice = false, offline = false), listener, silenceMs)
            // Make sure this language also has an offline pack, for the next time without internet.
            if (Build.VERSION.SDK_INT >= 33) prepareOffline(language)
        } else {
            startOffline(id, language, listener, silenceMs)
        }
    }

    /**
     * Without internet. The offline pack most people download (Settings → Speech, "offline speech
     * recognition", Gboard) belongs to the phone's default speech service, and may be another
     * variant than ours (en-US instead of en-GB). So: ask which variant each recognizer has
     * installed and use that; otherwise just try, "prefer offline" (Android 12- can't ask).
     */
    private fun startOffline(id: Int, language: Language, listener: SpeechListener, silenceMs: Long?) {
        val guess = Attempt(language.locale.toLanguageTag(), onDevice = false, offline = true)
        if (Build.VERSION.SDK_INT < 33) return listen(id, language, guess, listener, silenceMs)
        findOfflinePack(language) { found -> if (id == session) listen(id, language, found ?: guess, listener, silenceMs) }
    }

    private fun intentFor(tag: String): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)

    private fun newRecognizer(onDevice: Boolean): SpeechRecognizer =
        if (onDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)

    private fun onDeviceAvailable() =
        Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    private fun listen(id: Int, language: Language, attempt: Attempt, listener: SpeechListener, silenceMs: Long?) {
        val untilSilence = silenceMs != null
        val silence = silenceMs ?: 0L
        val r = newRecognizer(attempt.onDevice)
        recognizer = r
        val intent = intentFor(attempt.tag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, attempt.offline)
            // Hints only: many recognizers ignore them, which is why untilSilence also restarts.
            .apply {
                if (untilSilence) {
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silence)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silence)
                }
            }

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
                muteChimes(CHIME_HOLD_MS) // until it is ready again (its start beep)
                r.startListening(intent)
                main.postDelayed(check, silence)
            }

            override fun onError(error: Int) {
                main.removeCallbacks(check)
                if (recognizer !== r) return // stopped or restarted meanwhile
                if (heard.isBlank() && error in OFFLINE_ERRORS) {
                    // "Online" but no real internet (e.g. Wi-Fi without connection): use the offline packs.
                    if (!attempt.offline) return retry { startOffline(id, language, listener, silenceMs) }
                    // The default service has no offline pack: try Android's on-device recognizer once.
                    if (!attempt.onDevice && onDeviceAvailable()) {
                        return retry { listen(id, language, attempt.copy(onDevice = true), listener, silenceMs) }
                    }
                }
                val silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error in HICCUP_ERRORS
                // untilSilence: silence or a service hiccup (or any error after some words) completes quietly;
                // nothing heard at all just ends, without "Didn't catch that" (hands-free then listens again).
                if (untilSilence && (silence || heard.isNotBlank())) complete()
                else finish(speechErrorMessage(error, language, attempt.offline))
            }

            // The start beep plays now: keep it silent a moment longer, then sound is back.
            override fun onReadyForSpeech(params: Bundle?) = muteChimes()
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            // The stop beep comes before the result: silent until then (results / finish end it).
            override fun onEndOfSpeech() = muteChimes(CHIME_HOLD_MS)
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        silenceCheck = check
        muteChimes(CHIME_HOLD_MS) // until it is ready (its start beep)
        r.startListening(intent)
    }

    /** Drops the failed recognizer (staying in "listening") and tries [next] on the next main-loop turn. */
    private fun retry(next: () -> Unit) {
        silenceCheck?.let(main::removeCallbacks)
        silenceCheck = null
        val failed = recognizer
        recognizer = null
        val id = session
        main.post {
            failed?.destroy()
            if (id == session) next()
        }
    }

    private fun finish(error: UiText?) {
        silenceCheck?.let(main::removeCallbacks)
        silenceCheck = null
        recognizer?.let { muteChimes(); it.destroy() }
        recognizer = null
        _state.value = SpeechState(error = error)
    }

    override fun stop() {
        session++
        silenceCheck?.let(main::removeCallbacks)
        silenceCheck = null
        recognizer?.let {
            muteChimes() // its stop beep
            it.cancel()
            it.destroy()
        }
        recognizer = null
        _state.value = _state.value.copy(listening = null)
    }

    /**
     * Silences the recognizer's start / stop beep for [forMs]: the short [CHIME_MUTE_MS] once it
     * played, or up to [CHIME_HOLD_MS] while it is still to come (the next call shortens it).
     * Devices play it on different streams, so all three are muted; media only when nothing is
     * playing, as the app's own voice may be reading an answer while the mic listens.
     */
    private fun muteChimes(forMs: Long = CHIME_MUTE_MS) {
        main.removeCallbacks(unmute)
        val am = audioManager ?: return
        for (s in CHIME_STREAMS) {
            if (s == AudioManager.STREAM_MUSIC && (am.isMusicActive || appSpeaking)) continue
            if (s in mutedStreams || am.isStreamMute(s)) continue
            // Throws SecurityException e.g. for notifications while Do Not Disturb is on.
            runCatching { am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, 0); mutedStreams += s }
        }
        main.postDelayed(unmute, forMs)
    }

    private fun unmuteChimes() {
        audioManager?.let { am -> mutedStreams.forEach { runCatching { am.adjustStreamVolume(it, AudioManager.ADJUST_UNMUTE, 0) } } }
        mutedStreams.clear()
    }

    private companion object {
        const val CHIME_MUTE_MS = 600L
        /** Safety cap while waiting for a beep: sound always comes back, even without a callback. */
        const val CHIME_HOLD_MS = 4_000L
        @SuppressLint("InlinedApi") // plain ints: on older Android they just never match
        val HEADPHONE_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
        )
        val CHIME_STREAMS = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM)
    }

    override fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    /** Languages whose offline pack was already checked in this app session. */
    private val prepared = mutableSetOf<Language>()

    override fun downloadOffline(language: Language) {
        if (Build.VERSION.SDK_INT >= 33) {
            prepared -= language
            prepareOffline(language)
        }
    }

    /**
     * With internet: asks for [language]'s offline speech pack when a recognizer supports it but
     * doesn't have it yet, preferring the phone's default service, so voice input also works
     * without internet later. Silent when nothing supports it (e.g. Nepali on many phones).
     */
    @RequiresApi(33)
    private fun prepareOffline(language: Language) {
        if (!prepared.add(language)) return
        fun tryRecognizer(onDevice: Boolean, otherwise: () -> Unit) = askSupport(onDevice, language) { r, support ->
            val supported = support?.let { matching(language, it.supportedOnDeviceLanguages) }
            val have = support?.let { matching(language, it.installedOnDeviceLanguages + it.pendingOnDeviceLanguages) }
            when {
                have != null -> r.destroy() // already there (or on its way)
                supported != null -> {
                    r.triggerModelDownload(intentFor(supported))
                    // Let the request reach the speech service before the client goes away.
                    main.postDelayed({ r.destroy() }, 5_000)
                }
                else -> { r.destroy(); otherwise() }
            }
        }
        tryRecognizer(onDevice = false) { if (onDeviceAvailable()) tryRecognizer(onDevice = true) {} }
    }

    /** Default service first, then the on-device recognizer: the first with an installed pack. */
    @RequiresApi(33)
    private fun findOfflinePack(language: Language, done: (Attempt?) -> Unit) {
        askSupport(onDevice = false, language) { r, support ->
            r.destroy()
            matching(language, support?.installedOnDeviceLanguages.orEmpty())
                ?.let { return@askSupport done(Attempt(it, onDevice = false, offline = true)) }
            if (!onDeviceAvailable()) return@askSupport done(null)
            askSupport(onDevice = true, language) { r2, support2 ->
                r2.destroy()
                done(matching(language, support2?.installedOnDeviceLanguages.orEmpty())?.let { Attempt(it, onDevice = true, offline = true) })
            }
        }
    }

    /**
     * Which languages a recognizer has offline. [done] gets the recognizer (the caller destroys
     * it) and null when it can't tell, also after 2 s, because some services never answer.
     */
    @RequiresApi(33)
    private fun askSupport(onDevice: Boolean, language: Language, done: (SpeechRecognizer, RecognitionSupport?) -> Unit) {
        val r = newRecognizer(onDevice)
        var answered = false
        fun answer(support: RecognitionSupport?) {
            if (answered) return
            answered = true
            done(r, support)
        }
        main.postDelayed({ answer(null) }, 2_000)
        r.checkRecognitionSupport(intentFor(language.locale.toLanguageTag()), context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) = answer(support)
            override fun onError(error: Int) = answer(null)
        })
    }

    private fun Bundle.firstResult(): String? =
        getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
}
