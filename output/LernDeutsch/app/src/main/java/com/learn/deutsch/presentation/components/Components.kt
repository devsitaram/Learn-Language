package com.learn.deutsch.presentation.components

import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.asString
import kotlinx.coroutines.launch

/** The app's Switch: Material 3's, drawn at 75% size. The touch target stays full size. */
@Composable
fun /**/SmallSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) =
    Switch(checked, onCheckedChange, modifier.scale(0.75f))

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
    OutlinedButton(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(start = 12.dp, end = 4.dp),
    ) {
        Text(text)
        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
    }
}

/** Error / notice banner. It is hidden while [message] is null. */
@Composable
fun MessageBanner(message: UiText?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (message == null) return
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("banner"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                message.asString(),
                Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.action_dismiss)
                )
            }
        }
    }
}

/**
 * Returns a gate that runs an action only once RECORD_AUDIO is granted, asking for the
 * permission first when needed. If the user declines, a short explanation is shown and the
 * action is dropped, so voice input can never start without permission.
 */
@Composable
fun rememberMicPermissionGate(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    val deniedMessage = stringResource(R.string.mic_permission_needed)
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) pending?.invoke()
            else Toast.makeText(context, deniedMessage, Toast.LENGTH_LONG).show()
            pending = null
        }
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

/** Copies text to the clipboard. Android 13+ confirms it itself; older versions get a toast. */
@Composable
fun rememberCopyToClipboard(): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipLabel = stringResource(R.string.app_name)
    val copied = stringResource(R.string.copied)
    return { text ->
        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(clipLabel, text))) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(
            context,
            copied,
            Toast.LENGTH_SHORT
        ).show()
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

/** "Mic: 🇩🇪 ▾" button: picks the language the microphone listens in (AI chat, AI Assistant). */
@Composable
fun MicLanguageChip(selected: Language, onSelect: (Language) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        DropdownButton(stringResource(R.string.ai_chat_mic_lang, selected.short)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Language.entries.forEach { l ->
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
                    Language.entries.forEach { l ->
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
                Language.entries.forEach { l ->
                    DropdownMenuItem(
                        text = { Text(l.label()) },
                        onClick = { onSelect(l); open = false })
                }
            }
        }
    }
}