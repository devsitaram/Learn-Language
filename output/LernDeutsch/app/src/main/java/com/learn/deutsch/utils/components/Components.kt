package com.learn.deutsch.utils.components

import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.annotation.StringRes
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.compositionLocalOf
import com.learn.deutsch.utils.core.enabledLanguages
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.learn.deutsch.R
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.asString
import kotlinx.coroutines.launch

/** The app's Switch: Material 3's, drawn at 75% size. The touch target stays full size. */
@Composable
fun /**/SmallSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) =
    Switch(checked, onCheckedChange, modifier.scale(0.75f))

/**
 * Shows [target]'s screen and slides between screens like pages: going to a screen further right
 * ([order] is bigger) slides it in from the right, going back left slides in from the left.
 */
@Composable
fun <T> SlidingScreens(target: T, order: (T) -> Int, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) =
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            val dir = if (order(targetState) > order(initialState)) 1 else -1
            slideInHorizontally { it * dir } togetherWith slideOutHorizontally { -it * dir }
        },
        label = "screens",
    ) { content(it) }

/** "Typing…" indicator for chat bubbles: three dots that fade and hop up one after another. */
@Composable
fun TypingDots(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "typing")
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val description = stringResource(R.string.cd_typing)
    Row(
        modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(3) { i ->
            // StartOffset (not delayMillis) keeps the three dots in step forever, 150 ms apart.
            val p by transition.animateFloat(
                initialValue = 0f, targetValue = 1f, label = "dot$i",
                animationSpec = infiniteRepeatable(tween(400), RepeatMode.Reverse, StartOffset(i * 150)),
            )
            Box(
                Modifier.size(8.dp)
                    .graphicsLayer { alpha = 0.3f + 0.7f * p; translationY = -4.dp.toPx() * p }
                    .background(color, CircleShape),
            )
        }
    }
}

/** Flag plus the localized language name, e.g. "🇩🇪 German". */
@Composable
@ReadOnlyComposable
fun Language.label(): String = "$flag ${stringResource(nameRes)}"

/** Flag plus the code, e.g. "🇩🇪 DE": the compact form shown on a dropdown once selected. */
val Language.short: String get() = "$flag ${tag.uppercase()}"

/** Rectangular "text ▾" button that opens a dropdown; shared by every dropdown in the app. */
@Composable
fun DropdownButton(text: String, onClick: () -> Unit) {
    // A bit smaller than Material's default (40 dp, 14 sp, 24 dp icon); the touch target stays 48 dp.
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.height(36.dp),
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(start = 10.dp, end = 2.dp),
    ) {
        Text(text, fontSize = 13.sp)
        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

/** "value ▾" button with a menu of [options]. */
@Composable
fun <T> OptionPicker(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        DropdownButton(label(selected)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(
                    text = { Text(label(o)) },
                    onClick = { onSelect(o); open = false })
            }
        }
    }
}

/** Tone for app-wide Snack bars so errors and successes use distinct Material 3 colors. */
enum class SnackbarTone { INFO, SUCCESS, ERROR }

data class AppSnackbarMessage(
    val text: String,
    val tone: SnackbarTone = SnackbarTone.INFO,
    val actionLabel: String? = null,
    val duration: SnackbarDuration = SnackbarDuration.Short,
    val onAction: (() -> Unit)? = null,
)

fun interface AppSnackbarShower {
    suspend fun show(message: AppSnackbarMessage)
}

/** App-wide Snackbar dispatcher provided in [com.learn.deutsch.utils.wrapper.AppWrapper]. */
val LocalAppSnackbar = staticCompositionLocalOf<AppSnackbarShower?> { null }

/** Dispatches a Snackbar message asynchronously from non-suspend UI callbacks. */
@Composable
fun rememberSnackbarDispatcher(): (AppSnackbarMessage) -> Unit {
    val shower = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return { msg ->
        if (shower != null) {
            scope.launch { shower.show(msg) }
        } else {
            Toast.makeText(context, msg.text, Toast.LENGTH_SHORT).show()
        }
    }
}

