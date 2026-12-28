package com.learn.deutsch.features.words.vocabulary

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.database.SRS_DAYS
import com.learn.deutsch.database.VocabCard
import com.learn.deutsch.utils.components.AppTextField
import com.learn.deutsch.utils.components.LanguagePicker
import com.learn.deutsch.utils.components.SmallSwitch
import com.learn.deutsch.utils.components.SpeakIcon
import com.learn.deutsch.ui.theme.LernDeutschTheme

@Composable
fun VocabularyRoute(vm: VocabularyViewModel) {
    val cards by vm.cards.collectAsStateWithLifecycle()
    val reminder by vm.reminder.collectAsStateWithLifecycle()
    val nepaliEnabled by vm.nepaliEnabled.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()
    // Android 13+: the reminder needs the notification permission. Declined = reminder stays off.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setReminder(true)
    }
    val r = review
    val loadedCards = cards
    if (r != null) {
        BackHandler(onBack = vm::endReview)
        ReviewScreen(
            r,
            onReveal = vm::reveal,
            onAnswer = vm::answer,
            onSpeak = vm::speak,
            onClose = vm::endReview,
            onModeChange = vm::setReviewMode,
            nepaliEnabled = nepaliEnabled,
        )
    } else {
        if (loadedCards == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            VocabularyLibraryRoute(
                vm = vm,
                cards = loadedCards,
                nepaliEnabled = nepaliEnabled,
                reminder = reminder,
                now = System.currentTimeMillis(),
                onReview = { vm.startReview() },
                onSpeak = vm::speak,
                onReminder = { on ->
                    if (on && Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else vm.setReminder(on)
                },
            )
        }
    }
}

/** Saved words: review button, a strength grid (one square per card) and the word list. */
@Composable
fun VocabularyScreen(
    cards: List<VocabCard>?,
    reminder: Boolean,
    now: Long,
    onReview: () -> Unit,
    onAdd: (String, Language) -> Unit,
    onDelete: (Long) -> Unit,
    onSpeak: (VocabCard) -> Unit,
    onReminder: (Boolean) -> Unit,
) {
    if (cards == null) return // loading: nothing rather than a flash of "empty"
    var adding by rememberSaveable { mutableStateOf(false) }
    val due = cards.count { it.due <= now }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.vocab_stats, cards.size, due),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                IconButton(onClick = { adding = true }, modifier = Modifier.testTag("vocab_add")) {
                    Icon(Icons.Default.Add, stringResource(R.string.vocab_add))
                }
            }
        }
        item {
            Button(onClick = onReview, enabled = due > 0, modifier = Modifier.fillMaxWidth().testTag("vocab_review")) {
                Text(
                    if (due > 0) pluralStringResource(R.plurals.vocab_review, due, due)
                    else stringResource(R.string.vocab_all_done)
                )
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SmallSwitch(checked = reminder, onCheckedChange = onReminder)
                Text(stringResource(R.string.vocab_reminder), Modifier.padding(start = 8.dp))
            }
        }
        if (cards.isEmpty()) item {
            Text(stringResource(R.string.vocab_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else item { StrengthGrid(cards) }
        items(cards, key = { it.id }) { c -> VocabItem(c, onSpeak, onDelete) }
    }
    if (adding) AddWordDialog(onDismiss = { adding = false }, onSave = { w, l -> onAdd(w, l); adding = false })
}

/** One square per card, darker the better it is known (its Leitner box). */
@Composable
private fun StrengthGrid(cards: List<VocabCard>) {
    val color = MaterialTheme.colorScheme.primary
    FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        cards.forEach { c ->
            Box(
                Modifier.size(14.dp).background(
                    color.copy(alpha = 0.15f + 0.85f * c.box / SRS_DAYS.size),
                    MaterialTheme.shapes.extraSmall,
                )
            )
        }
    }
}

@Composable
private fun VocabItem(c: VocabCard, onSpeak: (VocabCard) -> Unit, onDelete: (Long) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${c.language.flag} ${c.display}", style = MaterialTheme.typography.titleSmall)
                if (c.meaning.isNotBlank()) Text(c.meaning, style = MaterialTheme.typography.bodyMedium)
                if (c.plural.isNotBlank()) Text(
                    stringResource(R.string.vocab_plural, c.plural),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { onSpeak(c) }) {
                SpeakIcon(VocabularyViewModel.speakId(c), stringResource(R.string.action_listen))
            }
            IconButton(onClick = { onDelete(c.id) }) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete)) }
        }
    }
}

