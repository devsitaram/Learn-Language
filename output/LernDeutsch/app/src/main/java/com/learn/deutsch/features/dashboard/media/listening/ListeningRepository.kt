package com.learn.deutsch.features.dashboard.media.listening

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.net.toUri
import android.media.MediaMetadataRetriever
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.util.AtomicFile
import com.learn.deutsch.R
import com.learn.deutsch.data.lastResult
import com.learn.deutsch.data.offlineDir
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.features.dashboard.media.video.CefrLevel
import com.learn.deutsch.features.dashboard.media.video.VideoDiscovery
import com.learn.deutsch.features.dashboard.media.video.VideoStore
import com.learn.deutsch.utils.TOPICS
import com.learn.deutsch.utils.core.AppException
import com.learn.deutsch.utils.core.uiText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Hören's sources (podcast feeds, AI lessons, YouTube music), downloads and its [ListeningLibrary] file. */
@Singleton
class ListeningRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val json: Json,
    private val discovery: VideoDiscovery,
    private val assistant: AiAssistant,
    private val videoStore: VideoStore,
) {
    private val file = AtomicFile(File(context.filesDir, "listening.json"))
    private val audioDir get() = File(context.filesDir, "listening").apply { mkdirs() }
    private var podcasts: List<AudioItem>? = null
    private var podcastsAt = 0L

    val musicConfigured get() = discovery.configured

    /** The level chosen for videos: Hören's level until one is picked in its filters. */
    suspend fun videoLevel(): CefrLevel = videoStore.load().level

    /** The latest episodes of every feed, cached for 30 min. A failing feed is left out; all failing is an error. */
    suspend fun podcasts(force: Boolean): List<AudioItem> = coroutineScope {
        podcasts?.takeIf { !force && System.currentTimeMillis() - podcastsAt < TTL_MS }?.let { return@coroutineScope it }
        val results = PODCASTS.map { feed ->
            async(Dispatchers.IO) {
                runCatching {
                    // Offline: the episodes last seen (kept on the phone).
                    lastResult(offlineDir(context), json, "podcast:${feed.url}", ListSerializer(AudioItem.serializer())) {
                        client.newCall(Request.Builder().url(feed.url).header("User-Agent", "Mozilla/5.0").build()).execute().use {
                            if (!it.isSuccessful) error("HTTP ${it.code}")
                            parsePodcast(it.body.byteStream(), feed)
                        }
                    }
                }.getOrNull()
            }
        }.awaitAll()
        if (results.all { it == null }) return@coroutineScope podcasts ?: throw AppException(uiText(R.string.listen_error))
        results.filterNotNull().flatten().also { podcasts = it; podcastsAt = System.currentTimeMillis() }
    }

    /** German music videos for [query] (one YouTube search; the caller keeps the result for the day). */
    suspend fun music(query: String, level: CefrLevel): List<AudioItem> =
        discovery.news(query, "de", newest = false).filter { it.audioLanguage == null || it.audioLanguage.startsWith("de") }.map {
            AudioItem(
                id = "yt:${it.id}", type = AudioType.MUSIC, titleDe = it.title, descriptionDe = it.description.take(300),
                audioUrl = it.id, cover = it.thumbnail, category = AudioCategory.MUSIC, level = level,
                durationSec = it.durationSec.toLong(), source = it.channel,
            )
        }

    /** Asks the AI for a [category] lesson at [level] on a random topic and records it with the phone's German voice. */
    suspend fun lesson(category: AudioCategory, level: CefrLevel): AudioItem {
        val kinds = AudioCategory.entries.filter { it.kind != null }
        val c = if (category.kind == null) kinds.random() else category
        val topic = TOPICS.random()
        val ai = assistant.listeningLesson(topic, c.kind!!, level.label)
        val id = "ai:${UUID.randomUUID()}"
        val out = File(audioDir, "${id.substringAfter(':')}.wav")
        synthesize(ai.transcript, level, out)
        val seconds = runCatching {
            MediaMetadataRetriever().run {
                try { setDataSource(out.path); extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() } finally { release() }
            }
        }.getOrNull()?.div(1000) ?: 0
        return AudioItem(
            id = id, type = AudioType.LESSON, titleDe = ai.titleDe, titleEn = ai.titleEn,
            descriptionDe = ai.descriptionDe, descriptionEn = ai.descriptionEn, audioUrl = out.toURI().toString(),
            category = c, level = level, durationSec = seconds, transcript = ai.transcript, translation = ai.translation,
            source = "LinguaAI", published = System.currentTimeMillis(),
        )
    }

    /** [text] read by the phone's German voice into [out] (slower for beginners; the player can change speed). */
    private suspend fun synthesize(text: String, level: CefrLevel, out: File) {
        val tts = suspendCancellableCoroutine { cont ->
            var engine: TextToSpeech? = null
            engine = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) cont.resume(engine!!)
                else cont.resumeWithException(AppException(uiText(R.string.listen_lesson_error)))
            }
            cont.invokeOnCancellation { engine.shutdown() }
        }
        try {
            if (tts.setLanguage(Locale.GERMANY) < TextToSpeech.LANG_AVAILABLE) throw AppException(uiText(R.string.listen_lesson_error))
            tts.setSpeechRate(if (level <= CefrLevel.A2) 0.85f else 1f)
            suspendCancellableCoroutine { cont ->
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) { if (cont.isActive) cont.resume(Unit) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (cont.isActive) cont.resumeWithException(AppException(uiText(R.string.listen_lesson_error)))
                    }
                })
                // ponytail: one utterance, so a text over the engine's limit (~4000 chars) is cut; lessons are ~2000 at most.
                val input = text.take(TextToSpeech.getMaxSpeechInputLength())
                if (tts.synthesizeToFile(input, null, out, "lesson") != TextToSpeech.SUCCESS) {
                    cont.resumeWithException(AppException(uiText(R.string.listen_lesson_error)))
                }
            }
        } finally {
            tts.shutdown()
        }
    }

    /** Where [download] keeps [item] (the same path every time, so a background download is found later). */
    private fun fileFor(item: AudioItem) = File(audioDir, UUID.nameUUIDFromBytes(item.id.encodeToByteArray()).toString() + ".mp3")

    /**
     * [library] plus the saved podcast episodes the background work ([com.learn.deutsch.data.OfflineWork])
     * downloaded; it only writes the files, so the open screen never overwrites its record.
     */
    suspend fun withBackgroundDownloads(library: ListeningLibrary): ListeningLibrary = withContext(Dispatchers.IO) {
        val found = library.favorites.mapNotNull { library.known[it] }
            .filter { it.type == AudioType.PODCAST && it.id !in library.downloads }
            .mapNotNull { item -> fileFor(item).takeIf { it.exists() }?.let { item.id to it.path } }
        if (found.isEmpty()) library else library.copy(downloads = library.downloads + found)
    }

    /** Background, on Wi-Fi: every saved podcast episode that is not on the phone yet. */
    suspend fun downloadFavorites() {
        val library = load()
        library.favorites.mapNotNull { library.known[it] }
            .filter { it.type == AudioType.PODCAST && it.id !in library.downloads && !fileFor(it).exists() }
            .forEach { runCatching { download(it) } }
    }

    /** Saves a podcast episode for offline listening; returns the file path. */
    suspend fun download(item: AudioItem): String = withContext(Dispatchers.IO) {
        val out = fileFor(item)
        val part = File(out.path + ".part")
        try {
            client.newCall(Request.Builder().url(item.audioUrl).build()).execute().use {
                if (!it.isSuccessful) error("HTTP ${it.code}")
                part.outputStream().use { o -> it.body.byteStream().copyTo(o) }
            }
            if (!part.renameTo(out)) error("rename")
            out.path
        } catch (e: Exception) {
            part.delete()
            throw AppException(uiText(R.string.listen_download_error), e)
        }
    }

    suspend fun delete(path: String) = withContext(Dispatchers.IO) { File(path).delete() }

    /** Comprehension questions on an AI lesson's transcript. */
    suspend fun quiz(item: AudioItem) = assistant.listeningQuiz(item.transcript, item.level.label)

    /**
     * Saves [item] where the user can find it outside the app: Downloads/LinguaAI. Podcast episodes go
     * through the system download manager (with its own progress notification); AI lessons are copied.
     * ponytail: before Android 10 the public Downloads folder needs the storage permission, so there
     * the file goes to the app's own Downloads folder (Android/data/…/files/Download) instead.
     */
    suspend fun saveToDownloads(item: AudioItem) = withContext(Dispatchers.IO) {
        val base = item.titleDe.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().take(80).ifEmpty { "audio" }
        if (item.type == AudioType.PODCAST) {
            val request = DownloadManager.Request(item.audioUrl.toUri())
                .setTitle(item.titleDe)
                .setDescription(item.source)
                .setMimeType("audio/mpeg")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= 29) request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "LinguaAI/$base.mp3")
            else request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "$base.mp3")
            context.getSystemService(DownloadManager::class.java).enqueue(request)
            return@withContext
        }
        val source = File(item.audioUrl.toUri().path ?: error("no file"))
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "$base.wav")
                put(MediaStore.Downloads.MIME_TYPE, "audio/wav")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/LinguaAI")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("insert failed")
            resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
        } else {
            source.copyTo(File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "$base.wav"), overwrite = true)
        }
    }

    suspend fun load(): ListeningLibrary = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString(ListeningLibrary.serializer(), file.readFully().decodeToString()) }.getOrNull()
    } ?: ListeningLibrary()

    suspend fun save(library: ListeningLibrary) = withContext(Dispatchers.IO) {
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(ListeningLibrary.serializer(), library).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    private companion object {
        const val TTL_MS = 30 * 60_000L
    }
}
