package com.learn.deutsch.features.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import com.learn.deutsch.utils.components.LocalSpokenWord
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
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.learn.deutsch.utils.components.LanguagePicker
import com.learn.deutsch.utils.components.MessageBanner
import com.learn.deutsch.utils.components.MicLanguageChip
import com.learn.deutsch.utils.components.SmallSwitch
import com.learn.deutsch.utils.components.TypingDots
import com.learn.deutsch.utils.components.label
import com.learn.deutsch.utils.components.rememberMicPermissionGate
import com.learn.deutsch.utils.components.AppMicTextField
import com.learn.deutsch.utils.components.highlightedText
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.InputChip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput

/** Assistant's "Speech" mode: give any topic, the AI explains it documentary-style and reads it aloud. */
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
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
        AppMicTextField(
            value = s.topic,
            onValueChange = vm::setTopic,
            placeholder = stringResource(R.string.speech),
            listening = listening,
            micLanguage = s.micLanguage,
            onMic = { withMic { vm.toggleMic() } },
            modifier = Modifier.fillMaxWidth().testTag("story_topic"),
            singleLine = true,
        )
        if (listening) Text(stringResource(R.string.status_listening), color = MaterialTheme.colorScheme.error)
        // The user's own last topics (newest first, max 5): tap one to hear it again. Hidden until
        // "History ▾" is tapped; tapping it again hides them.
        if (recent.isNotEmpty()) {
            var showHistory by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { showHistory = !showHistory }) {
                Text(stringResource(R.string.history_title))
                Icon(if (showHistory) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            if (showHistory) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                recent.forEach { t ->
                    InputChip(
                        selected = false,
                        onClick = { vm.pickTopic(t) },
                        label = { Text(t) },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close, stringResource(R.string.action_delete),
                                Modifier.size(18.dp).clickable { vm.removeTopic(t) },
                            )
                        },
                    )
                }
            }
        }
        // No "Explain" button: a typed topic is explained 2 s after typing stops, a spoken one
        // after 2 s of silence (StoryViewModel).
        MicLanguageChip(selected = s.micLanguage, onSelect = vm::setMicLanguage)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.story_background),  style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            SmallSwitch(checked = s.background, onCheckedChange = vm::setBackground)
        }
        // Music volume: heard at once while dragging (also during the story), remembered for next time.
        if (s.background) {
            val volume by vm.musicVolume.collectAsStateWithLifecycle()
            val label = stringResource(R.string.story_music_volume)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Filled.VolumeDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                val slider = remember { SliderState(volume) }
                LaunchedEffect(volume) { slider.value = volume } // the saved volume arrives after the first frame
                Slider(
                    state = slider,
                    onValueChange = { slider.value = it; vm.setMusicVolume(it) },
                    onValueChangeFinished = { vm.saveMusicVolume() },
                    modifier = Modifier.weight(1f).semantics { contentDescription = label },
                )
                Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        MessageBanner(s.error ?: speech.error ?: tts.notice, vm::dismissMessages)
        if (s.loading) TypingDots(Modifier.padding(start = 8.dp, top = 8.dp))
        s.story?.let { story ->
            // Index of the photo shown full screen, null when closed; reset for every new story.
            var viewing by remember(story) { mutableStateOf<Int?>(null) }
            viewing?.let { PhotoViewer(s.images, it) { viewing = null } }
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
                    // One text, exactly as spoken, so the word highlight and tap-to-stop run through
                    // headline and body. It is drawn in two parts so the first photo sits between them.
                    // Stopped: the marked word is highlighted and a ▶ is placed right after it.
                    val word = LocalSpokenWord.current?.takeIf { it.id == StoryViewModel.SPEAK_ID }
                    val marked = s.marker?.let { it until wordEnd(story, it) }
                    val playAt = marked?.let { it.last + 1 } // where the " ▶ " goes (PLAY_LENGTH characters)
                    val base = highlightedText(story, marked ?: word?.range)
                    // End of the headline in the shown text (it includes the ▶ when that follows its last word).
                    val titleEnd = s.titleLength + if (playAt != null && playAt <= s.titleLength) PLAY_LENGTH else 0
                    // The ▶ button is not inline content (misplaced in justified text, it covers the
                    // next word) but a blank space that StoryTextPart draws the circle and the
                    // triangle into, both centered on that one space.
                    val playColor = MaterialTheme.colorScheme.primary
                    val shown = remember(base, s.titleLength, playAt, playColor) {
                        buildAnnotatedString {
                            if (playAt == null) append(base)
                            else {
                                append(base.subSequence(0, playAt))
                                // No-break gap + figure spaces: neither breaks the line nor hangs past
                                // its end, so the button stays next to its word, inside the text.
                                // Normal font size: a bigger character changes the line's height,
                                // and on a first line the word highlight then slides off its word.
                                append(" " + " ".repeat(PLAY_SPACES) + " ")
                                append(base.subSequence(playAt, base.length))
                            }
                            if (s.titleLength > 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp), 0, titleEnd)
                        }
                    }
                    // The body starts after the headline and the blank line between them.
                    val bodyStart = if (s.titleLength > 0) (titleEnd + 2).coerceAtMost(shown.length) else 0
                    // Offsets as spoken ↔ offsets in [shown], which has " ▶ " inserted at playAt.
                    fun toShown(i: Int) = if (playAt != null && i >= playAt) i + PLAY_LENGTH else i
                    fun toStory(o: Int) = if (playAt != null && o > playAt) (o - PLAY_LENGTH).coerceAtLeast(playAt) else o
                    val playIcon = playAt?.let { it + 1 } // the ▶ itself, in [shown]
                    // Auto-scroll: keep the word being spoken on screen, with a few lines of room below it.
                    val titleFollow = remember { BringIntoViewRequester() }
                    val bodyFollow = remember { BringIntoViewRequester() }
                    var titleLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                    var bodyLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                    LaunchedEffect(word) {
                        val i = toShown(word?.range?.first ?: return@LaunchedEffect)
                        val inTitle = i < bodyStart
                        val l = (if (inTitle) titleLayout else bodyLayout) ?: return@LaunchedEffect
                        if (l.layoutInput.text.isEmpty()) return@LaunchedEffect
                        val local = if (inTitle) i else i - bodyStart
                        val box = l.getBoundingBox(local.coerceIn(0, l.layoutInput.text.length - 1))
                        (if (inTitle) titleFollow else bodyFollow)
                            .bringIntoView(box.copy(top = box.top - 120f, bottom = box.bottom + 360f))
                    }
                    // Tap the ▶: continue. Tap a word: stop there and put the ▶ next to it.
                    val onTap = { shownOffset: Int ->
                        if (playAt != null && shownOffset in playAt + 1..<playAt + PLAY_LENGTH) vm.continueFromMarker()
                        else vm.markWord(wordStart(story, toStory(shownOffset)))
                    }
                    // 1. The headline.
                    if (s.titleLength > 0) StoryTextPart(
                        shown.subSequence(0, titleEnd), start = 0, titleFollow, onTap, playIcon, playColor,
                    ) { titleLayout = it }
                    // 2. The first photo, right after the headline (the others in the collage at the end).
                    s.images.firstOrNull()?.let { HeroPhoto(it.image, s.storyTopic) { viewing = 0 } }
                    Text(
                        stringResource(R.string.story_tap_word),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // 3. The text.
                    StoryTextPart(
                        text = shown.subSequence(bodyStart, shown.length), start = bodyStart, bodyFollow, onTap, playIcon, playColor,
                        justify = true, locale = s.storyLanguage.locale,
                    ) { bodyLayout = it }
                    // More photos after the description: up to three, tap one to swipe through all.
                    if (s.images.isNotEmpty()) {
                        PhotoCollage(s.images, from = 1) { viewing = it }
                        // Which sites the photos come from; each photo's full credit is in the viewer.
                        Text(
                            text = stringResource(R.string.story_image_sources, s.images.map { it.site }.distinct().joinToString(", ")),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // The background track's credit, as its license asks (built-in music needs none).
                    if (s.background) s.music?.let { track ->
                        Text(
                            text = stringResource(R.string.story_music_credit, track.credit),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** Figure spaces (each ~0.56 em) that make the ▶ button's room; about as wide as a line is high. */
private const val PLAY_SPACES = 3

/** No-break space, the ▶ button's figure spaces, space. */
private const val PLAY_LENGTH = PLAY_SPACES + 2

/**
 * One part (headline or body) of the story text, which is [start] characters into the whole
 * shown text: [onTap] gets the tapped position in the whole text, so both parts act as one.
 * [playIcon]: position of the ▶ in the whole text; when it is in this part, a circle in
 * [playColor] is drawn around it.
 * [justify]: lines end evenly on both sides, like a book; words are hyphenated by the rules of
 * [locale] (the story's language), so justified lines don't get big gaps.
 */
@Composable
private fun StoryTextPart(
    text: AnnotatedString,
    start: Int,
    follow: BringIntoViewRequester,
    onTap: (Int) -> Unit,
    playIcon: Int?,
    playColor: Color,
    justify: Boolean = false,
    locale: java.util.Locale? = null,
    onLayout: (TextLayoutResult) -> Unit,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        // Full width: otherwise the Text is only as wide as its longest line, and justified lines
        // end short of the photo's right edge.
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(follow)
            .drawBehind {
                val [c, r] = playButton(layout, playIcon?.minus(start), justify) ?: return@drawBehind
                // ▶ in a circle, like a media play button; the triangle a bit right of center
                // so it looks centered.
                drawCircle(playColor, radius = r, center = c, style = Stroke(1.5.dp.toPx()))
                drawPath(
                    Path().apply {
                        moveTo(c.x - r * 0.32f, c.y - r * 0.45f)
                        lineTo(c.x + r * 0.5f, c.y)
                        lineTo(c.x - r * 0.32f, c.y + r * 0.45f)
                        close()
                    },
                    playColor,
                )
            }
            .pointerInput(text, start, playIcon) {
                detectTapGestures { pos ->
                    val l = layout ?: return@detectTapGestures
                    // The ▶ is checked by its drawn circle: getOffsetForPosition ignores justification too.
                    val button = playButton(l, playIcon?.minus(start), justify)
                    if (button != null && (pos - button.first).getDistance() <= button.second * 1.3f) onTap(playIcon!!)
                    else onTap(start + l.getOffsetForPosition(pos))
                }
            },
        style = if (!justify) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyLarge.copy(
            textAlign = TextAlign.Justify,
//            hyphens = Hyphens.Auto,
            // Android's justification ignores letter spacing: with bodyLarge's 0.5sp every line
            // would end short of the right edge by 0.5sp × its letter count.
            letterSpacing = 0.sp,
            lineBreak = LineBreak.Paragraph,
            localeList = locale?.let { LocaleList(Locale(it.toLanguageTag())) },
        ),
        onTextLayout = {
            layout = it
            onLayout(it)
        },
    )
}

/**
 * Center and radius of the ▶ button drawn on the [PLAY_SPACES] figure spaces starting at [local]
 * in [l]; null if they are not in it.
 */
private fun playButton(l: TextLayoutResult?, local: Int?, justify: Boolean): Pair<Offset, Float>? {
    val last = (local ?: return null) + PLAY_SPACES - 1
    if (l == null || local !in l.layoutInput.text.indices || last !in l.layoutInput.text.indices) return null
    val first = l.getBoundingBox(local)
    val box = first.copy(right = l.getBoundingBox(last).right) // the no-break spaces keep them on one line
    val shift = if (justify) justifiedShift(l, local) else 0f
    return Offset(box.center.x + shift, box.center.y) to minOf(box.width, box.height) / 2 * 0.92f
}

/**
 * How far justification moved the character at [offset] to the right. Compose reports positions
 * as if the line were not justified (measured: getBoundingBox, getCursorRect and getPathForRange
 * all do), while Android spreads the line's spare width evenly over its word spaces (space and
 * no-break space). The last line of a paragraph is not justified.
 */
private fun justifiedShift(l: TextLayoutResult, offset: Int): Float {
    val text = l.layoutInput.text.text
    val line = l.getLineForOffset(offset)
    val start = l.getLineStart(line)
    val end = l.getLineEnd(line)
    if (end >= text.length || text[end - 1] == '\n') return 0f
    var last = end - 1 // last visible character; trailing spaces hang and don't count
    while (last > start && (text[last] == ' ' || text[last] == ' ')) last--
    fun isWordSpace(i: Int) = text[i] == ' ' || text[i] == ' '
    val spaces = (start until last).count(::isWordSpace)
    if (spaces == 0) return 0f
    val spare = l.size.width - l.getBoundingBox(last).right
    return spare / spaces * (start until offset).count(::isWordSpace)
}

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
