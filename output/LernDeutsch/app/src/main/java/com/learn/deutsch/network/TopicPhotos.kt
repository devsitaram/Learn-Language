package com.learn.deutsch.network

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.learn.deutsch.utils.CommonUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject

/**
 * A photo, the [site] it comes from (e.g. "Flickr") and its full [credit] as the license asks,
 * e.g. "Oshkosh · Flickr · CC BY 2.0" (just "Wikipedia" for the article's own photos).
 */
data class TopicPhoto(val bitmap: Bitmap, val site: String, val credit: String)

private data class Candidate(val url: String, val site: String, val credit: String)

/**
 * Photos of a topic from free, keyless sources: first the photos of its English Wikipedia
 * article (they show exactly the topic), then openly licensed photos found by Open verse
 * (Flickr, Wikimedia Commons, museums, ...). Everything fails soft: no network, no results or
 * an undecodable file just give fewer photos.
 */
class TopicPhotos @Inject constructor(private val client: OkHttpClient, private val json: Json) {

    /** Up to [max] photos of [wikiTitle], downloaded in parallel; Wikipedia's lead photo as a last resort. */
    suspend fun photos(wikiTitle: String, max: Int = 5): List<TopicPhoto> =
        if (wikiTitle.isBlank()) emptyList() else withContext(Dispatchers.IO) { search(wikiTitle, max) }

    private suspend fun search(wikiTitle: String, max: Int): List<TopicPhoto> = coroutineScope {
        val wiki = runCatching { wikipediaCandidates(wikiTitle) }.getOrDefault(emptyList())
        // Open verse also returns Wikimedia files the article already has: skip the same file names.
        val seen = wiki.map { fileKey(it.url) }.toSet()
        val more = if (wiki.size >= max) emptyList() else runCatching { openVerseCandidates(wikiTitle) }
            .getOrDefault(emptyList()).filterNot { fileKey(it.url) in seen }
        // A few spare candidates, because some downloads fail.
        val candidates = (wiki + more).take(max + 3)
        val photos = coroutineScope {
            candidates.map { c -> async { runCatching { get(c.url)?.let(::decode) }.getOrNull()?.let { TopicPhoto(it, c.site, c.credit) } } }
                .awaitAll().filterNotNull().take(max)
        }
        photos.ifEmpty { listOfNotNull(leadImage(wikiTitle)?.let { TopicPhoto(it, WIKIPEDIA, WIKIPEDIA) }) }
    }

    /** URL of the first photo of [wikiTitle]'s English Wikipedia article, or null. */
    suspend fun firstPhotoUrl(wikiTitle: String): String? = withContext(Dispatchers.IO) {
        runCatching { wikipediaCandidates(wikiTitle).firstOrNull()?.url }.getOrNull()
    }

    /** The picture at [url], or null when it can't be downloaded. */
    suspend fun bitmap(url: String): Bitmap? = withContext(Dispatchers.IO) { runCatching { get(url)?.let(::decode) }.getOrNull() }

    /** The article's gallery photos (no SVG drawings or maps), in article order. */
    private fun wikipediaCandidates(title: String): List<Candidate> {
        val body = get("${CommonUrl.WIKI_MEDIA_LIST}${encodeTitle(title)}")?.decodeToString() ?: return emptyList()
        return json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty().map { it.jsonObject }
            .filter { it.string("type") == "image" && it["showInGallery"]?.jsonPrimitive?.booleanOrNull != false }
            // srcset is smallest first; the largest (~1000 px) also looks sharp full screen.
            .mapNotNull { it["srcset"]?.jsonArray?.lastOrNull()?.jsonObject?.string("src") }
            .filterNot { it.contains(".svg", ignoreCase = true) }
            .map { Candidate(if (it.startsWith("//")) "https:$it" else it, WIKIPEDIA, WIKIPEDIA) }
    }

    /** Openly licensed photos from other sites, most relevant first; small ones are skipped. */
    private fun openVerseCandidates(query: String): List<Candidate> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val body = get("${CommonUrl.OPEN_VERSE_IMAGES}?q=$q&page_size=10&mature=false")?.decodeToString() ?: return emptyList()
        return json.parseToJsonElement(body).jsonObject["results"]?.jsonArray.orEmpty().map { it.jsonObject }
            .mapNotNull { r ->
                val width = r["width"]?.jsonPrimitive?.intOrNull ?: 0
                val height = r["height"]?.jsonPrimitive?.intOrNull ?: 0
                if (width in 1..<400 || height in 1..<300) return@mapNotNull null
                // Big originals (several MB) come as Open verse's smaller thumbnail instead.
                val url = if (maxOf(width, height) in 1..2000) r.string("url") else r.string("thumbnail") ?: r.string("url")
                val site = r.string("source").orEmpty().replace('_', ' ').replaceFirstChar(Char::uppercase)
                url?.let { Candidate(it, site, openVerseCredit(r, site)) }
            }
    }

    /** "Oshkosh · Flickr · CC BY 2.0": creator (if known), site and license, as the licenses require. */
    private fun openVerseCredit(r: JsonObject, site: String): String {
        val license = when (val l = r.string("license").orEmpty()) {
            "cc0" -> "CC0"
            "pdm" -> "Public domain"
            else -> "CC ${l.uppercase()} ${r.string("license_version").orEmpty()}".trim()
        }
        return listOfNotNull(r.string("creator")?.takeIf { it.isNotBlank() }, site, license).joinToString(" · ")
    }

    /** The lead photo from the page summary, when the article has no gallery photos. */
    private fun leadImage(title: String): Bitmap? = runCatching {
        val summary = json.parseToJsonElement(
            get("${CommonUrl.WIKI_SUMMARY}${encodeTitle(title)}")?.decodeToString() ?: return@runCatching null
        ).jsonObject
        val thumbnail = summary["thumbnail"]?.jsonObject?.string("source")
        val original = summary["originalimage"]?.jsonObject?.string("source")
        // A 960 px rendition is sharp on phones and far smaller than the original upload.
        listOfNotNull(thumbnail?.replace(Regex("/\\d+px-"), "/960px-"), thumbnail, original)
            .firstNotNullOfOrNull { url -> get(url)?.let(::decode) }
    }.getOrNull()

    private fun get(url: String): ByteArray? {
        // Wikimedia asks API clients for a descriptive User-Agent (generic app name only).
        val request = Request.Builder().url(url).header("User-Agent", "LinguaAI-Android/1.0").build()
        return client.newCall(request).execute().use { if (it.isSuccessful) it.body.bytes() else null }
    }

    /** Decodes at most ~1200 px wide, so a huge original can never run the app out of memory. */
    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null // e.g. SVG, which BitmapFactory cannot read
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1200) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val WIKIPEDIA = "Wikipedia"
        private val FILE_NAME = Regex("""[^/]+\.(?:jpe?g|png|webp|gif)""", RegexOption.IGNORE_CASE)

        fun encodeTitle(title: String): String = URLEncoder.encode(title.trim().replace(' ', '_'), "UTF-8")

        /** The image's file name (first one in the URL: a Wikimedia thumb URL names the original first). */
        fun fileKey(url: String): String =
            FILE_NAME.find(URLDecoder.decode(url, "UTF-8"))?.value?.lowercase() ?: url

        fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.content
    }
}
