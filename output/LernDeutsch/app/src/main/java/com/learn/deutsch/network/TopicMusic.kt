package com.learn.deutsch.network

import com.learn.deutsch.utils.CommonUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import javax.inject.Inject

/** A streamable music track and its credit, e.g. "«Motivation» – Alumo · Jamendo · CC BY-SA 3.0". */
data class MusicTrack(val url: String, val credit: String, val motivating: Int = 0)

/**
 * Real background music for AI Speech: openly licensed tracks found by Openverse (mostly
 * Jamendo). Only licenses that allow commercial use and adaptation; at least a minute-long, so the loop isn't
 * noticeable. Fails soft: no internet or no result gives null (the app then synthesizes music).
 */
open class TopicMusic @Inject constructor(private val client: OkHttpClient, private val json: Json) {

    /** A track for [query] (the AI's words, e.g. "epic cinematic"), picked at random from the best few. */
    // open: unit tests replace it, so no search outlives a test on a background thread.
    open suspend fun find(query: String): MusicTrack? = withContext(Dispatchers.IO) {
        // A motivating track for the AI's words; else one from the fallback (13 of 13 motivating
        // when measured); else any calm instrumental track at all.
        val tracks = search(query.ifBlank { FALLBACK }).orEmpty()
        val fallback by lazy { search(FALLBACK).orEmpty() }
        (tracks.motivating() ?: fallback.motivating() ?: tracks.ifEmpty { fallback }).take(5).randomOrNull()
    }

    private fun List<MusicTrack>.motivating() = filter { it.motivating > 0 }.ifEmpty { null }

    // Licenses must allow commercial use and adaptation (music under narration): no NC, no ND.
    private fun search(query: String): List<MusicTrack>? = runCatching {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "${CommonUrl.OPEN_VERSE_AUDIO}?q=$q&category=music&license_type=commercial,modification&length=medium,long&page_size=20"
        val request = Request.Builder().url(url).header("User-Agent", "LinguaAI-Android/1.0").build()
        val body = client.newCall(request).execute().use { if (it.isSuccessful) it.body.string() else null }
        body?.let { parseMusic(it, json) }
    }.getOrNull()

    private companion object {
        const val FALLBACK = "epic cinematic"
    }
}

/**
 * Playable tracks (MP3, at least a minute) from an Openverse audio response, the best first.
 * Background only: tagged "instrumental" (no singing or voices), not fast, not a loud genre, not
 * gloomy. Best = most motivating mood tags (uplifting, energetic, epic, …), then Openverse's order.
 */
internal fun parseMusic(body: String, json: Json): List<MusicTrack> =
    json.parseToJsonElement(body).jsonObject["results"]?.jsonArray.orEmpty().map { it.jsonObject }.mapNotNull { r ->
        val url = r.string("url") ?: return@mapNotNull null
        val type = r.string("filetype").orEmpty()
        val millis = r["duration"]?.jsonPrimitive?.intOrNull ?: 0
        if (!type.startsWith("mp3") || millis < 60_000) return@mapNotNull null
        val tags = r["tags"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject.string("name") }
        val genres = r["genres"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
        if ("instrumental" !in tags || "speed_high" in tags || genres.any { it in LOUD_GENRES }) return@mapNotNull null
        if (tags.any { it in GLOOMY_MOODS }) return@mapNotNull null
        MusicTrack(url, musicCredit(r), motivating = tags.count { it in MOTIVATING_MOODS })
    }.sortedByDescending { it.motivating } // stable: equal scores keep Openverse's order

/** Jamendo mood tags that make narration feel motivating. */
private val MOTIVATING_MOODS = setOf(
    "uplifting", "inspirational", "inspiring", "motivational", "energetic", "happy", "positive",
    "epic", "majestic", "heroic", "adventure", "hopeful", "optimistic", "triumphant",
)

private val GLOOMY_MOODS = setOf("dark", "fear", "horror", "sad", "melancholic", "scary", "angry", "aggressive")

private val LOUD_GENRES = setOf(
    "dubstep", "metal", "rock", "punk", "hiphop", "rap", "hardcore", "drumnbass", "trance", "techno", "house", "dance",
)

/** "«Title» – Creator · Jamendo · CC BY-SA 3.0", as the licenses ask. */
private fun musicCredit(r: JsonObject): String {
    val site = r.string("source").orEmpty().replace('_', ' ').replaceFirstChar(Char::uppercase)
    val license = when (val l = r.string("license").orEmpty()) {
        "cc0" -> "CC0"
        "pdm" -> "Public domain"
        else -> "CC ${l.uppercase()} ${r.string("license_version").orEmpty()}".trim()
    }
    val title = r.string("title")?.takeIf { it.isNotBlank() }?.let { "«$it»" }
    val by = listOfNotNull(title, r.string("creator")?.takeIf { it.isNotBlank() }).joinToString(" – ")
    return listOf(by, site, license).filter { it.isNotBlank() }.joinToString(" · ")
}

private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.content
