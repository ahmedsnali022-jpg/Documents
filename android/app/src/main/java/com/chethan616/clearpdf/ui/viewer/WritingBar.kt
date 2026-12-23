package com.chethan616.clearpdf.ui.viewer

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.R
import com.chethan616.clearpdf.ui.AppViewModel
import com.chethan616.clearpdf.ui.LucideIcons
import com.chethan616.clearpdf.ui.OpenDocument
import com.chethan616.clearpdf.ui.glass.GlassSheet
import com.chethan616.clearpdf.ui.glass.LocalGlassInk
import com.chethan616.clearpdf.ui.glass.SolidButton
import com.chethan616.clearpdf.ui.glass.ButtonWeight
import com.chethan616.clearpdf.ui.glass.pressable
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.theme.ClearType
import com.chethan616.clearpdf.ui.theme.clear
import com.chethan616.clearpdf.ui.theme.ClearColors
import androidx.compose.ui.geometry.Rect
import com.chethan616.clearpdf.ui.glass.GlassMenu
import com.chethan616.clearpdf.ui.glass.GlassMenuItem
import com.chethan616.clearpdf.ui.glass.MenuTrail

/**
 * The writing tools, in one list: the pen and what goes with it, the highlighter, the eraser, text,
 * shapes, a picture, a sticker, a note, a voice note, undo and redo. He chooses which sit on the bar
 * and in what order, and the choice is kept.
 */
enum class WritingTool(val id: String, val label: Int, val icon: ImageVector) {
    // one word each: a dock row holds six keys, and a long name in a narrow cell was the label
    // he saw cut in half. The whole set still says what each key does.
    Pen("pen", R.string.dock_draw, LucideIcons.PenLine),
    Highlighter("highlighter", R.string.dock_highlight, LucideIcons.Highlighter),
    Eraser("eraser", R.string.dock_eraser, LucideIcons.BrushCleaning),
    Text("text", R.string.dock_text, LucideIcons.Type),
    Shapes("shapes", R.string.dock_shapes, LucideIcons.Shapes),
    Picture("picture", R.string.dock_picture, LucideIcons.ImagePlus),
    Sticker("sticker", R.string.dock_sticker, LucideIcons.Smile),
    Note("note", R.string.dock_comment, LucideIcons.MessageSquareText),
    Audio("audio", R.string.dock_voice, LucideIcons.MicAudioLines),
    Undo("undo", R.string.dock_undo, LucideIcons.Undo2),
    Redo("redo", R.string.dock_redo, LucideIcons.Redo2),
    ;

    companion object {
        /** What the bar holds before he arranges it: everything he writes with, then undo and redo. */
        val DEFAULT = listOf(Pen, Highlighter, Eraser, Text, Shapes, Picture, Sticker, Note, Audio, Undo, Redo)

        fun of(id: String): WritingTool? = entries.firstOrNull { it.id == id }
    }
}

/** The tools that write on the page: the ones whose bar is the writing bar. */
fun ViewerTool.isWriting(): Boolean = when (this) {
    ViewerTool.Draw, ViewerTool.Markup, ViewerTool.Text, ViewerTool.Shape, ViewerTool.Comment -> true
    else -> false
}

/** The writing bar as he arranged it: the order he put it in, kept in the app's preferences. */
class WritingBarPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("writing_bar", Context.MODE_PRIVATE)

    var order by mutableStateOf(read())
        private set

    private fun read(): List<WritingTool> {
        val saved = prefs.getString("order", null)?.split(',')?.mapNotNull { WritingTool.of(it) }.orEmpty()
        // a tool added in a later version joins the end rather than vanishing
        return (saved + WritingTool.DEFAULT).distinct()
    }

    fun save(next: List<WritingTool>) {
        order = (next + WritingTool.DEFAULT).distinct()
        prefs.edit().putString("order", order.joinToString(",") { it.id }).apply()
    }
}

