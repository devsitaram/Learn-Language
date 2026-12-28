package com.learn.deutsch.widget

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import com.learn.deutsch.MainActivity
import com.learn.deutsch.R
import com.learn.deutsch.features.dashboard.home.daySlot
import com.learn.deutsch.features.dashboard.home.greeting
import com.learn.deutsch.features.settings.moreDetails.grammar.epochDay
import com.learn.deutsch.features.settings.moreDetails.nouns.LearnNoun
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.coroutines.CancellationException
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.learn.deutsch.ai.ExampleSentence
import com.learn.deutsch.utils.core.hasInternet
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

/*
 * The one LernDeutsch home screen widget, a scrolling list of sections: greeting, weather where the
 * phone is (Open-Mete, no API key), a word of the day that matches the weather, a quick quiz, a
 * phrase for the time of day and a short dialogue to listen to. The clock ticks by itself (TextClock);
 * a non-waking alarm checks every minute and redraws only when the rest changed (see [tickWeather]);
 * the forecast is fetched at most every 15 minutes, which is how often Open-Meteo updates it.
 */

private val TICK = longPreferencesKey("tick")
private const val ACTION_TICK = "com.learn.deutsch.widget.WEATHER_TICK"
private const val STALE_MS = 15 * 60_000L
private val json = Json { ignoreUnknownKeys = true }

@Serializable
internal data class Forecast(val current: Current, val hourly: Hourly, val daily: Daily)

@Serializable
internal data class Current(
    val time: String,
    @SerialName("temperature_2m") val temp: Double,
    @SerialName("apparent_temperature") val feels: Double,
    @SerialName("weather_code") val code: Int,
)

@Serializable
internal data class Hourly(
    val time: List<String>,
    @SerialName("temperature_2m") val temp: List<Double>,
    @SerialName("weather_code") val code: List<Int>,
)

@Serializable
internal data class Daily(
    @SerialName("temperature_2m_max") val max: List<Double>,
    @SerialName("temperature_2m_min") val min: List<Double>,
)

/** WMO weather code → German description and a matching word of the day. */
internal class Sky(
    val emoji: String, val de: String,
    val word: String, val en: String, val gender: String, val say: String,
    val example: String, val exampleEn: String,
)

internal fun sky(code: Int) = when (code) {
    0 -> Sky(
        "☀️",
        "Klarer Himmel",
        "die Sonne",
        "the sun",
        "feminin",
        "SON-ne",
        "Heute scheint die Sonne.",
        "The sun is shining today."
    )

    1, 2 -> Sky(
        "⛅",
        "Leicht bewölkt",
        "die Wolke",
        "the cloud",
        "feminin",
        "VOL-ke",
        "Am Himmel sind ein paar Wolken.",
        "There are a few clouds in the sky."
    )

    45, 48 -> Sky(
        "🌫️",
        "Nebel",
        "der Nebel",
        "the fog",
        "maskulin",
        "NAY-bel",
        "Heute ist es neblig.",
        "It is foggy today."
    )

    in 51..57 -> Sky(
        "🌦️",
        "Nieselregen",
        "der Nieselregen",
        "the drizzle",
        "maskulin",
        "NEE-zel-ray-gen",
        "Es nieselt ein bisschen.",
        "It is drizzling a little."
    )

    61, 80 -> Sky(
        "🌧️",
        "Leichter Regen",
        "der Regen",
        "the rain",
        "maskulin",
        "RAY-gen",
        "Heute gibt es leichten Regen.",
        "Today there is light rain."
    )

    in 61..67, 81, 82 -> Sky(
        "🌧️",
        "Regen",
        "der Regenschirm",
        "the umbrella",
        "maskulin",
        "RAY-gen-shirm",
        "Nimm deinen Regenschirm mit!",
        "Take your umbrella with you!"
    )

    in 71..77, 85, 86 -> Sky(
        "❄️",
        "Schnee",
        "der Schnee",
        "the snow",
        "maskulin",
        "SHNAY",
        "Draußen liegt Schnee.",
        "There is snow outside."
    )

    in 95..99 -> Sky(
        "⛈️",
        "Gewitter",
        "das Gewitter",
        "the thunderstorm",
        "neutral",
        "ge-VIT-ter",
        "Heute gibt es ein Gewitter.",
        "There is a thunderstorm today."
    )

    else -> Sky(
        "☁️",
        "Bewölkt",
        "der Himmel",
        "the sky",
        "maskulin",
        "HIM-mel",
        "Der Himmel ist grau.",
        "The sky is grey."
    )
}

