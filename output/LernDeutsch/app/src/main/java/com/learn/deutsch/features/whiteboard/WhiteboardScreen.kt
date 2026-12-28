package com.learn.deutsch.features.whiteboard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.utils.components.AppSnackbarMessage
import com.learn.deutsch.utils.components.AppTextField
import com.learn.deutsch.utils.components.MessageBanner
import com.learn.deutsch.utils.components.SnackbarTone
import com.learn.deutsch.utils.components.SpeakIcon
import com.learn.deutsch.utils.components.rememberSnackbarDispatcher
import com.learn.deutsch.utils.components.spokenText
import com.learn.deutsch.utils.core.Language
import com.learn.deutsch.utils.core.asString
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

private val PEN_COLORS = listOf(
    DEFAULT_INK, // Black on light paper, white on dark (follows the theme)
    0xFFFFFFFF, // White
    0xFFFF0000, // Red
    0xFF008000  // Green
)
private val PEN_WIDTHS = listOf(5f)

/** Errors are underlined red, style tips orange (as in the design). */
private val TIP_COLOR = Color(0xFFF57C00)
private val PAPER_STYLE = TextStyle(fontSize = 24.sp, lineHeight = 64.sp)

/** Side panel instead of a bottom panel from this width on (tablets, landscape, foldables). */
private val WIDE = 600.dp

