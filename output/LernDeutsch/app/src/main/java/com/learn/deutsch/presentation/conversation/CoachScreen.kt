package com.learn.deutsch.presentation.conversation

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
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.presentation.components.LanguagePicker
import com.learn.deutsch.presentation.components.MessageBanner
import com.learn.deutsch.presentation.components.rememberMicPermissionGate
import com.learn.deutsch.ui.theme.LernDeutschTheme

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
    onMic: () -> Unit,
    onSpeak: (AiChatMessage) -> Unit,
    onClear: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.messages.lastOrNull()) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex, Int.MAX_VALUE)
    }
    val language = stringResource(state.practiceLanguage.nameRes)
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.ai_chat_practice_label), fontWeight = FontWeight.Medium)
            LanguagePicker(Modifier.padding(start = 8.dp), selected = state.practiceLanguage, onSelect = onLanguage)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onClear, enabled = state.messages.isNotEmpty()) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null)
                    Text(stringResource(R.string.action_clear))
                }
            }
        }
        SessionScores(state.messages)
        MessageBanner(message, onDismissMessage)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.messages.isEmpty()) item {
                Text(
                    stringResource(R.string.coach_intro, language),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.messages, key = { it.id }) { m -> AiChatBubble(m, onSpeak = { onSpeak(m) }) }
        }
        if (isListening && state.partial.isNotBlank()) {
            Text(state.partial, color = MaterialTheme.colorScheme.error)
        }
        // Running conversation: ■ stops it at any moment (listening, thinking or answering).
        val active = state.voiceSession
        FilledIconButton(
            onClick = onMic,
            modifier = Modifier.size(72.dp).align(Alignment.CenterHorizontally).testTag("coach_mic"),
            shape = CircleShape,
            colors = if (active) IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.error,
            ) else IconButtonDefaults.filledIconButtonColors(),
        ) {
            Icon(
                if (active) Icons.Default.Stop else Icons.Default.Mic,
                contentDescription = stringResource(if (active) R.string.coach_stop else R.string.coach_speak),
                Modifier.size(36.dp),
            )
        }
        Text(
            when {
                active && isListening -> stringResource(R.string.status_listening)
                active && state.sending -> stringResource(R.string.coach_thinking)
                active && speaking -> stringResource(R.string.coach_answering)
                active -> stringResource(R.string.status_listening)
                else -> stringResource(R.string.coach_hint, language)
            },
            Modifier.align(Alignment.CenterHorizontally),
            style = MaterialTheme.typography.labelLarge,
            color = if (active && isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Average fluency and pronunciation over the scored turns of this session; hidden before the first. */
@Composable
private fun SessionScores(messages: List<AiChatMessage>) {
    val fluency = messages.mapNotNull { it.fluency }
    val pronunciation = messages.mapNotNull { it.pronunciationScore }
    if (fluency.isEmpty() && pronunciation.isEmpty()) return
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.coach_session), style = MaterialTheme.typography.labelLarge)
            if (fluency.isNotEmpty()) ScoreBadge(stringResource(R.string.coach_fluency), fluency.average().toInt())
            if (pronunciation.isNotEmpty()) ScoreBadge(stringResource(R.string.coach_pronunciation), pronunciation.average().toInt())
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
                    AiChatMessage(0, fromUser = true, text = "Ich gehe zu Arbeit morgen.", language = Language.GERMAN),
                    AiChatMessage(
                        1, fromUser = false, text = "Super! Wann fängst du an?", language = Language.GERMAN,
                        translation = "Great! When do you start?",
                        correction = "Use 'zur Arbeit' (zu + der).",
                        better = "Ich gehe morgen zur Arbeit.",
                        pronunciationTips = listOf("Arbeit: say AR-bite"),
                        fluency = 72, pronunciationScore = 85,
                    ),
                ),
            ),
            isListening = false,
            speaking = false,
            message = null,
            onLanguage = {}, onMic = {}, onSpeak = {}, onClear = {}, onDismissMessage = {},
        )
    }
}