/** A Settings section that fixes an error, with the label of the button that leads there. */
enum class SettingsTarget(@StringRes val label: Int) {
    OFFLINE_AI(R.string.offline_ai_open),
    VOICES(R.string.action_fix),
}

/** The Settings section that fixes this error, or null when Settings can't help. */
fun UiText?.settingsTarget(): SettingsTarget? = when ((this as? UiText.Res)?.id) {
    R.string.offline_ai_needed -> SettingsTarget.OFFLINE_AI
    R.string.speech_error_offline, R.string.speech_error_language, R.string.speech_unavailable -> SettingsTarget.VOICES
    else -> null
}

/** Opens Settings at a section (expanded, scrolled into view). Set in AppNavHost. */
val LocalOpenSettings = staticCompositionLocalOf<(SettingsTarget) -> Unit> { {} }

/**
 * True while a screen needs the whole window (the video player): the app's bottom bar and the
 * Assistant tab row hide. One state for the whole app, set by that screen.
 */
val LocalFullScreenContent = staticCompositionLocalOf { mutableStateOf(false) }

/**
 * "Download offline AI" / "Fix it" button under an error that Settings can fix (see
 * [settingsTarget]), wherever the error appears (banner or chat bubble).
 */
@Composable
fun MessageActionButton(message: UiText?) {
    val target = message.settingsTarget() ?: return
    val open = LocalOpenSettings.current
    TextButton(onClick = { open(target) }, modifier = Modifier.testTag("message_action")) {
        Icon(
            if (target == SettingsTarget.OFFLINE_AI) Icons.Default.Download else Icons.Default.Build,
            contentDescription = null,
            Modifier.size(18.dp),
        )
        Text(stringResource(target.label), Modifier.padding(start = 6.dp))
    }
}

/**
 * Error / notice display. Inside the app scaffold this triggers the bottom Snackbar (with action
 * for offline AI download when needed) and calls [onDismiss] once finished; in standalone tests
 * or previews without [LocalAppSnackbar] it renders an inline Material 3 [Snackbar].
 */
@Composable
fun MessageBanner(message: UiText?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (message == null) return
    val snackbar = LocalAppSnackbar.current
    val openSettings = LocalOpenSettings.current
    val currentDismiss by rememberUpdatedState(onDismiss)
    val text = message.asString()
    // "Download offline AI" / "Fix it" when a Settings section can fix this error.
    val target = message.settingsTarget()
    val actionLabel = target?.let { stringResource(it.label) }
    if (snackbar != null) {
        LaunchedEffect(message) {
            try {
                snackbar.show(
                    AppSnackbarMessage(
                        text = text,
                        tone = SnackbarTone.ERROR,
                        actionLabel = actionLabel,
                        duration = SnackbarDuration.Short,
                        onAction = target?.let { { openSettings(it) } },
                    )
                )
            } finally {
                currentDismiss()
            }
        }
        return
    }
    Snackbar(
        modifier = modifier
            .fillMaxWidth()
            .testTag("banner"),
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        dismissActionContentColor = MaterialTheme.colorScheme.onErrorContainer,
        dismissAction = {
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.action_dismiss)
                )
            }
        },
    ) {
        Column {
            Text(text)
            MessageActionButton(message)
        }
    }
}

/**
 * Returns a gate that runs an action only once RECORD_AUDIO is granted, asking for the
 * permission first when needed. If the user declines, a short explanation is shown in a Snackbar
 * and the action is dropped, so voice input can never start without permission.
 *
 * Once Android no longer shows its permission dialog (denied twice, or "Don't allow" for good),
 * every request is refused at once without anything on screen. Then a dialog explains it and
 * "Open settings" opens this app's settings page, where the microphone can be allowed.
 */