@Composable
private fun AddWordDialog(onDismiss: () -> Unit, onSave: (String, Language) -> Unit) {
    var word by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable { mutableStateOf(Language.GERMAN) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vocab_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LanguagePicker(selected = language, onSelect = { language = it })
                AppTextField(
                    value = word,
                    onValueChange = { word = it },
                    modifier = Modifier.fillMaxWidth().testTag("vocab_word"),
                    placeholder = { Text(stringResource(R.string.vocab_word_hint)) },
                    singleLine = true,
                )
                Text(
                    stringResource(R.string.vocab_ai_fills),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(word, language) }, enabled = word.isNotBlank()) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Flashcard session: tap the card to see the back, then Know / Don't know. */
@Composable
fun ReviewScreen(
    state: ReviewState,
    onReveal: () -> Unit,
    onAnswer: (Boolean) -> Unit,
    onSpeak: (VocabCard) -> Unit,
    onClose: () -> Unit,
    onModeChange: (VocabularyStudyMode) -> Unit = {},
    nepaliEnabled: Boolean = true,
) {
    val card = state.queue.firstOrNull()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_close)) }
            Text(stringResource(R.string.vocab_review_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Text(
                pluralStringResource(R.plurals.vocab_left, state.queue.size, state.queue.size),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (listOf(
                VocabularyStudyMode.FLASHCARDS to R.string.vocab_mode_flashcards,
                VocabularyStudyMode.GERMAN_TO_ENGLISH to R.string.vocab_mode_german_to_english,
                VocabularyStudyMode.ENGLISH_TO_GERMAN to R.string.vocab_mode_english_to_german,
                VocabularyStudyMode.MULTIPLE_CHOICE to R.string.vocab_mode_multiple_choice,
                VocabularyStudyMode.FILL_BLANK to R.string.vocab_mode_fill_blank,
                VocabularyStudyMode.SPELLING to R.string.vocab_mode_spelling,
                VocabularyStudyMode.ARTICLE to R.string.vocab_mode_article,
                VocabularyStudyMode.VERB_FORMS to R.string.vocab_mode_verb_forms,
            ) + if (nepaliEnabled) listOf(VocabularyStudyMode.GERMAN_TO_NEPALI to R.string.vocab_mode_german_to_nepali) else emptyList())
                .forEach { (mode, label) ->
                FilterChip(
                    selected = state.mode == mode,
                    onClick = { onModeChange(mode) },
                    label = { Text(stringResource(label)) },
                )
            }
        }
        if (card == null) {
            Text(
                pluralStringResource(R.plurals.vocab_session_done, state.done, state.done),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onClose, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.action_done)) }
            return@Column
        }
        val front = when (state.mode) {
            VocabularyStudyMode.ENGLISH_TO_GERMAN -> card.meaning
            VocabularyStudyMode.SPELLING -> card.meaning
            VocabularyStudyMode.VERB_FORMS -> listOf(card.display, card.meaning).filter(String::isNotBlank).joinToString(" · ")
            VocabularyStudyMode.FILL_BLANK -> {
                val blanked = Regex(Regex.escape(card.word), RegexOption.IGNORE_CASE).replace(card.example, "_____")
                if (card.example.isBlank() || blanked == card.example) {
                    stringResource(R.string.vocab_no_answer_data)
                } else {
                    stringResource(R.string.vocab_example_blank, blanked)
                }
            }
            else -> card.display
        }
        val back = when (state.mode) {
            VocabularyStudyMode.ENGLISH_TO_GERMAN -> card.display
            VocabularyStudyMode.GERMAN_TO_NEPALI -> card.nepali
            else -> card.meaning
        }
        Card(
            Modifier.fillMaxWidth().weight(1f)
                .then(if (state.mode == VocabularyStudyMode.FLASHCARDS ||
                    state.mode == VocabularyStudyMode.GERMAN_TO_ENGLISH ||
                    state.mode == VocabularyStudyMode.ENGLISH_TO_GERMAN ||
                    state.mode == VocabularyStudyMode.GERMAN_TO_NEPALI
                ) Modifier.clickable(onClick = onReveal) else Modifier)
                .testTag("vocab_card")
        ) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Text(card.language.flag, style = MaterialTheme.typography.titleLarge)
                Text(front, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                IconButton(onClick = { onSpeak(card) }) {
                    SpeakIcon(VocabularyViewModel.speakId(card), stringResource(R.string.action_listen))
                }
                when (state.mode) {
                    VocabularyStudyMode.FLASHCARDS,
                    VocabularyStudyMode.GERMAN_TO_ENGLISH,
                    VocabularyStudyMode.ENGLISH_TO_GERMAN,
                    VocabularyStudyMode.GERMAN_TO_NEPALI -> {
                        if (!state.revealed) {
                            Text(stringResource(R.string.vocab_tap_to_reveal), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            HorizontalDivider()
                            Text(back.ifBlank { stringResource(R.string.vocab_no_answer_data) }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                            if (card.plural.isNotBlank()) Text(stringResource(R.string.vocab_plural, card.plural))
                            if (card.pronunciation.isNotBlank()) Text(
                                stringResource(R.string.vocab_pronunciation, card.pronunciation),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (card.example.isNotBlank()) Text(card.example, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        }
                    }
                    VocabularyStudyMode.MULTIPLE_CHOICE -> {
                        val choices = remember(card.id, state.allCards) {
                            val distractors = state.allCards.asSequence()
                                .filter { it.id != card.id && it.meaning.isNotBlank() }
                                .map { it.meaning }
                                .distinct()
                                .shuffled()
                                .take(3)
                            (listOf(card.meaning) + distractors).shuffled()
                        }
                        if (card.meaning.isBlank()) {
                            Text(stringResource(R.string.vocab_no_answer_data))
                        } else {
                            choices.forEach { choice ->
                                OutlinedButton(onClick = { onAnswer(choice == card.meaning) }, modifier = Modifier.fillMaxWidth()) {
                                    Text(choice)
                                }
                            }
                        }
                    }
                    VocabularyStudyMode.ARTICLE -> {
                        if (card.article.isBlank()) {
                            Text(stringResource(R.string.vocab_no_answer_data))
                        } else {
                            listOf("der", "die", "das").forEach { article ->
                                OutlinedButton(onClick = { onAnswer(article == card.article) }) { Text(article) }
                            }
                        }
                    }
                    VocabularyStudyMode.FILL_BLANK,
                    VocabularyStudyMode.SPELLING,
                    VocabularyStudyMode.VERB_FORMS -> {
                        ExerciseAnswer(card, state.mode, onAnswer)
                    }
                }
            }
        }
        if (state.mode == VocabularyStudyMode.FLASHCARDS ||
            state.mode == VocabularyStudyMode.GERMAN_TO_ENGLISH ||
            state.mode == VocabularyStudyMode.ENGLISH_TO_GERMAN ||
            state.mode == VocabularyStudyMode.GERMAN_TO_NEPALI
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { onAnswer(false) },
                    modifier = Modifier.weight(1f).testTag("vocab_dont_know"),
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.vocab_dont_know)) }
                Button(
                    onClick = { onAnswer(true) },
                    modifier = Modifier.weight(1f).testTag("vocab_know"),
                    shape = MaterialTheme.shapes.small,
                ) { Text(stringResource(R.string.vocab_know)) }
            }
        }
    }
}