/** The last forecast and place, in SharedPreferences "weather". */
internal object WeatherStore {
    private fun prefs(context: Context) =
        context.getSharedPreferences("weather", Context.MODE_PRIVATE)

    /** Forces the next refresh (location permission just granted). */
    fun invalidate(context: Context) = prefs(context).edit { remove("at") }

    suspend fun refreshIfStale(context: Context) = withContext(Dispatchers.IO) {
        val prefs = prefs(context)
        if (System.currentTimeMillis() - prefs.getLong("at", 0) < STALE_MS) return@withContext
        val [lat, lon, city] = place(context)
        // ~1 km precision is plenty for weather and shares less of the user's location.
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f" +
                    "&current=temperature_2m,apparent_temperature,weather_code&hourly=temperature_2m,weather_code" +
                    "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2",
            lat, lon,
        )
        val body = withTimeoutOrNull(8.seconds) {
            runCatching {
                deps(context).http().newCall(Request.Builder().url(url).build()).execute()
                    .use { if (it.isSuccessful) it.body.string() else null }
            }.getOrNull()
        } ?: return@withContext
        prefs.edit {
            putString("json", body); putString("city", city); putLong(
            "at",
            System.currentTimeMillis()
        )
        }
    }

    fun cached(context: Context): Pair<Forecast, String>? {
        val prefs = prefs(context)
        val forecast = prefs.getString("json", null)
            ?.let { runCatching { json.decodeFromString(Forecast.serializer(), it) }.getOrNull() }
            ?: return null
        return forecast to prefs.getString("city", "").orEmpty()
    }

    /** The phone's last known place (coarse), else Kathmandu. */
    @SuppressLint("MissingPermission")
    private fun place(context: Context): Triple<Double, Double, String> {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) ==
                PackageManager.PERMISSION_GRANTED
        val manager = context.getSystemService(LocationManager::class.java)
        val location = if (!granted) null else
            manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }
                .maxByOrNull { it.time }
        location ?: return Triple(27.72, 85.32, "Kathmandu")
        @Suppress("DEPRECATION") // the blocking call is fine here: we are already on IO
        val city = runCatching {
            Geocoder(context, Locale.GERMAN).getFromLocation(
                location.latitude,
                location.longitude,
                1
            )?.firstOrNull()?.locality
        }.getOrNull().orEmpty()
        return Triple(location.latitude, location.longitude, city)
    }
}

/**
 * Fetches if stale, then redraws every placed widget, but only when what it shows changed (part of the
 * day, date, forecast): a redraw scrolls the widget back to the top. The clock is a TextClock.
 */
internal suspend fun tickWeather(context: Context) {
    WeatherStore.refreshIfStale(context)
    SentenceStore.refreshIfStale(context)
    val prefs = context.getSharedPreferences("weather", Context.MODE_PRIVATE)
    val shown = "${daySlot(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))}|${epochDay()}|${
        prefs.getLong(
            "at",
            0
        )
    }|${SentenceStore.savedAt(context)}|${context.hasInternet()}"
    if (prefs.getString("shown", null) == shown) return
    prefs.edit { putString("shown", shown) }
    val widget = WeatherWidget()
    GlanceAppWidgetManager(context).getGlanceIds(WeatherWidget::class.java).forEach { id ->
        updateAppWidgetState(context, id) { it[TICK] = System.currentTimeMillis() }
        widget.update(context, id)
    }
}

/** A useful phrase for each part of the day ([daySlot]). */
private class Phrase(val label: String, val de: String, val en: String, val situation: String)