@Composable
fun rememberMicPermissionGate(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val deniedMessage = stringResource(R.string.mic_permission_needed)
    val showSnackbar = rememberSnackbarDispatcher()
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var askSettings by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            when {
                granted -> pending?.invoke()
                // Refused, and Android won't ask any more: only the app settings can allow it now.
                activity != null &&
                    !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO) ->
                    askSettings = true
                else -> showSnackbar(AppSnackbarMessage(deniedMessage, SnackbarTone.ERROR, duration = SnackbarDuration.Long))
            }
            pending = null
        }
    if (askSettings) AlertDialog(
        onDismissRequest = { askSettings = false },
        icon = { Icon(Icons.Default.Mic, contentDescription = null) },
        title = { Text(stringResource(R.string.mic_settings_title)) },
        text = { Text(stringResource(R.string.mic_settings_text)) },
        confirmButton = {
            TextButton(onClick = {
                askSettings = false
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            }) { Text(stringResource(R.string.mic_settings_open)) }
        },
        dismissButton = {
            TextButton(onClick = { askSettings = false }) { Text(stringResource(R.string.mic_settings_later)) }
        },
    )
    return { action ->
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            action()
        } else {
            pending = action
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

/** Copies text to the clipboard and confirms with a success Snackbar. */
@Composable
fun rememberCopyToClipboard(): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val showSnackbar = rememberSnackbarDispatcher()
    val clipLabel = stringResource(R.string.app_name)
    val copied = stringResource(R.string.copied)
    return { text ->
        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(clipLabel, text))) }
        showSnackbar(AppSnackbarMessage(copied, SnackbarTone.SUCCESS))
    }
}

/**
 * Trailing "×" for a text field: `trailingIcon = clearTextIcon(text) { text = "" }`.
 *
 * Returns null while [text] is empty, so the icon only appears once something has been typed.
 * [contentDescription] defaults to "Clear"; pass a more specific one (e.g. "Clear German") when
 * a screen has several fields.
 */
fun clearTextIcon(
    text: String,
    contentDescription: String? = null,
    testTag: String? = null,
    onClear: () -> Unit,
): (@Composable () -> Unit)? = if (text.isEmpty()) null else {
    {
        IconButton(onClick = onClear, modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier) {
            Icon(Icons.Default.Close, contentDescription ?: stringResource(R.string.action_clear))
        }
    }
}

/**
 * The languages to offer anywhere in the UI (see [enabledLanguages]): English and German, plus
 * Nepali when it is turned on in Settings. Provided in MainActivity.
 */
val LocalLanguages = compositionLocalOf { enabledLanguages(nepali = false) }

/** "Mic: 🇩🇪 ▾" button: picks the language the microphone listens in (AI chat, AI Assistant). */
@Composable
fun MicLanguageChip(selected: Language, onSelect: (Language) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        DropdownButton(stringResource(R.string.ai_chat_mic_lang, selected.short)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            LocalLanguages.current.forEach { l ->
                DropdownMenuItem(
                    text = { Text(l.label()) },
                    onClick = {
                        onSelect(l)
                        open = false
                    },
                )
            }
        }
    }
}

/**
 * A button showing the selected language, prefixed by [label] when given (e.g. "Translate into");
 * tapping it opens a menu of all languages.
 */
@Composable
fun LanguagePicker(
    modifier: Modifier = Modifier,
    selected: Language,
    onSelect: (Language) -> Unit,
    isAssistant: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    if (isAssistant) {
        Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.assistant_translate_into))
            Box(modifier) {
                DropdownButton(selected.short) { open = true }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    LocalLanguages.current.forEach { l ->
                        DropdownMenuItem(
                            text = { Text(l.label()) },
                            onClick = { onSelect(l); open = false })
                    }
                }
            }
        }
    } else {
        Box(modifier) {
            DropdownButton(selected.short) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                LocalLanguages.current.forEach { l ->
                    DropdownMenuItem(
                        text = { Text(l.label()) },
                        onClick = { onSelect(l); open = false })
                }
            }
        }
    }
}