package com.learn.deutsch.features.dashboard.home

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import com.learn.deutsch.widget.WeatherStore
import com.learn.deutsch.widget.WeatherWidgetReceiver
import com.learn.deutsch.widget.tickWeather
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.features.settings.moreDetails.grammar.GrammarViewModel
import com.learn.deutsch.features.settings.moreDetails.grammar.epochDay
import java.util.Calendar

private const val GOAL_MINUTES = 20

/** Every feature, as an "Explore Learning" tile and a "Continue Learning" target; Dashboard does the navigating. */
enum class Explore(@StringRes val label: Int, @StringRes val desc: Int, val icon: ImageVector) {
    TRANSLATE(R.string.tab_translate, R.string.home_desc_translate, Icons.Outlined.Translate),
    VOCABULARY(R.string.home_vocabulary, R.string.home_desc_vocabulary, Icons.AutoMirrored.Outlined.MenuBook),
    NOUNS(R.string.home_nouns, R.string.home_desc_nouns, Icons.Outlined.Spellcheck),
    GRAMMAR(R.string.home_grammar, R.string.home_desc_grammar, Icons.Outlined.School),
    ASSISTANT(R.string.tab_assistant, R.string.home_desc_assistant, Icons.Outlined.AutoAwesome),
    WHITEBOARD(R.string.home_whiteboard, R.string.home_desc_whiteboard, Icons.Outlined.Draw),
    LISTENING(R.string.home_listening, R.string.home_desc_listening, Icons.Outlined.Headphones),
    SPEAKING(R.string.home_speaking, R.string.home_desc_speaking, Icons.Outlined.Mic),
    TUTOR(R.string.home_tutor, R.string.home_desc_tutor, Icons.Outlined.Bolt),
    QUIZ(R.string.conversation_tab_quiz, R.string.home_desc_quiz, Icons.Outlined.Quiz),
    EXAM(R.string.conversation_tab_exam, R.string.home_desc_exam, Icons.AutoMirrored.Outlined.Assignment),
    VIDEOS(R.string.video_tab, R.string.home_desc_videos, Icons.Outlined.OndemandVideo),
    REELS(R.string.home_reels, R.string.home_desc_reels, Icons.Outlined.Videocam),
    NEWS(R.string.home_news, R.string.home_desc_news, Icons.Outlined.Newspaper),
    AUTOMATE(R.string.automate_tab, R.string.home_desc_automate, Icons.Outlined.AutoMode),
}

/** The feature used last, for "Continue Learning". Set by Dashboard (tabs) and AppNavHost (full screens). */
object LastActivity {
    private fun prefs(context: Context) = context.getSharedPreferences("home", Context.MODE_PRIVATE)

    fun set(context: Context, item: Explore) = prefs(context).edit { putString("last", item.name) }

    fun get(context: Context): Explore? =
        prefs(context).getString("last", null)?.let { name -> Explore.entries.firstOrNull { it.name == name } }
}

/** Part of the day: 0 morning, 1 forenoon, 2 noon, 3 afternoon, 4 evening, 5 night (also used by the widget). */
internal fun daySlot(hour: Int) = when (hour) {
    in 6..8 -> 0 // 06:00–09:00
    in 9..11 -> 1 // 09:00–12:00
    in 12..14 -> 2 // 12:00–15:00
    in 15..17 -> 3 // 15:00–18:00
    in 18..21 -> 4 // 18:00–22:00
    else -> 5 // 22:00–06:00
}

/** German greeting for the time of day. */
@StringRes
internal fun greeting(hour: Int) = listOf(
    R.string.home_greet_morning,
    R.string.home_greet_forenoon,
    R.string.home_greet_noon,
    R.string.home_greet_afternoon,
    R.string.home_greet_evening,
    R.string.home_greet_night,
)[daySlot(hour)]