/**
 * The German Learning Whiteboard (Dashboard → Explore → Whiteboard): write by hand or keyboard on dotted
 * paper; the automatic check underlines mistakes (red) and tips (orange) with a callout above each, and
 * the correction panel (bottom on phones, side on wide screens) explains the selected one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhiteboardScreen(
    onBack: () -> Unit,
    saveWord: (String, Language, String) -> Unit,
    vm: WhiteboardViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    var notebook by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onBack)

    val snackbar = rememberSnackbarDispatcher()
    val clearedText = stringResource(R.string.wb_cleared)
    val undoText = stringResource(R.string.wb_undo)
    val clearAll = {
        vm.clearAll()
        snackbar(AppSnackbarMessage(clearedText, actionLabel = undoText, onAction = vm::undoClear))
    }
    val notice = state.notice?.asString()
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar(AppSnackbarMessage(notice, SnackbarTone.SUCCESS))
            vm.dismissMessages()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE
        Column(Modifier.fillMaxSize()) {
            TopBar(state, data.level, wide, onBack, onNotebook = { notebook = true }, vm)
            StatusRow(state, vm)
            MessageBanner(state.error, onDismiss = vm::dismissMessages, modifier = Modifier.padding(horizontal = 8.dp))
            if (!state.loaded) {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator() }
            } else if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Paper(state, vm, Modifier.weight(1f).fillMaxHeight())
                    CorrectionPanel(state, vm, onClose = null, modifier = Modifier.width(360.dp).fillMaxHeight())
                }
            } else {
                Paper(state, vm, Modifier.weight(1f).fillMaxWidth())
                if (selectedMistake(state) != null) {
                    CorrectionPanel(
                        state, vm, onClose = { vm.select(null) },
                        modifier = Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight * 0.45f),
                    )
                }
            }
            BottomToolbar(state, vm, onClearAll = clearAll)
        }
    }

    if (notebook) {
        ModalBottomSheet(onDismissRequest = { notebook = false }) {
            Notebook(state, data, vm, saveWord, onOpened = { notebook = false })
        }
    }
}

// ---------------- Top bar & status ----------------

@Composable
private fun TopBar(
    state: WhiteboardUiState, level: String, wide: Boolean,
    onBack: () -> Unit, onNotebook: () -> Unit, vm: WhiteboardViewModel,
) {
    var levelMenu by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.grammar_back)) }
        Box {
            AssistChip(onClick = { levelMenu = true }, label = { Text(level) }, modifier = Modifier.testTag("wb_level"))
            DropdownMenu(expanded = levelMenu, onDismissRequest = { levelMenu = false }) {
                CEFR_LEVELS.forEach { l -> DropdownMenuItem(text = { Text(l) }, onClick = { vm.setLevel(l); levelMenu = false }) }
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
            SegmentedButton(
                selected = !state.keyboard, onClick = { vm.setKeyboard(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2),
                icon = { Icon(Icons.Default.Draw, null, Modifier.size(16.dp)) },
                label = { Text(stringResource(R.string.wb_draw), maxLines = 1) }, modifier = Modifier.testTag("wb_mode_hand"),
            )
            SegmentedButton(
                selected = state.keyboard, onClick = { vm.setKeyboard(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2),
                icon = { Icon(Icons.Default.Keyboard, null, Modifier.size(16.dp)) },
                label = { Text(stringResource(R.string.wb_type), maxLines = 1) }, modifier = Modifier.testTag("wb_mode_keys"),
            )
        }
        if (wide) {
            OutlinedButton(onClick = onNotebook, modifier = Modifier.testTag("wb_notebook")) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(18.dp))
                Text(stringResource(R.string.wb_notebook), Modifier.padding(start = 6.dp))
            }
        } else {
            IconButton(onClick = onNotebook, modifier = Modifier.testTag("wb_notebook")) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.wb_notebook))
            }
        }
        Box {
            IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, stringResource(R.string.wb_settings)) }
            DropdownMenu(expanded = settings, onDismissRequest = { settings = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.wb_new_page)) }, leadingIcon = { Icon(Icons.Default.NoteAdd, null) },
                    onClick = { vm.newPage(); settings = false },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.wb_save)) }, leadingIcon = { Icon(Icons.Default.Save, null) },
                    onClick = { vm.save(); settings = false }, modifier = Modifier.testTag("wb_save"),
                )
                HorizontalDivider()
                Text(stringResource(R.string.wb_speed), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                WHITEBOARD_RATES.forEach { r ->
                    DropdownMenuItem(
                        text = { Text(stringResource(r.labelRes)) },
                        leadingIcon = { if (state.rate == r) Icon(Icons.Default.Check, null) },
                        onClick = { vm.setRate(r); settings = false },
                    )
                }
            }
        }
    }
}

/** "3 errors · 1 tip", hear the original / the fixed text, accept everything. */
@Composable
private fun StatusRow(state: WhiteboardUiState, vm: WhiteboardViewModel) {
    val check = state.check
    val open = openIndices(state).map { check!!.mistakes[it] }
    val errors = open.count { !it.optional }
    val tips = open.size - errors
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                check == null || state.text.isBlank() -> ""
                open.isEmpty() && check.mistakes.isEmpty() && !check.basic -> stringResource(R.string.wb_all_correct)
                open.isEmpty() -> stringResource(R.string.wb_reviewed)
                else -> listOfNotNull(
                    if (errors > 0) pluralStringResource(R.plurals.wb_error_count, errors, errors) else null,
                    if (tips > 0) pluralStringResource(R.plurals.wb_tip_count, tips, tips) else null,
                ).joinToString(" · ")
            },
            style = MaterialTheme.typography.titleSmall,
            color = if (errors > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f).testTag("wb_status"),
        )
        TextButton(onClick = { vm.speak(state.text, WhiteboardViewModel.SPEAK_TEXT) }, enabled = state.text.isNotBlank()) {
            SpeakIcon(WhiteboardViewModel.SPEAK_TEXT, stringResource(R.string.wb_read))
            Text(stringResource(R.string.wb_orig), Modifier.padding(start = 4.dp))
        }
        TextButton(
            onClick = { vm.speak(check?.corrected.orEmpty(), WhiteboardViewModel.SPEAK_CORRECTED) },
            enabled = !check?.corrected.isNullOrBlank(),
        ) {
            SpeakIcon(WhiteboardViewModel.SPEAK_CORRECTED, stringResource(R.string.wb_corrected))
            Text(stringResource(R.string.wb_fix), Modifier.padding(start = 4.dp))
        }
        if (errors > 0) {
            FilledTonalButton(onClick = vm::acceptAll, modifier = Modifier.testTag("wb_accept_all")) { Text(stringResource(R.string.wb_accept_all)) }
        }
    }
}

