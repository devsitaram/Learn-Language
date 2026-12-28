package com.learn.deutsch.features.settings.moreDetails.grammar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.utils.components.AppTextField

/** What the grammar screen shows; the deepest open thing wins. */
private sealed interface Page {
    data object Home : Page
    data object Bookmarks : Page
    data class Level(val level: GrammarLevel) : Page
    data class Lesson(val lesson: GrammarLesson) : Page
    data class Practice(val lesson: GrammarLesson, val session: GrammarSession) : Page
}

private fun GrammarUiState.page(): Page = when {
    open != null && session != null -> Page.Practice(open, session)
    open != null -> Page.Lesson(open)
    bookmarksOpen -> Page.Bookmarks
    level != null -> Page.Level(level)
    else -> Page.Home
}

/** Grammar Learning: levels A1–C2 → topics → lesson → practice → final quiz (marks the topic done). */
@Composable
fun LearnGrammar(onBack: () -> Unit, lesson: String? = null, vm: GrammarViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    // Opened for one lesson (Home's "Continue learning"): open it once, after loading.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.loading) {
        if (!state.loading && !opened) {
            opened = true
            state.order.firstOrNull { it.id == lesson }?.let(vm::openLesson)
        }
    }
    val back = { if (!vm.back()) onBack() }
    BackHandler(onBack = back)
    val page = state.page()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(4.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = back) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.grammar_back)
                )
            }
            Text(
                text = when (page) {
                    Page.Home -> stringResource(R.string.grammar_title)
                    Page.Bookmarks -> stringResource(R.string.grammar_bookmarks)
                    is Page.Level -> stringResource(page.level.label)
                    is Page.Lesson -> page.lesson.title
                    is Page.Practice -> stringResource(if (page.session.quiz) R.string.grammar_final_quiz else R.string.grammar_practice)
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (page is Page.Lesson) BookmarkButton(page.lesson.id in state.progress.bookmarks) {
                vm.toggleBookmark(
                    page.lesson.id
                )
            }
        }
        if (state.loading) return@Column Box(
            Modifier.fillMaxSize(),
            Alignment.Center
        ) { CircularProgressIndicator() }
        AnimatedContent(
            targetState = page,
            contentKey = {
                when (it) {
                    is Page.Practice -> "practice"
                    is Page.Lesson -> "lesson ${it.lesson.id}"
                    is Page.Level -> "level ${it.level}"
                    else -> it.toString()
                }
            },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "grammar_page",
        ) { p ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val inner = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                when (p) {
                    Page.Home -> HomePage(state, vm, inner)
                    Page.Bookmarks -> BookmarksPage(state, vm, inner)
                    is Page.Level -> LevelPage(p.level, state, vm, inner)
                    is Page.Lesson -> LessonPage(p.lesson, state, vm, inner)
                    is Page.Practice -> PracticePage(p.session, vm, inner)
                }
            }
        }
    }
}

