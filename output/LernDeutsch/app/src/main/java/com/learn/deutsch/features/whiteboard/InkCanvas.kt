package com.learn.deutsch.features.whiteboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** How far the page scrolls down (px): about four screens of writing. */
private const val PAGE_HEIGHT = 8000f

/**
 * The handwriting page: light ruled lines like a notebook. One finger (or stylus) writes with
 * [color] / [width], or erases whole strokes it touches when [eraser]; two fingers scroll the
 * page. Finished strokes are cached as Paths, so only the stroke being drawn is rebuilt per frame.
 */
@Composable
fun InkCanvas(
    strokes: List<InkStroke>,
    color: Color,
    width: Float,
    eraser: Boolean,
    onStroke: (InkStroke) -> Unit,
    onErase: (x: Float, y: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    var scrollY by rememberSaveable { mutableFloatStateOf(0f) }
    val current = remember { mutableStateListOf<InkPoint>() }
    val ink = MaterialTheme.colorScheme.onSurface
    val paths = remember(strokes, ink) { strokes.map { it.toPath() to inkColor(it.color, ink) } }
    val stroke by rememberUpdatedState(onStroke)
    val erase by rememberUpdatedState(onErase)

    Canvas(
        modifier
            .clipToBounds()
            .testTag("whiteboard_canvas")
            .pointerInput(eraser, color, width) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var panning = false
                    current.clear()
                    if (eraser) erase(down.position.x, down.position.y + scrollY)
                    else current += InkPoint(down.position.x, down.position.y + scrollY, down.uptimeMillis)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size > 1) { // two fingers: scroll, and drop the stroke just started
                            panning = true
                            current.clear()
                            val dy = pressed.map { it.position.y - it.previousPosition.y }.average().toFloat()
                            scrollY = (scrollY - dy).coerceIn(0f, PAGE_HEIGHT)
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        if (panning) continue
                        val c = pressed.first()
                        if (eraser) erase(c.position.x, c.position.y + scrollY)
                        else current += InkPoint(c.position.x, c.position.y + scrollY, c.uptimeMillis)
                        c.consume()
                    }
                    if (!panning && !eraser && current.isNotEmpty()) {
                        stroke(InkStroke(current.toList(), color.toArgb().toLong(), width))
                    }
                    current.clear()
                }
            },
    ) {
        // Dotted paper, scrolling with the writing.
        drawDots(lineColor, scrollY)
        translate(top = -scrollY) {
            paths.forEachIndexed { i, [path, c] ->
                drawPath(path, c, style = Stroke(strokes[i].width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (current.isNotEmpty()) {
                drawPath(current.toPath(), inkColor(color.toArgb().toLong(), ink), style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

private fun InkStroke.toPath() = points.toPath()

/** Smooth line through the points: quadratic curves via the midpoints (no corners at fast turns). */
private fun List<InkPoint>.toPath() = Path().apply {
    val first = firstOrNull() ?: return@apply
    moveTo(first.x, first.y)
    if (size == 1) { lineTo(first.x + 0.1f, first.y); return@apply } // a dot (i, ä, ü)
    for (i in 1 until size) {
        val p = this@toPath[i - 1]
        val q = this@toPath[i]
        quadraticTo(p.x, p.y, (p.x + q.x) / 2, (p.y + q.y) / 2)
    }
    lineTo(last().x, last().y)
}

/** Whether a stroke passes within [radius] px of (x, y): the eraser removes it. */
fun InkStroke.touches(x: Float, y: Float, radius: Float) =
    points.any { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) <= radius * radius }

/** The whiteboard's dotted paper: a dot every [WB_DOT_GAP], shifted up by [scrollY] px. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDots(color: Color, scrollY: Float = 0f) {
    val gap = WB_DOT_GAP.toPx()
    val r = 1.2.dp.toPx()
    var y = gap - scrollY % gap
    while (y < size.height) {
        var x = gap / 2
        while (x < size.width) { drawCircle(color, r, Offset(x, y)); x += gap }
        y += gap
    }
}

val WB_DOT_GAP = 24.dp

/** The default pen: stored as black, drawn in the theme's text color (black on light paper, white on dark). */
const val DEFAULT_INK = 0xFF000000

/** How a stroke color is shown: [DEFAULT_INK] follows the theme ([ink]), other colors stay as picked. */
fun inkColor(argb: Long, ink: Color) = if (argb.toInt() == DEFAULT_INK.toInt()) ink else Color(argb.toInt())