/** The pen's own picks: its thickness and its colour, shared with the highlighter as they were. */
@Composable
fun WritingBar(
    vm: AppViewModel,
    doc: OpenDocument,
    /** Everything the grid has no cell for, behind its More key. */
    more: List<QuickTool> = emptyList(),
    onTool: (QuickTool) -> Unit = {},
    labelOf: (QuickTool) -> Int = { it.label },
    menuAt: Rect? = null,
    onMenuAt: (Rect?) -> Unit = {},
) {
    val ctl = doc.controller
    val prefs = vm.toolPrefs
    val bar = vm.writingBar
    val picker = ctl.picker
    fun toggle(p: Picker) {
        ctl.picker = if (ctl.picker == p) Picker.None else p
    }
    var arranging by remember { mutableStateOf(false) }
    // the drawing tool's own choices: up when he taps Draw, Highlighter or Eraser
    var drawChoices by remember { mutableStateOf(false) }

    fun choose(tool: WritingTool) {
        when (tool) {
            WritingTool.Pen -> {
                ctl.drawMode = DrawMode.Pen
                vm.enterTool(doc, ViewerTool.Draw)
            }
            WritingTool.Highlighter -> {
                ctl.markup = TextMarkup.Highlight
                vm.enterTool(doc, ViewerTool.Markup)
            }
            WritingTool.Eraser -> {
                ctl.drawMode = DrawMode.Eraser
                vm.enterTool(doc, ViewerTool.Draw)
            }
            WritingTool.Text -> vm.enterTool(doc, ViewerTool.Text)
            WritingTool.Shapes -> vm.enterTool(doc, ViewerTool.Shape)
            WritingTool.Picture -> vm.placePicture(doc, small = false)
            WritingTool.Sticker -> vm.placePicture(doc, small = true)
            WritingTool.Note -> {
                ctl.commentMode = CommentMode.Text
                vm.enterTool(doc, ViewerTool.Comment)
            }
            WritingTool.Audio -> {
                ctl.commentMode = CommentMode.Voice
                vm.enterTool(doc, ViewerTool.Comment)
            }
            WritingTool.Undo -> vm.undo(doc)
            WritingTool.Redo -> vm.redo(doc)
        }
    }

    /** A long press on a drawing tool opens its colour, its size and its type; a tap just draws. */
    fun options(tool: WritingTool) {
        when (tool) {
            WritingTool.Pen -> { ctl.drawMode = DrawMode.Pen; vm.enterTool(doc, ViewerTool.Draw); drawChoices = true }
            WritingTool.Highlighter -> { ctl.markup = TextMarkup.Highlight; vm.enterTool(doc, ViewerTool.Markup); drawChoices = true }
            WritingTool.Eraser -> { ctl.drawMode = DrawMode.Eraser; vm.enterTool(doc, ViewerTool.Draw); drawChoices = true }
            else -> Unit
        }
    }

    fun chosen(tool: WritingTool): Boolean = when (tool) {
        WritingTool.Pen -> ctl.tool == ViewerTool.Draw && ctl.drawMode == DrawMode.Pen
        WritingTool.Eraser -> ctl.tool == ViewerTool.Draw && ctl.drawMode == DrawMode.Eraser
        WritingTool.Highlighter -> ctl.tool == ViewerTool.Markup && ctl.markup == TextMarkup.Highlight
        WritingTool.Text -> ctl.tool == ViewerTool.Text
        WritingTool.Shapes -> ctl.tool == ViewerTool.Shape
        WritingTool.Note -> ctl.tool == ViewerTool.Comment && ctl.commentMode == CommentMode.Text
        WritingTool.Audio -> ctl.tool == ViewerTool.Comment && ctl.commentMode == CommentMode.Voice
        else -> false
    }

    // every tool on screen at once, four to a row: nothing has to be scrolled to be found. The
    // chosen tool's own variants sit in a row of their own, only while that tool is in hand.
    val order = bar.order
    var dockRect by remember { mutableStateOf(Rect.Zero) }
    WritingDock(
        tools = order,
        chosen = ::chosen,
        onPick = ::choose,
        onLongPick = ::options,
        dockAt = { dockRect = it },
        variantsShown = ctl.tool == ViewerTool.Markup || ctl.tool == ViewerTool.Shape || ctl.tool == ViewerTool.Text,
        last = {
            if (more.isNotEmpty()) {
                DockKey(LucideIcons.LayoutGrid, stringResource(R.string.common_tool_more)) { onMenuAt(dockRect) }
            } else {
                DockKey(LucideIcons.SlidersHorizontal, stringResource(R.string.writing_bar_arrange)) { arranging = true }
            }
        },
    ) {
        when (ctl.tool) {
            ViewerTool.Markup -> {
                SubDivider()
                SubTool(LucideIcons.Underline, stringResource(R.string.common_tool_underline), ctl.markup == TextMarkup.Underline, { ctl.markup = TextMarkup.Underline })
                SubTool(LucideIcons.Strikethrough, stringResource(R.string.toolbar_strikethrough), ctl.markup == TextMarkup.Strikethrough, { ctl.markup = TextMarkup.Strikethrough })
            }
            ViewerTool.Shape -> {
                SubDivider()
                SubTool(LucideIcons.Square, stringResource(R.string.shape_rectangle), ctl.shape == ShapeKind.Rectangle, { ctl.shape = ShapeKind.Rectangle })
                SubTool(LucideIcons.Circle, stringResource(R.string.shape_oval), ctl.shape == ShapeKind.Oval, { ctl.shape = ShapeKind.Oval })
                SubTool(LucideIcons.Minus, stringResource(R.string.shape_line), ctl.shape == ShapeKind.Line, { ctl.shape = ShapeKind.Line })
                SubTool(LucideIcons.ArrowUpRight, stringResource(R.string.shape_arrow), ctl.shape == ShapeKind.Arrow, { ctl.shape = ShapeKind.Arrow })
            }
            ViewerTool.Text -> {
                SubDivider()
                SubProperty(LucideIcons.ALargeSmall, stringResource(R.string.toolbar_text_size), picker == Picker.TextSize) { toggle(Picker.TextSize) }
            }
            else -> {}
        }
    }

    if (drawChoices) {
        // switching tool here must not toggle the one he is already in off
        DrawChoicesSheet(prefs, ctl, onTool = { t -> if (ctl.tool != t) vm.enterTool(doc, t) }) { drawChoices = false }
    }

    if (arranging) {
        WritingBarSheet(bar) { arranging = false }
    }

    // everything the grid has no cell for, and the way to rearrange the bar, in one menu
    menuAt?.let { anchor ->
        GlassMenu(
            anchor, { onMenuAt(null) },
            listOf(
                GlassMenuItem(stringResource(R.string.writing_bar_arrange), LucideIcons.SlidersHorizontal) { onMenuAt(null); arranging = true },
            ) + more.map { tool ->
                GlassMenuItem(
                    stringResource(labelOf(tool)), tool.icon,
                    section = tool.group?.let { stringResource(it.label) },
                    trail = if (tool.subTools) MenuTrail.Chevron else MenuTrail.None,
                ) { onMenuAt(null); onTool(tool) }
            },
        )
    }
}

