package com.learn.deutsch.presentation.automate

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.ai.VocabCard
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.asString
import com.learn.deutsch.utils.components.DropdownButton
import com.learn.deutsch.utils.components.LanguagePicker
import com.learn.deutsch.utils.components.TypingDots
import com.learn.deutsch.features.assistant.rememberShimmerBrush
import com.learn.deutsch.utils.components.highlightedText
import com.learn.deutsch.utils.components.rememberMicPermissionGate
import com.learn.deutsch.utils.tts.TtsState

/** AI Assistant → "Automate": a hands-free vocabulary and speaking session (see [AutomateViewModel]). */
@Composable
fun AutomateRoute(vm: AutomateViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val withMic = rememberMicPermissionGate()
    // The microphone and voice are shared with the other tabs: leaving the screen or the app pauses.
    DisposableEffect(vm) { onDispose { vm.pause() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.pause() }

    val scroll = rememberScrollState()
    // Auto-scroll: a new word from the top (photo, word); the answer, the score, the results and
    // "Finding a new word…" (under the previous results) at the bottom.
    LaunchedEffect(s.phase, s.score, s.english) {
        if (!s.running || s.paused) return@LaunchedEffect
        withFrameNanos { } // after the new content is laid out
        when (s.phase) {
            Phase.SHOW, Phase.SPEAK -> scroll.animateScrollTo(0)
            Phase.LISTEN, Phase.CHECK, Phase.RESULT, Phase.WAIT, Phase.LOADING -> scroll.animateScrollTo(
                scroll.maxValue
            )

            else -> {}
        }
    }

    // Every label in the language being learnt (English or German; Nepali has no texts yet: English).
    InLanguage(s.learn) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll), contentAlignment = Alignment.TopCenter
        ) {
            // At most 600 dp wide, centered: one comfortable column on phones, tablets and foldables.
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (s.running) Session(
                    s = s,
                    vm = vm,
                    retryMic = vm::repeatWord
                )
                else Setup(s, vm) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) ==
                            PackageManager.PERMISSION_GRANTED
                    vm.start(micAllowed = granted)
                    // Asked once; declined = the session goes on with typed answers.
                    if (!granted) withMic { vm.setMicAllowed(true) }
                }
            }
        }
    }
}

/** [content] with string resources in [language] instead of the app language. */
@Composable
private fun InLanguage(language: Language, content: @Composable () -> Unit) {
    // Only the resources change: LocalContext stays the Activity (permission dialog, menus).
    val context = LocalContext.current
    val current = LocalConfiguration.current // follows rotation, dark mode, …
    val localized = remember(context, current, language) {
        val config = Configuration(current).apply { setLocale(language.locale) }
        context.createConfigurationContext(config).resources
    }
    CompositionLocalProvider(
        LocalResources provides localized,
        LocalConfiguration provides localized.configuration,
        content = content,
    )
}

@Composable
private fun Setup(s: AutomateUiState, vm: AutomateViewModel, onStart: () -> Unit) {
    Text(
        text = stringResource(R.string.automate_intro),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (s.phase == Phase.DONE && s.scores.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.automate_done, s.wordNumber, s.scores.average().toInt()),
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.titleSmall,
        )
    }
    SettingRow(stringResource(R.string.automate_learn)) {
        LanguagePicker(
            selected = s.learn,
            onSelect = vm::setLearn
        )
    }
    SettingRow(stringResource(R.string.automate_level)) {
        OptionPicker(listOf("A1", "A2", "B1", "B2", "C1"), s.level, { it }, vm::setLevel)
    }
    SettingRow(stringResource(R.string.automate_duration)) {
        val labels = listOf(5, 10, 15, 20, 30).associateWith {
            stringResource(R.string.automate_minutes, it)
        }
        OptionPicker(labels.keys.toList(), s.minutes, { labels.getValue(it) }, vm::setMinutes)
    }
    Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null)
        Text(stringResource(R.string.automate_start))
    }
}

@Composable
private fun SettingRow(label: String, picker: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        picker()
    }