private val phrases = listOf(
    Phrase(
        "Vor 9 Uhr · Frühstück",
        "Ich hätte gern einen Kaffee, bitte.",
        "I'd like a coffee, please.",
        "Ordering breakfast"
    ),
    Phrase(
        "Vor 12 Uhr · Arbeit",
        "Hast du kurz Zeit?",
        "Do you have a moment?",
        "Asking a colleague"
    ),
    Phrase(
        "Vor 15 Uhr · Mittagessen",
        "Was kannst du mir empfehlen?",
        "What can you recommend?",
        "Asking for food recommendations"
    ),
    Phrase(
        "Vor 18 Uhr · Einkaufen",
        "Wie viel kostet das?",
        "How much does this cost?",
        "Shopping"
    ),
    Phrase(
        "Vor 22 Uhr · Freunde",
        "Wollen wir heute Abend essen gehen?",
        "Shall we go out to eat tonight?",
        "Making plans"
    ),
    Phrase(
        "Nachts · Schlafen",
        "Gute Nacht und schlaf gut!",
        "Good night and sleep well!",
        "Saying goodnight"
    ),
)

/** A short dialogue to listen to, one per day. */
private class Dialogue(val title: String, val level: String, val lines: List<String>)

private val dialogues = listOf(
    Dialogue(
        "Café-Gespräch (Coffee shop conversation) ☕", "A1",
        listOf(
            "Guten Tag! Was darf es sein?",
            "Einen Cappuccino, bitte.",
            "Groß oder klein?",
            "Klein, bitte. Was kostet das?",
            "Drei Euro fünfzig."
        ),
    ),
    Dialogue(
        "Am Bahnhof (At the train station) 🚆", "A1",
        listOf(
            "Entschuldigung, wann fährt der Zug nach Berlin?",
            "Um zehn Uhr fünfzehn.",
            "Von welchem Gleis?",
            "Von Gleis drei.",
            "Vielen Dank!"
        ),
    ),
    Dialogue(
        "Beim Arzt (At the doctor) 🩺", "A2",
        listOf(
            "Guten Morgen, was fehlt Ihnen?",
            "Ich habe seit gestern Kopfschmerzen.",
            "Haben Sie auch Fieber?",
            "Nein, nur Kopfschmerzen.",
            "Dann verschreibe ich Ihnen Tabletten."
        ),
    ),
)

/** Quiz question [n] of today: a noun and three English meanings, shuffled the same way on every redraw. */
internal fun quiz(
    nouns: List<LearnNoun>,
    n: Int,
    day: Long = epochDay()
): Pair<LearnNoun, List<String>> {
    val seed = day * 5 + n
    val pick = { k: Int -> nouns[(seed * 53 + k * 17).mod(nouns.size)] }
    val noun = pick(0)
    val others = (1..8).map { pick(it).en }.filter { it != noun.en }.distinct().take(2)
    return noun to (others + noun.en).shuffled(Random(seed))
}

class WeatherWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WeatherStore.refreshIfStale(context)
        val nouns = deps(context).nouns().builtIn().filter { it.en.isNotBlank() }
        provideContent {
            currentState(TICK) // tickWeather bumps it: redraw the greeting, phrase, date and forecast
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val cached = WeatherStore.cached(context)
            val sky = sky(cached?.first?.current?.code ?: 3)
            // Online: the latest AI-written sentences (if any yet); offline: the built-in ones.
            val sentences = (if (context.hasInternet()) SentenceStore.cached(context) else emptyList()).ifEmpty { SENTENCES }
            LazyColumn(
                modifier = GlanceModifier.fillMaxSize().appWidgetBackground()
                // .background(Ink.page).cornerRadius(24.dp).padding(8.dp),
            ) {
                // Stable ids: the launcher keeps the scroll position when a tap redraws the widget.
                item(itemId = 1L) {
                    Gap {
                        WeatherSection(
                            context.getString(greeting(hour)),
                            cached
                        )
                    }
                }
                item(itemId = 2L) { Gap { WordSection(sky, sentences) } }
                if (nouns.isNotEmpty()) item(itemId = 3L) { Gap { QuizSection(nouns) } }
                item(itemId = 4L) {
                    Row(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                        PhraseSection(
                            phrase = phrases[daySlot(hour)],
                            GlanceModifier.defaultWeight().fillMaxHeight()
                        )
                        Spacer(GlanceModifier.width(8.dp))
                        AudioSection(
                            dialogue = dialogues[epochDay().mod(dialogues.size)],
                            modifier = GlanceModifier.defaultWeight().fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

/** Space below each list item. */
@Composable
private fun Gap(content: @Composable () -> Unit) =
    Column(
        GlanceModifier.fillMaxWidth().padding(bottom = 8.dp) // start = 4.dp, end = 4.dp,
    ) { content() }

@Composable
private fun WeatherSection(greeting: String, cached: Pair<Forecast, String>?) = Section {
    val [forecast, city] = cached ?: run {
        Body(LocalContext.current.getString(R.string.widget_weather_loading), lines = 1)
        return@Section
    }
    val now = forecast.current
    val sky = sky(now.code)
    val muted = Ink.muted
    Row(GlanceModifier.fillMaxWidth()) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Body(
                text = greeting,
                size = 12,
                bold = true,
                lines = 1,
                color = muted
            )
            Spacer(GlanceModifier.width(2.dp))
            Body(
                text = "📍 $city",
                size = 12,
                bold = true,
                lines = 1,
                color = muted
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Body("${now.temp.roundToInt()}°", size = 40, bold = true, lines = 1)
                Spacer(GlanceModifier.width(8.dp))
                Body(sky.de, size = 16, lines = 1, color = Ink.text)
            }
            Body(
                "Gefühlt ${now.feels.roundToInt()}° · Höchstwert ${
                    forecast.daily.max.first().roundToInt()
                }° · " +
                        "Tiefstwert ${forecast.daily.min.first().roundToInt()}°",
                size = 10, lines = 2, color = muted,
            )
        }
        Body(sky.emoji, size = 34, lines = 1)
    }
    // Every 2 hours from this hour, like a weather app's strip.
    val start =
        forecast.hourly.time.indexOfFirst { it.startsWith(now.time.take(13)) }.coerceAtLeast(0)
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 8.dp)) {
        (0 until 5).map { start + it * 2 }.filter { it < forecast.hourly.time.size }.forEach { i ->
            Column(
                GlanceModifier.defaultWeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Body(
                    forecast.hourly.time[i].substring(11, 16) + " Uhr",
                    size = 10,
                    lines = 1,
                    color = muted
                )
                val code = forecast.hourly.code[i]
                val night = forecast.hourly.time[i].substring(11, 13).toInt() !in 6..17
                Body(if (night && code <= 2) "🌙" else sky(code).emoji, size = 16, lines = 1)
                Body(
                    "${forecast.hourly.temp[i].roundToInt()}°",
                    size = 12,
                    bold = true,
                    lines = 1,
                    color = Ink.amber
                )
            }
        }
    }
    Outlined(edge = Ink.orangeLine, fill = Ink.orangeBg, radius = 10.dp, padding = 6.dp) {
        val color = Ink.orange
        val date = { pattern: String -> SimpleDateFormat(pattern, Locale.GERMAN).format(Date()) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body(date("d. MMMM yyyy · "), size = 10, bold = true, lines = 1, color = color)
            AndroidRemoteViews(RemoteViews(LocalContext.current.packageName, R.layout.widget_clock))
            Body(date("' Uhr', EEEE"), size = 10, bold = true, lines = 1, color = color)
        }
    }
}

@Composable
private fun WordSection(sky: Sky, sentences: List<Sentence>) = Section {
    Title("Wort des Tages")
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            Body(sky.word, size = 14, bold = true, lines = 1)
            Body(
                text = "${sky.en} · Substantiv, ${sky.gender} · Aussprache: ${sky.say}",
                size = 10,
                lines = 2,
                color = Ink.muted
            )
        }
        Spacer(GlanceModifier.width(8.dp))
        RoundIcon(R.drawable.widget_ic_volume, speak("${sky.word}. ${sky.example}"), size = 42.dp)
    }
    Spacer(GlanceModifier.height(10.dp))
    Outlined(fill = Ink.inset, radius = 12.dp, padding = 10.dp) {
        AndroidRemoteViews(sentenceFlipper(LocalContext.current.packageName, sky, sentences))
    }
}

