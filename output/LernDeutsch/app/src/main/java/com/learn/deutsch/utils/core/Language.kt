package com.learn.deutsch.utils.core

import androidx.annotation.StringRes
import com.learn.deutsch.R
import kotlinx.coroutines.CancellationException
import java.util.Locale

/**
 * The three languages the app translates between.
 *
 * [tag] is the ISO code sent to translation services, [nameRes] the user-visible name from
 * strings.xml, and [locale] the locale used for voices and speech recognition.
 */
enum class Language(val tag: String, @StringRes val nameRes: Int, val flag: String, val locale: Locale) {
    ENGLISH("en", R.string.lang_english, "🇬🇧", Locale.forLanguageTag("en-GB")),
    GERMAN("de", R.string.lang_german, "🇩🇪", Locale.forLanguageTag("de-DE")),
    NEPALI("ne", R.string.lang_nepali, "🇳🇵", Locale.forLanguageTag("ne-NP"));

    /**
     * The two other languages, i.e. the translation targets when this one is the source.
     * Computed once and lazily: it is read on every keystroke, and `entries` is not yet
     * available while the enum constants themselves are being created.
     */
    val others: List<Language> by lazy { entries.filter { it != this } }

    /**
     * English name for prompts sent to the AI. That is protocol text for the model, not UI text,
     * so it is deliberately not localised.
     */
    val englishName: String get() = locale.getDisplayLanguage(Locale.ENGLISH)
}

/**
 * The languages the app shows (translation fields, pickers, lists): English and German, plus
 * Nepali only when it is turned on in Settings.
 */
fun enabledLanguages(nepali: Boolean): List<Language> =
    if (nepali) Language.entries else Language.entries - Language.NEPALI

/**
 * Like [runCatching], but rethrows coroutine cancellation.
 *
 * A plain `catch (e: Exception)` would also swallow [kotlinx.coroutines.CancellationException],
 * which keeps a canceled (outdated) translation running and lets it overwrite a newer result.
 */
inline fun <T> catchingNonCancel(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
