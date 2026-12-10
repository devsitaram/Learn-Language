package com.learn.deutsch.features.translation

import androidx.annotation.StringRes
import com.learn.deutsch.utils.core.AppException
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText

/** A translation backend: an online service or the on-device model. */
interface TranslationProvider {
    /** Short name shown in the provider chip on the Translate screen. */
    @get:StringRes
    val labelRes: Int
    val isOffline: Boolean
    suspend fun supports(from: Language, to: Language): Boolean
    suspend fun translate(text: String, from: Language, to: Language): String
}

/** [providerLabel] is null when nothing had to be translated (empty input or same language). */
data class TranslationResult(val text: String, @StringRes val providerLabel: Int?, val offline: Boolean)

/**
 * A translation failure with a user-facing [text]. [retryable] marks transient failures
 * (network, HTTP 5xx, 429) where one more attempt is worthwhile.
 */
class TranslationException(text: UiText, val retryable: Boolean = false, cause: Throwable? = null) :
    AppException(text, cause)