/** An example sentence of one kind, for the flipping card under the word of the day. */
internal class Sentence(val kind: String, val de: String, val en: String)

internal val SENTENCES = listOf(
    Sentence("Zeitangabe", "Um 8 Uhr frühstücke ich.", "At 8 o'clock I have breakfast."),
    Sentence("Zeitangabe", "Am Montag habe ich einen Deutschkurs.", "On Monday I have a German course."),
    Sentence("Zeitangabe", "Heute Abend koche ich Nudeln.", "This evening I'm cooking pasta."),
    Sentence("Zeitangabe", "Seit drei Monaten lerne ich Deutsch.", "I have been learning German for three months."),
    Sentence("Zeitangabe", "Nach der Arbeit gehe ich spazieren.", "After work I go for a walk."),
    Sentence("Ja/Nein-Frage", "Hast du heute Zeit?", "Do you have time today?"),
    Sentence("Ja/Nein-Frage", "Sprechen Sie Englisch?", "Do you speak English?"),
    Sentence("Ja/Nein-Frage", "Ist der Supermarkt noch offen?", "Is the supermarket still open?"),
    Sentence("Ja/Nein-Frage", "Wohnst du in Berlin?", "Do you live in Berlin?"),
    Sentence("Ja/Nein-Frage", "Gibt es hier ein Café?", "Is there a café here?"),
    Sentence("Modalverb", "Ich muss heute lange arbeiten.", "I have to work late today."),
    Sentence("Modalverb", "Kannst du mir bitte helfen?", "Can you help me, please?"),
    Sentence("Modalverb", "Wir wollen am Wochenende wandern.", "We want to go hiking at the weekend."),
    Sentence("Modalverb", "Hier darf man nicht rauchen.", "Smoking is not allowed here."),
    Sentence("Modalverb", "Du sollst mehr Wasser trinken.", "You should drink more water."),
    Sentence("Trennbares Verb", "Ich rufe dich später an.", "I'll call you later."),
    Sentence("Trennbares Verb", "Der Zug fährt um 9 Uhr ab.", "The train leaves at 9 o'clock."),
    Sentence("Trennbares Verb", "Wann stehst du morgens auf?", "When do you get up in the morning?"),
    Sentence("Trennbares Verb", "Ich kaufe im Supermarkt ein.", "I'm shopping at the supermarket."),
    Sentence("Trennbares Verb", "Mach bitte das Fenster zu.", "Please close the window."),
    Sentence("W-Frage", "Wie heißt du?", "What's your name?"),
    Sentence("W-Frage", "Woher kommst du?", "Where are you from?"),
    Sentence("W-Frage", "Was machst du am Wochenende?", "What are you doing at the weekend?"),
    Sentence("W-Frage", "Wo ist der Bahnhof?", "Where is the train station?"),
    Sentence("W-Frage", "Wie viel kostet das?", "How much does that cost?"),
    Sentence("W-Frage", "Warum lernst du Deutsch?", "Why are you learning German?"),
)

/**
 * The weather sentence first, then [sentences] (AI-written, or [SENTENCES] offline) in a new random order on
 * every redraw; the ViewFlipper shows the next one every 30 s on its own (widget_sentences.xml).
 */
private fun sentenceFlipper(pkg: String, sky: Sky, sentences: List<Sentence>) = RemoteViews(pkg, R.layout.widget_sentences).apply {
    (listOf(Sentence("Wetter", sky.example, sky.exampleEn)) + sentences.shuffled()).forEach { s ->
        addView(R.id.sentences, RemoteViews(pkg, R.layout.widget_sentence).apply {
            setTextViewText(R.id.kind, s.kind)
            setTextViewText(R.id.de, "🇩🇪 ${s.de}")
            setTextViewText(R.id.en, "🇬🇧 ${s.en}")
        })
    }
}