/** "value ▾" button with a menu of [options]. */
@Composable
private fun <T> OptionPicker(
    options: List<T>,
    selected: T,
    label: (T) -> String,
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

@Composable
private fun Session(s: AutomateUiState, vm: AutomateViewModel, retryMic: () -> Unit) {
    // Top, kept compact: word count and time stacked beside the controls (they share the buttons'
    // 48 dp height).
    Column(
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = stringResource(
                R.string.automate_word_of,
                s.wordNumber.coerceAtLeast(1),
                s.plannedWords
            ),
            style = MaterialTheme.typography.titleSmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(
                    R.string.automate_time,
                    clock(s.elapsedMs),
                    clock(s.totalMs - s.elapsedMs)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { if (s.paused) vm.resume() else vm.pause() }) {
                Icon(
                    imageVector = if (s.paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    contentDescription = stringResource(
                        id = if (s.paused) R.string.action_resume
                        else R.string.action_pause
                    )
                )
            }
            IconButton(onClick = vm::stop) {
                Icon(
                    imageVector = Icons.Default.Clear,
                    contentDescription = stringResource(R.string.action_stop)
                )
            }
        }
    }
    if (s.paused) Text(
        text = stringResource(R.string.automate_paused),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
    )

    // No word yet (the first one is loading): a shimmer where it will be.
    val card = s.card
    if (card != null) WordAndResults(s, card, vm, retryMic) else if (!s.paused) WordSkeleton()
    // What happens now, under the newest content (also under the previous word's results while
    // the next word loads): dots that hop while the app works, speaks or listens.
    val status = when {
        s.paused || s.english -> null // stopped: nothing is about to happen
        s.busy -> R.string.automate_status_busy // the free AI's request limit: waiting a moment
        s.phase == Phase.LISTEN && !s.micAllowed -> R.string.automate_status_typing
        else -> s.phase.status
    }
    if (status != null) Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TypingDots()
        Text(
            text = stringResource(status),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
    s.error?.let {
        Text(
            text = it.asString(),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun WordAndResults(
    s: AutomateUiState,
    card: VocabCard,
    vm: AutomateViewModel,
    retryMic: () -> Unit
) {
    // The photo; a shimmer while it is still downloading; nothing when there is none.
    val photo = s.photo
    if (photo != null) Image(
        bitmap = photo, contentDescription = card.word, contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(16.dp)),
    ) else if (s.photoLoading) PhotoShimmer()
    // Highlighted while the app says it (first time, the two repeats and the replay button).
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val speaking = tts.speakingId == AutomateViewModel.SPEAK_ID
    // The word and right of it its emoji when one fits.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (card.emoji.isNotBlank()) Text(
            text = card.emoji.trim(),
            modifier = Modifier.clearAndSetSemantics { }, // decoration: screen readers say just the word
            style = MaterialTheme.typography.displaySmall,
        )
        Text(
            text = card.word,
            modifier = Modifier
                .background(
                    color = if (speaking) MaterialTheme.colorScheme.primary else Color.Transparent,
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(horizontal = 12.dp),
            color = if (speaking) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold,
        )
    }
    // Under the word: "der Montag (Monday)", then the explanation "der erste Tag der Woche".
    val base = card.withArticle.ifBlank { card.word }
    val english =
        card.english.takeUnless { it.isBlank() || it.equals(card.word, ignoreCase = true) }
    Text(
        text = if (english == null) base else "$base ($english)",
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    // The explanation is part of the details: only with "Practise" ticked.
    if (s.showDetails && card.meaning.isNotBlank()) Text(
        text = card.meaning,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // One row: the three buttons on the left, "Show more ☑" on the right (no extra row below).
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        // "Show more": ticked, every word (until unticked) gets the user's turn, the score and the details.
        CheckBoxView(
            modifier = Modifier.weight(1f), // the rest of the row, aligned to its end
            text = stringResource(R.string.show_more),
            isChecked = s.showDetails,
            onCheckedChange = vm::showDetails,
        )

        IconButton(onClick = vm::replay, enabled = s.phase != Phase.LISTEN && !s.paused) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = stringResource(R.string.automate_replay)
            )
        }

        // ↻ The word from the top again (said twice; with "Practise" also the details), any time.
        IconButton(onClick = retryMic, enabled = !s.paused && s.phase != Phase.LOADING) {
            Icon(
                imageVector = Icons.Default.Replay,
                contentDescription = stringResource(R.string.automate_retry_mic)
            )
        }

        IconButton(onClick = vm::next, enabled = !s.paused && s.phase != Phase.LOADING) {
            Icon(
                imageVector = Icons.Default.SkipNext,
                contentDescription = stringResource(R.string.automate_next)
            )
        }
    }

    if (s.showDetails) {
        // Only while it's the user's turn; afterward there is nothing to type.
        if (s.phase == Phase.LISTEN && !s.paused) {
            val speech by vm.speechState.collectAsStateWithLifecycle()
            TypedAnswer(
                heard = s.heard,
                listening = speech.listening != null,
                onSubmit = vm::submitTyped
            )
        }
        // Only when something was said or typed (no answer: no score).
        if (s.phase != Phase.LISTEN) s.score?.let { Score(it, s.heard, card.word) }
        // Kept while the next word loads, with "Finding a new word…" under it.
        if (s.phase == Phase.RESULT || s.phase == Phase.WAIT || s.phase == Phase.LOADING) {
            Results(
                card = card,
                tts = tts,
                enableEnglishBox = (s.phase == Phase.RESULT || s.phase == Phase.WAIT) && !s.paused,
                isChecked = s.english,
                onCheckedChange = vm::setEnglish
            )
        }
        if (s.english) English(card, onNext = vm::next)
    }
}

/**
 * The answer field: what the microphone hears appears in it as it is spoken (the mic icon is red
 * while listening), and the user can also type or correct it and send it.
 */
@Composable
private fun TypedAnswer(heard: String, listening: Boolean, onSubmit: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(heard) { if (heard.isNotBlank()) text = heard }
    val submit = { onSubmit(text); text = "" }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(stringResource(R.string.automate_type_hint)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = if (listening) stringResource(R.string.status_listening) else null,
                tint = if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        trailingIcon = {
            IconButton(onClick = submit, enabled = text.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.automate_check))
            }
        },
    )
}