@Composable
private fun ExerciseAnswer(card: VocabCard, mode: VocabularyStudyMode, onAnswer: (Boolean) -> Unit) {
    var answer by rememberSaveable(card.id, mode) { mutableStateOf("") }
    var checked by rememberSaveable(card.id, mode) { mutableStateOf(false) }
    var correct by rememberSaveable(card.id, mode) { mutableStateOf(false) }
    val expected = when (mode) {
        VocabularyStudyMode.VERB_FORMS -> stringResource(R.string.vocab_forms_answer, card.preterite, card.participleII)
        else -> if (mode == VocabularyStudyMode.FILL_BLANK || card.article.isBlank()) card.word else "${card.article} ${card.word}"
    }
    val promptAvailable = when (mode) {
        VocabularyStudyMode.FILL_BLANK -> card.example.isNotBlank()
        VocabularyStudyMode.SPELLING -> card.meaning.isNotBlank()
        VocabularyStudyMode.VERB_FORMS -> card.preterite.isNotBlank() && card.participleII.isNotBlank()
        else -> true
    }
    AppTextField(
        value = answer,
        onValueChange = { answer = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(if (mode == VocabularyStudyMode.VERB_FORMS) R.string.vocab_verb_answer_hint else R.string.vocab_answer_prompt)) },
        singleLine = true,
    )
    if (!promptAvailable) {
        Text(stringResource(R.string.vocab_no_answer_data))
    } else if (!checked) {
        Button(
            onClick = {
                correct = when (mode) {
                    VocabularyStudyMode.VERB_FORMS -> answer.split('|').map(String::trim).let {
                        it.size == 2 && it[0].equals(card.preterite, true) && it[1].equals(card.participleII, true)
                    }
                    else -> answer.trim().equals(expected, ignoreCase = true)
                }
                checked = true
            },
            enabled = answer.isNotBlank(),
        ) { Text(stringResource(R.string.vocab_check_answer)) }
    } else {
        Text(
            if (correct) stringResource(R.string.vocab_correct_answer)
            else stringResource(R.string.vocab_incorrect_answer, expected),
            color = if (correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Button(onClick = { onAnswer(correct) }) { Text(stringResource(R.string.vocab_next_card)) }
    }
}

private val previewCards = listOf(
    VocabCard(1, "Arbeit", Language.GERMAN, "work", "die", "Arbeiten", "AR-bite", "Ich gehe zur Arbeit. (I'm going to work.)", box = 3, due = 0, created = 0),
    VocabCard(2, "Hunger", Language.GERMAN, "hunger", "der", "", "HOONG-er", "", box = 0, due = 0, created = 0),
)

@PreviewLightDark
@Composable
private fun VocabularyScreenPreview() = LernDeutschTheme {
    Surface {
        VocabularyScreen(previewCards, reminder = true, now = 1, onReview = {}, onAdd = { _, _ -> }, onDelete = {}, onSpeak = {}, onReminder = {})
    }
}

@PreviewLightDark
@Composable
private fun ReviewScreenPreview() = LernDeutschTheme {
    Surface { ReviewScreen(ReviewState(previewCards, revealed = true), onReveal = {}, onAnswer = {}, onSpeak = {}, onClose = {}) }
}