// ---------------- Paper ----------------

@Composable
private fun Paper(state: WhiteboardUiState, vm: WhiteboardViewModel, modifier: Modifier) {
    val dots = MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier.padding(8.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        if (state.keyboard) {
            TypedPaper(state, vm, Modifier.weight(1f).fillMaxWidth())
        } else {
            InkCanvas(
                strokes = state.strokes, color = Color(state.penColor.toInt()), width = state.penWidth, eraser = state.eraser,
                onStroke = vm::addStroke, onErase = vm::erase, modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            if (state.candidates.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(stringResource(R.string.wb_pick_word), style = MaterialTheme.typography.labelLarge)
                    state.candidates.forEach { c ->
                        AssistChip(onClick = { vm.acceptCandidate(c) }, label = { Text(c) }, modifier = Modifier.testTag("wb_candidate"))
                    }
                    IconButton(onClick = vm::dismissCandidates) { Icon(Icons.Default.Close, stringResource(R.string.wb_cancel)) }
                }
            }
            // The recognized text, with the same underlines and callouts as typed text.
            if (state.text.isNotBlank()) {
                HorizontalDivider()
                Box(Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()).drawBehind { drawDots(dots) }) {
                    MarkedText(state, vm, editable = false)
                }
            }
        }
    }
}

@Composable
private fun TypedPaper(state: WhiteboardUiState, vm: WhiteboardViewModel, modifier: Modifier) {
    val dots = MaterialTheme.colorScheme.outlineVariant
    Box(modifier.drawBehind { drawDots(dots) }.verticalScroll(rememberScrollState())) {
        MarkedText(state, vm, editable = true)
    }
}

/**
 * The writing in a handwriting font, each open mistake with a wavy underline and a callout above it
 * (tap = select it). [editable]: typed text is edited here; recognized handwriting is display only.
 */
@Composable
private fun MarkedText(state: WhiteboardUiState, vm: WhiteboardViewModel, editable: Boolean) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val error = MaterialTheme.colorScheme.error
    val open = openIndices(state)
    val marks = remember(state.text, state.check, state.decided) {
        open.mapNotNull { i ->
            val m = state.check!!.mistakes[i]
            val at = findMistake(state.text, m)
            if (at < 0) null else Triple(i, at, at + m.original.length)
        }
    }
    val style = PAPER_STYLE.copy(color = MaterialTheme.colorScheme.onSurface)
    val underlines = Modifier.drawBehind {
        val l = layout ?: return@drawBehind
        marks.forEach { [i, from, to] ->
            val color = if (state.check!!.mistakes[i].optional) TIP_COLOR else error
            wavyUnderline(l, from, to, color, thick = i == state.selected)
        }
    }
    val textModifier = underlines.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 16.dp)
    Box {
        if (editable) {
            BasicTextField(
                value = state.text, onValueChange = vm::setText, textStyle = style,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), onTextLayout = { layout = it },
                decorationBox = { inner ->
                    if (state.text.isEmpty()) Text(stringResource(R.string.wb_text_hint), style = style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                    inner()
                },
                modifier = textModifier.heightIn(min = 200.dp).testTag("wb_text"),
            )
        } else {
            Text(
                spokenText(state.text, WhiteboardViewModel.SPEAK_TEXT), style = style, onTextLayout = { layout = it },
                modifier = textModifier.testTag("wb_marked"),
            )
        }
        layout?.let { l -> Callouts(state, marks, l, vm) }
    }
}

