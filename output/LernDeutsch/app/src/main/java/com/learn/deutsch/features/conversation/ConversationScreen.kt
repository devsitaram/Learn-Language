package com.learn.deutsch.features.conversation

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
import com.learn.deutsch.utils.components.SlidingScreens
import com.learn.deutsch.features.conversation.quiz.QuizRoute
import com.learn.deutsch.features.conversation.quiz.QuizViewModel
import com.learn.deutsch.features.conversation.exam.ExamRoute
import com.learn.deutsch.features.conversation.exam.ExamViewModel

/** "Talk with AI", "Coach", "Quiz" and "Test & Exam" tabs, under one shared title. */
@Composable
fun ConversationRoute(
    aiVm: AiConversationViewModel,
    coachVm: CoachViewModel,
    quizVm: QuizViewModel,
    examVm: ExamViewModel,
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.conversation_title),
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        PrimaryScrollableTabRow(selectedTabIndex = page, edgePadding = 8.dp) {
            listOf(
                R.string.conversation_tab_ai,
                R.string.conversation_tab_coach,
                R.string.conversation_tab_game,
                R.string.conversation_tab_exam,
            ).forEachIndexed { i, label ->
                Tab(
                    selected = page == i,
                    onClick = {
                        // All tabs share one microphone and speaker: a hidden tab must not keep using them.
                        if (page != i) {
                            aiVm.stopActiveVoice()
                            coachVm.stopActiveVoice()
                            quizVm.stopVoice()
                            examVm.stopVoice() // the exam itself keeps running (its time too)
                        }
                        page = i
                    },
                    text = { Text(stringResource(label)) },
                )
            }
        }
        SlidingScreens(page, order = { it }) { page ->
            when (page) {
                0 -> AiConversationRoute(aiVm)
                1 -> CoachRoute(coachVm)
                2 -> QuizRoute(quizVm)
                else -> ExamRoute(examVm)
            }
        }
    }
}
