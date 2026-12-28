package com.learn.deutsch.features.dashboard.media.newsArticles

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.core.util.AtomicFile
import com.learn.deutsch.R
import com.learn.deutsch.data.lastResult
import com.learn.deutsch.data.offlineDir
import com.learn.deutsch.features.dashboard.media.video.VideoDiscovery
import com.learn.deutsch.utils.core.AppException
import com.learn.deutsch.utils.core.uiText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Publisher RSS feeds and YouTube news videos, cached for the app run and the last ones kept on
 * the phone for offline ([lastResult]), plus the user's [NewsLibrary].
 */
@Singleton
class NewsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val json: Json,
    private val discovery: VideoDiscovery,
) {
    private class Cached(val articles: List<Article>, val at: Long)

    private val feeds = ConcurrentHashMap<String, Cached>()
    private val videos = ConcurrentHashMap<String, List<NewsVideo>>()
    private val images = LruCache<String, Bitmap>(80)
    private val file = AtomicFile(File(context.filesDir, "news.json"))

    val videosConfigured: Boolean get() = discovery.configured

    /**
     * Every item of [list], fetched in parallel (cached for [TTL_MS] unless [force]). A feed that
     * fails is left out; only when all fail is it an error.
     */
    suspend fun articles(list: List<Feed>, force: Boolean): List<Article> = coroutineScope {
        val now = System.currentTimeMillis()
        val results = list.map { feed ->
            async(Dispatchers.IO) {
                feeds[feed.url]?.takeIf { !force && now - it.at < TTL_MS }?.articles
                    ?: runCatching { lastResult(offlineDir(context), json, "feed:${feed.url}", ListSerializer(Article.serializer())) { fetch(feed) } }
                        .onSuccess { feeds[feed.url] = Cached(it, now) }
                        .getOrElse { feeds[feed.url]?.articles }
            }
        }.awaitAll()
        if (list.isNotEmpty() && results.all { it == null }) throw AppException(uiText(R.string.news_error))
        results.filterNotNull().flatten()
    }

    /** Everything loaded so far (for related articles). */
    fun loaded(): List<Article> = feeds.values.flatMap { it.articles }

    private fun fetch(feed: Feed): List<Article> =
        client.newCall(Request.Builder().url(feed.url).header("User-Agent", "Mozilla/5.0").build()).execute().use {
            if (!it.isSuccessful) error("HTTP ${it.code}")
            parseFeed(it.body.byteStream(), feed)
        }

    /** A thumbnail, scaled down to about [width] px so 1920 px publisher images don't fill memory. */
    suspend fun image(url: String, width: Int = 640): Bitmap? = if (url.isBlank()) null else
        images.get(url) ?: withContext(Dispatchers.IO) {
            runCatching {
                val bytes = client.newCall(Request.Builder().url(url).build()).execute().use {
                    if (it.isSuccessful) it.body.bytes() else null
                } ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= width) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()?.also { images.put(url, it) }
        }

    // ponytail: in-memory per app run; each search costs 100 of the key's 10,000 daily quota units.
    suspend fun videos(query: String, language: String?, newest: Boolean): List<NewsVideo> {
        val key = "$query|$language|$newest"
        // relevanceLanguage only biases the search, so drop videos tagged with another audio language.
        return videos[key] ?: lastResult(offlineDir(context), json, "news:$key", ListSerializer(NewsVideo.serializer())) {
            discovery.news(query, language, newest)
                .filter { language == null || it.audioLanguage == null || it.audioLanguage.startsWith(language) }
                .map { NewsVideo(it.id, it.title, it.channel, it.description, it.thumbnail, it.durationSec, it.published) }
        }.also { videos[key] = it }
    }

    suspend fun load(): NewsLibrary = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString(NewsLibrary.serializer(), file.readFully().decodeToString()) }.getOrNull()
    } ?: NewsLibrary()

    suspend fun save(library: NewsLibrary) = withContext(Dispatchers.IO) {
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(NewsLibrary.serializer(), library).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    private companion object {
        const val TTL_MS = 10 * 60_000L
    }
}