/** One small "wrong → right" bubble above each marked mistake; on a crowded line later ones wait their turn. */
@Composable
private fun Callouts(state: WhiteboardUiState, marks: List<Triple<Int, Int, Int>>, layout: TextLayoutResult, vm: WhiteboardViewModel) {
    val density = LocalDensity.current
    val left = with(density) { 16.dp.roundToPx() }
    val top = with(density) { 28.dp.roundToPx() }
    val bubbleWidth = with(density) { 180.dp.toPx() }
    val lift = with(density) { 22.dp.roundToPx() }
    val taken = mutableMapOf<Int, Float>() // line → right edge of its last bubble
    // ponytail: bubbles that would overlap on one line are skipped (the panel still lists them); stack them if that hides too much.
    marks.forEach { [i, from, _] ->
        if (from > layout.layoutInput.text.length) return@forEach
        val line = layout.getLineForOffset(from)
        val x = layout.getHorizontalPosition(from, true)
        if (x < (taken[line] ?: -1f)) return@forEach
        taken[line] = x + bubbleWidth
        val m = state.check!!.mistakes[i]
        val color = if (m.optional) TIP_COLOR else MaterialTheme.colorScheme.error
        Surface(
            onClick = { vm.select(i) },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(if (i == state.selected) 2.dp else 1.dp, color),
            shadowElevation = 2.dp,
            modifier = Modifier.widthIn(max = 180.dp)
                .offset { IntOffset(left + x.toInt(), top + layout.getLineTop(line).toInt() - lift + 4) }
                .testTag("wb_callout"),
        ) {
            Text(
                buildAnnotatedString {
                    pushStyle(SpanStyle(color = color, textDecoration = TextDecoration.LineThrough)); append(m.original); pop()
                    append(" → ")
                    pushStyle(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)); append(m.corrected); pop()
                },
                style = MaterialTheme.typography.labelMedium, maxLines = 1,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** A wavy line under text[from, to), line by line. */
private fun DrawScope.wavyUnderline(layout: TextLayoutResult, from: Int, to: Int, color: Color, thick: Boolean) {
    val len = layout.layoutInput.text.length
    if (from >= len || to <= from) return
    val end = to.coerceAtMost(len)
    val dx = 16.dp.toPx()
    val dy = 28.dp.toPx()
    val amp = 2.dp.toPx()
    val wave = 8.dp.toPx()
    for (line in layout.getLineForOffset(from)..layout.getLineForOffset(end - 1)) {
        val x0 = if (line == layout.getLineForOffset(from)) layout.getHorizontalPosition(from, true) else layout.getLineLeft(line)
        val x1 = if (line == layout.getLineForOffset(end - 1)) layout.getHorizontalPosition(end, false) else layout.getLineRight(line)
        val y = dy + layout.getLineBaseline(line) + 6.dp.toPx()
        val path = Path().apply {
            moveTo(dx + x0, y)
            var x = x0
            while (x < x1) {
                x = (x + 2f).coerceAtMost(x1)
                lineTo(dx + x, y + amp * sin(2 * PI * (x - x0) / wave).toFloat())
            }
        }
        drawPath(path, color, style = Stroke((if (thick) 2.5f else 1.5f).dp.toPx()))
    }
}

// ---------------- Correction panel ----------------

private enum class InfoTab(val label: Int) { RULE(R.string.wb_tab_rule), EN(R.string.wb_tab_en), NE(R.string.wb_tab_ne), EXAMPLES(R.string.wb_tab_examples) }

/** The selected mistake, or null. */
private fun selectedMistake(state: WhiteboardUiState) =
    state.selected?.takeIf { it !in state.decided }?.let { state.check?.mistakes?.getOrNull(it) }

/**
 * "AI Proofreading & Correction": the selected mistake (original → corrected, other options, category,
 * confidence, why) with Reject / Save to Mistake Book / Accept. [onClose] null: the always-visible side panel.
 */
@Composable
private fun CorrectionPanel(state: WhiteboardUiState, vm: WhiteboardViewModel, onClose: (() -> Unit)?, modifier: Modifier) {
    val open = openIndices(state)
    val index = state.selected?.takeIf { it in open }
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainer, shape = if (onClose != null) RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp) else RoundedCornerShape(0.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onClose != null) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(32.dp, 4.dp).background(MaterialTheme.colorScheme.outline, CircleShape))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Spellcheck, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.wb_panel_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 8.dp))
                if (index != null && open.size > 1) {
                    val pos = open.indexOf(index)
                    IconButton(onClick = { vm.select(open[(pos - 1 + open.size) % open.size]) }) { Icon(Icons.Default.ChevronLeft, null) }
                    Text("${pos + 1}/${open.size}", style = MaterialTheme.typography.labelMedium)
                    IconButton(onClick = { vm.select(open[(pos + 1) % open.size]) }) { Icon(Icons.Default.ChevronRight, null) }
                }
                if (onClose != null) IconButton(onClick = onClose) { Icon(Icons.Default.Close, stringResource(R.string.wb_close)) }
            }
            if (index == null) PanelSummary(state, open, vm)
            else MistakeDetails(state.check!!.mistakes[index], index, saved = index in state.saved, vm)
        }
    }
}

