package com.learn.deutsch

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.learn.deutsch.ai.AiAnswer
import com.learn.deutsch.core.Language
import com.learn.deutsch.core.UiText
import com.learn.deutsch.data.SpeechRate
import com.learn.deutsch.database.HistoryEntry
import com.learn.deutsch.presentation.assistant.AssistantScreen
import com.learn.deutsch.presentation.assistant.AssistantUiState
import com.learn.deutsch.presentation.conversation.ConversationScreen
import com.learn.deutsch.presentation.conversation.ConversationUiState
import com.learn.deutsch.presentation.conversation.Person
import com.learn.deutsch.presentation.history.HistoryScreen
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
            LernDeutschTheme {
                TranslateScreen(
                    state = TranslateUiState(source = Language.ENGLISH, loading = setOf(Language.NEPALI)),
                    listening = null, speakingId = null, speechRate = SpeechRate.NORMAL, message = UiText.Raw("Network error"),
                    onTextChange = { l, t -> edits += l to t }, onMic = {}, onSpeak = {}, onCopy = {}, onClear = {},
                    onRateChange = {}, onDismissMessage = {},
                )
            }
        }
        Language.entries.forEach { rule.onNodeWithTag("card_${it.tag}").performScrollTo().assertIsDisplayed() }
        rule.onNodeWithTag("loading_ne").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("banner").assertIsDisplayed()
        rule.onNodeWithTag("input_de").performScrollTo().performTextInput("Hallo")
        assertEquals(Language.GERMAN to "Hallo", edits.last())
    }

    @Test
    fun conversationSendRequiresText() {
        val sent = mutableListOf<Pair<Person, String>>()
        rule.setContent {
            LernDeutschTheme {
                ConversationScreen(
                    state = ConversationUiState(), listeningFor = null, speakingId = null, message = null,
                    onLanguage = { _, _ -> }, onAutoSpeak = {}, onMic = {}, onSend = { p, t -> sent += p to t },
                    onSpeak = {}, onClear = {}, onDismissMessage = {},
                )
            }
        }
        rule.onNodeWithTag("send_A").assertIsNotEnabled()
        rule.onNodeWithTag("conversation_input").performTextInput("Where is the station?")
        rule.onNodeWithTag("send_B").assertIsEnabled().performClick()
        assertEquals(Person.B to "Where is the station?", sent.single())
    }

    @Test
    fun assistantShowsAnswerSections() {
        rule.setContent {
            LernDeutschTheme {
                AssistantScreen(
                    state = AssistantUiState(
                        question = "How do I say I am going to work in German?",
                        answer = AiAnswer(original = "I am going to work", translation = "Ich gehe zur Arbeit.", grammar = "Present tense"),
                    ),
                    speaking = false, notice = null, onQuestion = {}, onTarget = {}, onAsk = {}, onCancel = {}, onSpeak = {}, onDismissMessage = {},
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
