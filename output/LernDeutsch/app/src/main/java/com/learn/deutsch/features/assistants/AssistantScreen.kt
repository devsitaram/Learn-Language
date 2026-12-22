package com.learn.deutsch.features.assistants

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.ai.AiAnswer
import com.learn.deutsch.ai.WordMeaning
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.Suggestions
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.features.conversation.TalkWithAiRoute
import com.learn.deutsch.features.conversation.AiConversationViewModel
import com.learn.deutsch.features.conversation.AiSpeechRoute
import com.learn.deutsch.presentation.translate.TranslateRoute
import com.learn.deutsch.presentation.translate.TranslateViewModel
import com.learn.deutsch.features.conversation.StoryViewModel
import com.learn.deutsch.features.conversation.exam.ExamRoute
import com.learn.deutsch.features.conversation.exam.ExamViewModel
import com.learn.deutsch.features.conversation.quiz.QuizScreen
import com.learn.deutsch.features.conversation.quiz.QuizViewModel
import com.learn.deutsch.utils.components.AppMicTextField
import com.learn.deutsch.utils.components.LanguagePicker
import com.learn.deutsch.utils.components.LocalLanguages
import com.learn.deutsch.utils.components.MessageBanner
import com.learn.deutsch.utils.components.MicLanguageChip
import com.learn.deutsch.utils.components.SlidingScreens
import com.learn.deutsch.utils.components.SpeakIcon
import com.learn.deutsch.utils.components.rememberMicPermissionGate
import com.learn.deutsch.utils.components.spokenText
import com.learn.deutsch.presentation.automate.AutomateViewModel
import com.learn.deutsch.ui.theme.LernDeutschTheme

private val assistantTabs = listOf(
    R.string.tab_translate,
    R.string.tab_talk_with_ai,
    R.string.tab_assistant,
    R.string.conversation_tab_quiz,
    R.string.conversation_tab_exam,
)

/**
 * "Translate", "Talk with AI" (with the Speaking Coach), "Assistant" (with Speech), "Quiz" (with
 * Automate) and "Test & Exam" tabs, under one shared title. [page] and the [speech] /
 * [automate] modes are hoisted so Home and History can open them.
 */
@Composable
fun AssistantTabsRoute(
    page: Int,
    onPage: (Int) -> Unit,
    speech: Boolean,
    onSpeech: (Boolean) -> Unit,
    automate: Boolean,
    onAutomate: (Boolean) -> Unit,
    translateVm: TranslateViewModel,
    aiVm: AiConversationViewModel,
    assistantVm: AssistantViewModel,
    storyVm: StoryViewModel,
    quizVm: QuizViewModel,
    automateVm: AutomateViewModel,
    examVm: ExamViewModel,
    onSaveWord: (String, Language, String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.assistant_title),
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        // Scrollable: on narrow phones (or with large font) the labels stay on one line and the row scrolls.
        PrimaryScrollableTabRow(selectedTabIndex = page, edgePadding = 8.dp) {
            assistantTabs.forEachIndexed { i, label ->
                Tab(
                    selected = page == i,
                    onClick = {
                        // All share the microphone and speaker: a hidden tab must not keep using them.
                        if (page != i) {
                            aiVm.stopActiveVoice()
                            storyVm.stopActiveVoice()
                            assistantVm.cancel()
                            quizVm.stopVoice()
                            automateVm.pause()
                            examVm.stopVoice() // the exam itself keeps running (its time too)
                        }
                        onPage(i)
                    },
                    text = { Text(stringResource(label), maxLines = 1) },
                )
            }
        }
        SlidingScreens(page, order = { it }) { page ->
            when (page) {
                0 -> TranslateRoute(translateVm, onSaveWord)
                1 -> TalkWithAiRoute(aiVm)
                2 -> AssistantScreen(speech, onSpeech, assistantVm, storyVm, onSaveWord)
                3 -> QuizScreen(automate, onAutomate, quizVm, automateVm)
                else -> ExamRoute(examVm)
            }
        }
    }
}

/**
 * "Assistant" tab: Ask (translation, grammar and word meanings of a sentence) or Speech (the AI
 * explains any topic documentary-style and reads it aloud). [speech] is hoisted so Home's
 * "Listening" opens Speech.
 */
@Composable
fun AssistantScreen(
    speech: Boolean,
    onSpeech: (Boolean) -> Unit,
    assistantVm: AssistantViewModel,
    storyVm: StoryViewModel,
    onSaveWord: (String, Language, String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 16.dp)
        ) {
            listOf(R.string.assistant_ask, R.string.conversation_tab_story).forEachIndexed { i, label ->
                val selected = speech == (i == 1)
                SegmentedButton(
                    selected = selected,
                    onClick = {
                        // Both share the microphone and speaker: the hidden one must not keep using them.
                        if (!selected) {
                            storyVm.stopActiveVoice()
                            assistantVm.cancel()
                        }
                        onSpeech(i == 1)
                    },
                    shape = SegmentedButtonDefaults.itemShape(i, 2),
                ) { Text(stringResource(label), maxLines = 1) }
            }
        }
        if (speech) AiSpeechRoute(storyVm) else AskRoute(assistantVm, onSaveWord)
    }
}