/** Side panel with nothing selected: what the check found, or how to start. */
@Composable
private fun PanelSummary(state: WhiteboardUiState, open: List<Int>, vm: WhiteboardViewModel) {
    val check = state.check
    when {
        state.checking -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.wb_checking), Modifier.padding(start = 8.dp))
        }
        check == null || state.text.isBlank() -> Text(stringResource(R.string.wb_no_check), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> {
            if (check.basic) Text(stringResource(R.string.wb_basic_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (check.praise.isNotBlank()) Text(check.praise, color = MaterialTheme.colorScheme.primary)
            if (check.mistakes.isEmpty() && !check.basic) Text(stringResource(R.string.wb_all_correct), fontWeight = FontWeight.SemiBold)
            if (check.corrected.isNotBlank()) {
                Text(stringResource(R.string.wb_corrected), style = MaterialTheme.typography.labelLarge)
                Text(spokenText(check.corrected, WhiteboardViewModel.SPEAK_CORRECTED), style = MaterialTheme.typography.bodyLarge)
            }
            if (check.english.isNotBlank()) Text(check.english, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            open.forEach { i ->
                val m = check.mistakes[i]
                AssistChip(onClick = { vm.select(i) }, label = { Text("${m.original} → ${m.corrected}", maxLines = 1) })
            }
        }
    }
}

@Composable
private fun MistakeDetails(m: WritingMistake, index: Int, saved: Boolean, vm: WhiteboardViewModel) {
    var tab by rememberSaveable(index) { mutableStateOf(InfoTab.RULE) }
    val accent = if (m.optional) TIP_COLOR else MaterialTheme.colorScheme.error
    Card(
        Modifier.fillMaxWidth().testTag("wb_mistake"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val o = "wb_o_$index"
                IconButton(onClick = { vm.speak(m.original, o) }) { SpeakIcon(o, stringResource(R.string.wb_read_original)) }
                Text(m.original, color = accent, textDecoration = TextDecoration.LineThrough)
                Text("  →  ")
                Text(m.corrected, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                val c = "wb_m_$index"
                IconButton(onClick = { vm.speak(m.corrected, c) }) { SpeakIcon(c, stringResource(R.string.wb_read)) }
            }
            Text(
                listOfNotNull(
                    CATEGORY_LABELS[m.category]?.let { stringResource(it) },
                    CONFIDENCE_LABELS[m.confidence]?.let { stringResource(it) },
                    if (m.optional) stringResource(R.string.wb_optional) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = accent,
            )
            if (m.options.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    m.options.forEach { o -> AssistChip(onClick = { vm.decide(index, true, o) }, label = { Text(o) }, modifier = Modifier.testTag("wb_suggestion")) }
                }
            }
            if (m.explanation.isNotBlank()) Text(m.explanation, style = MaterialTheme.typography.bodyMedium)
        }
    }
    SecondaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
        InfoTab.entries.forEach { t -> Tab(selected = tab == t, onClick = { tab = t }, text = { Text(stringResource(t.label), maxLines = 1) }) }
    }
    val body = when (tab) {
        InfoTab.RULE -> m.rule
        InfoTab.EN -> m.english
        InfoTab.NE -> m.nepali
        InfoTab.EXAMPLES -> m.examples.joinToString("\n") { "• $it" }
    }
    Text(body.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
    // Wraps on narrow phones / large font scale instead of pushing Accept off screen.
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        OutlinedButton(onClick = { vm.decide(index, false) }) { Text(stringResource(R.string.wb_reject)) }
        OutlinedButton(onClick = { vm.saveMistake(index) }, enabled = !saved) {
            Icon(Icons.Default.BookmarkAdd, null, Modifier.size(18.dp))
            Text(stringResource(R.string.wb_save_mistake), Modifier.padding(start = 4.dp))
        }
        Button(onClick = { vm.decide(index, true) }, modifier = Modifier.testTag("wb_accept")) {
            Text(stringResource(R.string.wb_accept)); Icon(Icons.Default.Check, null, Modifier.padding(start = 4.dp).size(18.dp))
        }
    }
}

// ---------------- Bottom toolbar ----------------

@Composable
private fun BottomToolbar(state: WhiteboardUiState, vm: WhiteboardViewModel, onClearAll: () -> Unit) {
    var penMenu by remember { mutableStateOf(false) }
    val pen = !state.keyboard && !state.eraser
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconToggleButton(
                        checked = pen,
                        onCheckedChange = { if (pen) penMenu = true else { vm.setKeyboard(false); vm.setEraser(false) } },
                        modifier = Modifier.testTag("wb_pen"),
                    ) { Icon(Icons.Default.Edit, stringResource(R.string.wb_pen), tint = if (pen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }
                    DropdownMenu(expanded = penMenu, onDismissRequest = { penMenu = false }) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            PEN_COLORS.forEach { c ->
                                val selected = state.penColor == c
                                Box(
                                    Modifier.padding(4.dp).size(28.dp).background(inkColor(c, MaterialTheme.colorScheme.onSurface), CircleShape)
                                        .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                                        .clickable { vm.setPen(c); penMenu = false },
                                )
                            }
                            if (PEN_WIDTHS.size > 1) PEN_WIDTHS.forEach { w ->
                                IconToggleButton(checked = state.penWidth == w, onCheckedChange = { vm.setWidth(w) }) {
                                    Box(Modifier.size((w * 2).dp).background(MaterialTheme.colorScheme.onSurface, CircleShape))
                                }
                            }
                        }
                    }
                }
                IconToggleButton(
                    checked = state.eraser && !state.keyboard,
                    onCheckedChange = { vm.setKeyboard(false); vm.setEraser(true) },
                    modifier = Modifier.testTag("wb_eraser"),
                ) { Icon(Icons.Default.AutoFixHigh, stringResource(R.string.wb_eraser), tint = if (state.eraser && !state.keyboard) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }
                IconToggleButton(checked = state.keyboard, onCheckedChange = { vm.setKeyboard(true) }) {
                    Icon(Icons.Default.TextFields, stringResource(R.string.wb_type), tint = if (state.keyboard) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = vm::undo, enabled = state.undo.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.wb_undo)) }
                IconButton(onClick = vm::redo, enabled = state.redo.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.wb_redo)) }
                IconButton(onClick = onClearAll, enabled = state.text.isNotEmpty() || state.strokes.isNotEmpty(), modifier = Modifier.testTag("wb_clear_all")) {
                    Icon(Icons.Default.Delete, stringResource(R.string.wb_clear_all))
                }
            }
