package com.learn.deutsch.features.conversation.quiz

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.presentation.automate.AutomateRoute
import com.learn.deutsch.presentation.automate.AutomateViewModel
import com.learn.deutsch.ui.theme.LernDeutschTheme
import com.learn.deutsch.utils.components.AppTextField
import com.learn.deutsch.utils.components.rememberMicPermissionGate

/**
 * "Quiz" tab: Quiz (10 rounds of language quizzes) or Automate (words and questions run by
 * themselves). [automate] is hoisted so Home's "Automate" opens it.
 */
@Composable
fun QuizScreen(
    automate: Boolean,
    onAutomate: (Boolean) -> Unit,
    quizVm: QuizViewModel,
    automateVm: AutomateViewModel,
) {
    Column(Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 16.dp)
        ) {
            listOf(R.string.conversation_tab_quiz, R.string.automate_tab).forEachIndexed { i, label ->
                val selected = automate == (i == 1)
                SegmentedButton(
                    selected = selected,
                    onClick = {
                        // Both share the microphone and speaker: the hidden one must not keep using them.
                        if (!selected) {
                            quizVm.stopVoice()
                            automateVm.pause()
                        }
                        onAutomate(i == 1)
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, 2),
                ) { Text(stringResource(label), maxLines = 1) }
            }
        }
        if (automate) AutomateRoute(automateVm) else QuizRoute(quizVm)
    }
}

@Composable
private fun QuizRoute(vm: QuizViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val speech by vm.speechState.collectAsStateWithLifecycle()
    val withMic = rememberMicPermissionGate()
    val context = LocalContext.current
    // Say it: the microphone opens by itself for each new round, once the permission is given
    // (until then the mic button asks for it).
    LaunchedEffect(state.round) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (state.round.type == QuizType.SAY && state.correct == null && speech.listening == null && granted) vm.toggleMic()
    }
    QuizRoundsScreen(
        state = state,
        listening = speech.listening != null,
        onMode = vm::setMode,
        onAnswer = vm::answer,
        onNext = vm::next,
        onRestart = vm::restart,
        onSpeak = { vm.speak(it) },
        onMic = { withMic { vm.toggleMic() } },
        onHeard = vm::setHeard,
    )
}

/** Language quizzes, 10 rounds per session. Random mix picks a different quiz type each round. */
@Composable
fun QuizRoundsScreen(
    state: QuizUiState,
    listening: Boolean,
    onMode: (QuizType?) -> Unit,
    onAnswer: (Boolean) -> Unit,
    onNext: () -> Unit,
    onRestart: () -> Unit,
    onSpeak: (String) -> Unit,
    onMic: () -> Unit,
    onHeard: (String) -> Unit,
) {
    val scroll = rememberScrollState()
    Column(
        Modifier
            .fillMaxSize()
            // Not on the results: a scrolling column has no height to center them in.
            .then(if (state.finished) Modifier else Modifier.verticalScroll(scroll))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                state.mode == null,
                onClick = { onMode(null) },
                label = { Text(stringResource(R.string.quiz_random)) })
            QuizType.entries.forEach { t ->
                FilterChip(
                    state.mode == t,
                    onClick = { onMode(t) },
                    label = { Text(stringResource(t.labelRes)) })
            }
        }
        if (state.finished) {
            Results(state, onRestart, Modifier.weight(1f))
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.quiz_progress, state.roundNo, ROUNDS_PER_QUIZ, state.score),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            if (state.streak > 1) Text(
                stringResource(R.string.quiz_streak, state.streak),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            stringResource(state.round.type.labelRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        val answered = state.correct != null
        when (val r = state.round) {
            is Round.Choice -> ChoiceRound(r, state.pictures, answered, onAnswer, onSpeak)
            is Round.Say -> SayRound(
                r,
                state.pictures,
                state.heard,
                answered,
                listening,
                onAnswer,
                onMic,
                onHeard,
                onSpeak,
            )

            is Round.Match -> MatchRound(r, answered, onAnswer)
            is Round.Sentence -> SentenceRound(r, answered, onAnswer)
        }
        state.correct?.let { correct ->
            Text(
                // Right or wrong, show the full solution: with its article and meaning.
                text = stringResource(if (correct) R.string.quiz_correct else R.string.quiz_wrong, state.round.reveal),
                style = MaterialTheme.typography.titleMedium,
                color = if (correct) Right else Wrong,
                modifier = Modifier.testTag("quiz_feedback"),
            )
            Button(
                onClick = onNext,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quiz_next"),
                shape = MaterialTheme.shapes.small
            ) {
                Text(stringResource(if (state.roundNo >= ROUNDS_PER_QUIZ) R.string.quiz_results else R.string.quiz_next))
            }
        }
    }
}

