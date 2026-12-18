package com.learn.deutsch.features.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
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
import com.learn.deutsch.presentation.automate.CheckBoxView
import com.learn.deutsch.ui.theme.LernDeutschTheme
import com.learn.deutsch.utils.components.AppSnackbarMessage
import com.learn.deutsch.utils.components.AppTextField
import com.learn.deutsch.utils.components.LanguagePicker
import com.learn.deutsch.utils.components.LocalAppSnackbar
import com.learn.deutsch.utils.components.LocalLanguages
import com.learn.deutsch.utils.components.LocalOpenSettings
import com.learn.deutsch.utils.components.MessageActionButton
import com.learn.deutsch.utils.components.MessageBanner
import com.learn.deutsch.utils.components.MicLanguageChip
import com.learn.deutsch.utils.components.OptionPicker
import com.learn.deutsch.utils.components.SnackbarTone
import com.learn.deutsch.utils.components.SpeakIcon
import com.learn.deutsch.utils.components.TypingDots
import com.learn.deutsch.utils.components.clearTextIcon
import com.learn.deutsch.utils.components.rememberMicPermissionGate
import com.learn.deutsch.utils.components.settingsTarget
import com.learn.deutsch.utils.components.spokenText
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.Suggestions
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.asString

@Composable
fun AiConversationRoute(vm: AiConversationViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val speech by vm.speechState.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val withMic = rememberMicPermissionGate()
    val isListening = state.listening && speech.listening != null
    // The Coach's hands-free conversation ends when this screen goes away (other tab, back) or the
    // app goes to the background; only these and the mic button stop it.
    DisposableEffect(vm) { onDispose { vm.endVoiceSession() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.endVoiceSession() }

    AiConversationScreen(
        state = state,
        isListening = isListening,
        speaking = tts.speakingId != null,
        message = speech.error ?: tts.notice,
        onPracticeLanguage = vm::setPracticeLanguage,
        onMicLanguage = vm::setMicLanguage,
        onAutoSpeak = vm::setAutoSpeak,
        onCoach = vm::setCoach,
        onLevel = vm::setLevel,
        onMode = vm::setMode,
        onSuggestion = vm::speakSuggestion,
        onMic = {
            when {
                state.voiceSession -> vm.endVoiceSession()
                state.coach -> withMic { vm.toggleVoiceSession() } // hands-free until tapped again
                else -> withMic { vm.toggleListening() } // one sentence
            }
        },
        onSend = vm::send,
        onSpeak = vm::speak,
        onClear = vm::clear,
        onDismissMessage = vm::dismissMessages,
    )
}

@Composable
fun AiConversationScreen(
    state: AiConversationUiState,
    isListening: Boolean,
    speaking: Boolean,
    message: UiText?,
    onPracticeLanguage: (Language) -> Unit,
    onMicLanguage: (Language) -> Unit,
    onAutoSpeak: (Boolean) -> Unit,
    onCoach: (Boolean) -> Unit,
    onLevel: (String) -> Unit,
    onMode: (CoachMode) -> Unit,
    onSuggestion: (String) -> Unit,
    onMic: () -> Unit,
    onSend: (String) -> Unit,
    onSpeak: (AiChatMessage) -> Unit,
    onClear: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val starters = Suggestions.pick(Suggestions.chat, state.practiceLanguage, state.micLanguage)

    // Re-run when the AI reply fills in (same size, new content); the huge offset clamps to the bottom.
    LaunchedEffect(state.messages.lastOrNull()) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(
            state.messages.lastIndex,
            Int.MAX_VALUE
        )
    }
    val latestError = state.messages.lastOrNull { it.error != null }
    val snackbar = LocalAppSnackbar.current
    val openSettings = LocalOpenSettings.current
    val latestErrorText = latestError?.error?.asString()
    // "Download offline AI" when the error is that the offline AI isn't downloaded yet.
    val target = latestError?.error.settingsTarget()
    val actionLabel = target?.let { stringResource(it.label) }
    if (snackbar != null && latestError != null && latestErrorText != null) {
        LaunchedEffect(latestError.id, latestError.error) {
            snackbar.show(
                AppSnackbarMessage(
                    text = latestErrorText,
                    tone = SnackbarTone.ERROR,
                    actionLabel = actionLabel,
                    duration = if (target != null) SnackbarDuration.Long else SnackbarDuration.Short,
                    onAction = target?.let { { openSettings(it) } },
                )
            )
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column {
                Row(
                    modifier = Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(R.string.ai_chat_practice_label),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        LanguagePicker(
                            selected = state.practiceLanguage,
                            onSelect = onPracticeLanguage,
                        )
                    }

                    TextButton(onClick = onClear, enabled = state.messages.isNotEmpty()) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null)
                        Text(stringResource(R.string.action_clear))
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // CheckBoxView fills its width: weight / intrinsic width keep both on one row.
                    CheckBoxView(
                        modifier = Modifier.weight(1f),
                        text = stringResource(R.string.ai_chat_auto_speak),
                        isChecked = state.autoSpeak,
                        onCheckedChange = onAutoSpeak
                    )
                    // Speaking Coach: corrections and scores on every turn, hands-free mic.
                    CheckBoxView(
                        modifier = Modifier.width(IntrinsicSize.Max),
                        text = stringResource(R.string.conversation_tab_coach),
                        isChecked = state.coach,
                        onCheckedChange = onCoach
                    )
                }
                if (state.coach) {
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
            }

            message?.let { MessageBanner(message, onDismissMessage) }

            LazyColumn(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.messages.isEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                when {
                                    state.coach -> stringResource(R.string.coach_intro, stringResource(state.practiceLanguage.nameRes))
                                    Language.NEPALI in LocalLanguages.current -> stringResource(R.string.ai_chat_empty_ne)
                                    else -> stringResource(R.string.ai_chat_empty)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            starters.forEach { starter ->
                                SuggestionChip(
                                    onClick = { onSend(starter) },
                                    enabled = !state.sending,
                                    label = { Text(starter) },
                                )
                            }
                        }
                    }
                }
                items(state.messages, key = { it.id }) { m ->
                    AiChatBubble(
                        message = m,
                        onSpeak = { onSpeak(m) },
                    )
                }
                // Coach: replies the user could give to the latest question; tap to hear, then say it.
                val suggestions =
                    state.messages.lastOrNull()?.takeIf { !it.fromUser }?.suggestions.orEmpty()
                if (suggestions.isNotEmpty()) item(key = "suggestions") {
                    // Without the 48 dp minimum touch area each chip sits in, the list stays compact.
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
                                    label = { Text(s, style = MaterialTheme.typography.labelMedium) },
                                )
                            }
                        }
                    }
                }
            }

            if (isListening) {
                Text(
                    stringResource(
                        R.string.conversation_listening,
                        stringResource(state.micLanguage.nameRes),
                        state.partial,
                    ),
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MicLanguageChip(
                    selected = state.micLanguage,
                    onSelect = onMicLanguage,
                )
                // Hands-free (Coach): ■ stops it at any moment (listening, thinking or answering).
                val active = isListening || state.voiceSession
                Button(
                    onClick = onMic,
                    enabled = !state.sending || state.voiceSession,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_chat_mic"),
                    colors = if (active) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Icon(
                        if (active) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = null
                    )
                    Text(
                        text = when {
                            state.voiceSession && state.sending -> stringResource(R.string.coach_thinking)
                            state.voiceSession && speaking -> stringResource(R.string.coach_answering)
                            state.voiceSession -> stringResource(R.string.coach_stop)
                            isListening -> stringResource(R.string.ai_chat_stop_listening)
                            else -> stringResource(
                                R.string.ai_chat_tap_to_speak,
                                state.micLanguage.flag
                            )
                        },
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_chat_input"),
                    placeholder = { Text(stringResource(R.string.ai_chat_input)) },
                    trailingIcon = clearTextIcon(draft) { draft = "" },
                    maxLines = 3,
                )
                FilledTonalIconButton(
                    onClick = {
                        onSend(draft)
                        draft = ""
                    },
                    enabled = draft.isNotBlank() && !state.sending,
                    modifier = Modifier.testTag("ai_chat_send"),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.ai_chat_send)
                    )
                }
            }
        }
    }
}