//            StatusPill(state)
        }
    }
}

/** "Proofread active · auto-checked 2s ago" (or checking / reading handwriting / basic only). */
@Composable
private fun StatusPill(state: WhiteboardUiState) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.checkedAt) {
        while (state.checkedAt > 0) { now = System.currentTimeMillis(); delay(1_000) }
    }
    val busy = state.checking || state.recognizing
    val text = when {
        state.recognizing -> stringResource(R.string.wb_reading)
        state.checking -> stringResource(R.string.wb_checking)
        state.check?.basic == true -> stringResource(R.string.wb_basic_short)
        state.checkedAt > 0 -> stringResource(R.string.wb_checked_ago, ((now - state.checkedAt) / 1000).coerceAtLeast(0))
        else -> stringResource(R.string.wb_proofread_active)
    }
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.padding(4.dp).widthIn(max = 180.dp)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (busy) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp)
            else Box(Modifier.size(8.dp).background(if (state.check?.basic == true) TIP_COLOR else Color(0xFF2E7D32), CircleShape))
            Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp).testTag("wb_pill"))
        }
    }
}

/** Open (not yet accepted or rejected) mistakes, style tips included, in text order. */
private fun openIndices(state: WhiteboardUiState) = state.check?.mistakes?.indices?.filter { it !in state.decided }.orEmpty()

