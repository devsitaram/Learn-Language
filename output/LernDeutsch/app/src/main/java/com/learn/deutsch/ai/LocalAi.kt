package com.learn.deutsch.ai

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.learn.deutsch.utils.core.hasInternet
import com.learn.deutsch.data.SettingsRepository
import com.learn.deutsch.network.ChatMessage
import com.learn.deutsch.utils.CommonUrl
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-device AI (Gemma 4 E2B via LiteRT-LM) for Talk with AI when there is no internet.
 * The model is downloaded into filesDir (never part of the APK): by itself on the first launches
 * over Wi-Fi, or from Settings. Play's install-time AI packs can't hold it (1.5 GB limit).
 */
@Singleton
class LocalAi @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val settings: SettingsRepository,
) {
    private val file = File(context.filesDir, MODEL_FILE)
    private val part = File(file.path + ".part")

    /** Bytes the model uses on the phone: the downloaded file plus any unfinished download. */
    fun storageBytes(): Long = file.length() + part.length()
    private val _ready = MutableStateFlow(file.length() == MODEL_BYTES)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** 0..1 while downloading, null otherwise. */
    private val _progress = MutableStateFlow<Float?>(null)
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    /** Why the last download stopped, null when it did not fail. */
    private val _error = MutableStateFlow<Exception?>(null)
    val error: StateFlow<Exception?> = _error.asStateFlow()

    // App-wide, so the download keeps going when the user leaves Settings.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    // LiteRT-LM: one thread owns the engine (load, chat, close).
    private val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var engine: Engine? = null

    fun online(): Boolean = context.hasInternet()

    /**
     * Called at app start: on Wi-Fi with enough free space, fetches (or continues) the model by
     * itself, unless the user canceled or deleted it before. Mobile data never starts on its own.
     */
    @SuppressLint("UsableSpace")
    fun autoDownload() = scope.launch {
        if (_ready.value || !settings.settings.first().offlineAiAuto) return@launch
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@launch
        val wifi = cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
        val room = context.filesDir.usableSpace > MODEL_BYTES - part.length() + FREE_SPACE_LEFT
        if (wifi && room) startDownload()
    }

    /** Starts or continues the download; does nothing while it runs or once the model is there. */
    @Synchronized
    fun startDownload() {
        if (_ready.value || job?.isActive == true) return
        _error.value = null
        job = scope.launch {
            try {
                download()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e
            }
        }
    }

    /** Stops the download and stops the automatic one too; the part already fetched is kept. */
    fun cancelDownload() {
        job?.cancel()
        scope.launch { settings.setOfflineAiAuto(false) }
    }

    fun clearError() {
        _error.value = null
    }

    /** Continues from the partly downloaded file when the server supports it (HTTP 206). */
    private suspend fun download() = withContext(Dispatchers.IO) {
        if (part.length() > MODEL_BYTES) part.delete()
        try {
            if (part.length() < MODEL_BYTES) fetchRest()
            if (part.length() != MODEL_BYTES || !part.renameTo(file)) {
                part.delete()
                throw IOException("Incomplete download")
            }
            _ready.value = true
        } finally {
            _progress.value = null
        }
    }

    private suspend fun fetchRest() = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(CommonUrl.OFFLINE_MODEL)
            .header("Range", "bytes=${part.length()}-").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val append = response.code == 206 // 200 = the server sent the whole file again
            response.body.byteStream().use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(1 shl 16)
                    var done = if (append) part.length() else 0L
                    while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        // 0.1 % steps: ~1000 updates instead of one per 64 KB (~40 000 redraws).
                        _progress.value = (done * 1000 / MODEL_BYTES) / 1000f
                    }
                }
            }
        }
    }

    /** Deletes the model (and any partial download); it is not downloaded again by itself. */
    suspend fun delete() {
        job?.cancel()
        settings.setOfflineAiAuto(false)
        unload()
        withContext(thread) {
            file.delete()
            part.delete()
            _ready.value = false
        }
    }

    /**
     * Frees the loaded model (memory and its open files in the cache). The model file stays; the
     * next answer loads it again. Waits for an answer being written to finish (same thread).
     */
    suspend fun unload() = withContext(thread) {
        conversation?.close() // the open chat before its engine
        conversation = null
        seenSystem = null
        engine?.close()
        engine = null
        warm = false
    }

    // --- Answering -------------------------------------------------------------------------
    // Measured on an emulator CPU: loading the model ~9 s, reading a prompt ~5 s (~15 s the very
    // first time), writing ~5 tokens/s. So: load it early, don't make it re-read a chat it already
    // knows, use the GPU where possible, and hand out the text while it is being written.

    /** Set once the GPU failed on this phone (e.g. no OpenCL, as on emulators): CPU from then on. */
    private val noGpu = File(context.filesDir, "litertlm_no_gpu")

    /** The open chat and the messages it has seen, to continue it without re-reading them. */
    private var conversation: Conversation? = null
    private var seenSystem: String? = null
    private var seenLastUser: ChatMessage? = null
    private var seenTurns = 0
    private var warm = false

    /**
     * One reply to [messages] (system prompt + turns). [onText] gets the text written so far,
     * every few tokens, on the model's thread. Continues the open chat when [messages] is that
     * chat plus its last answer and a new message, so only the new message has to be read.
     */
    // The engine stays loaded after the first reply (fast follow-ups) until the app goes to the background.
    suspend fun chat(messages: List<ChatMessage>, onText: (String) -> Unit = {}): String = withContext(thread) {
        try {
            generate(messages, onText)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A GPU that can't run the model often fails only here ("Can not find OpenCL library"):
            // remember it and answer on the CPU instead.
            Log.w(TAG, "reply failed (gpu=${!noGpu.exists()})", e)
            if (noGpu.exists()) throw e
            noGpu.createNewFile()
            // Closing an engine whose GPU just failed can block forever, so it is let go instead.
            // ponytail: its memory stays used until the app restarts; this is rare after gpuAvailable().
            conversation = null
            seenSystem = null
            engine = null
            generate(messages, onText)
        }
    }

    private suspend fun generate(messages: List<ChatMessage>, onText: (String) -> Unit): String {
        val system = messages.filter { it.role == "system" }.joinToString("\n") { it.content.orEmpty() }
        val turns = messages.filter { it.role != "system" }
        val n = turns.size
        val continues = conversation != null && system == seenSystem && seenTurns < MAX_KEPT_TURNS &&
            n >= 3 && turns[n - 3] == seenLastUser && turns[n - 2].role == "assistant"
        val prompt = if (continues) {
            turns.last().content.orEmpty()
        } else {
            conversation?.close()
            conversation = engine().createConversation(ConversationConfig(systemInstruction = Contents.of(system)))
            seenTurns = 0
            turns.singleOrNull()?.content
                ?: turns.joinToString("\n") { (if (it.role == "user") "User: " else "Assistant: ") + it.content.orEmpty() }
        }
        seenSystem = system
        seenLastUser = turns.lastOrNull()
        seenTurns++
        val out = StringBuilder()
        val start = SystemClock.elapsedRealtime()
        var first = 0L
        checkNotNull(conversation).sendMessageAsync(prompt).collect { chunk ->
            if (first == 0L) first = SystemClock.elapsedRealtime()
            out.append(chunk.toString())
            onText(out.toString())
        }
        Log.i(TAG, "reply: continued=$continues read=${prompt.length} chars in ${first - start} ms, " +
            "wrote ${out.length} chars in ${SystemClock.elapsedRealtime() - first} ms")
        return out.toString()
    }

    private fun engine(): Engine = engine ?: run {
        val gpu = !noGpu.exists() && gpuAvailable()
        val config = EngineConfig(
            modelPath = file.path,
            backend = if (gpu) Backend.GPU() else Backend.CPU(),
            cacheDir = context.cacheDir.path, // makes every load after the first faster
        )
        val start = SystemClock.elapsedRealtime()
        try {
            Engine(config).also { it.initialize() }
        } catch (e: Exception) {
            if (!gpu) throw e
            Log.w(TAG, "GPU load failed, using the CPU", e)
            noGpu.createNewFile()
            Engine(config.copy(backend = Backend.CPU())).also { it.initialize() }
        }.also { Log.i(TAG, "model loaded (gpu=${!noGpu.exists()}) in ${SystemClock.elapsedRealtime() - start} ms") }
    }.also { engine = it }

    /**
     * LiteRT-LM's GPU backend needs the phone's OpenCL library. Without it (emulators, some
     * phones) the GPU engine still loads but fails at the first answer, so check before trying.
     */
    private fun gpuAvailable(): Boolean = try {
        System.loadLibrary("OpenCL")
        true
    } catch (_: UnsatisfiedLinkError) {
        noGpu.createNewFile()
        false
    }


    /**
     * Loads the model and answers one tiny message in the background, so the first real offline
     * answer skips both the load and the slow first run. Once per app session.
     */
    fun warmUp() {
        if (!_ready.value || warm) return
        warm = true
        scope.launch {
            runCatching { chat(listOf(ChatMessage("system", "Reply with: OK"), ChatMessage("user", "Hi"))) }
        }
    }

    private var offlineWatch: ConnectivityManager.NetworkCallback? = null

    /**
     * App on screen: continues the automatic download, and keeps the model warm while there is
     * no internet (now, or whenever the phone loses it).
     */
    fun onForeground() {
        autoDownload()
        if (offlineWatch != null) return
        if (!online()) warmUp()
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        offlineWatch = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                // Wi-Fi → mobile data also passes through "lost": check again after a moment.
                scope.launch { delay(2.seconds); if (!online()) warmUp() }
            }
        }.also(cm::registerDefaultNetworkCallback)
    }

    /**
     * App in the background: no network, CPU or memory for the offline AI. The download stops
     * (the part fetched is kept; [onForeground] continues it) and the loaded model is freed.
     */
    fun onBackground() {
        job?.cancel()
        offlineWatch?.let { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }
        offlineWatch = null
        scope.launch { unload() }
    }

    companion object {
        private val MODEL_FILE = CommonUrl.OFFLINE_MODEL.substringAfterLast('/')
        const val MODEL_BYTES = 2_588_147_712L
        /** Auto-download leaves at least this much free space on the phone. */
        private const val FREE_SPACE_LEFT = 1_000_000_000L

        /** A kept chat starts over (re-reading only the last messages) after this many turns, so it never outgrows the model's context. */
        private const val MAX_KEPT_TURNS = 8
        private const val TAG = "LocalAi"
    }
}