/** One row of the writing bar: keys at a fixed height, scrolling sideways when they do not fit. */
// room for the glyph and its whole name under it: at 54 dp the names were cut in half
internal val DockRowHeight = 64.dp

/** How many keys stand in one row: the whole bar is this many wide, so every tool is on screen. */
internal const val DockColumns = 4

/**
 * The writing bar's panel: solid, never translucent, hugging its two rows, with room inside its
 * rounded corners so no letter is cut by them. The rows are a fixed height and the panel wraps
 * them, so nothing can stretch it down the screen.
 */
@Composable
internal fun WritingDock(
    tools: List<WritingTool>,
    chosen: (WritingTool) -> Boolean,
    onPick: (WritingTool) -> Unit,
    /** A long press on a key: the tool's own choices, while a tap just uses them as they are. */
    onLongPick: (WritingTool) -> Unit = {},
    /** Where the panel sits on the screen, so a menu can open from it. */
    dockAt: (Rect) -> Unit = {},
    /** The twelfth place: Arrange, or More when the bar has tools behind it. */
    last: @Composable () -> Unit,
    variantsShown: Boolean = false,
    variants: @Composable RowScope.() -> Unit = {},
) {
    val c = clear
    // four to a row, and the last row ends with Arrange: every tool is on screen, nothing scrolls
    val rows = tools.chunked(DockColumns)
    Column(
        // the tag is first so it names the whole panel, padding and all, and the test measures
        // what he actually sees
        Modifier.fillMaxWidth().wrapContentHeight().testTag("writing-dock")
            .onGloballyPositioned { dockAt(it.boundsInWindow()) }
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(c.solidPanel)
            .border(1.dp, c.line, RoundedCornerShape(26.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CompositionLocalProvider(LocalGlassInk provides c.ink) {
            rows.forEachIndexed { index, row ->
                Row(
                    Modifier.fillMaxWidth().height(DockRowHeight),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.forEach { tool ->
                        Box(Modifier.weight(1f)) {
                            WritingKey(tool, chosen(tool), onClick = { onPick(tool) }, onLongClick = { onLongPick(tool) })
                        }
                    }
                    // the free place on the last row: Arrange, or everything behind More
                    if (index == rows.lastIndex) {
                        Box(Modifier.weight(1f)) { last() }
                    }
                    // a short row keeps the cells the width of the others
                    repeat(DockColumns - row.size - if (index == rows.lastIndex) 1 else 0) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            // the chosen tool's own variants, only while it is in hand
            if (variantsShown) {
                Row(
                    Modifier.fillMaxWidth().height(DockRowHeight),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { variants() }
            }
        }
    }
}

/** One key of the panel that is not a tool: Arrange, drawn as its own cell. */
@Composable
private fun DockKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val c = clear
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 2.dp).pressable(onClick, onLongClick = onLongClick, pressedScale = 0.86f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = c.ink, modifier = Modifier.size(20.dp))
        }
        // the caption is measured in dp, not sp: a bigger system text size cannot push a name
        // past the cell it sits in, which is what cut the labels before
        val caption = with(androidx.compose.ui.platform.LocalDensity.current) { 9.dp.toSp() }
        Text(label, style = ClearType.Caption.copy(fontSize = caption, lineHeight = caption * 1.25f), color = c.ink, maxLines = 1, softWrap = false)
    }
}

/** One key of the writing bar: its glyph and, when the bar names them, its name under it. */
@Composable
private fun WritingKey(tool: WritingTool, chosen: Boolean, onClick: () -> Unit, onLongClick: () -> Unit = {}) {
    val c = clear
    val named = LocalToolbarLabels.current
    val label = stringResource(tool.label)
    Column(
        // as wide as its name needs, never a fixed cell the name has to be cut to fit
        Modifier.fillMaxWidth().padding(horizontal = 2.dp).pressable(onClick, pressedScale = 0.86f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(if (chosen) Candy.Sky else Color.Transparent), contentAlignment = Alignment.Center) {
            Icon(tool.icon, label, tint = if (chosen) Color.White else c.ink, modifier = Modifier.size(20.dp))
        }
        if (named) {
            Text(
                label,
                style = ClearType.Caption.copy(
                    fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { 9.dp.toSp() },
                    lineHeight = with(androidx.compose.ui.platform.LocalDensity.current) { 11.dp.toSp() },
                ),
                color = c.ink,
                maxLines = 1, softWrap = false,
            )
        }
    }
}

/**
 * What he draws next: the drawing tool itself, its colour and its size, in one small sheet that
 * comes up when he taps Draw (or Highlighter or Eraser). Everything here applies to the next
 * stroke, so nothing has to be found at the end of the bar first.
 */
@Composable
private fun DrawChoicesSheet(prefs: ToolPrefs, ctl: ViewerController, onTool: (ViewerTool) -> Unit, onDone: () -> Unit) {
    val c = clear
    val erasing = ctl.tool == ViewerTool.Draw && ctl.drawMode == DrawMode.Eraser
    val styling = if (ctl.tool == ViewerTool.Markup) ctl.markup.styled else StyledTool.Ink
    GlassSheet(onDismiss = onDone, title = stringResource(R.string.writing_draw_title), subtitle = stringResource(R.string.writing_draw_body)) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
            Text(stringResource(R.string.writing_draw_tool), style = ClearType.Eyebrow, color = c.inkSoft, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DrawChip(stringResource(R.string.writing_draw_pen), ctl.tool == ViewerTool.Draw && ctl.drawMode == DrawMode.Pen, Modifier.weight(1f)) {
                    ctl.drawMode = DrawMode.Pen
                    onTool(ViewerTool.Draw)
                }
                DrawChip(stringResource(R.string.common_tool_highlight), ctl.tool == ViewerTool.Markup, Modifier.weight(1f)) {
                    ctl.markup = TextMarkup.Highlight
                    onTool(ViewerTool.Markup)
                }
                DrawChip(stringResource(R.string.photo_erase), erasing, Modifier.weight(1f)) {
                    ctl.drawMode = DrawMode.Eraser
                    onTool(ViewerTool.Draw)
                }
            }
            Text(stringResource(R.string.writing_draw_colour), style = ClearType.Eyebrow, color = c.inkSoft, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (colour in DrawColours) {
                    val on = prefs.color(styling) == colour
                    Box(
                        Modifier.size(32.dp).clip(CircleShape)
                            .background(colour)
                            .border(if (on) 3.dp else 1.dp, if (on) Candy.Sky else c.line, CircleShape)
                            .clickable { prefs.setColor(styling, colour) },
                    )
                }
            }
            Text(stringResource(if (erasing) R.string.toolbar_eraser_size else R.string.writing_draw_size), style = ClearType.Eyebrow, color = c.inkSoft, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            if (erasing) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in listOf(4f, 8f, 16f)) {
                        DrawChip(stringResource(R.string.toolbar_eraser_radius_pt, r.toInt()), prefs.eraserRadius == r, Modifier.weight(1f)) { prefs.updateEraserRadius(r) }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((w, label) in listOf(1f to R.string.writing_size_thin, 3f to R.string.writing_size_medium, 6f to R.string.writing_size_thick)) {
                        DrawChip(stringResource(label), prefs.inkWidth == w, Modifier.weight(1f)) { prefs.updateInkWidth(w) }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            SolidButton(stringResource(R.string.common_done), onDone, Modifier.fillMaxWidth(), weight = ButtonWeight.Primary)
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The colours a stroke can take: the app's own sweets, and black for the page. */
private val DrawColours = listOf(
    Color(0xFF111827), Candy.Tomato, Candy.Tangerine, Candy.Lemon, Candy.Lime, Candy.Mint, Candy.Sky, Candy.Grape, Candy.Bubblegum,
)

/** One choice in the drawing sheet: lit when it is the one in force. */
@Composable
private fun DrawChip(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = clear
    Box(
        modifier.height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (on) Candy.Sky.copy(alpha = 0.18f) else Color.Transparent)
            .border(if (on) 2.dp else 1.dp, if (on) Candy.Sky else c.line, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = c.ink, style = ClearType.Body.copy(fontSize = 14.sp), maxLines = 1, softWrap = false)
    }
}

/**
 * The bar's own arrangement: every writing tool in the order it is on the bar, each with a way up,
 * a way down and a way off, then the tools left off the bar to put back. The order is saved as it
 * changes, so the bar comes back the way he left it.
 */
@Composable
private fun WritingBarSheet(prefs: WritingBarPrefs, onDone: () -> Unit) {
    val c = clear
    val on = remember { prefs.order.toMutableStateList() }
    val off = remember { WritingTool.entries.filter { it !in prefs.order }.toMutableStateList() }

    fun save() = prefs.save(on.toList())

    GlassSheet(onDismiss = { save(); onDone() }, title = stringResource(R.string.writing_bar_arrange), subtitle = stringResource(R.string.writing_bar_arrange_body)) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.writing_bar_on_bar), style = ClearType.Eyebrow, color = c.inkSoft, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.writing_bar_reorder_hint), style = ClearType.Caption, color = c.inkSoft)
            }
            on.forEachIndexed { i, tool ->
                WritingBarRow(
                    tool = tool, c = c,
                    onUp = if (i > 0) ({ on.removeAt(i); on.add(i - 1, tool); save() }) else null,
                    onDown = if (i < on.lastIndex) ({ on.removeAt(i); on.add(i + 1, tool); save() }) else null,
                    onOff = { on.removeAt(i); off.add(tool); save() },
                )
            }
            if (off.isNotEmpty()) {
                Text(stringResource(R.string.writing_bar_off_bar), style = ClearType.Eyebrow, color = c.inkSoft, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
                off.forEach { tool ->
                    WritingBarRow(tool = tool, c = c, onUp = null, onDown = null, onOff = null, onAdd = {
                        off.remove(tool); on.add(tool); save()
                    })
                }
            }
            Spacer(Modifier.height(12.dp))
            SolidButton(stringResource(R.string.common_done), { save(); onDone() }, Modifier.fillMaxWidth(), weight = ButtonWeight.Primary)
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun WritingBarRow(
    tool: WritingTool,
    c: ClearColors,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onOff: (() -> Unit)?,
    onAdd: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(tool.icon, null, tint = c.ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(tool.label), color = c.ink, style = ClearType.Body, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onAdd != null) {
            ArrowKey(LucideIcons.Plus, stringResource(R.string.writing_bar_put_on)) { onAdd() }
        } else {
            ArrowKey(LucideIcons.ChevronUp, stringResource(R.string.writing_bar_move_up), onUp)
            ArrowKey(LucideIcons.ChevronDown, stringResource(R.string.writing_bar_move_down), onDown)
            ArrowKey(LucideIcons.X, stringResource(R.string.writing_bar_take_off), onOff)
        }
    }
}

@Composable
private fun ArrowKey(icon: ImageVector, label: String, onClick: (() -> Unit)?) {
    val c = clear
    val on = onClick != null
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
            .then(if (on) Modifier.clickable(onClick = onClick!!) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (on) c.ink else c.ink.copy(alpha = 0.25f), modifier = Modifier.size(18.dp))
    }
}
