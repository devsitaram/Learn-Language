package com.learn.deutsch.features.conversation.exam

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.asString
import com.learn.deutsch.utils.components.TypingDots
import com.learn.deutsch.utils.components.rememberMicPermissionGate
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.learn.deutsch.utils.core.catchingNonCancel
import com.learn.deutsch.utils.components.AppSnackbarMessage
import com.learn.deutsch.utils.components.SnackbarTone
import com.learn.deutsch.utils.components.rememberSnackbarDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Conversation → "Test & Exam": exam preparation with AI-written practice exams (see [ExamViewModel]). */
@Composable
fun ExamRoute(vm: ExamViewModel) {
    val s by vm.state.collectAsStateWithLifecycle()
    // The microphone and voice are shared with the other tabs.
    DisposableEffect(vm) { onDispose { vm.stopVoice() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.stopVoice() }
    BackHandler(enabled = s.screen !in setOf(ExamScreen.DASHBOARD, ExamScreen.PREPARING, ExamScreen.MARKING)) { vm.back() }

    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (s.screen) {
                ExamScreen.DASHBOARD -> Dashboard(s, vm)
                ExamScreen.SETUP -> s.config?.let { Setup(it, s, vm) }
                ExamScreen.PREPARING -> s.config?.let { c ->
                    Busy(stringResource(R.string.exam_preparing, s.preparing?.let { stringResource(it.title(c.kind)) }.orEmpty(), s.prepared + 1, c.skills.size))
                }
                ExamScreen.SESSION -> s.session?.let { Session(it, s, vm) }
                ExamScreen.MARKING -> Busy(stringResource(R.string.exam_marking))
                ExamScreen.RESULT -> s.result?.let { Result(it, vm) }
                ExamScreen.REVIEW -> s.result?.let { Review(it, vm) }
                ExamScreen.HISTORY -> History(s.results, vm)
            }
        }
    }
}

/** Section name in the exam's own terms: Hören, Lesen, … for German exams. */
private fun Skill.title(kind: ExamKind) = if (kind.language == Language.GERMAN) germanLabel else label

// --- Dashboard and setup ---------------------------------------------------------------------

