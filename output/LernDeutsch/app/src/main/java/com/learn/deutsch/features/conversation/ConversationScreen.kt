package com.learn.deutsch.features.conversation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.learn.deutsch.R
import com.learn.deutsch.features.assistant.AssistantRoute
import com.learn.deutsch.features.assistant.AssistantViewModel
import com.learn.deutsch.presentation.translate.TranslateRoute
import com.learn.deutsch.presentation.translate.TranslateViewModel
import com.learn.deutsch.utils.components.SlidingScreens
import com.learn.deutsch.utils.core.Language

/**
 * "Translate", "Speech", "Talk with AI", "Coach" and "Assistant" tabs, under one shared title.
 * [page] is hoisted so History can open Translate.
 */
@Composable
fun ConversationRoute(
    page: Int,
    onPage: (Int) -> Unit,
    translateVm: TranslateViewModel,
    storyVm: StoryViewModel,
    assistantVm: AssistantViewModel,
    aiVm: AiConversationViewModel,
    coachVm: CoachViewModel,
    onSaveWord: (String, Language, String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.conversation_title),
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        PrimaryScrollableTabRow(selectedTabIndex = page, edgePadding = 8.dp) {
            listOf(
                R.string.tab_translate,
                R.string.conversation_tab_story,
                R.string.conversation_tab_ai,
                R.string.conversation_tab_coach,
                R.string.tab_assistant,
            ).forEachIndexed { i, label ->
                Tab(
                    selected = page == i,
                    onClick = {
                        // All tabs share one microphone and speaker: a hidden tab must not keep using them.
                        if (page != i) {
                            storyVm.stopActiveVoice()
                            aiVm.stopActiveVoice()
                            coachVm.stopActiveVoice()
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
                1 -> AiSpeechRoute(storyVm)
                2 -> AiConversationRoute(aiVm)
                3 -> CoachRoute(coachVm)
                else -> AssistantRoute(assistantVm, onSaveWord)
            }
        }
    }
}
