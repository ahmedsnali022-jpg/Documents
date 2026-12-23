package com.chethan616.clearpdf.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.R
import com.chethan616.clearpdf.notes.DrawColours
import com.chethan616.clearpdf.notes.DrawStroke
import com.chethan616.clearpdf.notes.DrawTool
import com.chethan616.clearpdf.notes.DrawWidths
import com.chethan616.clearpdf.notes.EraseMode
import com.chethan616.clearpdf.notes.drawStrokesFromText
import com.chethan616.clearpdf.notes.drawStrokesToText
import com.chethan616.clearpdf.ui.AppViewModel
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.theme.ClearType
import com.chethan616.clearpdf.ui.theme.clear
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * A drawing note: a page he draws on with the full set of tools, the way the phone's own notes app
 * draws. A pen and a marker that lay a line under his finger, a size for each, the colours he used
 * last in front of the palette, an eraser that takes a whole stroke or just the part he rubbed over,
 * a lasso that picks strokes up to move or delete, a line and three shapes, undo and redo, and a
 * clear. Every change is written to the note as it is made, so nothing is lost by leaving.
 */
@Composable
internal fun DrawingNoteEditor(vm: AppViewModel, id: String) {
    val note = vm.notes.get(id) ?: run {
        vm.closeNote()
        return
    }
    BackHandler { vm.closeNote() }
    val c = clear
    var strokes by remember(id) { mutableStateOf(drawStrokesFromText(note.body)) }
    var past by remember(id) { mutableStateOf(listOf<List<DrawStroke>>()) }
    var future by remember(id) { mutableStateOf(listOf<List<DrawStroke>>()) }
    var tool by remember(id) { mutableStateOf(DrawTool.Pen) }
    var colour by remember(id) { mutableIntStateOf(DrawColours.first()) }
    var width by remember(id) { mutableFloatStateOf(3f) }
    var eraseMode by remember(id) { mutableStateOf(EraseMode.Stroke) }
    var recent by remember(id) { mutableStateOf(listOf<Int>()) }
    var selected by remember(id) { mutableStateOf(setOf<Int>()) }
    // what is being drawn right now, before it is a stroke of the note
    var live by remember { mutableStateOf<DrawStroke?>(null) }
    var start by remember { mutableStateOf<Offset?>(null) }
    var lasso by remember { mutableStateOf<Rect?>(null) }
    var moving by remember { mutableStateOf(false) }
    var moveBy by remember { mutableStateOf(Offset.Zero) }

    fun keep(next: List<DrawStroke>) {
        past = (past + listOf(strokes)).takeLast(40)
        future = emptyList()
        strokes = next
        vm.notes.get(id)?.let { vm.notes.put(it.copy(body = drawStrokesToText(next))) }
    }

    fun useColour(value: Int) {
        colour = value
        recent = (listOf(value) + recent.filter { it != value }).take(3)
    }

    Column(Modifier.fillMaxSize().background(if (c.dark) Color(0xFF17171B) else Color.White)) {
        // the way back, the name of the note, and the two steps
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(c.glass, CircleShape).clickable { vm.closeNote() },
                contentAlignment = Alignment.Center,
            ) { Text("\u2039", style = ClearType.Headline.copy(fontSize = 22.sp), color = c.ink, maxLines = 1) }
            Text(
                if (note.title.isBlank()) stringResource(R.string.create_draw) else note.title,
                style = ClearType.Headline.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                color = c.ink,
                maxLines = 1,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            DrawKey(stringResource(R.string.draw_undo), disabled = past.isEmpty()) { if (past.isNotEmpty()) { future = listOf(strokes) + future; strokes = past.last(); past = past.dropLast(1); vm.notes.get(id)?.let { vm.notes.put(it.copy(body = drawStrokesToText(strokes))) } } }
            Spacer(Modifier.width(8.dp))
            DrawKey(stringResource(R.string.draw_redo), disabled = future.isEmpty()) { if (future.isNotEmpty()) { past = past + listOf(strokes); strokes = future.first(); future = future.drop(1); vm.notes.get(id)?.let { vm.notes.put(it.copy(body = drawStrokesToText(strokes))) } } }
            Spacer(Modifier.width(8.dp))
            DrawKey(stringResource(R.string.draw_clear), disabled = strokes.isEmpty()) { keep(emptyList()); selected = emptySet() }
        }

        // the page
        Canvas(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .pointerInput(tool, colour, width, eraseMode, selected, moving) {
                    detectDragGestures(
                        onDragStart = { at ->
                            start = at
                            when {
                                moving -> moveBy = Offset.Zero
                                tool == DrawTool.Eraser -> Unit
                                tool == DrawTool.Lasso -> lasso = Rect(at, at)
                                tool == DrawTool.Pen || tool == DrawTool.Marker ->
                                    live = DrawStroke(tool, colour, if (tool == DrawTool.Marker) width * 2.2f else width, listOf(at.x, at.y))
                                else -> live = DrawStroke(tool, colour, width, listOf(at.x, at.y, at.x, at.y))
                            }
                            if (tool == DrawTool.Eraser) {
                                val next = when (eraseMode) {
                                    EraseMode.Stroke -> strokes.filterNot { it.touches(at.x, at.y, width) }
                                    EraseMode.Area -> strokes.filterNot { s ->
                                        val b = s.bounds()
                                        at.x >= b[0] && at.x <= b[2] && at.y >= b[1] && at.y <= b[3]
                                    }
                                }
                                if (next.size != strokes.size) keep(next)
                            }
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            val at = change.position
                            val from = start
                            when {
                                moving -> {
                                    moveBy += amount
                                    val picked = selected
                                    if (picked.isNotEmpty()) {
                                        strokes = strokes.mapIndexed { i, s -> if (i in picked) s.moved(amount.x, amount.y) else s }
                                    }
                                }
                                tool == DrawTool.Eraser -> {
                                    val next = when (eraseMode) {
                                        EraseMode.Stroke -> strokes.filterNot { it.touches(at.x, at.y, width) }
                                        EraseMode.Area -> strokes.filterNot { s ->
                                            val b = s.bounds()
                                            at.x >= b[0] && at.x <= b[2] && at.y >= b[1] && at.y <= b[3]
                                        }
                                    }
                                    if (next.size != strokes.size) { strokes = next }
                                }
                                tool == DrawTool.Lasso -> if (from != null) lasso = Rect(minOf(from.x, at.x), minOf(from.y, at.y), maxOf(from.x, at.x), maxOf(from.y, at.y))
                                tool == DrawTool.Pen || tool == DrawTool.Marker ->
                                    live = live?.let { it.copy(points = it.points + listOf(at.x, at.y)) }
                                else -> if (from != null) live = DrawStroke(tool, colour, width, listOf(from.x, from.y, at.x, at.y))
                            }
                        },
                        onDragEnd = {
                            val drawn = live
                            val box = lasso
                            when {
                                moving -> {
                                    moving = false
                                    if (moveBy != Offset.Zero) {
                                        past = (past + listOf(strokes)).takeLast(40)
                                        future = emptyList()
                                        vm.notes.get(id)?.let { vm.notes.put(it.copy(body = drawStrokesToText(strokes))) }
                                    }
                                }
                                tool == DrawTool.Lasso && box != null -> {
                                    selected = strokes.indices.filter { i ->
                                        val b = strokes[i].bounds()
                                        b[2] >= box.left && b[0] <= box.right && b[3] >= box.top && b[1] <= box.bottom
                                    }.toSet()
                                    lasso = null
                                }
                                drawn != null && drawn.points.size >= 4 -> keep(strokes + drawn)
                                else -> Unit
                            }
                            live = null
                            start = null
                        },
                        onDragCancel = { live = null; lasso = null; start = null },
                    )
                },
        ) {
            for ((i, s) in strokes.withIndex()) {
                drawStroke(s, if (i in selected) 1f else 1f, selected = i in selected)
            }
            live?.let { drawStroke(it, 0.85f, selected = false) }
            lasso?.let { box ->
                drawRect(
                    color = Candy.Sky,
                    topLeft = Offset(box.left, box.top),
                    size = Size(box.width, box.height),
                    style = Stroke(width = 2f),
                )
            }
        }

        // the tools, the colours, the sizes, and what the eraser or the lasso is set to
        Column(Modifier.fillMaxWidth().background(if (c.dark) Color(0xFF17171B) else Color.White).padding(bottom = 12.dp)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (t in DrawTool.entries) {
                    DrawKey(toolName(t), tool == t) { tool = t; moving = false; selected = if (t == DrawTool.Lasso) selected else emptySet() }
                }
            }
            if (tool == DrawTool.Eraser) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DrawKey(stringResource(R.string.draw_whole_stroke), eraseMode == EraseMode.Stroke) { eraseMode = EraseMode.Stroke }
                    DrawKey(stringResource(R.string.draw_rubbed_area), eraseMode == EraseMode.Area) { eraseMode = EraseMode.Area }
                }
            }
            if (tool == DrawTool.Lasso && selected.isNotEmpty()) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DrawKey("${stringResource(R.string.draw_move)} ${selected.size}", moving) { moving = !moving }
                    DrawKey("${stringResource(R.string.draw_delete)} ${selected.size}") {
                        keep(strokes.filterIndexed { i, _ -> i !in selected })
                        selected = emptySet()
                        moving = false
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (value in (recent + DrawColours).distinct()) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .background(Color(value), CircleShape)
                            .border(if (colour == value) 2.5.dp else 1.dp, if (colour == value) Candy.Sky else c.line, CircleShape)
                            .clickable { useColour(value) },
                    )
                }
            }
            Row(Modifier.padding(horizontal = 14.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (w in DrawWidths) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .background(if (width == w) Candy.Sky.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(12.dp))
                            .border(if (width == w) 2.dp else 1.dp, if (width == w) Candy.Sky else c.line, RoundedCornerShape(12.dp))
                            .clickable { width = w },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size((6 + w * 1.6f).dp).background(c.ink, CircleShape))
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    toolName(tool),
                    style = ClearType.Caption.copy(fontSize = 12.sp),
                    color = c.inkSoft,
                    maxLines = 1,
                )
            }
        }
    }
}