@Composable
private fun Dashboard(s: ExamUiState, vm: ExamViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.exam_dashboard_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = vm::showHistory) {
            Icon(Icons.Default.History, contentDescription = null)
            Text(stringResource(R.string.history_title), Modifier.padding(start = 4.dp))
        }
    }
    Disclaimer(stringResource(R.string.exam_disclaimer))

    s.session?.let { session ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.exam_in_progress), style = MaterialTheme.typography.labelMedium)
                    Text(examName(session.config), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(R.string.exam_time_left, clock(session.deadline - System.currentTimeMillis())),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Button(onClick = vm::continueExam) { Text(stringResource(R.string.exam_continue)) }
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf( Language.GERMAN, Language.ENGLISH).forEach { l ->
            FilterChip(
                selected = s.language == l,
                onClick = { vm.chooseLanguage(l) },
                label = { Text("${l.flag} ${stringResource(l.nameRes)}") },
            )
        }
    }
    ExamKind.entries.filter { it.language == s.language }.forEach { kind ->
        Card(onClick = { vm.chooseExam(kind) }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(kind.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(kind.description), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    (kind.sections.map { stringResource(it.title(kind)) } + kind.levels.joinToString(" · ").ifEmpty { null }).filterNotNull().joinToString("  ·  "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun Setup(c: ExamConfig, s: ExamUiState, vm: ExamViewModel) {
    BackRow(stringResource(c.kind.title), vm::back)
    Text(stringResource(c.kind.description), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

    OutlinedTextField(
        value = c.candidate,
        onValueChange = { name -> vm.updateConfig { it.copy(candidate = name.take(40)) } },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(stringResource(R.string.exam_candidate)) },
    )

    if (c.kind.levels.isNotEmpty()) {
        Label(stringResource(R.string.exam_level))
        Chips(c.kind.levels, c.level, { it }) { level -> vm.updateConfig { it.copy(level = level) } }
    } else {
        Label(stringResource(R.string.exam_difficulty))
        val labels = Difficulty.entries.associateWith { stringResource(it.label) }
        Chips(Difficulty.entries, c.difficulty, { labels.getValue(it) }) { d -> vm.updateConfig { it.copy(difficulty = d) } }
    }

    Label(stringResource(R.string.exam_mode))
    ExamMode.entries.forEach { mode ->
        Row(
            Modifier.fillMaxWidth().selectable(selected = c.mode == mode, role = Role.RadioButton) { vm.updateConfig { it.copy(mode = mode) } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = c.mode == mode, onClick = null)
            Column(Modifier.padding(start = 8.dp)) {
                Text(stringResource(mode.label), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(mode.description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (c.mode == ExamMode.SECTION) {
        Label(stringResource(R.string.exam_section))
        val labels = c.kind.sections.associateWith { stringResource(it.title(c.kind)) }
        Chips(c.kind.sections, c.section, { labels.getValue(it) }) { skill -> vm.updateConfig { it.copy(section = skill) } }
    }
    Label(stringResource(R.string.exam_duration))
    val minutes = c.mode.minutes.associateWith { stringResource(R.string.automate_minutes, it) }
    Chips(c.mode.minutes, c.minutes, { minutes.getValue(it) }) { m -> vm.updateConfig { it.copy(minutes = m) } }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(examName(c), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.exam_summary, c.totalQuestions, c.minutes, c.skills.map { stringResource(it.title(c.kind)) }.joinToString()),
                style = MaterialTheme.typography.bodyMedium,
            )
            HorizontalDivider()
            Text(stringResource(R.string.exam_instructions_title), style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.exam_instructions), style = MaterialTheme.typography.bodySmall)
        }
    }
    s.error?.let { Text(it.asString(), color = MaterialTheme.colorScheme.error) }
    Button(onClick = vm::start, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.exam_start)) }
}

// --- The exam ---------------------------------------------------------------------------------

@Composable
private fun Session(session: ExamSession, s: ExamUiState, vm: ExamViewModel) {
    val q = session.questions.getOrNull(session.current) ?: return
    val total = session.questions.size
    var showNav by remember { mutableStateOf(false) }

    // Header: exam, timer (red in the last 2 minutes) and Submit.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(examName(session.config), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(q.skill.title(session.config.kind)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        val late = s.remainingMs < 2 * 60_000
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (late) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Timer, contentDescription = null, Modifier.size(18.dp))
                Text(clock(s.remainingMs), Modifier.padding(start = 4.dp), fontWeight = FontWeight.SemiBold)
            }
        }
        TextButton(onClick = vm::requestSubmit) { Text(stringResource(R.string.exam_submit)) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.exam_question_of, session.current + 1, total), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { showNav = true }) { Text(stringResource(R.string.exam_questions)) }
    }
    LinearProgressIndicator(progress = { (session.current + 1f) / total }, modifier = Modifier.fillMaxWidth())

    QuestionCard(q, session, s, vm)

    // Previous · Mark for review · Next
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { vm.goTo(session.current - 1) }, enabled = session.current > 0) { Text(stringResource(R.string.exam_previous)) }
        Spacer(Modifier.weight(1f))
        val marked = q.id in session.marked
        IconButton(onClick = { vm.toggleMark(q.id) }) {
            Icon(
                if (marked) Icons.Default.Flag else Icons.Outlined.Flag,
                contentDescription = stringResource(R.string.exam_mark),
                tint = if (marked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.weight(1f))
        if (session.current < total - 1) Button(onClick = { vm.goTo(session.current + 1) }) { Text(stringResource(R.string.exam_next)) }
        else Button(onClick = vm::requestSubmit) { Text(stringResource(R.string.exam_submit)) }
    }
    if (session.usedBackup) Text(stringResource(R.string.exam_backup_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    if (showNav) NavigationDialog(session, onGo = { vm.goTo(it); showNav = false }, onDismiss = { showNav = false })
    if (s.confirmSubmit) AlertDialog(
        onDismissRequest = vm::cancelSubmit,
        title = { Text(stringResource(R.string.exam_submit_title)) },
        text = {
            Text(stringResource(R.string.exam_submit_text, session.answers.count { it.value.isNotBlank() }, total, session.marked.size))
        },
        confirmButton = { Button(onClick = { vm.submit() }) { Text(stringResource(R.string.exam_submit)) } },
        dismissButton = { TextButton(onClick = vm::cancelSubmit) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun QuestionCard(q: ExamQuestion, session: ExamSession, s: ExamUiState, vm: ExamViewModel) {
    val answer = session.answers[q.id].orEmpty()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(q.format, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            if (q.instructions.isNotBlank()) Text(q.instructions, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (q.skill) {
                // Listening: heard, never shown; at most twice.
                Skill.LISTENING -> {
                    val left = MAX_PLAYS - (session.plays[q.id] ?: 0)
                    OutlinedButton(onClick = { vm.play(q) }, enabled = left > 0) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                        Text(stringResource(R.string.exam_play, left), Modifier.padding(start = 6.dp))
                    }
                }
                Skill.READING -> if (q.passage.isNotBlank()) Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                    Text(q.passage, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                }
                else -> {}
            }
            Text(q.prompt, style = MaterialTheme.typography.titleMedium)
            when (q.type) {
                QuestionType.MULTIPLE_CHOICE, QuestionType.TRUE_FALSE_NOT_GIVEN -> Column {
                    q.options.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = answer == option, role = Role.RadioButton) { vm.answer(q.id, option) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = answer == option, onClick = null)
                            Text(option, Modifier.padding(start = 8.dp))
                        }
                    }
                }
                QuestionType.FILL_IN -> OutlinedTextField(
                    value = answer, onValueChange = { vm.answer(q.id, it) }, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text(stringResource(R.string.exam_answer_hint)) },
                )
                QuestionType.WRITING -> OutlinedTextField(
                    value = answer, onValueChange = { vm.answer(q.id, it) }, modifier = Modifier.fillMaxWidth(),
                    minLines = 8, label = { Text(stringResource(R.string.exam_answer_hint)) },
                    supportingText = {
                        val words = wordCount(answer)
                        Text(if (q.minWords > 0) stringResource(R.string.exam_words_min, words, q.minWords) else stringResource(R.string.exam_words, words))
                    },
                )
                QuestionType.SPEAKING -> Speaking(q, answer, s.recording, vm)
                QuestionType.REORDER -> Reorder(q, answer) { vm.answer(q.id, it) }
            }
        }
    }
}