// Fixed green/red (white text) so right/wrong reads the same in light and dark theme.
private val Right = Color(0xFF2E7D32)
private val Wrong = Color(0xFFC62828)

@Composable
private fun Hint(text: Int) =
    Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant)

/** The word's photo (a URL in [pictures]) or emoji; nothing when it has neither. */
@Composable
private fun Picture(value: String, pictures: Map<String, ImageBitmap>) {
    val photo = pictures[value]
    when {
        photo != null -> Image(
            photo, null,
            Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(MaterialTheme.shapes.medium),
            contentScale = ContentScale.Fit,
        )

        value.isNotBlank() && !value.startsWith("http") ->
            Text(value, Modifier.fillMaxWidth(), fontSize = 72.sp, textAlign = TextAlign.Center)
    }
}

/** Der/Die/Das, Picture and Listen: tap one option; the right one turns green, a wrong pick red. */
@Composable
private fun ChoiceRound(
    r: Round.Choice,
    pictures: Map<String, ImageBitmap>,
    answered: Boolean,
    onAnswer: (Boolean) -> Unit,
    onSpeak: (String) -> Unit,
) {
    var picked by remember(r) { mutableStateOf<String?>(null) }
    Hint(
        when (r.type) {
            QuizType.ARTICLE -> R.string.quiz_article_hint
            QuizType.LISTEN -> R.string.quiz_listen_hint
            QuizType.READ -> R.string.quiz_read_hint
            else -> R.string.quiz_picture_hint
        }
    )
    if (r.spoken != null) ListenButton { onSpeak(r.spoken) } else Picture(r.emoji, pictures)
    if (r.prompt.isNotBlank()) {
        Text(
            r.prompt,
            Modifier.fillMaxWidth(),
            // Read: a whole sentence.
            style = if (r.type == QuizType.READ) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
    }
    r.options.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { option ->
                val colors = MaterialTheme.colorScheme
                val container = when {
                    answered && option == r.answer -> Right
                    answered && option == picked -> Wrong
                    else -> Color.Transparent
                }
                OutlinedButton(
                    onClick = {
                        picked = option
                        onAnswer(option == r.answer)
                    },
                    enabled = !answered,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quiz_option"),
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = container,
                        disabledContainerColor = container,
                        disabledContentColor = if (container == Color.Transparent) colors.onSurfaceVariant else Color.White,
                    ),
                ) { Text(option) }
            }
        }
    }
}

@Composable
private fun ListenButton(onClick: () -> Unit) = FilledTonalButton(
    onClick = onClick,
    modifier = Modifier
        .fillMaxWidth()
        .testTag("quiz_play")
) {
    Icon(Icons.AutoMirrored.Filled.VolumeUp, null)
    Text(stringResource(R.string.action_listen), Modifier.padding(start = 8.dp))
}

/**
 * Say it: picture + English; type the German word or say it with the microphone, then Check.
 * Write: hear the word (+ English), type it; no microphone.
 */
@Composable
private fun SayRound(
    r: Round.Say,
    pictures: Map<String, ImageBitmap>,
    heard: String,
    answered: Boolean,
    listening: Boolean,
    onAnswer: (Boolean) -> Unit,
    onMic: () -> Unit,
    onHeard: (String) -> Unit,
    onSpeak: (String) -> Unit,
) {
    val write = r.type == QuizType.WRITE
    Hint(if (write) R.string.quiz_write_hint else R.string.quiz_say_hint)
    if (write) ListenButton { onSpeak(r.noun.full) } else Picture(r.noun.urlOrEmoji, pictures)
    Text(
        r.noun.english,
        Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center
    )
    if (write) AppTextField(
        value = heard,
        onValueChange = onHeard,
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quiz_say_input"),
        placeholder = { Text(stringResource(R.string.quiz_say_placeholder)) },
    ) else {
        // Sprechen: voice only. The mic opens by itself (QuizRoute); tap it to try again.
        Text(
            heard.ifBlank { "…" },
            Modifier
                .fillMaxWidth()
                .testTag("quiz_heard"),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            color = if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            FilledIconButton(
                onClick = onMic,
                enabled = !answered,
                modifier = Modifier
                    .size(64.dp)
                    .testTag("quiz_mic"),
                colors = if (listening) IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                ) else IconButtonDefaults.filledIconButtonColors(),
            ) {
                if (listening) Icon(Icons.Default.Stop, stringResource(R.string.cd_stop_listening), Modifier.size(32.dp))
                else Icon(Icons.Default.Mic, stringResource(R.string.cd_mic, stringResource(R.string.lang_german)), Modifier.size(32.dp))
            }
        }
    }
    Button(
        onClick = { onAnswer(isSaidCorrectly(heard, r.noun)) },
        enabled = !answered && heard.isNotBlank(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quiz_check"),
        shape = MaterialTheme.shapes.small,
    ) { Text(stringResource(R.string.quiz_check)) }
}