/**
 * The last AI-written batch of example sentences. Online, a background job asks the AI for a new batch at
 * most once an hour ([SentenceWorker]); the widget shows it on its next minute tick.
 */
internal object SentenceStore {
    private const val EVERY_MS = 60 * 60_000L
    private val list = ListSerializer(ExampleSentence.serializer())
    private fun prefs(context: Context) = context.getSharedPreferences("sentences", Context.MODE_PRIVATE)

    fun savedAt(context: Context) = prefs(context).getLong("saved", 0)

    fun cached(context: Context): List<Sentence> = prefs(context).getString("json", null)
        ?.let { runCatching { Json.decodeFromString(list, it) }.getOrNull() }.orEmpty()
        .map { Sentence(it.kind, it.german, it.english) }

    fun save(context: Context, sentences: List<ExampleSentence>) = prefs(context).edit {
        putString("json", Json.encodeToString(list, sentences)); putLong("saved", System.currentTimeMillis())
    }

    /** Hourly, counted from the last try (not the last success), so a failing AI isn't asked every minute. */
    fun refreshIfStale(context: Context) {
        val prefs = prefs(context)
        if (!context.hasInternet() || System.currentTimeMillis() - prefs.getLong("tried", 0) < EVERY_MS) return
        prefs.edit { putLong("tried", System.currentTimeMillis()) }
        WorkManager.getInstance(context).enqueueUniqueWork(
            "widget_sentences",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SentenceWorker>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .build(),
        )
    }
}

/** Asks the app's AI for new widget sentences; on failure the last batch (or the built-in one) stays. */
class SentenceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val avoid = SentenceStore.cached(applicationContext).map { it.de }
        val fresh = try {
            deps(applicationContext).ai().exampleSentences(avoid)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.success() // next try in an hour
        }
        if (fresh.size >= 5) SentenceStore.save(applicationContext, fresh)
        return Result.success()
    }
}

@Composable
private fun QuizSection(nouns: List<LearnNoun>) = Section {
    val n = currentState(QUIZ) ?: 0
    val picked = currentState(PICKED)
    val [noun, options] = quiz(nouns, n)
    Row(GlanceModifier.fillMaxWidth()) {
        Column(GlanceModifier.defaultWeight()) { Title("Schnelles Quiz") }
        Body("Frage ${n % 5 + 1} von 5", size = 10, lines = 1, color = Ink.muted)
    }
    Spacer(GlanceModifier.height(4.dp))
    Body("Was bedeutet das deutsche Wort?", size = 14, bold = true, lines = 2)
    Body("-> ${noun.full}", size = 14, bold = true, lines = 2, color = Ink.green)
    Spacer(GlanceModifier.height(10.dp))
    Row(GlanceModifier.fillMaxWidth()) {
        options.forEachIndexed { i, option ->
            if (i > 0) Spacer(GlanceModifier.width(6.dp))
            val [mark, edge] = when {
                picked == null -> "" to Ink.line
                option == noun.en -> " ✓" to Ink.green
                option == picked -> " ✗" to Ink.red
                else -> "" to Ink.line
            }
            Pill(
                text = option + mark,
                onClick = if (picked == null) actionRunCallback<QuizAnswerAction>(
                    actionParametersOf(
                        ANSWER to option
                    )
                )
                else actionRunCallback<QuizNextAction>(),
                modifier = GlanceModifier.defaultWeight(),
                edge = edge,
            )
        }
    }

    if (picked != null) {
        Spacer(GlanceModifier.height(8.dp))
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val right = picked == noun.en
            Column(GlanceModifier.defaultWeight()) {
                Body(
                    if (right) "✓ Richtig!" else "✗ Richtig ist: ${noun.en}",
                    size = 13, bold = true, lines = 2, color = if (right) Ink.green else Ink.red,
                )
            }
            Pill("Weiter", actionRunCallback<QuizNextAction>(), edge = Ink.blue, fill = Ink.blue)
        }
    }
}

