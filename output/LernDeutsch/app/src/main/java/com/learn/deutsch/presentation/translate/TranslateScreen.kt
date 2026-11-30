package com.learn.deutsch.presentation.translate

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.LanguageDetector
import com.learn.deutsch.core.UiText
import com.learn.deutsch.data.SpeechRate
import com.learn.deutsch.presentation.components.MessageBanner
import com.learn.deutsch.presentation.components.clearTextIcon
import com.learn.deutsch.presentation.components.label
import com.learn.deutsch.presentation.components.rememberCopyToClipboard
import com.learn.deutsch.presentation.components.rememberMicPermissionGate
import com.learn.deutsch.ui.theme.LernDeutschTheme

@Composable
fun TranslateRoute(vm: TranslateViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val speech by vm.speechState.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val rate by vm.speechRate.collectAsStateWithLifecycle()
    val withMic = rememberMicPermissionGate()
    val copy = rememberCopyToClipboard()
    TranslateScreen(
        state = state,
        listening = speech.listening,
        speakingId = tts.speakingId,
        speechRate = rate,
        message = state.error ?: speech.error ?: tts.notice,
        onTextChange = vm::onTextChanged,
        onMic = { l -> withMic { vm.toggleMic(l) } },
        onSpeak = vm::toggleSpeak,
        onCopy = { l -> copy(state.texts.getValue(l)) },
        onClear = vm::clear,
        onRateChange = vm::setSpeechRate,
        onDismissMessage = vm::dismissMessages,
    )
}

/**
 * Stateless Translate screen: one card per language. On wide windows (840 dp and up, e.g.
 * tablets and unfolded foldables) the three cards sit side by side; on phones they stack.
 */