/** Word Match: tap a German word, then its meaning. Done when all pairs match; perfect = no mistakes. */
@Composable
private fun MatchRound(r: Round.Match, answered: Boolean, onAnswer: (Boolean) -> Unit) {
    var selected by remember(r) { mutableStateOf<Noun?>(null) }
    val matched = remember(r) { mutableStateListOf<Noun>() }
    var mistakes by remember(r) { mutableIntStateOf(0) }
    var wrong by remember(r) { mutableStateOf<String?>(null) } // last wrong meaning, red until the next tap
    val colors = MaterialTheme.colorScheme
    Hint(R.string.quiz_match_hint)
    r.pairs.zip(r.english).forEach { [noun, english] ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val germanDone = noun in matched
            val german = when {
                germanDone -> Right
                selected == noun -> colors.secondary
                else -> Color.Transparent
            }
            MatchButton(noun.word, german, enabled = !answered && !germanDone) {
                selected = noun
                wrong = null
            }
            val englishDone = matched.any { it.english == english }
            val meaning = when {
                englishDone -> Right
                wrong == english -> Wrong
                else -> Color.Transparent
            }
            MatchButton(english, meaning, enabled = !answered && !englishDone && selected != null) {
                val pick = selected ?: return@MatchButton
                if (pick.english == english) matched += pick else {
                    mistakes++; wrong = english
                }
                selected = null
                if (matched.size == r.pairs.size) onAnswer(mistakes == 0)
            }
        }
    }
}

@Composable
private fun RowScope.MatchButton(
    text: String,
    container: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val content = when (container) {
        Color.Transparent -> colors.onSurface
        colors.secondary -> colors.onSecondary
        else -> Color.White
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .weight(1f)
            .testTag("quiz_match"),
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container,
            disabledContentColor = if (container == Color.Transparent) colors.onSurfaceVariant else content,
        ),
    ) { Text(text) }
}

/** Sentence Builder: tap words to append them; tap a placed word to take it back. */
@Composable
private fun SentenceRound(r: Round.Sentence, answered: Boolean, onAnswer: (Boolean) -> Unit) {
    val placed = remember(r) { mutableStateListOf<Int>() } // indexes into r.words (words can repeat)
    // After answering, the built sentence turns green (right) or red (wrong).
    val result = if (placed.joinToString(" ") { r.words[it] } == r.german) Right else Wrong
    Hint(R.string.quiz_sentence_hint)
    Text(r.english, style = MaterialTheme.typography.titleMedium)
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        FlowRow(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            placed.toList().forEach { i ->
                Button(
                    onClick = { placed -= i },
                    enabled = !answered,
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        disabledContainerColor = result,
                        disabledContentColor = Color.White
                    ),
                ) { Text(text = r.words[i]) }
            }
            if (placed.isEmpty()) Text(text = "…", Modifier.padding(12.dp))
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        r.words.indices.filter { it !in placed }.forEach { i ->
            OutlinedButton(
                onClick = {
                    placed += i
                    if (placed.size == r.words.size) onAnswer(placed.joinToString(" ") { r.words[it] } == r.german)
                },
                enabled = !answered,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.testTag("quiz_word"),
            ) { Text(text = r.words[i]) }
        }
    }
}

@Composable
private fun Results(state: QuizUiState, onRestart: () -> Unit, modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = "🎉", fontSize = 64.sp)
            Text(
                text = stringResource(R.string.quiz_done, state.score, ROUNDS_PER_QUIZ),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(text = stringResource(R.string.quiz_best_streak, state.bestStreak))
            Button(
                onClick = onRestart,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.testTag("quiz_again")
            ) {
                Text(text = stringResource(R.string.quiz_play_again))
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun QuizRoundsScreenPreview() = LernDeutschTheme {
    Surface {
        QuizRoundsScreen(
            state = QuizUiState(
                round = Round.Choice(
                    QuizType.ARTICLE,
                    "Apfel",
                    "🍎",
                    null,
                    listOf("der", "die", "das"),
                    "der"
                ), streak = 3
            ),
            listening = false,
            onMode = {},
            onAnswer = {},
            onNext = {},
            onRestart = {},
            onSpeak = {},
            onMic = {},
            onHeard = {},
        )
    }
}
