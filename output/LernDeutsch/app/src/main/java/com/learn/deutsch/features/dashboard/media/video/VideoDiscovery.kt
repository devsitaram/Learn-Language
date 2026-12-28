package com.learn.deutsch.features.dashboard.media.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.util.AtomicFile
import com.learn.deutsch.BuildConfig
import com.learn.deutsch.R
import com.learn.deutsch.data.lastResult
import com.learn.deutsch.data.offlineDir
import com.learn.deutsch.ai.AiAssistant
import com.learn.deutsch.ai.VideoReview
import com.learn.deutsch.utils.TOPICS
import com.learn.deutsch.utils.core.AppException
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.uiText
import com.learn.deutsch.utils.CommonUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.TimeZone
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/** A YouTube video as the Data API describes it. */
data class YtVideo(
    val id: String,
    val title: String,
    val channel: String,
    val description: String,
    val tags: List<String> = emptyList(),
    val categoryId: String = "27",
    /** e.g. "de" or "en-US"; null when the uploader didn't set it. */
    val audioLanguage: String? = null,
    val thumbnail: String = "",
    val durationSec: Int = 600,
    val captions: Boolean = false,
    val embeddable: Boolean = true,
    val ageRestricted: Boolean = false,
    /** ISO date, e.g. "2026-12-14T03:00:00Z". */
    val published: String = "",
)

/** Videos found for a topic; [aiChecked] false when only the keyword checks could be run. */
@Serializable
class Discovery(val videos: List<LearningVideo>, val aiChecked: Boolean)

/** [VideoDiscovery]'s search results of one [day] (days since 1970), saved to disk. */
@Serializable
private class SearchCache(val day: Long, val results: Map<String, Discovery>)

/**
 * Finds language-learning videos in three steps, each stricter than the last:
 * 1. YouTube search: always "learn <language> <level> <topic>", in the language's region,
 *    safe search, embeddable videos only.
 * 2. [learningCandidates]: keyword, category, audio language, duration and level checks.
 * 3. The AI ([AiAssistant.videoReview]) judges each remaining video's relevance and level from
 *    its title, channel, description and captions; only what it keeps is shown.
 * Without an AI the keyword-checked videos are shown, marked as not AI-checked.
 */
