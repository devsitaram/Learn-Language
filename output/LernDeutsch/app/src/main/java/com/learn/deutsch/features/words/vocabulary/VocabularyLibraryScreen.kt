package com.learn.deutsch.features.words.vocabulary

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.database.VocabCard
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.components.AppSnackbarMessage
import com.learn.deutsch.utils.components.AppTextField
import com.learn.deutsch.utils.components.SnackbarTone
import com.learn.deutsch.utils.components.rememberSnackbarDispatcher
import com.learn.deutsch.utils.components.SpeakIcon
import java.util.Locale

private data class BulkVocabularyEntry(
    val word: String,
    val meaning: String,
    val nepali: String,
    val article: String,
)

@Composable
fun VocabularyLibraryRoute(
    vm: VocabularyViewModel,
    cards: List<VocabCard>,
    nepaliEnabled: Boolean,
    reminder: Boolean,
    now: Long,
    onReview: () -> Unit,
    onSpeak: (VocabCard) -> Unit,
    onReminder: (Boolean) -> Unit,
) {
    val showSnackbar = rememberSnackbarDispatcher()
    val imports by vm.importState.collectAsStateWithLifecycle()
    val savedText = stringResource(R.string.vocab_saved)
    val exportedText = stringResource(R.string.vocab_exported)
    val operationFailedText = stringResource(R.string.vocab_operation_failed)
    val notices = vm.notice
    val importResultText = stringResource(R.string.vocab_import_result)

    LaunchedEffect(vm) {
        notices.collect { notice ->
            when (notice) {
                is VocabularyNotice.Imported -> showSnackbar(
                    AppSnackbarMessage(
                        String.format(
                            importResultText,
                            notice.saved,
                            notice.duplicates
                        ),
                        SnackbarTone.SUCCESS,
                    )
                )

                VocabularyNotice.Exported -> showSnackbar(
                    AppSnackbarMessage(
                        exportedText,
                        SnackbarTone.SUCCESS
                    )
                )

                is VocabularyNotice.Failed -> showSnackbar(
                    AppSnackbarMessage(
                        "$operationFailedText ${notice.message}",
                        SnackbarTone.ERROR
                    )
                )
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.importFiles(uris)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.export(uri)
    }

    VocabularyLibraryScreen(
        cards = cards,
        nepaliEnabled = nepaliEnabled,
        now = now,
        reminder = reminder,
        onReview = onReview,
        onSave = {
            vm.saveDetails(it)
            showSnackbar(AppSnackbarMessage(savedText, SnackbarTone.SUCCESS))
        },
        onDelete = vm::delete,
        onSpeak = onSpeak,
        onReminder = onReminder,
        onImport = {
            importLauncher.launch(
                arrayOf(
                    "text/*",
                    "application/pdf",
                    "application/msword",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "image/*",
                )
            )
        },
        onExport = { exportLauncher.launch("LernDeutsch-vocabulary.csv") },
    )
    imports?.let { state ->
        if (state.extracting) {
            AlertDialog(
                onDismissRequest = vm::cancelImport,
                title = { Text(stringResource(R.string.vocab_importing)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LinearProgressIndicator(
                            progress = { state.progress?.fraction ?: 0f },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Text(
                            text = state.progress?.let { progress ->
                                stringResource(
                                    R.string.vocab_import_progress,
                                    progress.finished,
                                    progress.total,
                                    progress.filename,
                                    (progress.fraction * 100).toInt(),
                                )
                            } ?: stringResource(R.string.vocab_import_starting)
                        )

                    }
                },
                confirmButton = { TextButton(onClick = vm::cancelImport) { Text(stringResource(R.string.action_cancel)) } },
            )
        } else {
            ImportReviewDialog(
                state = state,
                nepaliEnabled = nepaliEnabled,
                onToggle = vm::toggleImportSelection,
                onEdit = vm::editImportedEntry,
                onCancel = vm::cancelImport,
                onConfirm = vm::confirmImport,
            )
        }
    }
}

private enum class VocabFilter { ALL, NEW, LEARNING, LEARNED, FAVORITES }
private enum class VocabSort { RECENT, ALPHABETICAL }

@Composable
private fun VocabularyLibraryScreen(
    cards: List<VocabCard>,
    nepaliEnabled: Boolean,
    now: Long,
    reminder: Boolean,
    onReview: () -> Unit,
    onSave: (VocabCard) -> Unit,
    onDelete: (Long) -> Unit,
    onSpeak: (VocabCard) -> Unit,
    onReminder: (Boolean) -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(VocabFilter.ALL) }
    var category by rememberSaveable { mutableStateOf("") }
    var wordTypeFilter by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(VocabSort.RECENT) }
    var editing by remember { mutableStateOf<VocabCard?>(null) }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var bulk by rememberSaveable { mutableStateOf(false) }
    val due = cards.count { it.due <= now }
    val categories = remember(cards) { cards.map { it.category }.filter(String::isNotBlank).distinct().sorted() }
    val wordTypes = remember(cards) { cards.map { it.wordType }.filter(String::isNotBlank).distinct().sorted() }
    val shownCards = remember(cards, query, filter, category, wordTypeFilter, sort) {
        cards.asSequence()
            .filter {
                val normalized = query.trim().lowercase(Locale.ROOT)
                normalized.isEmpty() || (listOf(it.word, it.display, it.meaning) + if (nepaliEnabled) listOf(it.nepali) else emptyList()).any {
                    it.lowercase(Locale.ROOT).contains(normalized)
                }
            }
            .filter { category.isEmpty() || it.category == category }
            .filter { wordTypeFilter.isEmpty() || it.wordType.equals(wordTypeFilter, ignoreCase = true) }
            .filter {
                when (filter) {
                    VocabFilter.ALL -> true
                    VocabFilter.NEW -> it.learningStatus == "NEW"
                    VocabFilter.LEARNING -> it.learningStatus == "LEARNING"
                    VocabFilter.LEARNED -> it.learningStatus == "LEARNED"
                    VocabFilter.FAVORITES -> it.favorite
                }
            }
            .let { seq ->
                when (sort) {
                    VocabSort.RECENT -> seq.sortedByDescending { it.created }
                    VocabSort.ALPHABETICAL -> seq.sortedBy { it.word.lowercase(Locale.ROOT) }
                }
            }
            .toList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                stringResource(R.string.vocab_library_stats, cards.size, cards.count { it.learningStatus == "LEARNED" }, cards.count { it.learningStatus != "LEARNED" }, cards.count { it.favorite }),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onReview, enabled = due > 0, modifier = Modifier.weight(1f)) {
                    Text(if (due > 0) stringResource(R.string.vocab_review_due, due) else stringResource(R.string.vocab_all_done))
                }
                OutlinedButton(onClick = { sort = if (sort == VocabSort.RECENT) VocabSort.ALPHABETICAL else VocabSort.RECENT }) {
                    Text(stringResource(if (sort == VocabSort.RECENT) R.string.vocab_sort_alpha else R.string.vocab_sort_recent))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onImport, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.FileUpload, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.vocab_import), Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = onExport, enabled = cards.isNotEmpty(), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.FileDownload, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.vocab_export), Modifier.padding(start = 6.dp))
                }
            }
        }
        item {
            Text(stringResource(R.string.vocab_import_formats), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.vocab_reminder), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                androidx.compose.material3.Switch(checked = reminder, onCheckedChange = onReminder)
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Default.Search, null) },
                placeholder = { Text(stringResource(R.string.vocab_search)) },
                singleLine = true,
            )
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    VocabFilter.ALL to R.string.vocab_filter_all,
                    VocabFilter.NEW to R.string.vocab_filter_new,
                    VocabFilter.LEARNING to R.string.vocab_filter_learning,
                    VocabFilter.LEARNED to R.string.vocab_filter_learned,
                    VocabFilter.FAVORITES to R.string.vocab_filter_favorites,
                ).forEach { pair ->
                    val (choice, label) = pair
                    FilterChip(selected = filter == choice, onClick = { filter = choice }, label = { Text(stringResource(label)) })
                }
            }
        }
        if (categories.isNotEmpty()) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = category.isEmpty(), onClick = { category = "" }, label = { Text(stringResource(R.string.vocab_filter_all_topics)) })
                    categories.forEach { topic ->
                        FilterChip(selected = category == topic, onClick = { category = if (category == topic) "" else topic }, label = { Text(topic) })
                    }
                }
            }
        }
        if (wordTypes.isNotEmpty()) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = wordTypeFilter.isEmpty(), onClick = { wordTypeFilter = "" }, label = { Text(stringResource(R.string.vocab_filter_all_types)) })
                    wordTypes.forEach { value ->
                        FilterChip(
                            selected = wordTypeFilter == value,
                            onClick = { wordTypeFilter = if (wordTypeFilter == value) "" else value },
                            label = { WordTypeText(value) },
                        )
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { editing = null; showEditor = true; bulk = false }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.vocab_add), Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = { bulk = true }) { Text(stringResource(R.string.vocab_add_multiple)) }
            }
        }
        if (cards.isEmpty()) {
            item {
                Text(stringResource(R.string.vocab_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (shownCards.isEmpty()) {
            item {
                Text(stringResource(R.string.vocab_no_matches), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(shownCards, key = VocabCard::id) { card ->
                VocabularyEntryCard(
                    card = card,
                    nepaliEnabled = nepaliEnabled,
                    onSpeak = { onSpeak(card) },
                    onEdit = { editing = card; showEditor = true },
                    onDelete = { onDelete(card.id) },
                    onFavorite = { onSave(card.copy(favorite = !card.favorite)) },
                    onStatus = {
                        val status = when (card.learningStatus) {
                            "NEW" -> "LEARNING"
                            "LEARNING" -> "LEARNED"
                            else -> "NEW"
                        }
                        val box = when (status) {
                            "LEARNED" -> com.learn.deutsch.database.SRS_DAYS.size
                            "LEARNING" -> 1
                            else -> 0
                        }
                        val interval = when (status) {
                            "LEARNED" -> com.learn.deutsch.database.SRS_DAYS.last()
                            "LEARNING" -> 1
                            else -> 0
                        }
                        onSave(card.copy(learningStatus = status, box = box, due = now + interval * 86_400_000L))
                    },
                )
            }
        }
    }
    if (showEditor) {
        VocabularyEditorDialog(
            initial = editing,
            nepaliEnabled = nepaliEnabled,
            onDismiss = { showEditor = false },
            onSave = { card -> onSave(card); showEditor = false },
        )
    }
    if (bulk) {
        BulkVocabularyDialog(
            onDismiss = { bulk = false },
            onSave = { entries ->
                val nowAdded = System.currentTimeMillis()
                entries.forEach { (word, meaning, nepali, article) ->
                    onSave(
                        VocabCard(
                            word = word,
                            language = Language.GERMAN,
                            meaning = meaning,
                            nepali = nepali,
                            article = article,
                            due = nowAdded,
                            created = nowAdded,
                        )
                    )
                }
                bulk = false
            },
        )
    }
}

@Composable
private fun VocabularyEntryCard(
    card: VocabCard,
    nepaliEnabled: Boolean,
    onSpeak: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onFavorite: () -> Unit,
    onStatus: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onEdit)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(card.display, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (card.meaning.isNotBlank()) Text(card.meaning, style = MaterialTheme.typography.bodyMedium)
                    if (nepaliEnabled && card.nepali.isNotBlank()) Text(card.nepali, style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = onFavorite) {
                    Icon(if (card.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, stringResource(R.string.vocab_favorite))
                }
                IconButton(onClick = onSpeak) {
                    SpeakIcon(VocabularyViewModel.speakId(card), stringResource(R.string.action_listen))
                }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete)) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (card.wordType.isNotBlank()) AssistChip(onClick = {}, label = { WordTypeText(card.wordType) })
                if (card.category.isNotBlank()) AssistChip(onClick = {}, label = { Text(card.category) })
                AssistChip(
                    onClick = onStatus,
                    label = { Text(stringResource(statusLabel(card.learningStatus))) },
                )
            }
            if (card.plural.isNotBlank()) Text(stringResource(R.string.vocab_plural, card.plural), style = MaterialTheme.typography.bodySmall)
            if (card.example.isNotBlank()) Text(card.example, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun statusLabel(status: String): Int = when (status) {
    "LEARNED" -> R.string.vocab_filter_learned
    "LEARNING" -> R.string.vocab_filter_learning
    else -> R.string.vocab_filter_new
}

@Composable
private fun WordTypeText(value: String) {
    val label = when (value.lowercase(Locale.ROOT)) {
        "noun", "nomen" -> R.string.vocab_type_noun
        "verb" -> R.string.vocab_type_verb
        "adjective", "adjektiv" -> R.string.vocab_type_adjective
        "adverb" -> R.string.vocab_type_adverb
        "phrase", "ausdruck" -> R.string.vocab_type_phrase
        "other", "andere" -> R.string.vocab_type_other
        else -> null
    }
    if (label == null) Text(value) else Text(stringResource(label))
}

@Composable
private fun VocabularyEditorDialog(
    initial: VocabCard?,
    nepaliEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (VocabCard) -> Unit,
    stateKey: String = initial?.id?.toString().orEmpty(),
) {
    var word by rememberSaveable(stateKey) { mutableStateOf(initial?.word.orEmpty()) }
    var meaning by rememberSaveable(stateKey) { mutableStateOf(initial?.meaning.orEmpty()) }
    var nepali by rememberSaveable(stateKey) { mutableStateOf(initial?.nepali.orEmpty()) }
    var type by rememberSaveable(stateKey) { mutableStateOf(initial?.wordType.orEmpty()) }
    var article by rememberSaveable(stateKey) { mutableStateOf(initial?.article.orEmpty()) }
    var plural by rememberSaveable(stateKey) { mutableStateOf(initial?.plural.orEmpty()) }
    var infinitive by rememberSaveable(stateKey) { mutableStateOf(initial?.infinitive.orEmpty()) }
    var preterite by rememberSaveable(stateKey) { mutableStateOf(initial?.preterite.orEmpty()) }
    var participle by rememberSaveable(stateKey) { mutableStateOf(initial?.participleII.orEmpty()) }
    var example by rememberSaveable(stateKey) { mutableStateOf(initial?.example.orEmpty()) }
    var exampleEnglish by rememberSaveable(stateKey) { mutableStateOf(initial?.exampleEnglish.orEmpty()) }
    var exampleNepali by rememberSaveable(stateKey) { mutableStateOf(initial?.exampleNepali.orEmpty()) }
    var category by rememberSaveable(stateKey) { mutableStateOf(initial?.category.orEmpty()) }
    var status by rememberSaveable(stateKey) { mutableStateOf(initial?.learningStatus ?: "NEW") }
    var favorite by rememberSaveable(stateKey) { mutableStateOf(initial?.favorite ?: false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.vocab_add else R.string.vocab_edit)) },
        text = {
            Column(
                Modifier.widthIn(max = 560.dp).heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VocabularyField(word, { word = it }, R.string.vocab_german, true)
                VocabularyField(meaning, { meaning = it }, R.string.vocab_english)
                if (nepaliEnabled) VocabularyField(nepali, { nepali = it }, R.string.vocab_nepali)
                Text(stringResource(R.string.vocab_word_type), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "Noun" to R.string.vocab_type_noun,
                        "Verb" to R.string.vocab_type_verb,
                        "Adjective" to R.string.vocab_type_adjective,
                        "Adverb" to R.string.vocab_type_adverb,
                        "Phrase" to R.string.vocab_type_phrase,
                        "Other" to R.string.vocab_type_other,
                    ).forEach { (value, label) ->
                        FilterChip(selected = type == value, onClick = { type = if (type == value) "" else value }, label = { Text(stringResource(label)) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VocabularyField(article, { article = it }, R.string.vocab_article, modifier = Modifier.weight(1f))
                    VocabularyField(plural, { plural = it }, R.string.vocab_plural_label, modifier = Modifier.weight(1f))
                }
                VocabularyField(infinitive, { infinitive = it }, R.string.vocab_infinitive)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VocabularyField(preterite, { preterite = it }, R.string.vocab_preterite, modifier = Modifier.weight(1f))
                    VocabularyField(participle, { participle = it }, R.string.vocab_participle_ii, modifier = Modifier.weight(1f))
                }
                VocabularyField(example, { example = it }, R.string.vocab_example)
                VocabularyField(exampleEnglish, { exampleEnglish = it }, R.string.vocab_example_english)
                VocabularyField(exampleNepali, { exampleNepali = it }, R.string.vocab_example_nepali)
                VocabularyField(category, { category = it }, R.string.vocab_category)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    stringArrayResource(R.array.vocab_topics).forEach { topic ->
                        FilterChip(selected = category == topic, onClick = { category = topic }, label = { Text(topic) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.vocab_status), Modifier.weight(1f))
                    TextButton(onClick = { favorite = !favorite }) {
                        Icon(if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null)
                        Text(stringResource(R.string.vocab_favorite))
                    }
                }
                listOf("NEW", "LEARNING", "LEARNED").forEach { value ->
                    Row(Modifier.fillMaxWidth().clickable { status = value }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = status == value, onClick = { status = value })
                        Text(stringResource(statusLabel(value)))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val created = initial?.created ?: System.currentTimeMillis()
                    val box = when (status) {
                        "LEARNED" -> com.learn.deutsch.database.SRS_DAYS.size
                        "LEARNING" -> 1
                        else -> 0
                    }
                    val enteredWord = word.trim()
                    val articlePrefix = Regex("^(der|die|das)\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(enteredWord)
                    val savedArticle = article.trim().ifBlank { articlePrefix?.groupValues?.get(1)?.lowercase().orEmpty() }
                    val isNoun = savedArticle.isNotBlank() || type.equals("Noun", true) || type.equals("Nomen", true)
                    val savedWord = (articlePrefix?.groupValues?.get(2) ?: enteredWord).let {
                        if (isNoun) it.replaceFirstChar { first -> first.titlecase(Locale.GERMAN) } else it
                    }
                    onSave(
                        (initial ?: VocabCard(word = word.trim(), language = Language.GERMAN, due = created, created = created)).copy(
                            word = savedWord,
                            language = Language.GERMAN,
                            meaning = meaning.trim(),
                            nepali = nepali.trim(),
                            wordType = type,
                            article = savedArticle,
                            plural = plural.trim(),
                            infinitive = infinitive.trim(),
                            preterite = preterite.trim(),
                            participleII = participle.trim(),
                            example = example.trim(),
                            exampleEnglish = exampleEnglish.trim(),
                            exampleNepali = exampleNepali.trim(),
                            category = category.trim(),
                            learningStatus = status,
                            favorite = favorite,
                            box = box,
                            due = System.currentTimeMillis() + when (status) {
                                "LEARNED" -> com.learn.deutsch.database.SRS_DAYS.last() * 86_400_000L
                                "LEARNING" -> 86_400_000L
                                else -> 0L
                            },
                        )
                    )
                },
                enabled = word.isNotBlank(),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun VocabularyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: Int,
    capitalize: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    AppTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(stringResource(label)) },
        keyboardOptions = KeyboardOptions(capitalization = if (capitalize) androidx.compose.ui.text.input.KeyboardCapitalization.Sentences else androidx.compose.ui.text.input.KeyboardCapitalization.None),
        singleLine = true,
    )
}

@Composable
private fun BulkVocabularyDialog(onDismiss: () -> Unit, onSave: (List<BulkVocabularyEntry>) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val entries = remember(input) {
        input.lineSequence().mapNotNull { line ->
            val fields = line.split('|', limit = 3).map(String::trim)
            if (fields.firstOrNull().isNullOrBlank()) null else {
                val parts = Regex("^(der|die|das)\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(fields[0])
                val article = parts?.groupValues?.get(1)?.lowercase().orEmpty()
                val word = parts?.groupValues?.get(2) ?: fields[0]
                BulkVocabularyEntry(word, fields.getOrElse(1) { "" }, fields.getOrElse(2) { "" }, article)
            }
        }.toList()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vocab_add_multiple)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.vocab_bulk_help), style = MaterialTheme.typography.bodySmall)
                AppTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    placeholder = { Text("das Auto | car | गाडी") },
                    singleLine = false,
                )
                Text(stringResource(R.string.vocab_bulk_count, entries.size), style = MaterialTheme.typography.labelMedium)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(entries) }, enabled = entries.isNotEmpty()) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun ImportReviewDialog(
    state: VocabularyImportState,
    nepaliEnabled: Boolean,
    onToggle: (Int) -> Unit,
    onEdit: (Int, ImportedVocabularyEntry) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    var editingIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.vocab_import_review, state.entries.size)) },
        text = {
            Column(
                Modifier.widthIn(max = 560.dp).heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.vocab_import_accuracy_note), style = MaterialTheme.typography.bodySmall)
                state.errors.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                state.entries.forEachIndexed { index, entry ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onToggle(index) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(checked = index in state.selected, onCheckedChange = { onToggle(index) })
                        Column {
                            Text(if (entry.article.isBlank()) entry.word else "${entry.article} ${entry.word}")
                            if (entry.meaning.isNotBlank()) Text(entry.meaning, style = MaterialTheme.typography.bodySmall)
                            if (nepaliEnabled && entry.nepali.isNotBlank()) Text(entry.nepali, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(
                            onClick = {
                                editingIndex = index
                            },
                        ) { Text(stringResource(R.string.vocab_correct)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = state.selected.isNotEmpty()) {
                Text(stringResource(R.string.vocab_import_selected, state.selected.size))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) } },
    )
    editingIndex?.let { index ->
        val entry = state.entries[index]
        VocabularyEditorDialog(
            initial = entry.toCard(),
            nepaliEnabled = nepaliEnabled,
            onDismiss = { editingIndex = null },
            onSave = { card ->
                onEdit(
                    index,
                    ImportedVocabularyEntry(
                        word = card.word,
                        meaning = card.meaning,
                        nepali = card.nepali,
                        article = card.article,
                        wordType = card.wordType,
                        plural = card.plural,
                        infinitive = card.infinitive,
                        preterite = card.preterite,
                        participleII = card.participleII,
                        example = card.example,
                        exampleEnglish = card.exampleEnglish,
                        exampleNepali = card.exampleNepali,
                        category = card.category,
                        learningStatus = card.learningStatus,
                        favorite = card.favorite,
                        created = card.created,
                    ),
                )
                editingIndex = null
            },
            stateKey = "import:$index",
        )
    }
}

private fun ImportedVocabularyEntry.toCard(): VocabCard {
    val now = System.currentTimeMillis()
    return VocabCard(
        word = word,
        language = Language.GERMAN,
        meaning = meaning,
        article = article,
        plural = plural,
        due = now,
        created = created ?: now,
        nepali = nepali,
        wordType = wordType,
        infinitive = infinitive,
        preterite = preterite,
        participleII = participleII,
        example = example,
        exampleEnglish = exampleEnglish,
        exampleNepali = exampleNepali,
        category = category,
        learningStatus = learningStatus,
        favorite = favorite,
    )
}
