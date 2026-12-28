package com.learn.deutsch.widget

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.learn.deutsch.features.settings.moreDetails.nouns.NounRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import androidx.glance.color.ColorProvider as DayNightColorProvider

/* Shared parts of the home screen widget (WeatherWidget.kt): app dependencies, actions and UI pieces. */

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetDeps {
    fun nouns(): NounRepository
    fun http(): OkHttpClient
    fun ai(): com.learn.deutsch.ai.AiAssistant
}

internal fun deps(context: Context) =
    EntryPointAccessors.fromApplication(context, WidgetDeps::class.java)

/** Quiz question number and the answer picked for it (per placed widget). */
internal val QUIZ = intPreferencesKey("quiz")
internal val PICKED = stringPreferencesKey("picked")
internal val ANSWER = ActionParameters.Key<String>("answer")
private val TEXT = ActionParameters.Key<String>("text")

// actions (no constructor parameters)

class QuizNextAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        updateAppWidgetState(context, glanceId) {
            it[QUIZ] = (it[QUIZ] ?: 0) + 1; it.remove(PICKED)
        }
        WeatherWidget().update(context, glanceId)
    }
}

class QuizAnswerAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val answer = parameters[ANSWER] ?: return
        updateAppWidgetState(context, glanceId) { if (it[PICKED] == null) it[PICKED] = answer }
        WeatherWidget().update(context, glanceId)
    }
}

/** The dialogue is playing, and the sentence it was paused at (per placed widget). */
internal val PLAYING = booleanPreferencesKey("playing")
internal val LINE = intPreferencesKey("line")

/**
 * One voice for the whole widget: a new sound, or [stop], ends the one playing. [current] is touched
 * on Main only.
 *
 * Speaking runs in its own scope, not in the tap's action: Android hands taps to the app one at a
 * time, so an action that waited for the speech to end would hold back the "Pause" tap until then.
 * ponytail: the app may be killed while it speaks in the background (then `onEnd` never runs and
 * PlayAction resets the stale button); a foreground media service would prevent that.
 */
private object Speaker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var current: Job? = null

    /** Stops what is playing; false if nothing was. */
    suspend fun stop() = withContext(Dispatchers.Main) {
        val job = current ?: return@withContext false
        job.cancel()
        true
    }

    /**
     * Starts speaking German [lines] slowly, one after the other, and returns at once. [onLine] gets
     * each line as it starts; [onEnd] gets whether it reached the end (false: stopped).
     */
    suspend fun start(
        context: Context,
        lines: List<String>,
        onLine: (Int) -> Unit = {},
        onEnd: suspend (finished: Boolean) -> Unit = {},
    ) = withContext(Dispatchers.Main) {
        current?.cancel()
        current = scope.launch {
            var finished = false
            try {
                say(context, lines, onLine)
                finished = true
            } finally {
                if (current === coroutineContext[Job]) current = null
                withContext(NonCancellable) { onEnd(finished) }
            }
        }
    }

    private suspend fun say(context: Context, lines: List<String>, onLine: (Int) -> Unit) {
        val ready = CompletableDeferred<Boolean>()
        val tts = TextToSpeech(context.applicationContext) { ready.complete(it == TextToSpeech.SUCCESS) }
        try {
            withTimeoutOrNull(60.seconds) {
                if (!ready.await()) return@withTimeoutOrNull
                val done = CompletableDeferred<Unit>()
                tts.language = Locale.GERMAN
                tts.setSpeechRate(1.2f)
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = onLine(id?.toIntOrNull() ?: 0)
                    override fun onDone(id: String?) {
                        if (id == lines.lastIndex.toString()) done.complete(Unit)
                    }

                    @Deprecated("Deprecated in Java", ReplaceWith("done.complete(Unit)"))
                    override fun onError(id: String?) {
                        done.complete(Unit)
                    }
                })
                lines.forEachIndexed { i, line -> tts.speak(line, TextToSpeech.QUEUE_ADD, null, i.toString()) }
                done.await()
            }
        } finally {
            tts.shutdown() // also silences it when stopped
        }
    }
}

/** Speaks German [TEXT] slowly, without opening the app (a word or a sentence). */
class SpeakAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        Speaker.start(context, listOf(parameters[TEXT] ?: return))
    }
}

/**
 * Plays the dialogue ([TEXT], one sentence per line) from the sentence it was paused at, or pauses it
 * if it is playing. TTS can't pause mid-sentence, so it carries on from the start of that sentence.
 */
class PlayAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val state = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
        val from = state[LINE] ?: 0
        if (state[PLAYING] == true) {
            // Pause: the playing call below saves where it was. Nothing playing means the app was
            // killed mid-play, so just show the play button again.
            if (!Speaker.stop()) setAudio(context, glanceId, playing = false, line = from)
            return
        }
        val lines = parameters[TEXT]?.lines() ?: return
        val start = from.takeIf { it < lines.size } ?: 0
        val at = AtomicInteger(start) // set from the TTS thread
        setAudio(context, glanceId, playing = true, line = start)
        Speaker.start(context, lines.drop(start), onLine = { at.set(start + it) }) { finished ->
            setAudio(context, glanceId, playing = false, line = if (finished) 0 else at.get())
        }
    }

    private suspend fun setAudio(
        context: Context,
        glanceId: GlanceId,
        playing: Boolean,
        line: Int
    ) {
        updateAppWidgetState(context, glanceId) { it[PLAYING] = playing; it[LINE] = line }
        WeatherWidget().update(context, glanceId)
    }
}

internal fun speak(german: String) =
    actionRunCallback<SpeakAction>(actionParametersOf(TEXT to german))

internal fun play(lines: List<String>) =
    actionRunCallback<PlayAction>(actionParametersOf(TEXT to lines.joinToString("\n")))

// shared UI

/** The widget's fixed dark navy look (the design), whatever the phone's theme. */
internal object Ink {
    // The same color by day and night (the public API; ColorProvider(Color) is internal to Glance).
    private fun fixed(argb: Long) = Color(argb).let { DayNightColorProvider(day = it, night = it) }

    val page = fixed(0xFF0B1220)
    val card = fixed(0xFF111A2C)
    val inset = fixed(0xFF0D1526)
    val line = fixed(0xFF26344F)
    val text = fixed(0xFFF1F5F9)
    val muted = fixed(0xFF94A3B8)
    val label = fixed(0xFF60A5FA)
    val blue = fixed(0xFF3B82F6)
    val amber = fixed(0xFFFBBF24)
    val orange = fixed(0xFFFDBA74)
    val orangeBg = fixed(0xFF3A1E0E)
    val orangeLine = fixed(0xFF9A4A1A)
    val green = fixed(0xFF22C55E)
    val red = fixed(0xFFF87171)
}

/** A rounded box with a 1 dp outline (Glance has no border modifier: an outline-coloured box around a filled one). */
@Composable
internal fun Outlined(
    modifier: GlanceModifier = GlanceModifier.fillMaxWidth(),
    edge: ColorProvider = Ink.line,
    fill: ColorProvider = Ink.card,
    radius: Dp = 18.dp,
    padding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) = Column(modifier.background(edge).cornerRadius(radius).padding(1.dp)) {
    Column(
        GlanceModifier.fillMaxSize().background(fill).cornerRadius(radius - 1.dp).padding(padding),
        content = content
    )
}

/** One card of the widget. */
@Composable
internal fun Section(
    modifier: GlanceModifier = GlanceModifier.fillMaxWidth(),
    content: @Composable ColumnScope.() -> Unit
) =
    Outlined(modifier, content = content)

/** Small section title, written as given ("Wort des Tages"). */
@Composable
internal fun Title(text: String) = Body(text, size = 12, bold = true, lines = 2, color = Ink.label)

@Composable
internal fun Body(
    text: String,
    size: Int = 14,
    bold: Boolean = false,
    lines: Int = 2,
    color: ColorProvider = Ink.text,
    center: Boolean = false,
) = Text(
    text = text,
    maxLines = lines,
    style = TextStyle(
        color = color,
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
    ),
)

/** A rounded, outlined button with a centred label and an optional [icon] before it. */
@Composable
internal fun Pill(
    text: String,
    onClick: Action,
    modifier: GlanceModifier = GlanceModifier,
    edge: ColorProvider = Ink.line,
    fill: ColorProvider = Ink.inset,
    @DrawableRes icon: Int? = null,
) = Box(modifier.background(edge).cornerRadius(20.dp).padding(1.dp).clickable(onClick)) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().background(fill).cornerRadius(19.dp)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Image(
                ImageProvider(icon),
                null,
                GlanceModifier.size(16.dp),
                colorFilter = ColorFilter.tint(Ink.label)
            )
            Spacer(GlanceModifier.width(2.dp))
        }
        Body(text, size = 10, bold = true, lines = 2, center = true)
    }
}

/** A round icon button. */
@Composable
internal fun RoundIcon(
    @DrawableRes icon: Int,
    onClick: Action,
    fill: ColorProvider = Ink.blue,
    size: Dp = 44.dp
) = Box(
    GlanceModifier.size(size).background(fill).cornerRadius(size / 2).clickable(onClick),
    contentAlignment = Alignment.Center,
) {
    Image(
        ImageProvider(icon),
        null,
        GlanceModifier.size(size / 2),
        colorFilter = ColorFilter.tint(Ink.text)
    )
}
