package com.learn.deutsch.translation

import com.learn.deutsch.R
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.catchingNonCancel
import com.learn.deutsch.core.toUiText
import com.learn.deutsch.core.uiText
import com.learn.deutsch.data.AppSettings
import com.learn.deutsch.data.ProviderMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import retrofit2.HttpException
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Single entry point for every translation in the app.
 *
 * - Uses the provider chosen in Settings.
 * - Retries a transient failure (network, HTTP 429/5xx) once, after a short back-off.
 * - If the online provider still fails, falls back to offline ML Kit when the user allows it and
 *   the language pair is downloaded. If the fallback fails too, the original online error is
 *   reported, because that one names the real cause.
 * - Keeps the last 300 results in an in-memory LRU cache, so repeated phrases are instant.
 *   Offline fallback results are not cached, so the next request tries online again.
 */
class TranslationRepository(
    private val providers: Map<ProviderMode, TranslationProvider>,
    private val settings: Flow<AppSettings>,
    private val retryDelay: Duration = 400.milliseconds,
) {
    // accessOrder = true makes LinkedHashMap an LRU. Even get() reorders it, so every access is synchronized.
    private val cache = object : LinkedHashMap<Triple<String, Language, Language>, TranslationResult>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Triple<String, Language, Language>, TranslationResult>?) =
            size > 300
    }

    suspend fun translate(text: String, from: Language, to: Language): TranslationResult {
        val input = text.trim()
        if (input.isEmpty() || from == to) return TranslationResult(input, providerLabel = null, offline = false)
        val key = Triple(input, from, to)
        synchronized(cache) { cache[key] }?.let { return it }

        val s = settings.first()
        val primary = providers.getValue(s.mode)
        val result = try {
            TranslationResult(withRetry { primary.translate(input, from, to) }, primary.labelRes, primary.isOffline)
        } catch (e: TranslationException) {
            val offline = providers[ProviderMode.OFFLINE]?.takeIf { !primary.isOffline && s.offlineFallback } ?: throw e
            if (!catchingNonCancel { offline.supports(from, to) }.getOrDefault(false)) throw e
            val offlineText = catchingNonCancel { offline.translate(input, from, to) }.getOrElse { throw e }
            TranslationResult(offlineText, offline.labelRes, offline = true)
        }
        if (!result.offline || primary.isOffline) synchronized(cache) { cache[key] = result }
        return result
    }

    /** Runs [block] up to [attempts] times while it keeps failing with a retryable error. */
    private suspend fun withRetry(attempts: Int = 2, block: suspend () -> String): String {
        var attempt = 1
        while (true) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val mapped = e.toTranslationException()
                if (!mapped.retryable || attempt >= attempts) throw mapped
                delay(retryDelay * attempt++)
            }
        }
    }
}

/** Maps any failure to a [TranslationException] that carries a user-facing message. */
internal fun Throwable.toTranslationException(): TranslationException = when (this) {
    is TranslationException -> this
    is IOException -> TranslationException(uiText(R.string.error_network), retryable = true, cause = this)
    is HttpException -> TranslationException(
        uiText(R.string.error_http, code()),
        retryable = code() == 429 || code() >= 500,
        cause = this,
    )
    else -> TranslationException(toUiText(R.string.error_translation_failed), cause = this)
}
