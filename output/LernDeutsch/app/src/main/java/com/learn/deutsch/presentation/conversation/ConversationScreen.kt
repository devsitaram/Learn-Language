package com.learn.deutsch.presentation.conversation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.core.asString
import com.learn.deutsch.presentation.components.LanguagePicker
import com.learn.deutsch.presentation.components.SmallSwitch
import com.learn.deutsch.presentation.components.clearTextIcon
import com.learn.deutsch.presentation.components.MessageBanner
import com.learn.deutsch.presentation.components.label
import com.learn.deutsch.presentation.components.rememberMicPermissionGate
import com.learn.deutsch.ui.theme.LernDeutschTheme

/** "Two-Person" interpreter tab and "Talk with AI" tab, under one shared title. */
@Composable
fun ConversationRoute(vm: ConversationViewModel, aiVm: AiConversationViewModel) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.conversation_title),
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        PrimaryTabRow(selectedTabIndex = page) {
            listOf(R.string.conversation_tab_interpreter, R.string.conversation_tab_ai).forEachIndexed { i, label ->
                Tab(
                    selected = page == i,
                    onClick = {
                        // Both tabs share one microphone and speaker: the hidden tab must not keep using them.
                        if (page != i) aiVm.stopActiveVoice()
                        page = i
                    },
                    text = { Text(stringResource(label)) },
                )
            }
        }
        if (page == 0) InterpreterRoute(vm) else AiConversationRoute(aiVm)
    }
}

@Composable
private fun InterpreterRoute(vm: ConversationViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val speech by vm.speechState.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val withMic = rememberMicPermissionGate()
    ConversationScreen(
        state = state,
        listeningFor = if (speech.listening != null) state.listeningFor else null,
        speakingId = tts.speakingId,
        message = speech.error ?: tts.notice,
        onLanguage = vm::setLanguage,
        onAutoSpeak = vm::setAutoSpeak,
        onMic = { p -> withMic { vm.toggleListening(p) } },
        onSend = vm::send,
        onSpeak = vm::speak,
        onClear = vm::clear,
        onDismissMessage = vm::dismissMessages,
    )
}

/** Chat-style interpreter screen: one microphone (and send button) per person. */
@Composable
fun ConversationScreen(
    state: ConversationUiState,
    listeningFor: Person?,
    speakingId: String?,
    message: UiText?,
    onLanguage: (Person, Language) -> Unit,
    onAutoSpeak: (Boolean) -> Unit,
    onMic: (Person) -> Unit,
    onSend: (Person, String) -> Unit,
    onSpeak: (ConversationMessage) -> Unit,
    onClear: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    // Keep the newest message in view.
    LaunchedEffect(state.messages.size) { if (state.messages.isNotEmpty()) listState.animateScrollToItem(state.messages.lastIndex) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier
            .fillMaxSize()
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Person.entries.forEach { p ->
                    LanguagePicker(
                        selected = state.languageOf(p),
                        onSelect = { onLanguage(p, it) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The whole row toggles, so the label is tappable and read together with the switch.
                Row(
                    modifier = Modifier
                        .weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallSwitch(checked = state.autoSpeak, onCheckedChange = onAutoSpeak)
                    Text(text = stringResource(R.string.conversation_auto_speak), Modifier.padding(start = 8.dp))
                }
                TextButton(onClick = onClear, enabled = state.messages.isNotEmpty()) {
                    Icon(Icons.Default.DeleteSweep, null)
                    Text(text = stringResource(R.string.action_clear))
                }
            }
            MessageBanner(message, onDismissMessage)

            LazyColumn(Modifier
                .weight(1f)
                .fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.messages.isEmpty()) item {
                    Text(
                        text = stringResource(R.string.conversation_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(state.messages, key = { it.id }) { m -> MessageBubble(m, speakingId == ConversationViewModel.speakId(m), onSpeak) }
            }
            if (listeningFor != null) {
                Text(
                    text = stringResource(R.string.conversation_listening, stringResource(state.languageOf(listeningFor).nameRes), state.partial),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Person.entries.forEach { p ->
                    val active = listeningFor == p
                    Button(
                        onClick = { onMic(p) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mic_person_${p.name}"),
                        colors = if (active) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error) else ButtonDefaults.buttonColors(),
                    ) {
                        Icon(if (active) Icons.Default.Stop else Icons.Default.Mic, null)
                        Text(
                            text = state.languageOf(p).label(),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("conversation_input"),
                placeholder = { Text(stringResource(R.string.conversation_input)) },
                trailingIcon = clearTextIcon(draft) { draft = "" },
                maxLines = 3,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Person.entries.forEach { p ->
                    FilledTonalButton(
                        onClick = { onSend(p, draft); draft = "" },
                        enabled = draft.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("send_${p.name}"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, null)
                        Text(
                           text =  stringResource(R.string.conversation_send, state.languageOf(p).flag),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(m: ConversationMessage, speaking: Boolean, onSpeak: (ConversationMessage) -> Unit) {
    val isA = m.speaker == Person.A
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isA) Arrangement.Start else Arrangement.End) {
        if (!isA) Spacer(Modifier.weight(0.15f))
        Card(
            Modifier.weight(0.85f, fill = false),
            colors = CardDefaults.cardColors(
                containerColor = if (isA) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
            ),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    text = stringResource(R.string.conversation_bubble_header, m.from.flag, m.to.flag),
                    style = MaterialTheme.typography.labelSmall,
                )
                Text(m.original, style = MaterialTheme.typography.bodyMedium)
                when {
                    m.error != null -> Text(text = m.error.asString(), color = MaterialTheme.colorScheme.error)
                    m.translated == null -> CircularProgressIndicator(Modifier.padding(top = 4.dp), strokeWidth = 2.dp)
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text = m.translated, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                        IconButton(onClick = { onSpeak(m) }) {
                            if (speaking) Icon(Icons.Default.Stop, stringResource(R.string.action_stop))
                            else Icon(Icons.AutoMirrored.Filled.VolumeUp, stringResource(R.string.cd_play_translation))
                        }
                    }
                }
            }
        }
        if (isA) Spacer(Modifier.weight(0.15f))
    }
}

@PreviewLightDark
@Composable
private fun ConversationScreenPreview() = LernDeutschTheme {
    Surface {
        ConversationScreen(
            state = ConversationUiState(
                messages = listOf(
                    ConversationMessage(0, Person.A, "I want to learn German.", Language.ENGLISH, Language.GERMAN, translated = "Ich möchte Deutsch lernen."),
                    ConversationMessage(1, Person.B, "Ich möchte nach Deutschland gehen.", Language.GERMAN, Language.ENGLISH),
                ),
            ),
            listeningFor = null, speakingId = null, message = null,
            onLanguage = { _, _ -> }, onAutoSpeak = {}, onMic = {}, onSend = { _, _ -> }, onSpeak = {}, onClear = {}, onDismissMessage = {},
        )
    }
}
