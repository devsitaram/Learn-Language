package com.learn.deutsch.features.settings.moreDetails.nouns

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R

/** Default text colour until answered, then primary when right and red when wrong. */
@Composable
private fun answerColor(picked: String?, article: String) = when (picked) {
    null -> MaterialTheme.colorScheme.onSurface
    article -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.error
}

/** der/die/das trainer: built-in nouns by topic, or the learner's saved Vocabulary nouns ("My words"). */
@Composable
fun LearnNouns(onBack: () -> Unit, vm: NounViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.grammar_back))
            }
            Text(
                stringResource(if (state.mine) R.string.nouns_mine_title else R.string.nouns_title),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (state.loading) return@Column Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.mine, onClick = { vm.open(!state.mine) },
                    label = { Text(stringResource(R.string.nouns_mine)) }, modifier = Modifier.testTag("nouns_mine"),
                )
                if (!state.mine) {
                    FilterChip(selected = state.topic == null, onClick = { vm.setTopic(null) }, label = { Text(stringResource(R.string.nouns_topic_all)) })
                    NounTopic.entries.forEach { t ->
                        FilterChip(selected = state.topic == t, onClick = { vm.setTopic(t) }, label = { Text(stringResource(t.label)) })
                    }
                }
            }
            val pool = state.pool.size
            Text(
                stringResource(R.string.nouns_stats, state.seenInPool, pool, state.progress.correct, state.progress.wrong, state.streak),
                style = MaterialTheme.typography.bodySmall,
            )
            LinearProgressIndicator(progress = { if (pool == 0) 0f else state.seenInPool.toFloat() / pool }, modifier = Modifier.fillMaxWidth())
            val noun = state.current ?: return@Column Text(
                stringResource(if (state.mine) R.string.nouns_mine_empty else R.string.nouns_empty),
                modifier = Modifier.testTag("nouns_empty"),
            )
            NounCard(noun, state.picked, vm::speak)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ARTICLES.forEach { a ->
                    val show = state.picked != null && (a == noun.article || a == state.picked)
                    if (show) Button(
                        onClick = {},
                        colors = ButtonDefaults.buttonColors(containerColor = answerColor(a, noun.article)),
                        modifier = Modifier.weight(1f),
                    ) { Text(a) }
                    else OutlinedButton(
                        onClick = { vm.answer(a) },
                        enabled = state.picked == null,
                        modifier = Modifier.weight(1f).testTag("nouns_$a"),
                    ) { Text(a, fontWeight = FontWeight.Bold) }
                }
            }
            state.picked?.let { picked ->
                Text(
                    stringResource(if (picked == noun.article) R.string.nouns_correct else R.string.nouns_wrong, noun.full),
                    color = answerColor(picked, noun.article),
                    style = MaterialTheme.typography.titleSmall,
                )
                articleHint(noun)?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
                Button(onClick = vm::next, modifier = Modifier.fillMaxWidth().testTag("nouns_next")) { Text(stringResource(R.string.nouns_next)) }
            }
        }
    }
}

@Composable
private fun NounCard(noun: LearnNoun, picked: String?, speak: (String) -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (picked == null) "___ ${noun.word}" else noun.full,
            style = MaterialTheme.typography.headlineMedium,
            color = answerColor(picked, noun.article),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        if (picked != null && noun.plural.isNotBlank()) Text(stringResource(R.string.nouns_plural, noun.plural), style = MaterialTheme.typography.bodyMedium)
        if (noun.en.isNotBlank()) Text(noun.en, style = MaterialTheme.typography.bodyLarge)
        if (noun.ne.isNotBlank()) Text(noun.ne, style = MaterialTheme.typography.bodyMedium)
        IconButton(onClick = { speak(if (picked == null) noun.word else noun.full) }) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.nouns_listen))
        }
    }
}
