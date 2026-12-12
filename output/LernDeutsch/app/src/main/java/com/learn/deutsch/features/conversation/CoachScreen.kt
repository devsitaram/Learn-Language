package com.learn.deutsch.features.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.ui.theme.LernDeutschTheme
import com.learn.deutsch.utils.components.LanguagePicker
import com.learn.deutsch.utils.components.MessageBanner
import com.learn.deutsch.utils.components.OptionPicker
import com.learn.deutsch.utils.components.rememberMicPermissionGate
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.noRippleClickable

@Composable
fun CoachRoute(vm: CoachViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val speech by vm.speechState.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val withMic = rememberMicPermissionGate()
    // The hands-free conversation ends when this screen goes away (other tab, back) or the app
    // goes to the background; only these and the mic button stop it.
    DisposableEffect(vm) { onDispose { vm.endVoiceSession() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.endVoiceSession() }
    CoachScreen(
        state = state,
        isListening = state.listening && speech.listening != null,
        speaking = tts.speakingId != null,
        message = speech.error ?: tts.notice,
        onLanguage = vm::setPracticeLanguage,
        onLevel = vm::setLevel,
        onMode = vm::setMode,
        onSuggestion = vm::speakSuggestion,
        onMic = { if (state.voiceSession) vm.endVoiceSession() else withMic { vm.toggleVoiceSession() } },
        onSpeak = vm::speak,
        onClear = vm::clear,
        onDismissMessage = vm::dismissMessages,
    )
}

/**
 * Speaking Coach: speak only (no typing), hands-free like a voice chat. One tap on the mic starts
 * the conversation: it listens, answers aloud and listens again until the mic is tapped again.
 * Each turn gets a reply plus corrections, a more natural sentence, pronunciation tips and
 * fluency / pronunciation scores; the session average is on top.
 */
@Composable
fun CoachScreen(
    state: AiConversationUiState,
    isListening: Boolean,
    speaking: Boolean,
    message: UiText?,
    onLanguage: (Language) -> Unit,
    onLevel: (String) -> Unit,
    onMode: (CoachMode) -> Unit,
    onSuggestion: (String) -> Unit,
    onMic: () -> Unit,
    onSpeak: (AiChatMessage) -> Unit,
    onClear: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    val listState = rememberLazyListState()
    // Follow the newest bubble: an answer filling in, or the words being spoken right now.
    val live = isListening && state.partial.isNotBlank()
    LaunchedEffect(state.messages.lastOrNull(), live, state.partial) {
        val last = listState.layoutInfo.totalItemsCount - 1
        if (last >= 0) listState.animateScrollToItem(last, Int.MAX_VALUE)
    }
    val language = stringResource(state.practiceLanguage.nameRes)
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The settings and scores fold away while talking, to leave room for the chat; tap to toggle.
        var showTop by rememberSaveable(state.voiceSession) { mutableStateOf(!state.voiceSession) }
        val toggle = stringResource(R.string.coach_toggle_settings)
        if (!showTop) Row(
            modifier = Modifier
                .fillMaxWidth()
                .noRippleClickable { showTop = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$language · ${state.level} · ${stringResource(state.mode.label)}",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(Icons.Default.ExpandMore, contentDescription = toggle)
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.ai_chat_practice_label), fontWeight = FontWeight.Medium)
            LanguagePicker(
                Modifier.padding(start = 8.dp),
                selected = state.practiceLanguage,
                onSelect = onLanguage
            )
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onClear, enabled = state.messages.isNotEmpty()) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null)
                    Text(stringResource(R.string.action_clear))
                }
                IconButton(onClick = { showTop = false }) {
                    Icon(
                        Icons.Default.ExpandLess,
                        contentDescription = toggle
                    )
                }
            }
        }
        if (showTop) {
            // The level and what to practise; the AI adapts its questions, words and explanations.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OptionPicker(COACH_LEVELS, state.level, { it }, onLevel)
                OptionPicker(CoachMode.entries, state.mode, { stringResource(it.label) }, onMode)
            }
            SessionScores(state.messages)
        }
        MessageBanner(message, onDismissMessage)
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.messages.isEmpty()) item {
                Text(
                    text = stringResource(R.string.coach_intro, language),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.messages, key = { it.id }) { m ->
                AiChatBubble(
                    message = m,
                    onSpeak = { onSpeak(m) })
            }
            // Replies the user could give to the latest question: tap to hear, then say it.
            val suggestions =
                state.messages.lastOrNull()?.takeIf { !it.fromUser }?.suggestions.orEmpty()
            if (suggestions.isNotEmpty()) {
                // Without the 48 dp minimum touch area each chip sits in, the list stays compact.
                item(key = "suggestions") {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.coach_suggestions),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            suggestions.forEach { s ->
                                SuggestionChip(
                                    onClick = { onSuggestion(s) },
                                    label = {
                                        Text(
                                            text = s,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    modifier = Modifier
                                )
                            }
                        }
                    }
                }
            }
            // What the user is saying, shown at once as their bubble and filled in word by word;
            // it becomes the real message when they stop talking.
            if (live) item(key = "live") {
                AiChatBubble(
                    message = AiChatMessage(
                        id = LIVE_ID,
                        fromUser = true,
                        text = state.partial,
                        language = state.micLanguage
                    ),
                    onSpeak = {},
                )
            }
        }
        // Running conversation: ■ stops it at any moment (listening, thinking or answering).
        val active = state.voiceSession
        FilledIconButton(
            onClick = onMic,
            modifier = Modifier
                .size(60.dp)
                .align(Alignment.CenterHorizontally)
                .testTag("coach_mic"),
            shape = CircleShape,
            colors = if (active) IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.error,
            ) else IconButtonDefaults.filledIconButtonColors(),
        ) {
            Icon(
                imageVector = if (active) Icons.Default.Stop else Icons.Default.Mic,
                contentDescription = stringResource(if (active) R.string.coach_stop else R.string.coach_speak),
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = when {
                // The mic listens all the time; say what the AI is doing meanwhile.
                active && state.sending -> stringResource(R.string.coach_thinking)
                active && speaking -> stringResource(R.string.coach_answering)
                active -> stringResource(R.string.status_listening)
                else -> stringResource(R.string.coach_hint, language)
            },
            modifier = Modifier.align(Alignment.CenterHorizontally),
            style = MaterialTheme.typography.labelSmall,
            color = if (active && isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Id of the live "being spoken" bubble; real messages count up from 0, suggestions are negative too but never shown as bubbles. */
private const val LIVE_ID = Long.MIN_VALUE

/** Average fluency and pronunciation over the scored turns of this session; hidden before the first. */
@Composable
private fun SessionScores(messages: List<AiChatMessage>) {
    val fluency = messages.mapNotNull { it.fluency }
    val pronunciation = messages.mapNotNull { it.pronunciationScore }
    if (fluency.isEmpty() && pronunciation.isEmpty()) return
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.coach_session),
                style = MaterialTheme.typography.labelLarge
            )
            if (fluency.isNotEmpty()) ScoreBadge(
                stringResource(R.string.coach_fluency),
                fluency.average().toInt()
            )
            if (pronunciation.isNotEmpty()) ScoreBadge(
                stringResource(R.string.coach_pronunciation),
                pronunciation.average().toInt()
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun CoachScreenPreview() = LernDeutschTheme {
    Surface {
        CoachScreen(
            state = AiConversationUiState(
                messages = listOf(
                    AiChatMessage(
                        0,
                        fromUser = true,
                        text = "Ich gehe zu Arbeit morgen.",
                        language = Language.GERMAN
                    ),
                    AiChatMessage(
                        1,
                        fromUser = false,
                        text = "Super! Wann fängst du an?",
                        language = Language.GERMAN,
                        translation = "Great! When do you start?",
                        correction = "Use 'zur Arbeit' (zu + der).",
                        better = "Ich gehe morgen zur Arbeit.",
                        pronunciationTips = listOf("Arbeit: say AR-bite"),
                        fluency = 72,
                        pronunciationScore = 85,
                        suggestions = listOf("Ich fange um acht Uhr an.", "Um neun, glaube ich."),
                    ),
                ),
            ),
            isListening = false,
            speaking = false,
            message = null,
            onLanguage = {},
            onLevel = {},
            onMode = {},
            onSuggestion = {},
            onMic = {},
            onSpeak = {},
            onClear = {},
            onDismissMessage = {},
        )
    }
}