@Composable
private fun HomePage(state: GrammarUiState, vm: GrammarViewModel, modifier: Modifier) =
    LazyColumn(
        modifier.testTag("grammar_home"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.grammar_subtitle),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.grammar_progress) + " · ${state.percent}%",
                        style = MaterialTheme.typography.labelLarge
                    )
                    LinearProgressIndicator(
                        progress = { state.percent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat(
                            label = stringResource(R.string.grammar_current_level),
                            value = state.current.name,
                            modifier = Modifier.weight(1f)
                        )
                        Stat(
                            label = stringResource(R.string.grammar_completed),
                            value = "${state.done}/${state.total}",
                            modifier = Modifier.weight(1f)
                        )
                        Stat(
                            label = stringResource(R.string.grammar_streak),
                            value = "🔥 ${state.streak}",
                            modifier = Modifier.weight(1f)
                        )
                        Stat(
                            label = stringResource(R.string.grammar_accuracy),
                            value = "${state.progress.accuracy}%",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        state.continueLesson?.let { next ->
            item {
                Button(onClick = { vm.openLesson(next) }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.grammar_continue, next.title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        val weak = weakTopics(state.order, state.progress).filter { it.ready }
        if (weak.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.grammar_needs_work),
                    style = MaterialTheme.typography.titleSmall
                )
                weak.forEach {
                    AssistChip(
                        onClick = { vm.openLesson(it) },
                        label = { Text(it.title, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
            }
        }
        item {
            OutlinedButton(
                onClick = { vm.openBookmarks(true) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(imageVector = Icons.Default.Bookmark, null, Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.grammar_bookmarks) + " (${state.progress.bookmarks.size})",
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.grammar_levels),
                style = MaterialTheme.typography.titleSmall
            )
        }
        items(GrammarLevel.entries.size) { i -> LevelCard(GrammarLevel.entries[i], state, vm) }
    }

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) =
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2)
    }

@Composable
private fun LevelCard(level: GrammarLevel, state: GrammarUiState, vm: GrammarViewModel) {
    val total = state.lessons[level].orEmpty().size
    val done = state.levelDone(level)
    Card(
        onClick = { vm.openLevel(level) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("grammar_level_${level.name}")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(level.label),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
            Text(
                stringResource(R.string.grammar_lessons_count, done, total),
                style = MaterialTheme.typography.labelMedium
            )
            LinearProgressIndicator(
                progress = { if (total == 0) 0f else done / total.toFloat() },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// level

@Composable
private fun LevelPage(
    level: GrammarLevel,
    state: GrammarUiState,
    vm: GrammarViewModel,
    modifier: Modifier
) =
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(state.lessons[level].orEmpty(), key = { _, l -> l.id }) { i, lesson ->
            val done = lesson.id in state.progress.completed
            Card(
                onClick = { vm.openLesson(lesson) },
                enabled = lesson.ready,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("grammar_topic_${lesson.id}")
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "${i + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Column(Modifier.weight(1f)) {
                        Text(lesson.title, style = MaterialTheme.typography.titleSmall)
                        val sub = when {
                            !lesson.ready -> stringResource(R.string.grammar_coming_soon)
                            done -> stringResource(
                                R.string.grammar_best,
                                state.progress.scores[lesson.id] ?: 0
                            )

                            else -> null
                        }
                        sub?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    when {
                        done -> Icon(
                            Icons.Default.CheckCircle,
                            stringResource(R.string.grammar_completed),
                            tint = MaterialTheme.colorScheme.primary
                        )

                        lesson.ready -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                    }
                }
            }
        }
    }

// lesson

@Composable
private fun LessonPage(
    lesson: GrammarLesson,
    state: GrammarUiState,
    vm: GrammarViewModel,
    modifier: Modifier
) = LazyColumn(
    modifier.testTag("grammar_lesson"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp)
) {
    item {
        Text(
            stringResource(R.string.grammar_flow, PASS_SCORE),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    item { TextCard(stringResource(R.string.grammar_in_nepali), lesson.ne) }
    item { TextCard(stringResource(R.string.grammar_in_english), lesson.en) }
    item {
        TextCard(
            stringResource(R.string.grammar_rule),
            lesson.rule,
            MaterialTheme.colorScheme.primaryContainer
        )
    }
    item {
        TextCard(
            stringResource(R.string.grammar_formula),
            lesson.formula,
            MaterialTheme.colorScheme.secondaryContainer,
            bold = true
        )
    }
    item { TextCard(stringResource(R.string.grammar_usage), lesson.usage) }
    items(lesson.tables.size) { GrammarTableView(lesson.tables[it]) }
    item { Heading(stringResource(R.string.grammar_examples)) }
    items(lesson.examples.size) { i ->
        val key = "${lesson.id}#$i"
        ExampleCard(lesson.examples[i], key, key in state.progress.bookmarks, vm)
    }
    item { Heading(stringResource(R.string.grammar_mistakes)) }
    items(lesson.mistakes.size) { MistakeCard(lesson.mistakes[it]) }
    item {
        TextCard(
            title = stringResource(R.string.grammar_notes),
            text = lesson.notes.joinToString("\n") { "• $it" }
        )
    }
    item {
        state.progress.scores[lesson.id]?.let {
            Text(
                text = stringResource(R.string.grammar_best, it),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { vm.start(quiz = false) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("grammar_practice")
            ) {
                Text(text = stringResource(R.string.grammar_practice))
            }
            Button(
                onClick = { vm.start(quiz = true) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("grammar_quiz")
            ) {
                Text(stringResource(R.string.grammar_final_quiz))
            }
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))

@Composable
private fun TextCard(
    title: String,
    text: String,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    bold: Boolean = false
) {
    if (text.isBlank()) return
    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (bold) FontWeight.SemiBold else null
            )
        }
    }
}

/** A grammar table; wide tables scroll sideways. */
@Composable
private fun GrammarTableView(table: GrammarTable) = OutlinedCard(Modifier.fillMaxWidth()) {
    Column(
        Modifier
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        (listOf(table.headers) + table.rows).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { cell ->
                    Text(
                        cell, Modifier.width(118.dp),
                        style = if (r == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
                        fontWeight = if (r == 0) FontWeight.SemiBold else null,
                        color = if (r == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExampleCard(
    e: GrammarExample,
    key: String,
    saved: Boolean,
    vm: GrammarViewModel,
    onClick: (() -> Unit)? = null
) = Card(
    Modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
) {
    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 12.dp, end = 4.dp)) {
        Column(
            Modifier
                .weight(1f)
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                e.de,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(e.en, style = MaterialTheme.typography.bodySmall)
            Text(
                e.ne,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = { vm.speak(e.de, key) }) {
            Icon(
                Icons.AutoMirrored.Filled.VolumeUp,
                stringResource(R.string.grammar_listen)
            )
        }
        BookmarkButton(saved) { vm.toggleBookmark(key) }
    }
}

@Composable
private fun BookmarkButton(saved: Boolean, onClick: () -> Unit) = IconButton(onClick = onClick) {
    Icon(
        imageVector = if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
        contentDescription = stringResource(if (saved) R.string.grammar_unbookmark else R.string.grammar_bookmark),
        tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MistakeCard(m: GrammarMistake) = OutlinedCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "✗ ${m.wrong}",
            color = MaterialTheme.colorScheme.error,
            textDecoration = TextDecoration.LineThrough,
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            "✓ ${m.right}",
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            m.why,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ---------------------------------------------------------------- practice and quiz

@Composable
private fun PracticePage(s: GrammarSession, vm: GrammarViewModel, modifier: Modifier) {
    if (s.finished) return Summary(s, vm, modifier)
    val e = s.current
    LazyColumn(
        modifier.testTag("grammar_exercise"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(e.type.label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.grammar_question, s.index + 1, s.exercises.size),
                    style = MaterialTheme.typography.labelMedium
                )
            }
            LinearProgressIndicator(
                progress = { (s.index + 1f) / s.exercises.size },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = e.prompt,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (e.type == ExerciseType.FROM_GERMAN) IconButton(
                        onClick = { vm.speak(e.prompt, "grammar_prompt") }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = stringResource(R.string.grammar_listen)
                        )
                    }
                }
            }
        }
        item { Answer(s, vm) }
        s.result?.let { ok -> item { Feedback(ok, e, s.input, vm) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (s.result == null) {
                    Button(
                        onClick = vm::check,
                        enabled = s.input.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("grammar_check")
                    ) {
                        Text(stringResource(R.string.grammar_check))
                    }
                } else {
                    if (!s.result && !s.quiz) OutlinedButton(
                        onClick = vm::retry,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.grammar_try_again))
                    }
                    Button(
                        onClick = vm::next,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("grammar_next")
                    ) { Text(stringResource(R.string.grammar_next)) }
                }
            }
        }
    }
}

@Composable
private fun Answer(s: GrammarSession, vm: GrammarViewModel) {
    val e = s.current
    when (e.type) {
        ExerciseType.MCQ, ExerciseType.ARTICLE, ExerciseType.FROM_GERMAN -> Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            e.options.forEach { option ->
                val chosen = s.input == option
                val color = when {
                    s.result != null && option == e.answer -> MaterialTheme.colorScheme.primary
                    s.result == false && chosen -> MaterialTheme.colorScheme.error
                    chosen -> MaterialTheme.colorScheme.secondary
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                OutlinedCard(
                    onClick = { vm.choose(option) },
                    border = BorderStroke(
                        if (chosen || (s.result != null && option == e.answer)) 2.dp else 1.dp,
                        color
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = option,
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }

        ExerciseType.ARRANGE -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                FlowRow(
                    modifier = Modifier
                        .padding(12.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (s.picked.isEmpty()) Text("…", Modifier.padding(8.dp))
                    s.picked.forEach { i ->
                        FilterChip(
                            selected = true,
                            onClick = { vm.pick(i) },
                            label = { Text(e.options[i]) })
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                e.options.indices.filter { it !in s.picked }.forEach { i ->
                    AssistChip(onClick = { vm.pick(i) }, label = { Text(e.options[i]) })
                }
            }
        }

        ExerciseType.FILL, ExerciseType.CORRECT, ExerciseType.TO_GERMAN -> AppTextField(
            value = s.input,
            onValueChange = vm::type,
            placeholder = { Text(stringResource(R.string.grammar_type_answer)) },
            singleLine = e.type == ExerciseType.FILL,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.check() }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("grammar_input"),
        )
    }
}

@Composable
private fun Feedback(ok: Boolean, e: Exercise, input: String, vm: GrammarViewModel) = Card(
    colors = CardDefaults.cardColors(
        containerColor = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
    ),
    modifier = Modifier
        .fillMaxWidth()
        .testTag("grammar_feedback"),
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(if (ok) R.string.grammar_correct else R.string.grammar_wrong),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (!ok) {
            Text(
                text = stringResource(R.string.grammar_your_answer, input),
                style = MaterialTheme.typography.bodySmall
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.grammar_answer, e.answer),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (e.type in GERMAN_ANSWERS) IconButton(
                    onClick = { vm.speak(e.answer, "grammar_answer") }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.VolumeUp,
                        stringResource(R.string.grammar_listen)
                    )
                }
            }
        }
        Text(text = e.explanation, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Exercise types whose answer is a whole German sentence, worth listening to. */
private val GERMAN_ANSWERS =
    setOf(ExerciseType.ARRANGE, ExerciseType.CORRECT, ExerciseType.TO_GERMAN)

@Composable
private fun Summary(s: GrammarSession, vm: GrammarViewModel, modifier: Modifier) =
    LazyColumn(
        modifier.testTag("grammar_summary"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (!s.quiz || s.passed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.grammar_score, s.score),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        when {
                            !s.quiz -> stringResource(R.string.grammar_practice_done)
                            s.passed -> stringResource(R.string.grammar_passed)
                            else -> stringResource(R.string.grammar_failed, PASS_SCORE)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (s.mistakes.isNotEmpty()) {
            item { Heading(stringResource(R.string.grammar_review)) }
            items(s.mistakes.size) { i ->
                val m = s.mistakes[i]
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(m.prompt, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "✓ ${m.answer}",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = m.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    !s.quiz -> Button(
                        onClick = { vm.start(quiz = true) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.grammar_final_quiz)) }

                    s.passed -> Button(
                        onClick = vm::openNext,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("grammar_next_lesson")
                    ) { Text(stringResource(R.string.grammar_next_lesson)) }

                    else -> Button(
                        onClick = { vm.start(quiz = true) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.grammar_try_again)) }
                }
                OutlinedButton(onClick = vm::endSession, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(R.string.grammar_back_lesson))
                }
            }
        }
    }

// bookmarks

@Composable
private fun BookmarksPage(state: GrammarUiState, vm: GrammarViewModel, modifier: Modifier) {
    val byId = state.order.associateBy { it.id }
    // "<id>" is a whole lesson, "<id>#<n>" one of its examples.
    val items = state.progress.bookmarks.sorted().mapNotNull { key ->
        val lesson = byId[key.substringBefore('#')] ?: return@mapNotNull null
        Triple(
            key,
            lesson,
            key.substringAfter('#', "").toIntOrNull()?.let { lesson.examples.getOrNull(it) })
    }
    if (items.isEmpty()) return Text(
        text = stringResource(R.string.grammar_no_bookmarks),
        modifier = modifier.padding(32.dp),
        style = MaterialTheme.typography.bodyMedium
    )
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(items.size) { i ->
            val [key, lesson, example] = items[i]
            if (example != null) ExampleCard(
                e = example,
                key = key,
                saved = true,
                vm = vm,
                onClick = { vm.openLesson(lesson) }
            ) else Card(onClick = { vm.openLesson(lesson) }, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 12.dp)
                    ) {
                        Text(text = lesson.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = lesson.rule,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BookmarkButton(saved = true) { vm.toggleBookmark(key) }
                }
            }
        }
    }
}