@Composable
private fun Speaking(q: ExamQuestion, answer: String, recording: Boolean, vm: ExamViewModel) {
    val withMic = rememberMicPermissionGate()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = { withMic { vm.toggleRecording(q) } }) {
            Icon(if (recording) Icons.Default.Stop else Icons.Default.Mic, contentDescription = null)
            Text(stringResource(if (recording) R.string.action_stop else R.string.exam_record), Modifier.padding(start = 6.dp))
        }
        if (answer.isNotBlank() && !recording) TextButton(onClick = { vm.clearAnswer(q.id) }) { Text(stringResource(R.string.action_clear)) }
    }
    if (recording) TypingDots()
    if (answer.isNotBlank()) Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
        Text(answer, Modifier.padding(12.dp).fillMaxWidth())
    }
    Text(stringResource(R.string.exam_transcript_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Re-order paragraphs: the items in their current order (mixed up until the first move), each with
 * ↑ and ↓. Every move saves the new order (one item per line) as the answer.
 */
@Composable
private fun Reorder(q: ExamQuestion, answer: String, onOrder: (String) -> Unit) {
    val order = answer.takeIf { it.isNotBlank() }?.lines() ?: q.options
    fun move(from: Int, to: Int) {
        if (to !in order.indices) return
        onOrder(order.toMutableList().apply { add(to, removeAt(from)) }.joinToString("\n"))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        order.forEachIndexed { i, item ->
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}.", fontWeight = FontWeight.SemiBold)
                    Text(item, Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    Column {
                        IconButton(onClick = { move(i, i - 1) }, enabled = i > 0) {
                            Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.exam_move_up))
                        }
                        IconButton(onClick = { move(i, i + 1) }, enabled = i < order.lastIndex) {
                            Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.exam_move_down))
                        }
                    }
                }
            }
        }
    }
}