/** A tool's name as people read it, from the app's own strings. */
@Composable
private fun toolName(tool: DrawTool): String = stringResource(
    when (tool) {
        DrawTool.Pen -> R.string.draw_pen
        DrawTool.Marker -> R.string.draw_marker
        DrawTool.Eraser -> R.string.draw_eraser
        DrawTool.Lasso -> R.string.draw_lasso
        DrawTool.Line -> R.string.draw_line
        DrawTool.Rect -> R.string.draw_rect
        DrawTool.Oval -> R.string.draw_oval
        DrawTool.Arrow -> R.string.draw_arrow
    },
)

/** One key of the drawing bar: lit when it is the tool or the choice in hand. */
@Composable
private fun DrawKey(label: String, on: Boolean = false, disabled: Boolean = false, onClick: () -> Unit) {
    val c = clear
    Box(
        Modifier
            .height(40.dp)
            .background(if (on) Candy.Sky.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(12.dp))
            .border(if (on) 2.dp else 1.dp, if (on) Candy.Sky else c.line, RoundedCornerShape(12.dp))
            .clickable(enabled = !disabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = ClearType.Body.copy(fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
            color = if (disabled) c.ink.copy(alpha = 0.45f) else c.ink,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Draw one stroke on the page: a line under his finger, a shape from where he started to where he stopped. */
private fun DrawScope.drawStroke(s: DrawStroke, alpha: Float, selected: Boolean) {
    if (s.points.size < 2) return
    val paint = Color(s.colour).copy(alpha = if (s.tool == DrawTool.Marker) 0.45f * alpha else alpha)
    val w = s.width
    fun pt(i: Int) = Offset(s.points[i * 2], s.points[i * 2 + 1])
    when (s.tool) {
        DrawTool.Pen, DrawTool.Marker -> {
            if (s.points.size == 2) {
                drawCircle(paint, radius = w / 2f, center = pt(0))
            } else {
                val path = Path()
                path.moveTo(s.points[0], s.points[1])
                var i = 1
                while (i * 2 + 1 < s.points.size) {
                    path.lineTo(s.points[i * 2], s.points[i * 2 + 1])
                    i++
                }
                drawPath(path, paint, style = Stroke(width = w, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
        }
        DrawTool.Line -> drawLine(paint, pt(0), pt((s.points.size / 2) - 1), strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        DrawTool.Arrow -> {
            val a = pt(0)
            val b = pt((s.points.size / 2) - 1)
            drawLine(paint, a, b, strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            val angle = atan2(b.y - a.y, b.x - a.x)
            val head = (w * 4f).coerceAtLeast(12f)
            for (side in listOf(-1f, 1f)) {
                val dir = angle + side * 0.5f
                drawLine(paint, b, Offset(b.x - head * cos(dir), b.y - head * sin(dir)), strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        DrawTool.Rect, DrawTool.Oval -> {
            val a = pt(0)
            val b = pt((s.points.size / 2) - 1)
            val topLeft = Offset(minOf(a.x, b.x), minOf(a.y, b.y))
            val size = Size(abs(b.x - a.x), abs(b.y - a.y))
            if (s.tool == DrawTool.Rect) {
                drawRect(paint, topLeft = topLeft, size = size, style = if (s.filled) Fill else Stroke(width = w))
            } else {
                drawOval(paint, topLeft = topLeft, size = size, style = if (s.filled) Fill else Stroke(width = w))
            }
        }
        DrawTool.Eraser, DrawTool.Lasso -> Unit
    }
    if (selected) {
        val box = s.bounds()
        drawRect(
            color = Candy.Sky,
            topLeft = Offset(box[0], box[1]),
            size = Size(box[2] - box[0], box[3] - box[1]),
            style = Stroke(width = 2f),
        )
    }
}