private val CATEGORY_LABELS = mapOf(
    "capitalization" to R.string.wb_cat_capitalization, "punctuation" to R.string.wb_cat_punctuation,
    "grammar" to R.string.wb_cat_grammar, "spelling" to R.string.wb_cat_spelling, "structure" to R.string.wb_cat_structure,
)
private val CONFIDENCE_LABELS = mapOf(
    "high" to R.string.wb_conf_high, "medium" to R.string.wb_conf_medium, "low" to R.string.wb_conf_low,
)

/** The last sentence of [text] (the one being written). */
fun lastSentence(text: String): String {
    val t = text.trimEnd()
    val i = t.dropLast(1).indexOfLast { it in ".!?" }
    return t.substring(i + 1).trim()
}

// ---------------- Mistake notebook (history + vocabulary) ----------------

@Composable
private fun Notebook(
    state: WhiteboardUiState, data: WhiteboardData, vm: WhiteboardViewModel,
    saveWord: (String, Language, String) -> Unit, onOpened: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f)) {
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.wb_tab_history)) }, modifier = Modifier.testTag("wb_tab_history"))
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.wb_tab_vocab)) }, modifier = Modifier.testTag("wb_tab_vocab"))
        }
        if (tab == 0) HistoryTab(data, vm, onOpened) else VocabTab(state, vm, saveWord)
    }
}