/** All questions as numbers: answered filled, marked for review flagged, the current one outlined. */
@Composable
private fun NavigationDialog(session: ExamSession, onGo: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.exam_questions)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    session.questions.forEachIndexed { i, q ->
                        val answered = !session.answers[q.id].isNullOrBlank()
                        val marked = q.id in session.marked
                        Surface(
                            onClick = { onGo(i) },
                            shape = CircleShape,
                            color = when {
                                marked -> MaterialTheme.colorScheme.tertiaryContainer
                                answered -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = if (i == session.current) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) { Text("${i + 1}") }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Legend(MaterialTheme.colorScheme.primaryContainer, stringResource(R.string.exam_answered))
                    Legend(MaterialTheme.colorScheme.tertiaryContainer, stringResource(R.string.exam_marked))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

@Composable
private fun Legend(color: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(12.dp).background(color, CircleShape))
    Text(text, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelSmall)
}

// --- Result, review, history --------------------------------------------------------------

@Composable
private fun Result(r: ExamResult, vm: ExamViewModel) {
    BackRow(stringResource(R.string.exam_result_title), vm::back)
    val passed = r.passed
    // The marksheet: who, what, when, and the score.
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(examName(r.config), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            InfoLine(stringResource(R.string.exam_candidate_label), r.config.candidate.ifBlank { "—" })
            InfoLine(stringResource(R.string.exam_date), DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.date)))
            InfoLine(stringResource(R.string.exam_time_taken), clock(r.durationMs))
            InfoLine(stringResource(R.string.exam_marks), "${marks(r.marksObtained)} / ${r.marksTotal}")
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${r.percent}%", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = scoreColor(r.percent))
                Spacer(Modifier.width(12.dp))
                Surface(shape = RoundedCornerShape(8.dp), color = when (passed) {
                    true -> MaterialTheme.colorScheme.primaryContainer
                    false -> MaterialTheme.colorScheme.errorContainer
                    null -> MaterialTheme.colorScheme.secondaryContainer
                }) {
                    Text(
                        stringResource(when (passed) { true -> R.string.exam_passed; false -> R.string.exam_needs_improvement; null -> R.string.exam_practice_score }),
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            if (r.autoSubmitted) Text(stringResource(R.string.exam_auto_submitted), style = MaterialTheme.typography.bodySmall)
            Disclaimer(stringResource(R.string.exam_result_disclaimer))
        }
    }

    Section(stringResource(R.string.exam_sections)) {
        r.sections.forEach { sec ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(sec.skill.title(r.config.kind)), Modifier.weight(1f))
                Text("${marks(sec.marks)} / ${sec.max} · ${sec.percent}%", style = MaterialTheme.typography.bodySmall)
            }
            LinearProgressIndicator(
                progress = { sec.percent / 100f },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = scoreColor(sec.percent),
            )
        }
    }

    Section(stringResource(R.string.exam_analysis)) {
        val best = r.sections.maxByOrNull { it.percent }
        val worst = r.sections.minByOrNull { it.percent }
        if (best != null && worst != null && r.sections.size > 1) {
            Text(stringResource(R.string.exam_strongest, stringResource(best.skill.title(r.config.kind))))
            Text(stringResource(R.string.exam_weakest, stringResource(worst.skill.title(r.config.kind))))
        }
        val objective = r.marks.filter { it.correct != null }
        if (objective.isNotEmpty()) Text(stringResource(R.string.exam_accuracy, objective.count { it.correct == true } * 100 / objective.size))
        criterionAverage(r, "grammar")?.let { Text(stringResource(R.string.exam_grammar_score, it)) }
        criterionAverage(r, "vocabulary")?.let { Text(stringResource(R.string.exam_vocabulary_score, it)) }
    }

    if (!r.aiAssessed) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.exam_not_assessed))
            Button(onClick = { vm.assessAgain(r) }) { Text(stringResource(R.string.exam_assess_again)) }
        }
    }

    r.report?.let { report ->
        Section(stringResource(R.string.exam_report)) {
            if (report.summary.isNotBlank()) Text(report.summary)
            Bullets(stringResource(R.string.exam_strengths), report.strengths)
            Bullets(stringResource(R.string.exam_improvements), report.improvements)
            Bullets(stringResource(R.string.exam_vocab_list), report.vocabulary)
            Bullets(stringResource(R.string.exam_grammar_list), report.grammar)
            Bullets(stringResource(R.string.exam_study), report.study)
        }
    }

    // PDF: written off the main thread, then Android's share menu (save to Files, print, send).
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val showSnackbar = rememberSnackbarDispatcher()
    val pdfError = stringResource(R.string.exam_pdf_error)
    val blocks = pdfBlocks(r)
    val fileName = "LinguaAI-exam-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.ROOT).format(Date(r.date)) + ".pdf"
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = vm::review) { Text(stringResource(R.string.exam_review)) }
        OutlinedButton(onClick = {
            scope.launch {
                catchingNonCancel { withContext(Dispatchers.IO) { writePdf(context, blocks, fileName) } }
                    .onSuccess { sharePdf(context, it) }
                    .onFailure { showSnackbar(AppSnackbarMessage(pdfError, SnackbarTone.ERROR)) }
            }
        }) { Text(stringResource(R.string.exam_pdf)) }
        OutlinedButton(onClick = { vm.retake(r) }) { Text(stringResource(R.string.exam_retake)) }
        if (r.sections.size > 1) OutlinedButton(onClick = { vm.practiseWeakest(r) }) { Text(stringResource(R.string.exam_practise_weak)) }
        OutlinedButton(onClick = vm::showHistory) { Text(stringResource(R.string.history_title)) }
        TextButton(onClick = vm::back) { Text(stringResource(R.string.exam_dashboard)) }
    }
}