@Composable
private fun Score(score: Int, heard: String, expected: String) {
    if (heard.isBlank()) return
    val rating = MatchRating.of(score)
    val color = when (rating) {
        MatchRating.EXCELLENT, MatchRating.GOOD -> MaterialTheme.colorScheme.primary
        MatchRating.NEEDS_PRACTICE -> MaterialTheme.colorScheme.tertiary
        MatchRating.TRY_AGAIN -> MaterialTheme.colorScheme.error
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.automate_score, score, stringResource(rating.label)),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = color,
            )
            Text(
                text = stringResource(R.string.automate_heard, heard, expected),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(rating.feedback),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = stringResource(R.string.automate_estimate_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One part of the results: a sentence or question and its answer, with the ids they are read aloud under. */
private class ResultLine(
    @StringRes val title: Int,
    val titleId: String,
    val text: String,
    val textId: String,
    val answer: String = "",
    val answerId: String = ""
)

/**
 * Example, WH-question and Yes/No question in one card, each in the same format, divided by lines.
 * While the app reads them, the word being spoken is highlighted.
 */
@Composable
private fun Results(
    card: VocabCard,
    tts: TtsState,
    enableEnglishBox: Boolean,
    isChecked: Boolean = false,
    onCheckedChange: (Boolean) -> Unit
) {
    val lines = listOf(
        ResultLine(
            R.string.automate_example,
            AutomateViewModel.EXAMPLE_TITLE_ID,
            card.example,
            AutomateViewModel.EXAMPLE_ID
        ),
        ResultLine(
            R.string.automate_wh_question,
            AutomateViewModel.WH_TITLE_ID,
            card.whQuestion,
            AutomateViewModel.WH_ID,
            card.whAnswer,
            AutomateViewModel.WH_ANSWER_ID
        ),
        ResultLine(
            R.string.automate_yes_no,
            AutomateViewModel.YES_NO_TITLE_ID,
            card.yesNoQuestion,
            AutomateViewModel.YES_NO_ID,
            card.yesNoAnswer,
            AutomateViewModel.YES_NO_ANSWER_ID
        ),
    ).filter { it.text.isNotBlank() } // hidden when the AI left it empty
    if (lines.isEmpty()) return
    fun spoken(id: String) = if (tts.speakingId == id) tts.spokenRange else null
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            lines.forEachIndexed { i, line ->
                if (i > 0) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = highlightedText(stringResource(line.title), spoken(line.titleId)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = highlightedText(line.text, spoken(line.textId)),
                        style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    )
                    if (line.answer.isNotBlank()) Row {
                        Text(text = "→ ", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = highlightedText(line.answer, spoken(line.answerId)),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }

            // With the results and in the 2 s before the next word: tick to stop and read it all in English.
            if (enableEnglishBox) {
                CheckBoxView(
                    text = stringResource(R.string.automate_show_english),
                    isChecked = isChecked,
                    onCheckedChange = onCheckedChange
                )
            }
        }
    }
}

// With the results and in the 2 s before the next word: tick to stop and read it all in English.
@Composable
fun CheckBoxView(
    modifier: Modifier = Modifier,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    text: String? = null,
    isChecked: Boolean = false,
    onCheckedChange: (Boolean) -> Unit = {}
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = verticalAlignment,
        horizontalArrangement = horizontalArrangement
    ) {
        Checkbox(
            checked = isChecked,
            onCheckedChange = onCheckedChange
        )
        if (!text.isNullOrEmpty()) {
            Text(
                text = text,
                modifier = Modifier
                    .wrapContentWidth()
            )
        }
    }
}

/**
 * The word, the example and both questions in English, only to read (no microphone, no voice),
 * ending with "Next word": the session waits for it.
 * English word, example and questions with answers.
 * Read-only content (no microphone or voice).
 * The session waits for the user to press "Next word".
 */
/**
 * The word, the example and both questions in English, only to read (no microphone, no voice),
 * ending with "Next word": the session waits for it.
 */
@Composable
private fun English(card: VocabCard, onNext: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.automate_english_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "${card.word} — ${card.meaningEnglish.ifBlank { card.meaning }}",
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
            )
            // Same format as the results above: the question, then "→ answer" on the next line.
            listOf(
                Triple(R.string.automate_example, card.exampleEnglish, ""),
                Triple(R.string.automate_wh_question, card.whEnglish, card.whAnswerEnglish),
                Triple(R.string.automate_yes_no, card.yesNoEnglish, card.yesNoAnswerEnglish),
            ).filter { it.second.isNotBlank() }.forEach { [title, text, answer] ->
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    if (answer.isNotBlank()) Row {
                        Text(text = "→ ", style = MaterialTheme.typography.bodyLarge)
                        Text(text = answer, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(onClick = onNext, modifier = Modifier.wrapContentWidth()) {
                    Text(text = stringResource(R.string.automate_next))
                }
            }
        }
    }
}

/** A photo-sized placeholder with a light band sweeping across, while the photo downloads. */
@Composable
private fun PhotoShimmer() {
    val sweep by rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = -1f, targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "sweep",
    )
    val base = MaterialTheme.colorScheme.surfaceVariant
    val shine = MaterialTheme.colorScheme.surface
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(16.dp))
            .drawBehind {
                val x = size.width * sweep
                drawRect(
                    Brush.linearGradient(
                        listOf(base, shine, base),
                        Offset(x - size.width / 2, 0f),
                        Offset(x + size.width / 2, size.height)
                    )
                )
            }
    )
}

/** Placeholder of the word card: photo, word, meaning and example lines. */
@Composable
private fun WordSkeleton() {
    val brush = rememberShimmerBrush()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)).background(brush))
        listOf(0.5f to 28.dp, 0.9f to 16.dp, 0.75f to 16.dp, 0.85f to 16.dp).forEach { [width, height] ->
            Box(Modifier.fillMaxWidth(width).height(height).clip(RoundedCornerShape(6.dp)).background(brush))
        }
    }
}

/** 125 000 ms → "02:05". */
private fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}
