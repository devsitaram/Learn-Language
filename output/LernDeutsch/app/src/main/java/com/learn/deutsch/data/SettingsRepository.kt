package com.learn.deutsch.data

import androidx.annotation.StringRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.learn.deutsch.BuildConfig
import com.learn.deutsch.utils.CommonUrl
import com.learn.deutsch.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.enums.enumEntries

/** Which translation backend is primary. Stored by name, so don't rename the constants. */
enum class ProviderMode(@StringRes val labelRes: Int, @StringRes val descriptionRes: Int) {
    MYMEMORY(R.string.provider_my_memory, R.string.provider_my_memory_desc),
    PROXY(R.string.provider_proxy, R.string.provider_proxy_desc),
    OFFLINE(R.string.provider_offline, R.string.provider_offline_desc),
}

/**
 * Text-to-speech speed, shown as buttons in this order on the Translate screen.
 * SLOW helps learners follow the pronunciation; FAST suits listening practice.
 * A previously saved value that no longer exists (e.g. VERY_SLOW) falls back to NORMAL.
 */
/**
 * Listening speed: [rate] for reading aloud, and [silenceMs], how long voice input waits after the
 * user stops speaking before it sends (Talk with AI, AI Speech). Fast users get a shorter wait.
 */
enum class SpeechRate(@StringRes val labelRes: Int, val rate: Float, val silenceMs: Long) {
    NORMAL(R.string.rate_normal, 1.25f, 1_800L),
    FAST(R.string.rate_fast, 1.6f, 1_400L),
    VERY_FAST(R.string.rate_very_fast, 2.0f, 1_200L),
    SLOW(R.string.rate_slow, 1.0f, 2_000L),
    VERY_SLOW(R.string.rate_very_slow, 0.7f, 2_000L),
}

/**
 * App color scheme, set by the "Dark mode" switch in Settings (DARK / LIGHT).
 * [SYSTEM] is the default until the user flips the switch: it follows the phone's setting.
 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val mode: ProviderMode = ProviderMode.MYMEMORY,
    val offlineFallback: Boolean = true,
    val proxyUrl: String = "",
    val aiBaseUrl: String = DEFAULT_AI_BASE_URL,
    val aiModel: String = DEFAULT_AI_MODEL,
    val aiApiKey: String = DEFAULT_AI_API_KEY,
    val speechRate: SpeechRate = SpeechRate.NORMAL,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Daily "cards to review" notification (Vocabulary). */
    val reviewReminder: Boolean = false,
    /** Download the offline AI by itself on Wi-Fi; off once the user cancels or deletes it. */
    val offlineAiAuto: Boolean = true,
    /** Nepali in translation, pickers and lists. Off: the app is English and German only. */
    val nepaliEnabled: Boolean = false,
    /** AI Speech background music volume, 0..1, under the narration. */
    val musicVolume: Float = DEFAULT_MUSIC_VOLUME,
)

const val DEFAULT_MUSIC_VOLUME = 0.3f

/**
 * Free AI tutor used out of the box: Pollinations.ai's OpenAI-compatible endpoint, which runs
 * OpenAI GPT models with no API key. Anonymous use is limited to about one answer every
 * 45 seconds per IP. For production, point Settings → AI Assistant at your own proxy instead.
 * Debug builds with `groq.apiKey` in local.properties use Groq instead (see app/build.gradle.kts).
 */
//const val DEFAULT_AI_BASE_URL = "https://text.pollinations.ai/openai"
//const val DEFAULT_AI_MODEL = "openable"

/** Pollinations' model: the free AI without a key, also the last online backup when the configured AI fails. */
const val FREE_AI_MODEL = "openai-fast"

/** The second AI when the configured one fails: a free OpenRouter model (key from local.properties, debug only). */
const val OPENROUTER_AI_MODEL = "nvidia/nemotron-3.5-lightning:free"
const val OPENROUTER_AI_API_KEY = BuildConfig.OPENROUTER_API_KEY

const val DEFAULT_AI_API_KEY = BuildConfig.GROQ_API_KEY
val DEFAULT_AI_BASE_URL = if (DEFAULT_AI_API_KEY.isEmpty()) CommonUrl.POLLINATIONS_AI_BASE else CommonUrl.GROQ_AI_BASE
val DEFAULT_AI_MODEL = if (DEFAULT_AI_API_KEY.isEmpty()) FREE_AI_MODEL else "openai/gpt-oss-120b"

/**
 * User settings, persisted with Preferences DataStore.
 *
 * Reading never fails: an unknown stored value (e.g. a renamed enum) falls back to its default,
 * and an unreadable file yields all defaults. Writing never throws either; a failed write only
 * loses that one change.
 */
