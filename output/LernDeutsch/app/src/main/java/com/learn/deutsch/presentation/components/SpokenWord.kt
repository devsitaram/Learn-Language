package com.learn.deutsch.presentation.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.learn.deutsch.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText

/**
 * The word being read aloud right now: [id] is the id given to Speaker.speak, [range] the word's
 * character positions in that text. Provided once in MainActivity from the speaker's state, so
 * any text on any screen can highlight itself without extra parameters.
 */
data class SpokenWord(val id: String, val range: IntRange)

val LocalSpokenWord = compositionLocalOf<SpokenWord?> { null }

/** Which text is being read ([speakingId]) or paused ([pausedId]); also provided in MainActivity. */
data class Playback(val speakingId: String? = null, val pausedId: String? = null)

val LocalPlayback = compositionLocalOf { Playback() }

/**
 * Icon for the read-aloud button of [speakId]: ⏸ while it is read, ▶ while it is paused
 * (tap continues from the paused word), otherwise 🔊 with [idleDescription].
 */
@Composable
fun SpeakIcon(speakId: String, idleDescription: String, tint: Color = LocalContentColor.current) {
    val playback = LocalPlayback.current
    when (speakId) {
        playback.speakingId -> Icon(Icons.Default.Pause, stringResource(R.string.action_pause), tint = MaterialTheme.colorScheme.primary)
        playback.pausedId -> Icon(Icons.Default.PlayArrow, stringResource(R.string.action_resume), tint = MaterialTheme.colorScheme.primary)
        else -> Icon(Icons.AutoMirrored.Filled.VolumeUp, idleDescription, tint = tint)
    }
}

/** [text] with its current word highlighted while the text spoken under [speakId] is read aloud. */
@Composable
fun spokenText(text: String, speakId: String): AnnotatedString =
    highlightedText(text, LocalSpokenWord.current?.takeIf { it.id == speakId }?.range)

/** [text] with [range] in the read-aloud highlight style (e.g. the word where reading continues). */
@Composable
fun highlightedText(text: String, range: IntRange?): AnnotatedString {
    val style = highlightStyle()
    return remember(text, range, style) { highlight(text, range, style) }
}

/**
 * The same highlight for a text field, whose value must stay a plain String. VisualTransformation
 * is deprecated together with the String-value TextField the Translate cards use; both go when
 * those cards move to TextFieldState (then use an OutputTransformation).
 */
// Fully qualified on purpose: the IDE's import optimizer kept deleting the VisualTransformation import.
@Suppress("DEPRECATION")
@Composable
fun spokenWordTransformation(speakId: String): androidx.compose.ui.text.input.VisualTransformation {
    val word = LocalSpokenWord.current?.takeIf { it.id == speakId }
        ?: return androidx.compose.ui.text.input.VisualTransformation.None
    val style = highlightStyle()
    return remember(word, style) {
        androidx.compose.ui.text.input.VisualTransformation {
            TransformedText(highlight(it.text, word.range, style), OffsetMapping.Identity)
        }
    }
}

@Composable
private fun highlightStyle() = SpanStyle(
    background = MaterialTheme.colorScheme.primary,
    color = MaterialTheme.colorScheme.onPrimary,
)

/** Clamped, so a range from a longer or edited text can never crash. */
internal fun highlight(text: String, range: IntRange?, style: SpanStyle) = buildAnnotatedString {
    append(text)
    if (range != null) {
        val start = range.first.coerceIn(0, text.length)
        addStyle(style, start, (range.last + 1).coerceIn(start, text.length))
    }
}
