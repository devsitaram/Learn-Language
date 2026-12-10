package com.learn.deutsch.utils.core

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import java.util.Locale

/**
 * The app's own UI language (Settings → App language), independent of the phone's language.
 *
 * Stored in SharedPreferences, not DataStore: [wrap] runs in Activity.attachBaseContext, before
 * any coroutine can run, so the value must be readable synchronously.
 */
object AppLocale {
    /** Language tags offered in Settings. Until the user picks one, the app follows the phone. */
    val options = listOf("en", "de")

    private const val PREFS = "app_locale"
    private const val KEY = "tag"

    fun get(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    /** Saves [tag]; the caller recreates the activity so [wrap] applies it. */
    fun set(context: Context, tag: String) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, tag) }

    /** [base] with the chosen language applied, or [base] itself when following the phone. */
    fun wrap(base: Context): Context {
        val tag = get(base).ifEmpty { return base }
        val config = Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return base.createConfigurationContext(config)
    }
}