/** The marksheet as PDF blocks: the result, sections, analysis, AI report and every answer. */
@Composable
private fun pdfBlocks(r: ExamResult): List<PdfBlock> {
    val kind = r.config.kind
    val blocks = mutableListOf(
        PdfBlock.Title(stringResource(R.string.exam_result_title)),
        PdfBlock.Line(examName(r.config), bold = true),
        PdfBlock.Line("${stringResource(R.string.exam_candidate_label)}: ${r.config.candidate.ifBlank { "—" }}"),
        PdfBlock.Line("${stringResource(R.string.exam_date)}: ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.date))}"),
        PdfBlock.Line("${stringResource(R.string.exam_time_taken)}: ${clock(r.durationMs)}"),
        PdfBlock.Line("${stringResource(R.string.exam_marks)}: ${marks(r.marksObtained)} / ${r.marksTotal}"),
        PdfBlock.Line(
            "${r.percent} % · " + stringResource(
                when (r.passed) { true -> R.string.exam_passed; false -> R.string.exam_needs_improvement; null -> R.string.exam_practice_score },
            ),
            bold = true,
        ),
    )
    if (r.autoSubmitted) blocks += PdfBlock.Line(stringResource(R.string.exam_auto_submitted), small = true)
    blocks += PdfBlock.Line(stringResource(R.string.exam_result_disclaimer), small = true)

    blocks += PdfBlock.Heading(stringResource(R.string.exam_sections))
    r.sections.forEach { blocks += PdfBlock.Bar("${stringResource(it.skill.title(kind))} (${marks(it.marks)} / ${it.max})", it.percent) }

    blocks += PdfBlock.Heading(stringResource(R.string.exam_analysis))
    val best = r.sections.maxByOrNull { it.percent }
    val worst = r.sections.minByOrNull { it.percent }
    if (best != null && worst != null && r.sections.size > 1) {
        blocks += PdfBlock.Line(stringResource(R.string.exam_strongest, stringResource(best.skill.title(kind))))
        blocks += PdfBlock.Line(stringResource(R.string.exam_weakest, stringResource(worst.skill.title(kind))))
    }
    val objective = r.marks.filter { it.correct != null }
    if (objective.isNotEmpty()) blocks += PdfBlock.Line(stringResource(R.string.exam_accuracy, objective.count { it.correct == true } * 100 / objective.size))
    if (!r.aiAssessed) blocks += PdfBlock.Line(stringResource(R.string.exam_not_assessed))

    r.report?.let { report ->
        blocks += PdfBlock.Heading(stringResource(R.string.exam_report))
        if (report.summary.isNotBlank()) blocks += PdfBlock.Line(report.summary)
        listOf(
            R.string.exam_strengths to report.strengths, R.string.exam_improvements to report.improvements,
            R.string.exam_vocab_list to report.vocabulary, R.string.exam_grammar_list to report.grammar,
            R.string.exam_study to report.study,
        ).filter { it.second.isNotEmpty() }.forEach { (title, items) ->
            blocks += PdfBlock.Line(stringResource(title), bold = true)
            items.forEach { blocks += PdfBlock.Line("• $it") }
        }
    }

    blocks += PdfBlock.Heading(stringResource(R.string.exam_review))
    r.questions.forEachIndexed { i, q ->
        val m = r.marks.firstOrNull { it.questionId == q.id }
        blocks += PdfBlock.Line("${i + 1}. ${stringResource(q.skill.title(kind))} · ${q.format} — ${m?.let { "${marks(it.marks)} / ${it.max}" }.orEmpty()}", bold = true)
        blocks += PdfBlock.Line(q.prompt)
        blocks += PdfBlock.Line(stringResource(R.string.exam_your_answer, r.answers[q.id].orEmpty().ifBlank { stringResource(R.string.exam_no_answer) }))
        if (q.objective && m?.correct == false) blocks += PdfBlock.Line(stringResource(R.string.exam_correct_answer, q.answer))
        if (!m?.feedback.isNullOrBlank()) blocks += PdfBlock.Line(m.feedback, small = true)
    }
    return blocks
}

