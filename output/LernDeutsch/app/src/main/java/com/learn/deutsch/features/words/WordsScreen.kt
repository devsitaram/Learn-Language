package com.learn.deutsch.features.words

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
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
import com.learn.deutsch.database.HistoryEntry
import com.learn.deutsch.features.words.history.HistoryRoute
import com.learn.deutsch.features.words.history.HistoryViewModel
import com.learn.deutsch.features.words.vocabulary.VocabularyRoute
import com.learn.deutsch.features.words.vocabulary.VocabularyViewModel
import com.learn.deutsch.utils.components.SlidingScreens

/** "Words" tab: Vocabulary (flashcards) and History sub-tabs under one title. */
@Composable
fun WordsRoute(vocabVm: VocabularyViewModel, historyVm: HistoryViewModel, onReuse: (HistoryEntry) -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.tab_words),
            Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        PrimaryTabRow(selectedTabIndex = page) {
            listOf(R.string.vocab_title, R.string.history_title).forEachIndexed { i, label ->
                Tab(selected = page == i, onClick = { page = i }, text = { Text(stringResource(label)) })
            }
        }
        SlidingScreens(page, order = { it }) { page ->
            if (page == 0) VocabularyRoute(vocabVm) else HistoryRoute(historyVm, onReuse, showTitle = false)
        }
    }
}