@Singleton
class VideoDiscovery @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val json: Json,
    private val assistant: AiAssistant,
) {
    val configured: Boolean get() = BuildConfig.YOUTUBE_API_KEY.isNotBlank()

    // A search costs 100 of the key's 10,000 daily quota units, so the results are kept on disk
    // for the day: reopening the app shows the same videos without searching again.
    private val cacheFile = AtomicFile(File(context.filesDir, "video_searches.json"))
    private var cache: MutableMap<String, Discovery>? = null
    /** YouTube's quota day: it resets at midnight Pacific time. */
    private val today: Long
        get() = System.currentTimeMillis().let { it + PACIFIC.getOffset(it) } / DAY_MS

    /** The quota day the search limit ran out: no more searches until the next one. */
    @Volatile private var searchQuotaDay = -1L

    /** Today's saved results (yesterdays are dropped); read from disk once per app run. */
    private suspend fun cache(): MutableMap<String, Discovery> = cache ?: withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString(SearchCache.serializer(), cacheFile.readFully().decodeToString()) }
            .getOrNull()?.takeIf { it.day == today }?.results.orEmpty().toMutableMap()
    }.also { cache = it }

    private suspend fun keep(key: String, result: Discovery) {
        val text = json.encodeToString(SearchCache.serializer(), SearchCache(today, cache().apply { put(key, result) }.toMap()))
        withContext(Dispatchers.IO) {
            val out = runCatching { cacheFile.startWrite() }.getOrNull() ?: return@withContext
            try {
                out.write(text.encodeToByteArray())
                cacheFile.finishWrite(out)
            } catch (_: IOException) {
                cacheFile.failWrite(out)
            }
        }
    }

    /** Today's result, else a new search; offline (or out of quota) the last one found for it. */
    suspend fun find(language: Language, level: CefrLevel, topic: String): Discovery {
        val key = "$language|$level|${topic.trim().lowercase()}"
        return cache()[key] ?: lastResult(offlineDir(context), json, "find:$key", Discovery.serializer()) {
            search(key, language, level, topic)
        }
    }

    private suspend fun search(key: String, language: Language, level: CefrLevel, topic: String): Discovery {
        val candidates = withContext(Dispatchers.IO) {
            learningCandidates(
                details(searchIds(searchQuery(language, level, topic), language)),
                language,
                level
            )
        }.take(MAX_REVIEW)
        if (candidates.isEmpty()) return Discovery(
            emptyList(),
            aiChecked = true
        ).also { keep(key, it) }
        // The AI check is optional: when the AIs are slow or busy, the videos show unchecked
        // after 5 s instead of waiting minutes for every backup AI in turn.
        val review = try {
            withTimeoutOrNull(5.seconds) {
                assistant.videoReview(
                    language,
                    level.label,
                    topic,
                    candidates.joinToString("\n") { it.line() })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return Discovery(reviewed(candidates, review, language, level, topic), review != null)
            .also { if (review != null) keep(key, it) }
    }

    suspend fun thumbnail(url: String): Bitmap? =
        if (url.isBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (r.isSuccessful) r.body.bytes()
                        .let { BitmapFactory.decodeByteArray(it, 0, it.size) } else null
                }
            }.getOrNull()
        }

    /**
     * Shorts tab: short clips (YouTube Shorts, under 4 min) about learning [language]. Each call
     * searches a random topic of [TOPICS] in a random order, so More and pull-to-refresh bring
     * different ones; a topic with nothing suitable falls back to a general Shorts search.
     * Keyword-checked, no AI review. [topic]: the user's search (e.g. "grammar") instead of a random topic;
     * its fallback stays on that topic.
     */
    suspend fun shorts(language: Language, topic: String? = null, random: Random = Random): List<LearningVideo> {
        val key = if (topic.isNullOrBlank()) "shorts:$language" else "shorts:$language:${topic.lowercase()}"
        return lastResult(offlineDir(context), json, key, ListSerializer(LearningVideo.serializer())) {
            searchShorts(language, topic?.takeIf { it.isNotBlank() }, random)
        }
    }

    private suspend fun searchShorts(language: Language, topic: String?, random: Random): List<LearningVideo> =
        withContext(Dispatchers.IO) {
            val order = if (topic != null) "relevance" else listOf("relevance", "viewCount", "date").random(random)
            val learn = if (language == Language.GERMAN) "learn german" else "learn English"
            val topicQuery = "$learn ${topic ?: TOPICS.random(random)} #shorts"
            val fallback = if (topic != null) "$topic #shorts" else shortsQueries(language).random(random)
            for (query in listOf(topicQuery, fallback)) {
                val ids = get(
                    "search",
                    "part" to "id", "type" to "video", "maxResults" to "25", "q" to query, "order" to order,
                    "videoDuration" to "short", "relevanceLanguage" to language.tag,
                    "safeSearch" to "strict", "videoEmbeddable" to "true",
                )["items"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject["id"]?.jsonObject?.str("videoId") }
                val found = shortCandidates(details(ids), language)
                if (found.isNotEmpty()) return@withContext found.map { it.toLearning(language, null, query.removeSuffix(" #shorts"), "").copy(short = true) }
            }
            emptyList()
        }

    /** News videos (News & Articles): a plain YouTube search, no learning filter or AI check. */
    suspend fun news(query: String, language: String?, newest: Boolean): List<YtVideo> =
        withContext(Dispatchers.IO) {
            val params = listOfNotNull(
                "part" to "id", "type" to "video", "maxResults" to "25", "q" to query,
                "order" to if (newest) "date" else "relevance", "safeSearch" to "moderate",
                "videoEmbeddable" to "true", language?.let { "relevanceLanguage" to it },
            )
            details(get("search", *params.toTypedArray())["items"]?.jsonArray.orEmpty()
                .mapNotNull { it.jsonObject["id"]?.jsonObject?.str("videoId") })
        }.filter { it.embeddable && !it.ageRestricted }

    private fun searchIds(query: String, language: Language): List<String> = get(
        "search",
        "part" to "id", "type" to "video", "maxResults" to "25", "q" to query,
        "relevanceLanguage" to language.tag, "safeSearch" to "strict",
        "videoEmbeddable" to "true", "videoSyndicated" to "true",
    )["items"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject["id"]?.jsonObject?.str("videoId") }

    private fun details(ids: List<String>): List<YtVideo> = if (ids.isEmpty()) emptyList() else
        get(
            "videos",
            "part" to "snippet,contentDetails,status",
            "id" to ids.joinToString(",")
        )["items"]
            ?.jsonArray.orEmpty().mapNotNull { parseVideo(it.jsonObject) }

    private fun get(path: String, vararg params: Pair<String, String>): JsonObject {
        if (path == "search" && searchQuotaDay == today) throw AppException(uiText(R.string.video_error_quota))
        val url = "${CommonUrl.YOUTUBE_API}$path".toHttpUrl().newBuilder().apply {
            params.forEach { [k, v] -> addQueryParameter(k, v) }
            addQueryParameter("key", BuildConfig.YOUTUBE_API_KEY)
        }.build()
        val response = try {
            client.newCall(Request.Builder().url(url).build()).execute()
        } catch (e: IOException) {
            throw AppException(uiText(R.string.error_network), e)
        }
        return response.use {
            val body = it.body.string()
            // 429 / rateLimitExceeded: the daily "Search Queries" limit (100 per project).
            val quota = !it.isSuccessful &&
                (it.code == 429 || listOf("quotaExceeded", "dailyLimitExceeded", "rateLimitExceeded").any { r -> r in body })
            if (quota && path == "search") searchQuotaDay = today
            if (!it.isSuccessful) throw AppException(
                when {
                    quota -> uiText(R.string.video_error_quota)
                    "API_KEY" in body || "keyInvalid" in body || "accessNotConfigured" in body -> uiText(
                        R.string.video_error_key
                    )

                    else -> uiText(R.string.error_http, it.code)
                }
            )
            json.parseToJsonElement(body).jsonObject
        }
    }

    private companion object {
        const val MAX_REVIEW = 15
        const val DAY_MS = 24 * 60 * 60 * 1000L
        val PACIFIC: TimeZone = TimeZone.getTimeZone("America/Los_Angeles")
    }
}