@Composable
internal fun AiChatBubble(
    message: AiChatMessage,
    onSpeak: () -> Unit,
) {
    val fromUser = message.fromUser
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start,
    ) {
        if (fromUser) Spacer(Modifier.weight(0.15f))
        Card(
            Modifier.weight(0.85f, fill = false),
            colors = CardDefaults.cardColors(
                containerColor = if (fromUser) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
            ),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (fromUser) {
                        "${stringResource(R.string.ai_chat_you)} · ${message.language.flag}"
                    } else {
                        "${stringResource(R.string.ai_chat_tutor)} · ${message.language.flag}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    message.loading -> TypingDots(Modifier.padding(top = 6.dp, bottom = 4.dp))
                    message.error != null -> {
                        Text(
                            text = message.error.asString(),
                            color = MaterialTheme.colorScheme.error,
                        )
                        MessageActionButton(message.error)
                    }

                    fromUser -> Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                    )

                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = spokenText(
                                    message.text,
                                    AiConversationViewModel.speakId(message)
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            IconButton(onClick = onSpeak) {
                                SpeakIcon(
                                    AiConversationViewModel.speakId(message),
                                    stringResource(R.string.action_listen)
                                )
                            }
                        }
                        if (message.translation.isNotBlank()) {
                            Text(
                                text = message.translation,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (message.correction.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.ai_chat_tip, message.correction),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        CoachFeedback(message)
                        if (message.offline) {
                            Text(
                                stringResource(R.string.offline_ai_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (!fromUser) Spacer(Modifier.weight(0.15f))
    }
}

/** Speaking Coach part of a reply: scores, a more natural sentence and pronunciation tips. */
@Composable
private fun CoachFeedback(m: AiChatMessage) {
    if (m.fluency != null || m.pronunciationScore != null) {
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            m.fluency?.let { ScoreBadge(stringResource(R.string.coach_fluency), it) }
            m.pronunciationScore?.let {
                ScoreBadge(
                    stringResource(R.string.coach_pronunciation),
                    it
                )
            }
        }
    }
    if (m.better.isNotBlank()) {
        Text(
            stringResource(R.string.coach_better, m.better),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
    }
    m.pronunciationTips.forEach { tip ->
        Text(
            stringResource(R.string.coach_pronunciation_tip, tip),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** Average fluency and pronunciation over the scored turns of this session; hidden before the first. */
@Composable
private fun SessionScores(messages: List<AiChatMessage>) {
    val fluency = messages.mapNotNull { it.fluency }
    val pronunciation = messages.mapNotNull { it.pronunciationScore }
    if (fluency.isEmpty() && pronunciation.isEmpty()) return
    Row(
        Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.coach_session), style = MaterialTheme.typography.labelLarge)
        if (fluency.isNotEmpty()) ScoreBadge(stringResource(R.string.coach_fluency), fluency.average().toInt())
        if (pronunciation.isNotEmpty()) ScoreBadge(stringResource(R.string.coach_pronunciation), pronunciation.average().toInt())
    }
}

/** "Fluency 82": green-ish (primary) from 80, tertiary from 50, red below. */
@Composable
internal fun ScoreBadge(label: String, score: Int) {
    val colors = MaterialTheme.colorScheme
    val color = when {
        score >= 80 -> colors.primary
        score >= 50 -> colors.tertiary
        else -> colors.error
    }
    // Surface picks the matching text color (onPrimary, onTertiary, onError).
    Surface(shape = MaterialTheme.shapes.small, color = color) {
        Text(
            "$label $score",
            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@PreviewLightDark
@Composable
private fun AiConversationScreenPreview() = LernDeutschTheme {
    Surface {
        AiConversationScreen(
            state = AiConversationUiState(
                messages = listOf(
                    AiChatMessage(
                        0,
                        fromUser = true,
                        text = "Ich gehe zu Arbeit.",
                        language = Language.GERMAN
                    ),
                    AiChatMessage(
                        id = 1,
                        fromUser = false,
                        text = "Super! Wohin gehst du genau?",
                        language = Language.GERMAN,
                        translation = "Great! Where are you going exactly?",
                        correction = "Say 'zur Arbeit' (zu + der Arbeit).",
                    ),
                ),
            ),
            isListening = false,
            speaking = false,
            message = null,
            onPracticeLanguage = {},
            onMicLanguage = {},
            onAutoSpeak = {},
            onCoach = {},
            onLevel = {},
            onMode = {},
            onSuggestion = {},
            onMic = {},
            onSend = {},
            onSpeak = {},
            onClear = {},
            onDismissMessage = {},
        )
    }
}
