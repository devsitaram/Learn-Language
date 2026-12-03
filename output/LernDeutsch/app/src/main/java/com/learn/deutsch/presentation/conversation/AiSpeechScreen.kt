package com.learn.deutsch.presentation.conversation

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextLayoutResult
import com.learn.deutsch.presentation.components.LocalSpokenWord
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.presentation.components.LanguagePicker
import com.learn.deutsch.presentation.components.MessageBanner
import com.learn.deutsch.presentation.components.MicLanguageChip
import com.learn.deutsch.presentation.components.SmallSwitch
import com.learn.deutsch.presentation.components.TypingDots
import com.learn.deutsch.presentation.components.clearTextIcon
import com.learn.deutsch.presentation.components.label
import com.learn.deutsch.presentation.components.rememberMicPermissionGate
import com.learn.deutsch.presentation.components.AppTextField
import com.learn.deutsch.presentation.components.highlightedText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.em
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput

/** "AI Speech" tab: give any topic, the AI explains it documentary-style and reads it aloud. */
@Composable
fun AiSpeechRoute(vm: StoryViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val speech by vm.speechState.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val withMic = rememberMicPermissionGate()
    val listening = speech.listening != null
    val recent by vm.recentTopics.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.story_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.speech_language), Modifier.weight(1f))
            LanguagePicker(selected = s.language, onSelect = vm::setLanguage)
        }
        AppTextField(
            value = s.topic,
            onValueChange = vm::setTopic,
            modifier = Modifier.fillMaxWidth().testTag("story_topic"),
            placeholder = { Text(stringResource(R.string.story_topic_hint)) },
            singleLine = true,
            leadingIcon = {
                IconButton(onClick = { withMic { vm.toggleMic() } }) {
                    if (listening) Icon(Icons.Default.Stop, stringResource(R.string.cd_stop_listening), tint = MaterialTheme.colorScheme.error)
                    else Icon(Icons.Default.Mic, stringResource(R.string.cd_mic, stringResource(s.micLanguage.nameRes)))
                }
            },
            trailingIcon = clearTextIcon(s.topic) { vm.setTopic("") },
        )
        if (listening) Text(stringResource(R.string.status_listening), color = MaterialTheme.colorScheme.error)
        // The user's own last topics (newest first, max 5): tap one to hear it again.
        if (recent.isNotEmpty()) FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            recent.forEach { t -> SuggestionChip(onClick = { vm.pickTopic(t) }, label = { Text(t) }) }
        }
        // No "Explain" button: a typed topic is explained 2 s after typing stops, a spoken one
        // after 2 s of silence (StoryViewModel).
        MicLanguageChip(selected = s.micLanguage, onSelect = vm::setMicLanguage)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.story_background),  style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            SmallSwitch(checked = s.background, onCheckedChange = vm::setBackground)
        }
        MessageBanner(s.error ?: speech.error ?: tts.notice, vm::dismissMessages)
        if (s.loading) TypingDots(Modifier.padding(start = 8.dp, top = 8.dp))
        s.story?.let { story ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${s.storyLanguage.label()} · ${s.storyTopic}",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        // Top button: ⏸ while reading, otherwise ▶ = read from the top.
                        IconButton(onClick = vm::toggleSpeak) {
                            if (tts.speakingId == StoryViewModel.SPEAK_ID) {
                                Icon(Icons.Default.Pause, stringResource(R.string.action_pause), tint = MaterialTheme.colorScheme.primary)
                            } else {
                                Icon(Icons.Default.PlayArrow, stringResource(R.string.cd_play_story))
                            }
                        }
                    }
                    Text(
                        stringResource(R.string.story_tap_word),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // One text, exactly as spoken, so the word highlight runs through headline and body.
                    // Stopped: the marked word is highlighted and a ▶ is placed right after it.
                    val word = LocalSpokenWord.current?.takeIf { it.id == StoryViewModel.SPEAK_ID }
                    val marked = s.marker?.let { it until wordEnd(story, it) }
                    val playAt = marked?.let { it.last + 1 } // where the " ▶" goes (2 characters)
                    val base = highlightedText(story, marked ?: word?.range)
                    val shown = remember(base, s.titleLength, playAt) {
                        buildAnnotatedString {
                            if (playAt == null) append(base)
                            else {
                                append(base.subSequence(0, playAt))
                                append(" ")
                                appendInlineContent(INLINE_PLAY, "▶")
                                append(base.subSequence(playAt, base.length))
                            }
                            val titleEnd = s.titleLength + if (playAt != null && playAt <= s.titleLength) 2 else 0
                            if (s.titleLength > 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp), 0, titleEnd)
                        }
                    }
                    val resume = stringResource(R.string.action_resume)
                    val inlinePlay = mapOf(
                        INLINE_PLAY to InlineTextContent(Placeholder(1.35.em, 1.35.em, PlaceholderVerticalAlign.TextCenter)) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable(onClickLabel = resume, role = Role.Button) { vm.continueFromMarker() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.PlayArrow, resume, Modifier.fillMaxSize(0.8f), tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    )
                    // Auto-scroll: keep the word being spoken on screen, with a few lines of room below it.
                    val follow = remember { BringIntoViewRequester() }
                    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
                    LaunchedEffect(word) {
                        val l = layout ?: return@LaunchedEffect
                        val w = word ?: return@LaunchedEffect
                        val box = l.getBoundingBox(w.range.first.coerceIn(0, l.layoutInput.text.length - 1))
                        follow.bringIntoView(box.copy(top = box.top - 120f, bottom = box.bottom + 360f))
                    }
                    Text(
                        shown,
                        Modifier
                            .bringIntoViewRequester(follow)
                            // Tap a word: stop there and put the ▶ next to it.
                            .pointerInput(story, playAt) {
                                detectTapGestures { pos ->
                                    layout?.let {
                                        var o = it.getOffsetForPosition(pos)
                                        if (playAt != null && o > playAt) o = (o - 2).coerceAtLeast(playAt) // skip " ▶"
                                        vm.markWord(wordStart(story, o))
                                    }
                                }
                            },
                        style = MaterialTheme.typography.bodyLarge,
                        inlineContent = inlinePlay,
                        onTextLayout = { layout = it },
                    )
                    // The photo comes last, after the description.
                    s.image?.let { photo ->
                        Image(
                            bitmap = photo,
                            contentDescription = s.storyTopic,
                            modifier = Modifier
                                .fillMaxWidth()
                                // The photo's own shape; only very tall photos are cropped (gently).
                                .aspectRatio((photo.width.toFloat() / photo.height).coerceIn(1.2f, 2f))
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop,
                        )
                        Text(
                            stringResource(R.string.story_image_credit),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private const val INLINE_PLAY = "play"

/** End (exclusive) of the word starting at [start]: the next space or the end of [text]. */
internal fun wordEnd(text: String, start: Int): Int {
    var i = start.coerceIn(0, text.length)
    while (i < text.length && !text[i].isWhitespace()) i++
    return i
}

/** Start of the word at [offset] in [text]: tapping the middle of a word reads the whole word. */
internal fun wordStart(text: String, offset: Int): Int {
    var i = offset.coerceIn(0, text.length)
    while (i > 0 && !text[i - 1].isWhitespace()) i--
    return i
}
