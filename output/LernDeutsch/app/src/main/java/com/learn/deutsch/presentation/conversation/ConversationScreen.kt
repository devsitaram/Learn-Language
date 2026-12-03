package com.learn.deutsch.presentation.conversation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.learn.deutsch.R
import com.learn.deutsch.presentation.game.GameRoute
import com.learn.deutsch.presentation.game.GameViewModel

/** "Talk with AI", "Coach", "AI Speech" and "Games" tabs, under one shared title. */
@Composable
fun ConversationRoute(
    aiVm: AiConversationViewModel,
    coachVm: CoachViewModel,
    storyVm: StoryViewModel,
    gameVm: GameViewModel,
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.conversation_title),
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        PrimaryScrollableTabRow(selectedTabIndex = page, edgePadding = 8.dp) {
            listOf(
                R.string.conversation_tab_ai,
                R.string.conversation_tab_coach,
                R.string.conversation_tab_story,
                R.string.conversation_tab_game,
            ).forEachIndexed { i, label ->
                Tab(
                    selected = page == i,
                    onClick = {
                        // All tabs share one microphone and speaker: a hidden tab must not keep using them.
                        if (page != i) {
                            aiVm.stopActiveVoice()
                            coachVm.stopActiveVoice()
                            storyVm.stopActiveVoice()
                            gameVm.stopVoice()
                        }
                        page = i
                    },
                    text = { Text(stringResource(label)) },
                )
            }
        }
        when (page) {
            0 -> AiConversationRoute(aiVm)
            1 -> CoachRoute(coachVm)
            2 -> AiSpeechRoute(storyVm)
            else -> GameRoute(gameVm)
        }
    }
}
