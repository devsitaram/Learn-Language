package com.learn.deutsch.features.conversation

import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.runtime.remember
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
import com.learn.deutsch.utils.components.AppMicTextField
import com.learn.deutsch.utils.components.AppSnackbarMessage
import com.learn.deutsch.utils.components.LanguagePicker
import com.learn.deutsch.utils.components.LocalAppSnackbar
import com.learn.deutsch.utils.components.LocalOpenSettings
import com.learn.deutsch.utils.components.MessageActionButton
import com.learn.deutsch.utils.components.MessageBanner
import com.learn.deutsch.utils.components.MicLanguageChip
import com.learn.deutsch.utils.components.OptionPicker
import com.learn.deutsch.utils.components.SnackbarTone
import com.learn.deutsch.utils.components.SpeakIcon
import com.learn.deutsch.utils.components.TypingDots
import com.learn.deutsch.utils.components.rememberMicPermissionGate
import com.learn.deutsch.utils.components.settingsTarget
import com.learn.deutsch.utils.components.spokenText
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.Suggestions
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.utils.core.asString

@Composable
fun TalkWithAiRoute(vm: AiConversationViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val speech by vm.speechState.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val withMic = rememberMicPermissionGate()
    val isListening = state.listening && speech.listening != null
    // The Coach's hands-free conversation ends when this screen goes away (other tab, back) or the
    // app goes to the background; only these and the mic button stop it.
    DisposableEffect(vm) { onDispose { vm.endVoiceSession() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.endVoiceSession() }
    // Opening the page starts the hands-free conversation (asks for the mic the first time).
    LaunchedEffect(vm) { withMic { if (!vm.state.value.voiceSession) vm.toggleVoiceSession() } }

    TalkWithAiScreen(
        state = state,
        isListening = isListening,
        speaking = tts.speakingId != null,
        message = speech.error ?: tts.notice,
        onPracticeLanguage = vm::setPracticeLanguage,
        onMicLanguage = vm::setMicLanguage,
        onAutoSpeak = vm::setAutoSpeak,
        onLevel = vm::setLevel,
        onMode = vm::setMode,
        onSuggestion = vm::send,
        onMic = { withMic { vm.toggleVoiceSession() } }, // hands-free until tapped again
        onSend = vm::send,
        onSpeak = vm::speak,
        onClear = vm::clear,
        onDismissMessage = vm::dismissMessages,
    )
}

@Composable
fun TalkWithAiScreen(
    state: AiConversationUiState,
    isListening: Boolean,
    speaking: Boolean,
    message: UiText?,
    onPracticeLanguage: (Language) -> Unit,
    onMicLanguage: (Language) -> Unit,
    onAutoSpeak: (Boolean) -> Unit,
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
    var showOptions by rememberSaveable { mutableStateOf(false) } // coach options row, hidden at first
    val listState = rememberLazyListState()
    val starters = Suggestions.pick(Suggestions.chat, state.practiceLanguage, state.micLanguage)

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

    val suggestions = remember(state.messages) {
        state.messages.lastOrNull()?.takeIf { !it.fromUser }?.suggestions.orEmpty()
    }
    // To the very bottom (the suggestions under the last message) when the AI reply fills in (same size,
    // new content) or the "Listening…" line shrinks the list; the huge offset clamps to the bottom.
    LaunchedEffect(state.messages.lastOrNull(), isListening) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(
            state.messages.lastIndex + if (suggestions.isEmpty()) 0 else 1,
            Int.MAX_VALUE
        )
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
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.ai_chat_practice_label),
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    CheckBoxView(
                        modifier = Modifier.weight(1f), // it fills the width; leave room for the arrow
                        text = stringResource(R.string.ai_chat_auto_speak),
                        isChecked = state.autoSpeak,
                        onCheckedChange = onAutoSpeak
                    )
                    // ▼ shows the coach options below, ▲ hides them again.
                    IconButton(onClick = { showOptions = !showOptions }) {
                        Icon(
                            imageVector = if (showOptions) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = stringResource(if (showOptions) R.string.action_collapse else R.string.action_expand),
                            // The theme's accent: readable in light and dark (the inherited content color isn't here).
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                // Always coached: the level and what to practise; the AI adapts its questions, words and explanations.
                AnimatedVisibility(
                    visible = showOptions,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OptionPicker(COACH_LEVELS, state.level, { it }, onLevel)
                    OptionPicker(
                        CoachMode.entries,
                        state.mode,
                        { stringResource(it.label) },
                        onMode
                    )
                    Spacer(Modifier.weight(1f))
                    MicLanguageChip(
                        selected = state.micLanguage,
                        onSelect = onMicLanguage,
                    )
                }
                }
//                SessionScores(state.messages)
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
                                stringResource(
                                    R.string.coach_intro,
                                    stringResource(state.practiceLanguage.nameRes)
                                ),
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

                // Coach: replies the user could give to the latest question; tap to send it as the reply.
                if (suggestions.isNotEmpty()) item(key = "suggestions") {
                    // Without the 48 dp minimum touch area each chip sits in, the list stays compact.
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.coach_suggestions),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // One row; swipe sideways for the rest.
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                suggestions.forEach { s ->
                                    SuggestionChip(
                                        onClick = { onSuggestion(s) },
                                        label = {
                                            Text(
                                                text = s,
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        },
                                    )
                                }
                            }
                        }
                        if (isListening) Spacer(Modifier.padding(8.dp))
                    }
                }
            }

            // Rises up from the input field when listening starts, sinks back into it when it stops.
            AnimatedVisibility(
                visible = isListening,
                enter = expandVertically(expandFrom = Alignment.Bottom) + slideInVertically { it } + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + slideOutVertically { it } + fadeOut(),
            ) {
                Text(
                    // Nothing heard yet: "Listening (German)…"; then the words as they are recognized.
                    text = state.partial.ifBlank {
                        stringResource(R.string.conversation_listening, stringResource(state.micLanguage.nameRes), "")
                    },
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Mic inside the field: ■ stops the hands-free conversation (listening, thinking or answering).
                AppMicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_chat_input"),
                    placeholder = when {
                        state.voiceSession && state.sending -> stringResource(R.string.coach_thinking)
                        state.voiceSession && speaking -> stringResource(R.string.coach_answering)
                        else -> stringResource(R.string.ai_chat_input)
                    },
                    listening = isListening || state.voiceSession,
                    micLanguage = state.micLanguage,
                    onMic = onMic,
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
                        imageVector = Icons.AutoMirrored.Filled.Send,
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
private fun TalkWithAiScreenPreview() = LernDeutschTheme {
    Surface {
        TalkWithAiScreen(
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