@Composable
fun TranslateScreen(
    state: TranslateUiState,
    listening: Language?,
    speakingId: String?,
    speechRate: SpeechRate,
    message: UiText?,
    onTextChange: (Language, String) -> Unit,
    onMic: (Language) -> Unit,
    onSpeak: (Language) -> Unit,
    onCopy: (Language) -> Unit,
    onClear: (Language) -> Unit,
    onRateChange: (SpeechRate) -> Unit,
    onDismissMessage: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 840.dp
        Column(
            Modifier
                .widthIn(max = if (wide) 1200.dp else 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                stringResource(R.string.translate_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.providerLabel?.let { provider ->
                AssistChip(
                    onClick = {},
                    label = { Text(stringResource(provider)) },
                    leadingIcon = if (state.offline) ({
                        Icon(
                            imageVector = Icons.Default.CloudOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }) else null,
                    modifier = Modifier.testTag("provider_chip"),
                )
            }
            Text(
                text = stringResource(R.string.translate_speed),
                style = MaterialTheme.typography.labelLarge
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SpeechRate.entries.forEachIndexed { i, r ->
                    SegmentedButton(
                        selected = r == speechRate,
                        onClick = { onRateChange(r) },
                        shape = SegmentedButtonDefaults.itemShape(i, SpeechRate.entries.size),
                    ) { Text(stringResource(r.labelRes)) }
                }
            }
            MessageBanner(message, onDismissMessage)
            if (state.source == null) Examples(onPick = onTextChange)

            val cards: @Composable (Modifier) -> Unit = { m ->
                Language.entries.forEach { lang ->
                    LanguageCard(
                        language = lang,
                        text = state.texts.getValue(lang),
                        isSource = state.source == lang,
                        loading = lang in state.loading,
                        listening = listening == lang,
                        speaking = speakingId == TranslateViewModel.speakId(lang),
                        onTextChange = { onTextChange(lang, it) },
                        onMic = { onMic(lang) },
                        onSpeak = { onSpeak(lang) },
                        onCopy = { onCopy(lang) },
                        onClear = { onClear(lang) },
                        onMoveTo = { target -> onTextChange(target, state.texts.getValue(lang)) },
                        modifier = m,
                    )
                }
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    cards(Modifier.weight(1f))
                }
            } else {
                cards(Modifier.fillMaxWidth())
            }
        }
    }
}

/** Shown while every field is empty, so a first-time learner can try the app with one tap. */
@Composable
private fun Examples(onPick: (Language, String) -> Unit) {
    val examples = listOf(
        Language.ENGLISH to stringResource(R.string.example_en),
        Language.GERMAN to stringResource(R.string.example_de),
        Language.NEPALI to stringResource(R.string.example_ne),
    )
    Text(stringResource(R.string.translate_examples), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        examples.forEach { (language, text) ->
            SuggestionChip(
                onClick = { onPick(language, text) },
                label = { Text("${language.flag} $text") })
        }
    }
}

@Composable
fun LanguageCard(
    language: Language,
    text: String,
    isSource: Boolean,
    loading: Boolean,
    listening: Boolean,
    speaking: Boolean,
    onTextChange: (String) -> Unit,
    onMic: () -> Unit,
    onSpeak: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onMoveTo: (Language) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val border = when {
        listening -> BorderStroke(2.dp, colors.error)
        speaking -> BorderStroke(2.dp, colors.primary)
        isSource -> BorderStroke(1.dp, colors.primary.copy(alpha = 0.6f))
        else -> null
    }
    // Offer to move text typed into the wrong field (e.g. Devanagari in the English card). Only the
    // source can be "wrong", so detection is skipped for the translated fields.
    val detected = remember(
        text,
        isSource
    ) { if (isSource && text.length >= 4) LanguageDetector.detect(text) else null }
    val name = stringResource(language.nameRes)
    Card(
        modifier.testTag("card_${language.tag}"),
        border = border,
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    language.label(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                when {
                    loading -> CircularProgressIndicator(
                        Modifier
                            .size(18.dp)
                            .testTag("loading_${language.tag}"), strokeWidth = 2.dp
                    )

                    listening -> Text(
                        stringResource(R.string.status_listening),
                        color = colors.error,
                        style = MaterialTheme.typography.labelMedium
                    )

                    speaking -> Text(
                        stringResource(R.string.status_speaking),
                        color = colors.primary,
                        style = MaterialTheme.typography.labelMedium
                    )

                    isSource -> Text(
                        stringResource(R.string.status_source),
                        color = colors.primary,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            TextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_${language.tag}"),
                placeholder = { Text(stringResource(R.string.translate_placeholder, name)) },
                // Same "×" as every other field. Clearing the source resets all three cards;
                // clearing a translated card empties only that card (see TranslateViewModel.clear).
                trailingIcon = clearTextIcon(
                    text,
                    stringResource(R.string.cd_clear, name),
                    "clear_${language.tag}",
                    onClear
                ),
                minLines = 3,
                // A little larger than body text: these are the sentences being learned.
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 18.sp,
                    lineHeight = 26.sp
                ),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            if (detected != null && detected != language) {
                SuggestionChip(
                    onClick = { onMoveTo(detected) },
                    label = {
                        Text(
                            stringResource(
                                R.string.translate_move_suggestion,
                                stringResource(detected.nameRes),
                                detected.flag
                            )
                        )
                    },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onMic, modifier = Modifier.testTag("mic_${language.tag}")) {
                    if (listening) Icon(
                        Icons.Default.Stop,
                        stringResource(R.string.cd_stop_listening),
                        tint = colors.error
                    )
                    else Icon(Icons.Default.Mic, stringResource(R.string.cd_mic, name))
                }
                IconButton(
                    onClick = onSpeak,
                    enabled = text.isNotBlank(),
                    modifier = Modifier.testTag("speak_${language.tag}")
                ) {
                    if (speaking) Icon(
                        Icons.Default.Stop,
                        stringResource(R.string.cd_stop_speaking),
                        tint = colors.primary
                    )
                    else Icon(
                        Icons.AutoMirrored.Filled.VolumeUp,
                        stringResource(R.string.cd_listen_in, name)
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onCopy, enabled = text.isNotBlank()) {
                    Icon(Icons.Default.ContentCopy, stringResource(R.string.cd_copy, name))
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun TranslateScreenPreview() = LernDeutschTheme {
    Surface {
        TranslateScreen(
            state = TranslateUiState(
                texts = mapOf(
                    Language.ENGLISH to stringResource(R.string.example_en),
                    Language.GERMAN to "Guten Morgen, wie geht es dir?",
                    Language.NEPALI to "",
                ),
                source = Language.ENGLISH,
                loading = setOf(Language.NEPALI),
                providerLabel = R.string.provider_label_my_memory,
            ),
            listening = null, speakingId = null, speechRate = SpeechRate.NORMAL, message = null,
            onTextChange = { _, _ -> }, onMic = {}, onSpeak = {}, onCopy = {}, onClear = {},
            onRateChange = {}, onDismissMessage = {},
        )
    }
}

@PreviewLightDark
@Composable
private fun TranslateScreenEmptyPreview() = LernDeutschTheme {
    Surface {
        TranslateScreen(
            state = TranslateUiState(),
            listening = null,
            speakingId = null,
            speechRate = SpeechRate.SLOW,
            message = null,
            onTextChange = { _, _ -> },
            onMic = {},
            onSpeak = {},
            onCopy = {},
            onClear = {},
            onRateChange = {},
            onDismissMessage = {},
        )
    }
}