@Composable
private fun Review(r: ExamResult, vm: ExamViewModel) {
    BackRow(stringResource(R.string.exam_review), vm::back)
    r.questions.forEachIndexed { i, q ->
        val m = r.marks.firstOrNull { it.questionId == q.id }
        val given = r.answers[q.id].orEmpty()
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}. ${stringResource(q.skill.title(r.config.kind))} · ${q.format}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    m?.let {
                        Text("${marks(it.marks)} / ${it.max}", fontWeight = FontWeight.SemiBold, color = when (it.correct) {
                            true -> MaterialTheme.colorScheme.primary
                            false -> MaterialTheme.colorScheme.error
                            null -> scoreColor(if (it.max == 0) 0 else (it.marks * 100 / it.max).toInt())
                        })
                    }
                }
                Text(q.prompt, style = MaterialTheme.typography.titleSmall)
                if (q.skill == Skill.LISTENING && q.passage.isNotBlank()) Text("“${q.passage}”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.exam_your_answer, given.ifBlank { stringResource(R.string.exam_no_answer) }), style = MaterialTheme.typography.bodyMedium)
                if (q.objective && m?.correct == false) Text(stringResource(R.string.exam_correct_answer, q.answer), color = MaterialTheme.colorScheme.primary)
                if (q.explanation.isNotBlank()) Text(q.explanation, style = MaterialTheme.typography.bodySmall)
                m?.criteria?.takeIf { it.isNotEmpty() }?.let { c ->
                    Text(c.entries.joinToString(" · ") { "${it.key.replaceFirstChar(Char::uppercase)} ${it.value}/10" }, style = MaterialTheme.typography.labelMedium)
                }
                if (!m?.feedback.isNullOrBlank()) Text(m.feedback, style = MaterialTheme.typography.bodyMedium)
                if (!m?.correction.isNullOrBlank()) {
                    Text(stringResource(R.string.exam_correction), style = MaterialTheme.typography.labelMedium)
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                        Text(m.correction, Modifier.padding(12.dp).fillMaxWidth(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun History(results: List<ExamResult>, vm: ExamViewModel) {
    BackRow(stringResource(R.string.history_title), vm::back)
    if (results.isEmpty()) {
        Text(stringResource(R.string.exam_history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (results.size > 1) Section(stringResource(R.string.exam_trend)) { Trend(results.take(12).reversed().map { it.percent }) }
    results.forEach { r ->
        Card(onClick = { vm.openResult(r) }, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(examName(r.config), fontWeight = FontWeight.SemiBold)
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.date)) + " · " + clock(r.durationMs),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        r.sections.map { "${stringResource(it.skill.title(r.config.kind))} ${it.percent}%" }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Text("${r.percent}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = scoreColor(r.percent))
                IconButton(onClick = { vm.deleteResult(r) }) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete)) }
            }
        }
    }
}

/** Percentages over time (oldest left), 0–100 %. */
@Composable
private fun Trend(points: List<Int>) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        listOf(0f, 0.5f, 1f).forEach { y -> drawLine(grid, Offset(0f, size.height * y), Offset(size.width, size.height * y)) }
        val step = size.width / (points.size - 1).coerceAtLeast(1)
        val at = { i: Int -> Offset(i * step, size.height * (1 - points[i] / 100f)) }
        val path = Path().apply { points.indices.forEach { i -> if (i == 0) moveTo(at(i).x, at(i).y) else lineTo(at(i).x, at(i).y) } }
        drawPath(path, line, style = Stroke(width = 3.dp.toPx()))
        points.indices.forEach { drawCircle(line, 4.dp.toPx(), at(it)) }
    }
}