@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {
    private object Keys {
        val MODE = stringPreferencesKey("mode")
        val FALLBACK = booleanPreferencesKey("offline_fallback")
        val PROXY = stringPreferencesKey("proxy_url")
        val AI_URL = stringPreferencesKey("ai_url")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
        val RATE = stringPreferencesKey("speech_rate")
        val THEME = stringPreferencesKey("theme_mode")
        val RECENT_TOPICS = stringPreferencesKey("recent_topics")
        val REVIEW_REMINDER = booleanPreferencesKey("review_reminder")
        val OFFLINE_AI_AUTO = booleanPreferencesKey("offline_ai_auto")
        val NEPALI = booleanPreferencesKey("nepali_enabled")
        val QUIZ_SEEN = stringPreferencesKey("quiz_seen")
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
    }

    /** Quiz words and sentences already asked, oldest first, one per line; kept across app starts. */
    suspend fun quizSeen(): List<String> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .first()[Keys.QUIZ_SEEN]?.lines()?.filter { it.isNotBlank() }.orEmpty()

    /** Saves the newest [MAX_QUIZ_SEEN] of [seen] (oldest first). */
    suspend fun setQuizSeen(seen: List<String>) =
        set(Keys.QUIZ_SEEN, seen.takeLast(MAX_QUIZ_SEEN).joinToString("\n") { it.replace('\n', ' ') })

    /** AI Speech topics, newest first (at most [MAX_RECENT_TOPICS]), one per line. */
    val recentTopics: Flow<List<String>> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p -> p[Keys.RECENT_TOPICS]?.lines()?.filter { it.isNotBlank() }.orEmpty() }

    /** Puts [topic] first; an earlier copy (any capitalization) moves up instead of repeating. */
    suspend fun addRecentTopic(topic: String) {
        val t = topic.trim().replace('\n', ' ')
        if (t.isEmpty()) return
        try {
            store.edit { p ->
                val old = p[Keys.RECENT_TOPICS]?.lines()?.filter { it.isNotBlank() }.orEmpty()
                p[Keys.RECENT_TOPICS] = (listOf(t) + old.filterNot { it.equals(t, ignoreCase = true) })
                    .take(MAX_RECENT_TOPICS).joinToString("\n")
            }
        } catch (_: IOException) {
            // Not saved; the topic just won't appear in the list.
        }
    }

    suspend fun removeRecentTopic(topic: String) {
        try {
            store.edit { p ->
                val old = p[Keys.RECENT_TOPICS]?.lines()?.filter { it.isNotBlank() }.orEmpty()
                p[Keys.RECENT_TOPICS] = (old - topic).joinToString("\n")
            }
        } catch (_: IOException) {
            // Not removed; the topic stays in the list.
        }
    }

    val settings: Flow<AppSettings> = store.data
        // ViewModels collect this in viewModelScope, where an uncaught exception would crash the
        // app. A disk read error therefore becomes "no saved settings" instead.
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            val d = AppSettings()
            AppSettings(
                mode = p[Keys.MODE].toEnum(d.mode),
                offlineFallback = p[Keys.FALLBACK] ?: d.offlineFallback,
                proxyUrl = p[Keys.PROXY] ?: d.proxyUrl,
                // A cleared field means "use the free default", so the assistant always works.
                aiBaseUrl = p[Keys.AI_URL]?.takeIf { it.isNotBlank() } ?: d.aiBaseUrl,
                aiModel = p[Keys.AI_MODEL]?.takeIf { it.isNotBlank() } ?: d.aiModel,
                aiApiKey = p[Keys.AI_API_KEY]?.takeIf { it.isNotBlank() } ?: d.aiApiKey,
                speechRate = p[Keys.RATE].toEnum(d.speechRate),
                themeMode = p[Keys.THEME].toEnum(d.themeMode),
                reviewReminder = p[Keys.REVIEW_REMINDER] ?: d.reviewReminder,
            offlineAiAuto = p[Keys.OFFLINE_AI_AUTO] ?: d.offlineAiAuto,
            nepaliEnabled = p[Keys.NEPALI] ?: d.nepaliEnabled,
            musicVolume = p[Keys.MUSIC_VOLUME] ?: d.musicVolume,
            )
        }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        try {
            store.edit { it[key] = value }
        } catch (_: IOException) {
            // Disk full or similar: keep the app running; the setting is simply not saved.
        }
    }

    suspend fun setMode(mode: ProviderMode) = set(Keys.MODE, mode.name)
    suspend fun setOfflineFallback(enabled: Boolean) = set(Keys.FALLBACK, enabled)
    suspend fun setProxyUrl(url: String) = set(Keys.PROXY, url.trim())
    suspend fun setAiBaseUrl(url: String) = set(Keys.AI_URL, url.trim())
    suspend fun setAiModel(model: String) = set(Keys.AI_MODEL, model.trim())
    suspend fun setAiApiKey(key: String) = set(Keys.AI_API_KEY, key.trim())
    suspend fun setSpeechRate(rate: SpeechRate) = set(Keys.RATE, rate.name)
    suspend fun setThemeMode(mode: ThemeMode) = set(Keys.THEME, mode.name)
    suspend fun setReviewReminder(on: Boolean) = set(Keys.REVIEW_REMINDER, on)
    suspend fun setOfflineAiAuto(on: Boolean) = set(Keys.OFFLINE_AI_AUTO, on)
    suspend fun setNepaliEnabled(on: Boolean) = set(Keys.NEPALI, on)
    suspend fun setMusicVolume(volume: Float) = set(Keys.MUSIC_VOLUME, volume.coerceIn(0f, 1f))
}

const val MAX_RECENT_TOPICS = 5
const val MAX_QUIZ_SEEN = 2000

/** Parses a stored enum name; anything unknown or missing becomes [default]. */
private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    this?.let { name -> enumEntries<E>().firstOrNull { it.name == name } } ?: default