@Composable
private fun AskRoute(
    vm: AssistantViewModel,
    onSaveWord: (String, Language, String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val tts by vm.ttsState.collectAsStateWithLifecycle()
    val speech by vm.speechState.collectAsStateWithLifecycle()
    val withMic = rememberMicPermissionGate()
    AskScreen(
        state = state,
        notice = speech.error ?: tts.notice,
        listening = speech.listening != null,
        onMic = { withMic { vm.toggleMic() } },
        onMicLanguage = vm::setMicLanguage,
        onQuestion = vm::setQuestion,
        onTarget = vm::setTarget,
        onAsk = { vm.ask() },
        onRefresh = { vm.ask(refresh = true) },
        onCancel = vm::cancel,
        onSpeak = vm::speakTranslation,
        onDismissMessage = vm::dismissMessages,
        onSave = { word, meaning -> onSaveWord(word, state.answerLanguage, meaning) },
    )
}

/**
 * Ask: ask about a sentence and get translation, grammar, word meanings and examples.
 * Pull down to ask the same question again (does nothing while the question is empty).
 */
@Composable
fun AskScreen(
    state: AssistantUiState,
    notice: UiText?,
    listening: Boolean = false,
    onMic: () -> Unit = {},
    onMicLanguage: (Language) -> Unit = {},
    onQuestion: (String) -> Unit,
    onTarget: (Language) -> Unit,
    onAsk: () -> Unit,
    onRefresh: () -> Unit = onAsk,
    onCancel: () -> Unit,
    onSpeak: () -> Unit,
    onDismissMessage: () -> Unit,
    onSave: (word: String, meaning: String) -> Unit = { _, _ -> },
) {
    val samples = Suggestions.pick(Suggestions.assistant, state.target, state.micLanguage)
    PullToRefreshBox(
        isRefreshing = state.loading && state.refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(
                    if (Language.NEPALI in LocalLanguages.current) R.string.assistant_subtitle_ne else R.string.assistant_subtitle
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LanguagePicker(selected = state.target, onSelect = onTarget, isAssistant = true)
            AppMicTextField(
                value = state.question,
                onValueChange = onQuestion,
                placeholder = stringResource(R.string.assistant_placeholder),
                listening = listening,
                micLanguage = state.micLanguage,
                onMic = onMic,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("assistant_input"),
            )
            if (listening) Text(
                stringResource(R.string.status_listening),
                color = MaterialTheme.colorScheme.error
            )
            // Own column without the screen's 12 dp spacing: the chips' 48 dp touch targets
            // already keep them apart.
            if (state.question.isBlank()) Column {
                samples.forEach { q ->
                    SuggestionChip(onClick = { onQuestion(q) }, label = { Text(q) })
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MicLanguageChip(selected = state.micLanguage, onSelect = onMicLanguage)
                if (state.loading) {
                    OutlinedButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("assistant_cancel")
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                } else {
                    Button(
                        onClick = onAsk,
                        enabled = state.question.isNotBlank(),
                        modifier = Modifier.testTag("assistant_ask")
                    ) {
                        Text(stringResource(R.string.assistant_ask))
                    }
                }
            }
            MessageBanner(state.error ?: notice, onDismissMessage)
            if (state.loading && !state.refreshing) {
                AssistantSkeletonCard()
            } else {
                state.answer?.let { AnswerCard(it, state.answerLanguage, onSpeak, onSave) }
            }
        }
    }
}

@Composable
private fun AnswerCard(
    a: AiAnswer,
    language: Language,
    onSpeak: () -> Unit,
    onSave: (String, String) -> Unit
) {
    Card(
        Modifier
            .fillMaxWidth()
            .testTag("assistant_answer")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Only the translation is spoken; the flag in front is kept out of the highlight.
                val spoken = spokenText(a.translation, AssistantViewModel.SPEAK_ID)
                Text(
                    buildAnnotatedString { append("${language.flag} "); append(spoken) },
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onSpeak) {
                    SpeakIcon(AssistantViewModel.SPEAK_ID, stringResource(R.string.action_listen))
                }
                IconButton(
                    onClick = { onSave(a.translation, a.original) },
                    enabled = a.translation.isNotBlank()
                ) {
                    Icon(Icons.Default.BookmarkAdd, stringResource(R.string.vocab_save))
                }
            }
            Section(R.string.assistant_original, a.original)
            Section(R.string.assistant_pronunciation, a.pronunciation)
            Section(R.string.assistant_grammar, a.grammar)
            // Word by word, each with its own save button.
            if (a.wordByWord.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    stringResource(R.string.assistant_word_by_word),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                a.wordByWord.forEach { w ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.assistant_word_meaning, w.word, w.meaning),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onSave(w.word, w.meaning) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.BookmarkAdd,
                                stringResource(R.string.vocab_save),
                                Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            Section(R.string.assistant_articles, a.articles.joinToString("\n"))
            Section(R.string.assistant_formal, a.formal)
            Section(R.string.assistant_informal, a.informal)
            Section(
                title = R.string.assistant_examples,
                body = a.examples.map { stringResource(R.string.assistant_bullet, it) }
                    .joinToString("\n")
            )
        }
    }
}

/** One labeled part of the answer; hidden when the model left it empty. */
@Composable
private fun Section(@StringRes title: Int, body: String) {
    if (body.isBlank()) return
    HorizontalDivider()
    Text(
        stringResource(title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary
    )
    Text(body, style = MaterialTheme.typography.bodyMedium)
}

@PreviewLightDark
@Composable
private fun AskScreenPreview() = LernDeutschTheme {
    Surface {
        AskScreen(
            state = AssistantUiState(
                question = "How do I say \"I am going to work\"?",
                answer = AiAnswer(
                    original = "I am going to work",
                    translation = "Ich gehe zur Arbeit.",
                    grammar = "Present tense of \"gehen\"; \"zur\" = \"zu der\".",
                    wordByWord = listOf(
                        WordMeaning("Ich", "I"),
                        WordMeaning("gehe", "go"),
                        WordMeaning("zur Arbeit", "to work")
                    ),
                    pronunciation = "ikh GAY-uh tsoor AR-bite",
                ),
            ),
            notice = null,
            onQuestion = {},
            onTarget = {},
            onAsk = {},
            onCancel = {},
            onSpeak = {},
            onDismissMessage = {},
        )
    }
}

/** Smooth shimmering brush for skeleton loading state. */
@Composable
fun rememberShimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "shimmer_transition")
    val translateAnim by transition.animateFloat(
        initialValue = -300f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_anim"
    )
    val baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    val highlightColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)

    return Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset(translateAnim, translateAnim),
        end = Offset(translateAnim + 300f, translateAnim + 300f)
    )
}