@Composable
private fun PhraseSection(phrase: Phrase, modifier: GlanceModifier) = Section(modifier) {
    // Speaking needs the microphone, which a widget can't use: the app's Coach does it.
    val open = actionStartActivity<MainActivity>()
    Title(phrase.label)
    Spacer(GlanceModifier.height(6.dp))
    Body(phrase.de, size = 12, bold = true, lines = 3)
    Body("${phrase.en} (${phrase.situation})", size = 10, lines = 4, color = Ink.muted)
    Spacer(GlanceModifier.defaultWeight())
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // The sound wave plays the phrase.
        Image(
            provider = ImageProvider(R.drawable.widget_ic_eq),
            contentDescription = "Anhören",
            modifier = GlanceModifier.size(18.dp).clickable(speak(phrase.de)),
            colorFilter = ColorFilter.tint(Ink.text),
        )
        Spacer(GlanceModifier.width(6.dp))
        Column(GlanceModifier.defaultWeight().clickable(onClick = open)) {
            Body("App öffnen", size = 12, bold = true)
            Body("Zum Sprechen tippen", size = 10, color = Ink.muted)
        }
        RoundIcon(R.drawable.ic_rightarrow, onClick = open, fill = Ink.line, size = 32.dp)
    }
}

@Composable
private fun AudioSection(dialogue: Dialogue, modifier: GlanceModifier) = Section(modifier) {
    // ponytail: estimated length at the slow speech rate, not measured from the TTS engine.
    val words = dialogue.lines.sumOf { it.split(' ').size }
    val seconds = (words * 0.55 + dialogue.lines.size * 0.6).roundToInt()
    val length = "%d:%02d".format(seconds / 60, seconds % 60)
    Title("Unterwegs · Audio-Lernen")
    Spacer(GlanceModifier.height(6.dp))
    Body(dialogue.title, size = 12, bold = true, lines = 3)
    Body(
        "$length hören · langsam · ${dialogue.level} Niveau",
        size = 10,
        lines = 2,
        color = Ink.muted
    )
    Spacer(GlanceModifier.defaultWeight())
    Spacer(GlanceModifier.height(8.dp))
    Image(
        ImageProvider(R.drawable.widget_wave), null,
        GlanceModifier.fillMaxWidth().height(36.dp), contentScale = ContentScale.FillBounds,
    )
    Spacer(GlanceModifier.height(8.dp))
    val playing = currentState(PLAYING) == true
    val paused = !playing && (currentState(LINE) ?: 0) > 0
    Pill(
        text = when {
            playing -> "Pause"
            paused -> "Weiter abspielen"
            else -> "Audio abspielen · $length"
        },
        onClick = play(dialogue.lines), // one action for both: PlayAction pauses if PLAYING, else plays
        modifier = GlanceModifier.fillMaxWidth(),
        icon = if (playing) R.drawable.widget_ic_pause else R.drawable.widget_ic_play,
    )
}

/** Also receives the minute alarm, which runs only while widgets of this kind exist. */
class WeatherWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = WeatherWidget()

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        minuteAlarm(context, on = true) // also after a reboot or app update
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        minuteAlarm(context, on = false)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TICK) return super.onReceive(context, intent)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                tickWeather(context)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Every minute, on the minute. RTC (not RTC_WAKEUP): it never wakes the phone, so it costs nothing
 * while the screen is off. ponytail: Android may still batch inexact repeating alarms by a few
 * seconds; switch to exact alarms (SCHEDULE_EXACT_ALARM permission) if that ever matters.
 */
private fun minuteAlarm(context: Context, on: Boolean) {
    val alarms = context.getSystemService(AlarmManager::class.java)
    val intent = Intent(context, WeatherWidgetReceiver::class.java).setAction(ACTION_TICK)
    val pending = PendingIntent.getBroadcast(
        context,
        0,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    if (!on) return alarms.cancel(pending)
    val next = (System.currentTimeMillis() / 60_000 + 1) * 60_000
    alarms.setRepeating(AlarmManager.RTC, next, 60_000, pending)
}
