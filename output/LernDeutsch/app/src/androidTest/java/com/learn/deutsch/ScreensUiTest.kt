package com.learn.deutsch

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.learn.deutsch.ai.AiAnswer
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.enabledLanguages
import com.learn.deutsch.utils.components.LocalLanguages
import androidx.compose.runtime.CompositionLocalProvider
import com.learn.deutsch.utils.core.UiText
import com.learn.deutsch.database.HistoryEntry
import com.learn.deutsch.features.assistants.AskScreen
import com.learn.deutsch.features.assistants.AssistantUiState
import com.learn.deutsch.features.conversation.quiz.QuizRoundsScreen
import com.learn.deutsch.features.conversation.quiz.QuizType
import com.learn.deutsch.features.conversation.quiz.QuizUiState
import com.learn.deutsch.features.conversation.quiz.Round
import com.learn.deutsch.features.words.history.HistoryScreen
import com.learn.deutsch.presentation.translate.TranslateScreen
import com.learn.deutsch.presentation.translate.TranslateUiState
import com.learn.deutsch.ui.theme.LernDeutschTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreensUiTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun translateScreenShowsThreeCardsAndRoutesInput() {
        val edits = mutableListOf<Pair<Language, String>>()
        rule.setContent {
            // Three cards = Nepali turned on in Settings (it is hidden by default).
            LernDeutschTheme {
                CompositionLocalProvider(LocalLanguages provides enabledLanguages(nepali = true)) {
                    TranslateScreen(
                        state = TranslateUiState(source = Language.ENGLISH, loading = setOf(Language.NEPALI)),
                        listening = null, speakingId = null, message = UiText.Raw("Network error"),
                        onTextChange = { l, t -> edits += l to t }, onMic = {}, onSpeak = {}, onCopy = {}, onClear = {},
                        onDismissMessage = {},
                    )
                }
            }
        }
        Language.entries.forEach { rule.onNodeWithTag("card_${it.tag}").performScrollTo().assertIsDisplayed() }
        rule.onNodeWithTag("loading_ne").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("banner").assertIsDisplayed()
        rule.onNodeWithTag("input_de").performScrollTo().performTextInput("Hallo")
        assertEquals(Language.GERMAN to "Hallo", edits.last())
    }

    @Test
    fun articleQuizReportsTheAnswerAndShowsNext() {
        val answers = mutableListOf<Boolean>()
        val round = Round.Choice(QuizType.ARTICLE, "Apfel", "🍎", null, listOf("der", "die", "das"), "der")
        val state = mutableStateOf(QuizUiState(round = round))
        rule.setContent {
            LernDeutschTheme {
                QuizRoundsScreen(
                    state = state.value, listening = false, onMode = {},
                    onAnswer = { answers += it; state.value = state.value.copy(correct = it) },
                    onNext = {}, onRestart = {}, onSpeak = {}, onMic = {}, onHeard = {},
                )
            }
        }
        rule.onNodeWithText("die").performClick()
        assertEquals(listOf(false), answers)
        rule.onNodeWithTag("quiz_feedback").assertIsDisplayed()
        rule.onNodeWithTag("quiz_next").assertIsEnabled()
    }

    @Test
    fun assistantShowsAnswerSections() {
        rule.setContent {
            LernDeutschTheme {
                AskScreen(
                    state = AssistantUiState(
                        question = "How do I say I am going to work in German?",
                        answer = AiAnswer(original = "I am going to work", translation = "Ich gehe zur Arbeit.", grammar = "Present tense"),
                    ),
                    notice = null, onQuestion = {}, onTarget = {}, onAsk = {}, onCancel = {}, onSpeak = {}, onDismissMessage = {},
                )
            }
        }
        rule.onNodeWithTag("assistant_ask").assertIsEnabled()
        rule.onNodeWithText("Ich gehe zur Arbeit.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Present tense").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun historyEmptyStateAndReuse() {
        var reused: HistoryEntry? = null
        val entry = HistoryEntry(1, "Guten Morgen", Language.GERMAN, "Good morning", "Guten Morgen", "शुभ प्रभात", 0)
        val entries = mutableStateOf(emptyList<HistoryEntry>())
        rule.setContent {
            LernDeutschTheme {
                HistoryScreen(entries.value, "", false, {}, {}, { reused = it }, {}, {}, {})
            }
        }
        rule.onNodeWithTag("history_empty").assertIsDisplayed()
        entries.value = listOf(entry)
        rule.onNodeWithTag("history_item").performClick()
        assertEquals(entry, reused)
    }
}