// --- Small parts --------------------------------------------------------------------------

@Composable
private fun Busy(text: String) = Column(
    Modifier.fillMaxWidth().padding(top = 64.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    TypingDots()
    Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun BackRow(title: String, onBack: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.exam_back)) }
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Disclaimer(text: String) =
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge)

@Composable
private fun <T> Chips(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }

@Composable
private fun Section(title: String, content: @Composable () -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
private fun Bullets(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
    items.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun InfoLine(label: String, value: String) = Row {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.bodyMedium)
}

/** "Goethe-Zertifikat · B1 · Full mock exam". */
@Composable
private fun examName(c: ExamConfig): String = listOfNotNull(
    stringResource(c.kind.title),
    c.level.ifBlank { stringResource(c.difficulty.label) },
    stringResource(c.mode.label) + (c.section?.let { " (${stringResource(it.title(c.kind))})" } ?: ""),
).joinToString(" · ")

@Composable
private fun scoreColor(percent: Int): Color = when {
    percent >= 75 -> MaterialTheme.colorScheme.primary
    percent >= 60 -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.error
}

/** Average 0–10 of one criterion over the AI-marked answers, or null. */
private fun criterionAverage(r: ExamResult, criterion: String): Int? =
    r.marks.mapNotNull { m -> m.criteria.entries.firstOrNull { it.key.equals(criterion, ignoreCase = true) }?.value }
        .takeIf { it.isNotEmpty() }?.average()?.toInt()

/** 7.0 → "7", 7.5 → "7.5". */
private fun marks(value: Double): String = if (value % 1.0 == 0.0) value.toInt().toString() else "%.1f".format(value)

/** 125 000 ms → "02:05"; an hour or more → "1:02:05". */
private fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}
