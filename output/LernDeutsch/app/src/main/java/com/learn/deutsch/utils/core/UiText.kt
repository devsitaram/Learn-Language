package com.learn.deutsch.utils.core

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources

/**
 * Text for the user that is looked up in strings.xml only when it is shown.
 *
 * ViewModels and the data layer produce [UiText] instead of `String`. That way they never need
 * a `Context`, stay testable on the plain JVM, and a message on screen follows a locale change.
 */
sealed interface UiText {
    /**
     * A string resource. [args] are its format arguments; an arg that is itself a [UiText]
     * (for example a language name) is resolved too.
     */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** Text from outside the app, such as a server's error detail, that cannot be translated. */
    data class Raw(val text: String) : UiText
}

/** Shorthand for [UiText.Res], e.g. `uiText(R.string.error_http, 503)`. */
fun uiText(@StringRes id: Int, vararg args: Any): UiText = UiText.Res(id, args.toList())

fun UiText.resolve(resources: Resources): String = when (this) {
    is UiText.Raw -> text
    // Without args use getString(id), so a plain string is never run through the formatter.
    is UiText.Res -> if (args.isEmpty()) {
        resources.getString(id)
    } else {
        resources.getString(id, *args.map { if (it is UiText) it.resolve(resources) else it }.toTypedArray())
    }
}

/** Resolves this text inside a composable; it is re-read when the configuration changes. */
@Composable
@ReadOnlyComposable
fun UiText.asString(): String = resolve(LocalResources.current)

/** A failure whose [text] can be shown to the user as is. */
open class AppException(val text: UiText, cause: Throwable? = null) : Exception(cause)

/**
 * The best message for any failure: our own [AppException] text, otherwise the exception's raw
 * message, otherwise the [fallback] string.
 */
fun Throwable.toUiText(@StringRes fallback: Int): UiText =
    (this as? AppException)?.text ?: message?.takeIf { it.isNotBlank() }?.let(UiText::Raw) ?: uiText(fallback)
