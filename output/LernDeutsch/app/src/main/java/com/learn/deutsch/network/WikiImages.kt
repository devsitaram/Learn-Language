package com.learn.deutsch.network

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import javax.inject.Inject

/**
 * The lead photo of an English Wikipedia article, via the free, keyless page-summary API.
 * Everything fails soft: no article, no photo, no network or an undecodable file all give null.
 */
class WikiImages @Inject constructor(private val client: OkHttpClient, private val json: Json) {

    suspend fun leadImage(articleTitle: String): Bitmap? = withContext(Dispatchers.IO) {
        if (articleTitle.isBlank()) return@withContext null
        runCatching {
            val path = URLEncoder.encode(articleTitle.trim().replace(' ', '_'), "UTF-8")
            val summary = json.parseToJsonElement(get("$SUMMARY_URL$path")?.decodeToString() ?: return@runCatching null).jsonObject
            val thumbnail = summary["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.content
            val original = summary["originalimage"]?.jsonObject?.get("source")?.jsonPrimitive?.content
            // A 960 px rendition is sharp on phones and far smaller than the original upload.
            val candidates = listOfNotNull(thumbnail?.replace(Regex("/\\d+px-"), "/960px-"), thumbnail, original)
            candidates.firstNotNullOfOrNull { url -> get(url)?.let(::decode) }
        }.getOrNull()
    }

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
        const val SUMMARY_URL = "https://en.wikipedia.org/api/rest_v1/page/summary/"
    }
}
