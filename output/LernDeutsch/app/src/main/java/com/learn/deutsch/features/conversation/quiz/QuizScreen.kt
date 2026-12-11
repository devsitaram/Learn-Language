package com.learn.deutsch.features.conversation.quiz

import androidx.compose.foundation.Image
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.ui.theme.LernDeutschTheme
import com.learn.deutsch.utils.components.AppTextField
import com.learn.deutsch.utils.components.rememberMicPermissionGate

@Composable
fun QuizRoute(vm: QuizViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val speech by vm.speechState.collectAsStateWithLifecycle()
    val withMic = rememberMicPermissionGate()
    QuizScreen(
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

/** Mini language games, 10 rounds per session. Random mix picks a different game each round. */
@Composable
fun QuizScreen(
    state: QuizUiState,
    listening: Boolean,
    onMode: (GameType?) -> Unit,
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
                label = { Text(stringResource(R.string.game_random)) })
            GameType.entries.forEach { t ->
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
                stringResource(R.string.game_progress, state.roundNo, ROUNDS_PER_GAME, state.score),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            if (state.streak > 1) Text(
                stringResource(R.string.game_streak, state.streak),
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
                onHeard
            )

            is Round.Match -> MatchRound(r, answered, onAnswer)
            is Round.Sentence -> SentenceRound(r, answered, onAnswer)
        }
        state.correct?.let { correct ->
            Text(
                if (correct) stringResource(R.string.game_correct) else stringResource(
                    R.string.game_wrong,
                    state.round.answer
                ),
                style = MaterialTheme.typography.titleMedium,
                color = if (correct) Right else Wrong,
                modifier = Modifier.testTag("game_feedback"),
            )
            Button(
                onClick = onNext,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("game_next"),
                shape = MaterialTheme.shapes.small
            ) {
                Text(stringResource(if (state.roundNo >= ROUNDS_PER_GAME) R.string.game_results else R.string.game_next))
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
            GameType.ARTICLE -> R.string.game_article_hint
            GameType.LISTEN -> R.string.game_listen_hint
            else -> R.string.game_picture_hint
        }
    )
    if (r.spoken != null) {
        FilledTonalButton(
            onClick = { onSpeak(r.spoken) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("game_play")
        ) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, null)
            Text(stringResource(R.string.action_listen), Modifier.padding(start = 8.dp))
        }
    } else {
        Picture(r.emoji, pictures)
    }
    if (r.prompt.isNotBlank()) {
        Text(
            r.prompt,
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.headlineMedium,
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
                        .testTag("game_option"),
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

/** Say it: picture + English; type the German word or say it with the microphone, then Check. */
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
) {
    Hint(R.string.game_say_hint)
    Picture(r.noun.urlOrEmoji, pictures)
    Text(
        r.noun.english,
        Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center
    )
    AppTextField(
        value = heard,
        onValueChange = onHeard,
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("game_say_input"),
        placeholder = { Text(stringResource(R.string.game_say_placeholder)) },
        trailingIcon = {
            IconButton(onClick = onMic, enabled = !answered) {
                if (listening) Icon(
                    Icons.Default.Stop,
                    stringResource(R.string.cd_stop_listening),
                    tint = MaterialTheme.colorScheme.error
                )
                else Icon(
                    Icons.Default.Mic,
                    stringResource(R.string.cd_mic, stringResource(R.string.lang_german))
                )
            }
        },
    )
    Button(
        onClick = { onAnswer(isSaidCorrectly(heard, r.noun)) },
        enabled = !answered && heard.isNotBlank(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("game_check"),
        shape = MaterialTheme.shapes.small,
    ) { Text(stringResource(R.string.game_check)) }
}

/** Word Match: tap a German word, then its meaning. Done when all pairs match; perfect = no mistakes. */
@Composable
private fun MatchRound(r: Round.Match, answered: Boolean, onAnswer: (Boolean) -> Unit) {
    var selected by remember(r) { mutableStateOf<Noun?>(null) }
    val matched = remember(r) { mutableStateListOf<Noun>() }
    var mistakes by remember(r) { mutableIntStateOf(0) }
    var wrong by remember(r) { mutableStateOf<String?>(null) } // last wrong meaning, red until the next tap
    val colors = MaterialTheme.colorScheme
    Hint(R.string.game_match_hint)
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
            .testTag("game_match"),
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
    Hint(R.string.game_sentence_hint)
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
                modifier = Modifier.testTag("game_word"),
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
                text = stringResource(R.string.game_done, state.score, ROUNDS_PER_GAME),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(text = stringResource(R.string.game_best_streak, state.bestStreak))
            Button(
                onClick = onRestart,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.testTag("game_again")
            ) {
                Text(text = stringResource(R.string.game_play_again))
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun QuizScreenPreview() = LernDeutschTheme {
    Surface {
        QuizScreen(
            state = QuizUiState(
                round = Round.Choice(
                    GameType.ARTICLE,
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