@Composable
private fun SkeletonItem(
    modifier: Modifier = Modifier,
    brush: Brush = rememberShimmerBrush(),
    shape: Shape = RoundedCornerShape(6.dp),
) {
    Box(modifier = modifier.background(brush = brush, shape = shape))
}

/** Shimmering skeleton card displayed during AI tutor queries instead of a plain spinner. */
@Composable
fun AssistantSkeletonCard(modifier: Modifier = Modifier) {
    val brush = rememberShimmerBrush()
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("assistant_skeleton")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: simulated translation title + speaker action icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonItem(
                    brush = brush,
                    modifier = Modifier
                        .weight(1f)
                        .height(28.dp),
                    shape = RoundedCornerShape(8.dp)
                )
                SkeletonItem(
                    brush = brush,
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .size(36.dp),
                    shape = CircleShape
                )
            }

            // Original sentence section skeleton
            HorizontalDivider()
            SkeletonItem(brush = brush, modifier = Modifier.size(width = 90.dp, height = 16.dp))
            SkeletonItem(
                brush = brush,
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(18.dp)
            )

            // Pronunciation section skeleton
            HorizontalDivider()
            SkeletonItem(brush = brush, modifier = Modifier.size(width = 110.dp, height = 16.dp))
            SkeletonItem(
                brush = brush,
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(18.dp)
            )

            // Grammar explanation section skeleton
            HorizontalDivider()
            SkeletonItem(brush = brush, modifier = Modifier.size(width = 80.dp, height = 16.dp))
            SkeletonItem(
                brush = brush,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
            )
            SkeletonItem(
                brush = brush,
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(16.dp)
            )

            // Word-by-word breakdown skeleton
            HorizontalDivider()
            SkeletonItem(brush = brush, modifier = Modifier.size(width = 120.dp, height = 16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SkeletonItem(
                    brush = brush, modifier = Modifier
                        .weight(1f)
                        .height(20.dp)
                )
                SkeletonItem(
                    brush = brush, modifier = Modifier
                        .weight(1f)
                        .height(20.dp)
                )
                SkeletonItem(
                    brush = brush, modifier = Modifier
                        .weight(1f)
                        .height(20.dp)
                )
            }
        }
    }
}