private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.content

internal fun parseVideo(item: JsonObject): YtVideo? {
    val id = item.str("id") ?: return null
    val s = item["snippet"]?.jsonObject ?: return null
    val details = item["contentDetails"]?.jsonObject
    val status = item["status"]?.jsonObject
    val thumbs = s["thumbnails"]?.jsonObject
    return YtVideo(
        id = id,
        title = s.str("title").orEmpty(),
        channel = s.str("channelTitle").orEmpty(),
        description = s.str("description").orEmpty(),
        tags = s["tags"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
        categoryId = s.str("categoryId").orEmpty(),
        audioLanguage = s.str("defaultAudioLanguage") ?: s.str("defaultLanguage"),
        thumbnail = listOf(
            "medium",
            "high",
            "default"
        ).firstNotNullOfOrNull { thumbs?.get(it)?.jsonObject?.str("url") }.orEmpty(),
        durationSec = isoSeconds(details?.str("duration")),
        captions = details?.str("caption") == "true",
        embeddable = status?.get("embeddable")?.jsonPrimitive?.booleanOrNull != false &&
                status?.str("privacyStatus").let { it == null || it == "public" } &&
                s.str("liveBroadcastContent").let { it == null || it == "none" },
        ageRestricted = details?.get("contentRating")?.jsonObject?.str("ytRating") == "ytAgeRestricted",
        published = s.str("publishedAt").orEmpty(),
    )
}

/** "PT1H2M3S" → 3723; 0 for anything else (live streams are "P0D"). */
internal fun isoSeconds(duration: String?): Int {
    val m = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""").matchEntire(duration ?: return 0)
        ?: return 0
    val [h, min, s] = m.destructured
    return (h.toIntOrNull() ?: 0) * 3600 + (min.toIntOrNull() ?: 0) * 60 + (s.toIntOrNull() ?: 0)
}

/** Music, gaming, entertainment, comedy, film, sports, autos, pets and shows: never learning videos. */
private val REJECTED_CATEGORIES =
    setOf("1", "2", "10", "15", "17", "20", "23", "24") + (30..44).map { "$it" }

/** News, education, science: native videos of these may suit C1, C2 and "More" learners. */
private val FACTUAL_CATEGORIES = setOf("25", "27", "28", "29")

private val NOT_LEARNING = listOf(
    "music video",
    "lyrics",
    "gameplay",
    "let's play",
    "minecraft",
    "fortnite",
    "prank",
    "trailer",
    "#shorts",
    "asmr",
)

private val LEARNING_WORDS = listOf(
    "lern",
    "learn",
    "lesson",
    "lektion",
    "kurs",
    "course",
    "grammat",
    "vocab",
    "wortschatz",
    "übung",
    "practice",
    "prüfung",
    "exam",
    "hören",
    "listening",
    "sprechen",
    "speaking",
    "aussprache",
    "pronunciation",
    "anfänger",
    "beginner",
    "einfach",
    "easy",
    "slow",
    "langsam",
    "podcast",
    "nachrichten",
    "news",
    "dialog",
    "conversation",
    "gespräch",
    "verb",
    "artikel",
    "daf",
    "a1",
    "a2",
    "b1",
    "b2",
    "c1",
    "c2",
)

private val LEVEL_TOKEN = Regex("""\b([abc][12])\b""")

/** Words of the language a video must be about, and phrases of videos teaching the other language. */
private fun Language.names(): List<String> =
    if (this == Language.GERMAN) listOf("deutsch", "german") else listOf("english", "englisch")

private fun Language.otherCourses(): List<String> = if (this == Language.GERMAN) {
    listOf(
        "learn English",
        "englisch lernen",
        "English lesson",
        "English grammar",
        "English vocabulary",
        "English conversation"
    )
} else {
    listOf(
        "learn german",
        "deutsch lernen",
        "german lesson",
        "german grammar",
        "german vocabulary",
        "deutschkurs",
        "easy german"
    )
}

/**
 * The keyword checks: embeddable, not age-restricted, 1 minute to 3 hours, not a rejected
 * category, spoken in the language (or English, for lessons explained in English), never a course
 * of the other language, never music/games/pranks, about learning the language (or, from C1, a
 * factual native video), and not labeled only with levels far from [level].
 */
internal fun learningCandidates(
    videos: List<YtVideo>,
    language: Language,
    level: CefrLevel
): List<YtVideo> = videos.filter { v ->
    val text = listOf(
        v.title,
        v.description.take(600),
        v.channel,
        v.tags.joinToString(" ")
    ).joinToString(" ").lowercase()
    val audio = v.audioLanguage?.lowercase()
    val audioOk = audio == null || audio.startsWith(language.tag) || audio.startsWith("en")
    val advanced = level >= CefrLevel.C1
    val learning = language.names().any { it in text } && LEARNING_WORDS.any { it in text }
    val nativeFactual =
        advanced && audio?.startsWith(language.tag) == true && v.categoryId in FACTUAL_CATEGORIES
    val levels =
        LEVEL_TOKEN.findAll(v.title.lowercase()).mapNotNull { CefrLevel.parse(it.value) }.toList()
    v.embeddable && !v.ageRestricted && v.durationSec in 60..3 * 3600 &&
            v.categoryId !in REJECTED_CATEGORIES && audioOk &&
            language.otherCourses().none { it in text } && NOT_LEARNING.none { it in text } &&
            (learning || nativeFactual) &&
            (levels.isEmpty() || levels.any { level.accepts(it) })
}

/**
 * Searches for the Shorts tab: mostly animated, cartoon and AI-made explainers (easy to follow),
 * plus a few fun or quick-tip clips.
 */
internal fun shortsQueries(language: Language): List<String> = if (language == Language.GERMAN) listOf(
    "deutsch lernen animation #shorts", "learn german cartoon #shorts", "german animated lesson #shorts",
    "deutsch lernen zeichentrick #shorts", "learn german ai animation #shorts", "german words animated #shorts",
    "deutsch lernen lustig #shorts", "german grammar tip #shorts",
) else listOf(
    "learn English animation #shorts", "English cartoon lesson #shorts", "English animated vocabulary #shorts",
    "learn English ai animation #shorts", "English idioms animated #shorts", "funny English lesson #shorts",
    "English grammar tip #shorts",
)

/**
 * Shorts checks: embeddable, not age-restricted, at most 3 minutes, spoken in the language or
 * English, about the language, never a course of the other language, never music/games/pranks.
 */
internal fun shortCandidates(videos: List<YtVideo>, language: Language): List<YtVideo> = videos.filter { v ->
    val text = listOf(v.title, v.description.take(600), v.channel, v.tags.joinToString(" ")).joinToString(" ").lowercase()
    val audio = v.audioLanguage?.lowercase()
    v.embeddable && !v.ageRestricted && v.durationSec in 1..180 &&
        (audio == null || audio.startsWith(language.tag) || audio.startsWith("en")) &&
        language.names().any { it in text } && language.otherCourses().none { it in text } &&
        NOT_LEARNING.none { it != "#shorts" && it in text }
}

/**
 * The AI's choice: only kept videos at about [level], exact level first, otherwise in the AI's
 * order. Without a [review] (no AI available) all keyword-checked [candidates], not AI-checked.
 */
internal fun reviewed(
    candidates: List<YtVideo>,
    review: VideoReview?,
    language: Language,
    level: CefrLevel,
    topic: String,
): List<LearningVideo> {
    if (review == null) return candidates.map { it.toLearning(language, null, topic, "") }
    val byId = candidates.associateBy { it.id }
    return review.videos.filter { it.keep }.mapNotNull { verdict ->
        val video = byId[verdict.id] ?: return@mapNotNull null
        val videoLevel = CefrLevel.parse(verdict.level)
        if (!level.accepts(videoLevel)) null else video.toLearning(
            language,
            videoLevel,
            verdict.topic.ifBlank { topic },
            verdict.why
        )
    }.distinctBy { it.id }.sortedBy { if (it.level == level) 0 else 1 }
}

private fun YtVideo.toLearning(language: Language, level: CefrLevel?, topic: String, why: String) =
    LearningVideo(
        id = id,
        title = title,
        channel = channel,
        description = description,
        thumbnail = thumbnail,
        durationSec = durationSec,
        language = language,
        level = level,
        topic = topic,
        why = why,
        captions = captions,
    )

/** One line per video for the AI. */
private fun YtVideo.line(): String =
    "$id | $title | $channel | ${durationSec / 60} min | captions: ${if (captions) "yes" else "no"} | " +
            description.take(200).replace('\n', ' ')