@Composable
private fun ColumnScope.VocabTab(state: WhiteboardUiState, vm: WhiteboardViewModel, saveWord: (String, Language, String) -> Unit) {
    val words = remember(state.text, state.check) {
        val written = Regex("[\\p{L}]{2,}").findAll(state.text).map { it.value }
        val corrected = state.check?.mistakes.orEmpty().map { it.corrected }.filter { it.isNotBlank() }
        (corrected + written).distinctBy { it.lowercase() }
    }
    if (words.isEmpty()) {
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Text(stringResource(R.string.wb_vocab_empty)) }
        return
    }
    LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        items(words, key = { it }) { w ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(w, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                val id = "wb_w_$w"
                IconButton(onClick = { vm.speak(w, id) }) { SpeakIcon(id, stringResource(R.string.wb_read)) }
                IconButton(onClick = { saveWord(w, Language.GERMAN, "") }) { Icon(Icons.Default.BookmarkAdd, stringResource(R.string.wb_save_word)) }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun ColumnScope.HistoryTab(data: WhiteboardData, vm: WhiteboardViewModel, onOpened: () -> Unit) {
    var renaming by remember { mutableStateOf<WhiteboardNote?>(null) }
    var deleting by remember { mutableStateOf<WhiteboardNote?>(null) }
    val words = data.notes.sumOf { wordCount(it.text) }
    val sentences = data.notes.sumOf { sentenceCount(it.text) }
    LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.wb_stats, words, sentences, data.mistakes.size), modifier = Modifier.testTag("wb_stats"))
                    val weak = weakTopics(data.mistakes).take(3)
                    if (weak.isNotEmpty()) {
                        Text(stringResource(R.string.wb_weak_topics, weak.joinToString { "${it.first} (${it.second})" }), style = MaterialTheme.typography.bodySmall)
                    }
                    WeekBars(data.wordsByDay)
                }
            }
        }
        item { Text(stringResource(R.string.wb_notes), style = MaterialTheme.typography.titleSmall) }
        if (data.notes.isEmpty()) item { Text(stringResource(R.string.wb_no_notes), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(data.notes, key = { it.id }) { n ->
            Card(Modifier.fillMaxWidth().clickable { vm.open(n); onOpened() }) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(n.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(n.text.ifBlank { "✍" }, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                    IconButton(onClick = { renaming = n }) { Icon(Icons.Outlined.Edit, stringResource(R.string.wb_rename)) }
                    IconButton(onClick = { deleting = n }) { Icon(Icons.Outlined.Delete, stringResource(R.string.wb_delete)) }
                }
            }
        }
        if (data.mistakes.isNotEmpty()) {
            item { Text(stringResource(R.string.wb_mistakes_review), style = MaterialTheme.typography.titleSmall) }
            itemsIndexed(data.mistakes.take(50)) { i, s -> SavedMistake(s.mistake, 1000 + i, vm) }
        }
    }
    renaming?.let { n ->
        var title by remember(n.id) { mutableStateOf(n.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.wb_rename)) },
            text = { AppTextField(value = title, onValueChange = { title = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(n.id, title); renaming = null }) { Text(stringResource(R.string.wb_save)) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.wb_cancel)) } },
        )
    }
    deleting?.let { n ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.wb_delete_confirm, n.title)) },
            confirmButton = { TextButton(onClick = { vm.delete(n.id); deleting = null }) { Text(stringResource(R.string.wb_delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.wb_cancel)) } },
        )
    }
}

/** A mistake from the Mistake Book: what was wrong, the fix, and why. */
@Composable
private fun SavedMistake(m: WritingMistake, index: Int, vm: WhiteboardViewModel) {
    Card(Modifier.fillMaxWidth().testTag("wb_saved_mistake"), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.original, color = MaterialTheme.colorScheme.error, textDecoration = TextDecoration.LineThrough)
                Text("  →  ")
                Text(m.corrected, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                val id = "wb_m_$index"
                IconButton(onClick = { vm.speak(m.corrected, id) }) { SpeakIcon(id, stringResource(R.string.wb_read)) }
            }
            if (m.explanation.isNotBlank()) Text(m.explanation, style = MaterialTheme.typography.bodySmall)
            if (m.rule.isNotBlank()) Text(stringResource(R.string.wb_rule, m.rule), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            if (m.nepali.isNotBlank()) Text("नेपाली: ${m.nepali}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Words written on each of the last 7 days, as small bars. */
@Composable
private fun WeekBars(byDay: Map<Long, Int>) {
    val today = epochDay()
    val days = (6 downTo 0).map { byDay[today - it] ?: 0 }
    val max = days.max().coerceAtLeast(1)
    Text(stringResource(R.string.wb_last_week), style = MaterialTheme.typography.labelMedium)
    Row(Modifier.height(48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { n ->
            Box(
                Modifier.width(18.dp).height((4 + 44 * n / max).dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)),
            )
        }
    }
}