@Composable
fun HomeRoute(
    grammarVm: GrammarViewModel,
    wordsLearned: Int,
    /** The video open in Videos/Reels, shown when that was the last activity. */
    videoTitle: String?,
    onOpenLesson: (String) -> Unit,
    modifier: Modifier = Modifier,
    onExplore: (Explore) -> Unit,
) {
    val state by grammarVm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var minutes by remember { mutableIntStateOf(StudyTime.minutes(context)) }
    var last by remember { mutableStateOf(LastActivity.get(context)) }
    // Back from a lesson, a full screen or the app: fresh progress, minutes and last activity.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        grammarVm.reload()
        minutes = StudyTime.minutes(context)
        last = LastActivity.get(context)
    }
    val green = Color(0xFF22C55E)
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    if (Build.VERSION.SDK_INT >= 26) WidgetPrompt()
    WeatherLocationRequest()

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(greeting(hour)),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                )
                Text(stringResource(R.string.home_subtitle), style = MaterialTheme.typography.bodyMedium)
            }
            SuggestionChip(onClick = {}, label = { Text(stringResource(R.string.home_level, state.current.name), color = green) })
        }

        Column {
            Row {
                Text(stringResource(R.string.home_goal), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text("${minOf(100, minutes * 100 / GOAL_MINUTES)}%", color = green, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { minOf(1f, minutes / GOAL_MINUTES.toFloat()) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = green,
            )
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.home_goal_minutes, minutes, GOAL_MINUTES), style = MaterialTheme.typography.bodySmall)
        }

        Row {
            Stat(Icons.Outlined.LocalFireDepartment, Color(0xFFF59E0B), stringResource(R.string.home_days, state.streak), stringResource(R.string.home_streak), Modifier.weight(1f))
            Stat(Icons.AutoMirrored.Outlined.MenuBook, MaterialTheme.colorScheme.onSurface, "$wordsLearned", stringResource(R.string.home_words), Modifier.weight(1f))
        }

        // The last feature used; grammar (or nothing yet) shows the lesson to continue.
        val item = last
        val lesson = state.continueLesson
        if (item != null && item != Explore.GRAMMAR) {
            val video = videoTitle.takeIf { item == Explore.VIDEOS || item == Explore.REELS }
            ContinueCard(stringResource(item.label), "", video ?: stringResource(item.label), stringResource(item.desc), green) { onExplore(item) }
        } else if (lesson != null) {
            val level = state.lessons.entries.firstOrNull { lesson in it.value }?.key
            ContinueCard(stringResource(R.string.home_grammar), level?.name.orEmpty(), lesson.title, lesson.en.ifBlank { lesson.rule }, green) {
                onOpenLesson(lesson.id)
            }
        }

        Text(stringResource(R.string.home_explore), style = MaterialTheme.typography.titleMedium)
        Explore.entries.chunked(3).forEach { row ->
            Row(verticalAlignment = Alignment.Top) {
                row.forEach { item ->
                    Column(
                        Modifier.weight(1f).clickable { onExplore(item) }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(item.icon, contentDescription = null)
                        Text(stringResource(item.label), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ContinueCard(chip: String, level: String, title: String, body: String, accent: Color, onClick: () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.home_continue), style = MaterialTheme.typography.titleMedium)
        OutlinedCard(onClick = onClick, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(chip, Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    Text(level, style = MaterialTheme.typography.labelMedium)
                }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2)
                Text(body, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                Text(stringResource(R.string.home_continue_action), color = accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }

@Composable
private fun Stat(icon: ImageVector, tint: Color, value: String, label: String, modifier: Modifier) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }

/**
 * Apps can't add a home screen widget silently: on first launch, offer the launcher's own
 * "Add widget" dialog (requestPinAppWidget) once. Skipped when the launcher can't pin or one of
 * our widgets is already on the home screen.
 */
@RequiresApi(26) // pinning widgets is API 26+; the caller checks SDK_INT
@Composable
private fun WidgetPrompt() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("home", Context.MODE_PRIVATE) }
    val manager = remember { context.getSystemService(AppWidgetManager::class.java) }
    val widget = ComponentName(context, WeatherWidgetReceiver::class.java)
    var show by remember {
        mutableStateOf(
            !prefs.getBoolean("widget_asked", false) && manager.isRequestPinAppWidgetSupported &&
                manager.getAppWidgetIds(widget).isEmpty(),
        )
    }
    if (!show) return
    val close = { show = false; prefs.edit { putBoolean("widget_asked", true) } }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.home_widget_title)) },
        text = { Text(stringResource(R.string.home_widget_text)) },
        confirmButton = {
            TextButton(onClick = { manager.requestPinAppWidget(widget, null, null); close() }) {
                Text(stringResource(R.string.home_widget_add))
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.home_widget_later)) } },
    )
}

/**
 * The weather widget can't ask for permission itself: while one is placed and location is not
 * allowed, ask here (Android stops showing the dialog after two denials). It falls back to Kathmandu.
 */
@Composable
private fun WeatherLocationRequest() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch { WeatherStore.invalidate(context); tickWeather(context) }
    }
    LaunchedEffect(Unit) {
        val placed = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, WeatherWidgetReceiver::class.java)).isNotEmpty()
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (placed && !granted) launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
}

/** Time in the app today, for the daily goal. Started/stopped with the activity in AppNavHost. */
object StudyTime {
    private var since = 0L

    private fun prefs(context: Context) = context.getSharedPreferences("study_time", Context.MODE_PRIVATE)

    private fun saved(context: Context): Long =
        prefs(context).takeIf { it.getLong("day", -1) == epochDay() }?.getLong("ms", 0) ?: 0

    fun start() { since = SystemClock.elapsedRealtime() }

    fun stop(context: Context) {
        if (since == 0L) return
        val total = saved(context) + SystemClock.elapsedRealtime() - since
        since = 0L
        prefs(context).edit { putLong("day", epochDay()); putLong("ms", total) }
    }

    fun minutes(context: Context): Int {
        val running = if (since == 0L) 0 else SystemClock.elapsedRealtime() - since
        return ((saved(context) + running) / 60_000).toInt()
    }
}
