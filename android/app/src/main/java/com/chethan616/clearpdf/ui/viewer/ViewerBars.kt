package com.chethan616.clearpdf.ui.viewer

import com.chethan616.clearpdf.ui.glass.cleanFloatingSurface
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.R
import com.chethan616.clearpdf.ui.LucideIcons
import com.chethan616.clearpdf.ui.screenColumn
import com.chethan616.clearpdf.ui.AppViewModel
import com.chethan616.clearpdf.ui.OpenDocument
import com.chethan616.clearpdf.ui.glass.GlassCircle
import com.chethan616.clearpdf.ui.glass.BarGlyphButton
import com.chethan616.clearpdf.ui.glass.GlassIcon
import com.chethan616.clearpdf.ui.glass.GlassMenu
import com.chethan616.clearpdf.ui.glass.GlassMenuItem
import com.chethan616.clearpdf.ui.glass.MenuTrail
import com.chethan616.clearpdf.ui.glass.GlassMotion
import com.chethan616.clearpdf.ui.glass.GlassPill
import com.chethan616.clearpdf.ui.glass.MinTouch
import com.chethan616.clearpdf.ui.glass.RoundedRectangle
import com.chethan616.clearpdf.ui.glass.LocalGlassInk
import com.chethan616.clearpdf.ui.glass.glass
import com.chethan616.clearpdf.ui.glass.glassBar
import com.chethan616.clearpdf.ui.glass.pressable
import com.chethan616.clearpdf.ui.glass.rememberGlassInk
import com.chethan616.clearpdf.ui.iconAccent
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.theme.ClearType
import com.chethan616.clearpdf.ui.theme.clear
import com.chethan616.clearpdf.ui.glass.Capsule
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** The room the floating top row takes: a 48 dp capsule and its margins. */
val TopBarHeight = 64.dp

/** The room the floating bottom dock takes: a 60 dp capsule and its margins. */
val BottomBarHeight = 76.dp

/**
 * The writing bar's own height: two rows of named keys in one solid panel, so the page area leaves
 * room for all of it and no word he is writing hides under it.
 */
val WritingBarHeight = 150.dp

/** The dock has no handle strip of its own. */
val QuickHandleHeight = 0.dp

/** The dock's room. */
val QuickBarHeight = BottomBarHeight

/**
 * The viewer's floating top row, iOS 26 style: a round glass Back (the same plain glass as every
 * glass button), a wide glass capsule with the document's name, the page it's on and Find, then
 * Share and More together in one glass capsule (a group, as iOS groups its bar buttons: one glass
 * instead of a cluster of stacked ones). With a tool out: a candy Done, the tool's name, and Undo /
 * Redo grouped the same way. All of it refracts the pages under it.
 */
@Composable
fun ViewerTopBar(
    title: String,
    subtitle: String?,
    toolTitle: String?,
    toolActive: Boolean,
    doneIsCheck: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTitle: (Rect) -> Unit,
    onSearch: (() -> Unit)?,
    onShare: () -> Unit,
    onMore: (Rect) -> Unit,
    contentAlpha: Float = 1f,
    /**
     * The title pill, Undo and Share while More is its menu: they step aside (0) so the menu doesn't
     * cut them off. More itself never follows this: it is the menu's glass, and when the menu folds
     * back the real button must be there at once (fading in from nothing, it blinked).
     */
    besideMenu: Float = 1f,
    undoLabel: String? = null,
    redoLabel: String? = null,
    /** More has become its menu ([com.chethan616.clearpdf.ui.glass.MorphButtonSurface]): the circle is that glass now. */
    moreHidden: Boolean = false,
    /**
     * Preferences ▸ Reading (#29): Share's place holds Open (another file, [onOpen]) instead, and
     * holding it shares. Null: Share, as the bar comes.
     */
    onOpen: (() -> Unit)? = null,
    tabCount: Int,
    onTabs: (() -> Unit)?,
) {
    // The bar is the app's own surface, not glass: no page, no text of the document, shows through
    // it or through anything on it.
    Box(Modifier.fillMaxWidth().height(TopBarHeight).background(clear.solidPanel)) {
    Row(
        Modifier.fillMaxWidth().height(TopBarHeight).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (toolActive && doneIsCheck) {
            GlassCircle(onClick = onBack, tint = Candy.Sky, label = stringResource(R.string.common_done)) { GlassIcon(LucideIcons.Check, null, Modifier.size(18.dp)) }
        } else {
            com.chethan616.clearpdf.ui.glass.SolidCircle(onClick = onBack, label = stringResource(R.string.common_back)) {
                GlassIcon(LucideIcons.ChevronLeft, null, Modifier.size(22.dp))
            }
        }
        var titleAnchor by remember { mutableStateOf(Rect.Zero) }
        com.chethan616.clearpdf.ui.glass.SolidPill(
            onClick = { if (minOf(contentAlpha, besideMenu) > 0.5f) onTitle(titleAnchor) },
            modifier = Modifier.weight(1f).onGloballyPositioned { titleAnchor = it.boundsInWindow() }
                .graphicsLayer { alpha = minOf(contentAlpha, besideMenu).coerceIn(0f, 1f) },
            height = 48.dp,
            horizontalPadding = 16.dp,
        ) {
            val ink = LocalGlassInk.current
            if (toolTitle != null) Box(Modifier.size(9.dp).clip(CircleShape).background(Candy.Sky))
            Column(Modifier.weight(1f)) {
                Text(
                    toolTitle ?: com.chethan616.clearpdf.engine.DocumentTypes.shortTitle(title),
                    style = ClearType.Title.copy(fontSize = 15.5.sp, lineHeight = 19.sp), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null && toolTitle == null) Text(subtitle, style = ClearType.Caption, color = ink.copy(alpha = 0.72f), maxLines = 1)
            }
            if (onSearch != null && !toolActive) {
                BarGlyphButton(onSearch, stringResource(R.string.viewer_find_in_document), size = MinTouch, enabled = minOf(contentAlpha, besideMenu) > 0.5f) {
                    Icon(LucideIcons.Search, null, tint = ink, modifier = Modifier.size(19.dp))
                }
            }
        }
        if (toolActive) {
            if (canUndo || canRedo) {
                if (canUndo) com.chethan616.clearpdf.ui.glass.SolidCircle(onClick = onUndo, label = stringResource(R.string.common_undo)) {
                    GlassIcon(LucideIcons.Undo2, null, Modifier.size(20.dp))
                }
                if (canRedo) com.chethan616.clearpdf.ui.glass.SolidCircle(onClick = onRedo, label = stringResource(R.string.common_redo)) {
                    GlassIcon(LucideIcons.Redo2, null, Modifier.size(20.dp))
                }
            }
        } else {
            if (canUndo) UndoMenuButton(
                canUndo, canRedo, onUndo, onRedo, undoLabel, redoLabel,
                modifier = Modifier.graphicsLayer { alpha = minOf(contentAlpha, besideMenu).coerceIn(0f, 1f) },
                enabled = minOf(contentAlpha, besideMenu) > 0.5f,
            )
            val ready = { minOf(contentAlpha, besideMenu) > 0.5f }
            com.chethan616.clearpdf.ui.glass.SolidCircle(
                onClick = { if (ready()) (onOpen ?: onShare)() },
                modifier = Modifier.graphicsLayer { alpha = minOf(contentAlpha, besideMenu).coerceIn(0f, 1f) },
                onLongClick = if (onOpen != null) ({ if (ready()) onShare() }) else null,
                label = stringResource(if (onOpen != null) R.string.viewer_open_another else R.string.common_share),
            ) {
                GlassIcon(if (onOpen != null) LucideIcons.FolderOpen else LucideIcons.Share2, null, Modifier.size(19.dp))
            }
            var moreAnchor by remember { mutableStateOf(Rect.Zero) }
            com.chethan616.clearpdf.ui.glass.SolidCircle(
                onClick = { if (contentAlpha > 0.5f) onMore(moreAnchor) },
                label = stringResource(R.string.common_more_options),
                modifier = Modifier.onGloballyPositioned { moreAnchor = it.boundsInWindow() }
                    .graphicsLayer { alpha = if (moreHidden) 0f else contentAlpha.coerceIn(0f, 1f) },
            ) {
                GlassIcon(LucideIcons.Ellipsis, null, Modifier.size(21.dp))
            }
            if (onTabs != null) com.chethan616.clearpdf.ui.glass.SolidCircle(
                onClick = { if (ready()) onTabs() },
                label = stringResource(R.string.pdf_tabs),
                modifier = Modifier.graphicsLayer { alpha = minOf(contentAlpha, besideMenu) },
            ) {
                val ink = LocalGlassInk.current
                Box(contentAlignment = Alignment.Center,
                    modifier = Modifier.border(1.5.dp, ink, RoundedRectangle(5.dp))
                        .padding(horizontal = 4.dp).height(20.dp).widthIn(min = 14.dp)) {
                    Text(java.text.NumberFormat.getIntegerInstance().format(tabCount), style = ClearType.Caption, color = ink)
                }
            }
        }
    }
    }
}

/**
 * The viewer's bars coming and going: they spring in from their edge on the glass spring (Settings ▸
 * Motion), swelling a touch past rest, and ease away. They move as finished textures, so the glass is
 * not re-blurred on every frame of the slide.
 */
@Composable
fun GlassBars(visible: Boolean, fromTop: Boolean, content: @Composable () -> Unit) {
    val p = remember { androidx.compose.animation.core.Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        p.animateTo(if (visible) 1f else 0f, if (visible) com.chethan616.clearpdf.ui.glass.GlassMotion.unfold() else com.chethan616.clearpdf.ui.glass.Fluid.dismiss())
    }
    val shown by remember(visible) { androidx.compose.runtime.derivedStateOf { visible || p.value > 0.002f } }
    if (!shown) return
    Box(
        // Move the touch targets along with the toolbar during the transition.
        Modifier.graphicsLayer {
            val v = p.value
            val away = (1f - v).coerceAtLeast(0f)
            // past rest only a little, and only toward the middle of the screen
            val over = (v - 1f).coerceAtLeast(0f) * 10.dp.toPx()
            translationY = (if (fromTop) -1f else 1f) * (away * size.height * 0.8f - over)
            val s = 0.94f + 0.06f * v.coerceIn(0f, 1f)
            scaleX = s
            scaleY = s
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, if (fromTop) 0f else 1f)
            alpha = v.coerceIn(0f, 1f)
        },
    ) { content() }
}

/** Undo: a standalone viewer glass button, matching Back and More tools. */
@Composable
fun UndoMenuButton(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    undoLabel: String? = null,
    redoLabel: String? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(Rect.Zero) }
    com.chethan616.clearpdf.ui.glass.SolidCircle(
        onClick = { if (enabled && (canUndo || canRedo)) open = true },
        modifier = modifier.onGloballyPositioned { anchor = it.boundsInWindow() },
        label = stringResource(R.string.viewer_undo_or_redo),
    ) { GlassIcon(LucideIcons.Undo2, null, Modifier.size(20.dp)) }
    if (open && enabled) {
        val items = buildList {
            if (canUndo) add(GlassMenuItem(undoLabel?.let { stringResource(R.string.viewer_undo_named, it) } ?: stringResource(R.string.common_undo), LucideIcons.Undo2, onClick = onUndo))
            if (canRedo) add(GlassMenuItem(redoLabel?.let { stringResource(R.string.viewer_redo_named, it) } ?: stringResource(R.string.common_redo), LucideIcons.Redo2, onClick = onRedo))
        }
        GlassMenu(anchor, { open = false }, items)
    }
}

/**
 * Find, floating where the top row was: the persistent viewer back button, then a glass capsule holding the
 * field, the "3 of 12" count (Extra Features), clear, Previous and Next.
 */
@Composable
fun SearchBar(
    progress: () -> Float,
    query: String,
    onQuery: (String) -> Unit,
    canStep: Boolean,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    count: String? = null,
) {
    val ink = rememberGlassInk(clear.ink)
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val findLabel = stringResource(R.string.viewer_find_in_document)
    LaunchedEffect(Unit) {
        // Let the pill morph first; opening the IME immediately resizes the whole document viewport.
        delay(180)
        focus.requestFocus()
    }
    // the field is the title pill stretched over Share and More (their two glass circles and gap), on
    // a damped glass spring; its words come in once it has room and leave first
    Row(
        Modifier.fillMaxWidth().height(TopBarHeight).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The viewer's Back button remains in the same position for the whole morph. Keeping just
        // one glass control here avoids two overlapping lenses making the glyph flicker.
        Spacer(Modifier.size(40.dp))
        Row(
            Modifier.weight(1f).height(48.dp)
                .layout { m, cs ->
                    val full = cs.maxWidth
                    val start = (full - 88.dp.roundToPx()).coerceAtLeast(full / 2)
                    val p = progress().coerceIn(0f, 1f)
                    val w = (start + (full - start) * p).toInt().coerceIn(1, full)
                    val placeable = m.measure(cs.copy(minWidth = w, maxWidth = w))
                    layout(full, placeable.height) { placeable.place(0, 0) }
                }
                .then(ink.modifier)
                .glassBar(edge = ink.edge, lift = ink.lift).padding(start = 16.dp, end = 4.dp)
                .graphicsLayer { alpha = ((progress().coerceIn(0f, 1f) - 0.35f) / 0.45f).coerceIn(0f, 1f) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalGlassInk provides ink.color) {
                Icon(LucideIcons.Search, null, tint = ink.color.copy(alpha = 0.70f), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = ClearType.Body.copy(color = ink.color),
                    cursorBrush = SolidColor(Candy.Tomato),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        keyboard?.hide()
                        onSubmit()
                    }),
                    modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = findLabel },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text(findLabel, style = ClearType.Body, color = ink.color.copy(alpha = 0.62f), maxLines = 1)
                            inner()
                        }
                    },
                )
                if (count != null) Text(count, style = ClearType.Label, color = ink.color.copy(alpha = 0.68f), maxLines = 1, modifier = Modifier.padding(horizontal = 4.dp))
                if (query.isNotEmpty()) StepButton(LucideIcons.X, stringResource(R.string.common_clear), true, onClear)
                StepButton(LucideIcons.ChevronUp, stringResource(R.string.viewer_find_previous), canStep, onPrev)
                StepButton(LucideIcons.ChevronDown, stringResource(R.string.viewer_find_next), canStep, onNext)
            }
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    // the glyph is all that shows; the box is the 48 dp a finger needs
    Box(Modifier.size(MinTouch).pressable(onClick, enabled = enabled).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        val ink = LocalGlassInk.current.takeIf { it != Color.Unspecified } ?: clear.ink
        Icon(icon, null, tint = ink.copy(alpha = if (enabled) 0.82f else 0.30f), modifier = Modifier.size(19.dp))
    }
}

/** How many tools fit in the dock at a screen [widthDp] wide (More tools takes its own bubble). */
internal fun dockSlots(widthDp: Int): Int = when {
    widthDp >= 768 -> 8
    widthDp >= 460 -> 6
    else -> 5
}

/**
 * The floating dock, in the manner of the tools' own bars (Edit, Comment, Fill & Sign): the tools
 * the reader keeps there as glyphs on one glass capsule, the one just tapped on a blue disc for a
 * moment, and More as a blue glass circle beside it (where those bars keep Done). One capsule
 * is one piece of glass to draw, where a row of glass circles was one each.
 */
@Composable
fun QuickToolbar(
    tools: List<QuickTool>,
    onTool: (QuickTool) -> Unit,
    /** Name each tool under its glyph (Settings ▸ Toolbar labels). */
    labels: Boolean = true,
    /** Everything the dock has no room for, in the fixed order its groups go in. */
    more: List<QuickTool> = emptyList(),
    /** What each tool is called on this document ("Edit Word" on a Word document). */
    labelOf: (QuickTool) -> Int = { it.label },
    /** Whether a tool applies to this document: one that does not stays in the menu, dimmed. */
    enabledOf: (QuickTool) -> Boolean = { true },
    /** Rows after the tools: actions that are not tools, such as Share. */
    extra: List<GlassMenuItem> = emptyList(),
    /** Where the More menu is anchored, held by the viewer so the bar's own recomposition can't lose it. */
    menuAt: Rect? = null,
    onMenuAt: (Rect?) -> Unit = {},
) {
    val width = LocalConfiguration.current.screenWidthDp
    // Leave room for a readable label and keep the remaining actions in More.
    val slots = toolbarSlots(width, clear.clean)
    val shown = tools.take(slots)
    // The four-dot control is an anchored action menu, not another bottom sheet. It holds what
    // the dock has no room for, already worked out by the one layout both menus share.
    val overflow = remember(more) { more.distinct() }
    var moreRect by remember { mutableStateOf(Rect.Zero) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (menuAt != null) 45f else 0f, GlassMotion.morph(), label = "more")
    // the tool just tapped, lit for a moment
    var lit by remember { mutableStateOf<QuickTool?>(null) }
    LaunchedEffect(lit) {
        if (lit != null) {
            kotlinx.coroutines.delay(420)
            lit = null
        }
    }
    if (clear.clean) {
        Row(
            Modifier.fillMaxWidth().screenColumn().height(BottomBarHeight).padding(horizontal = 12.dp, vertical = 4.dp)
                .cleanFloatingSurface(RoundedRectangle(16.dp)).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tool in shown) {
                LabeledDockItem(tool.icon, stringResource(labelOf(tool)), Modifier.weight(1f), lit == tool, labels) {
                    lit = tool
                    onTool(tool)
                }
            }
            if (overflow.isNotEmpty()) {
                LabeledDockItem(
                    LucideIcons.LayoutGrid, stringResource(R.string.common_tool_more),
                    Modifier.weight(1f).onGloballyPositioned { moreRect = it.boundsInWindow() }, menuAt != null, labels,
                ) { onMenuAt(moreRect) }
            }
        }
    } else Row(
        // a phone's dock in the middle of a larger screen (#157), its tools not spread across it
        Modifier.fillMaxWidth().screenColumn().height(BottomBarHeight).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val ink = rememberGlassInk(clear.ink)
        Row(
            Modifier.weight(1f).fillMaxHeight().then(ink.modifier).glassBar(edge = ink.edge, lift = ink.lift).padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalGlassInk provides ink.color) {
                for (t in shown) DockItem(t.icon, stringResource(labelOf(t)), lit == t, labels) {
                    lit = t
                    onTool(t)
                }
            }
        }
        // Office documents have their own concise toolbar. PDFs use the menu for the remaining
        // tools rather than opening the old grid sheet.
        if (overflow.isNotEmpty()) GlassCircle(
            onClick = { onMenuAt(moreRect) },
            size = 48.dp,
            tint = Candy.Sky,
            // solid, not blended over the page: a washed-out blue lost its white glyph on white (#158)
            solid = true,
            label = stringResource(R.string.common_tool_more),
            modifier = Modifier.onGloballyPositioned { moreRect = it.boundsInWindow() },
        ) {
            GlassIcon(LucideIcons.LayoutGrid, null, Modifier.size(22.dp).androidxRotate(turn))
        }
    }
    menuAt?.let { anchor ->
        // the order the caller gave (a fixed group order for a PDF's More, his own order for an
        // office document's one button), then the rows that are not tools
        GlassMenu(anchor, { onMenuAt(null) }, overflow.map { tool ->
            GlassMenuItem(
                stringResource(labelOf(tool)), tool.icon,
                section = tool.group?.let { stringResource(it.label) },
                trail = if (tool.subTools) MenuTrail.Chevron else MenuTrail.None,
                enabled = enabledOf(tool),
            ) { onMenuAt(null); onTool(tool) }
        } + extra)
    }
}

/** One button of the study toolbar: its glyph, its word under it, and whether its tool is out. */
private class StudyButton(val label: String, val icon: ImageVector, val on: Boolean, val go: () -> Unit)

/**
 * The study toolbar: every tool he marks a page up with, on the bar itself rather than in a menu.
 * Two rows of glyphs with their words under them, on the app's own solid surface (nothing shows the
 * page through), with Undo and Redo at the end. A tool with choices (pen, highlighter, eraser) opens
 * its own bar with its thickness and colours when tapped, so the choices stay one tap away.
 */
@Composable
fun StudyToolbar(
    vm: AppViewModel,
    doc: OpenDocument,
    /** Everything the bar has no room for (Combine, Organize, Crop, Export…), behind its More button. */
    more: List<QuickTool> = emptyList(),
    onTool: (QuickTool) -> Unit = {},
    labelOf: (QuickTool) -> Int = { it.label },
    menuAt: Rect? = null,
    onMenuAt: (Rect?) -> Unit = {},
) {
    val ctl = doc.controller
    val inDraw = ctl.tool == ViewerTool.Draw
    val rows = listOf(
        listOf(
            StudyButton(stringResource(R.string.common_tool_draw), LucideIcons.PenLine, inDraw && ctl.drawMode == DrawMode.Pen) {
                ctl.drawMode = DrawMode.Pen
                vm.enterTool(doc, ViewerTool.Draw)
                if (doc.controller.tool == ViewerTool.Draw) ctl.drawMode = DrawMode.Pen
            },
            StudyButton(stringResource(R.string.common_tool_highlight), LucideIcons.Highlighter, ctl.tool == ViewerTool.Markup) {
                ctl.markup = TextMarkup.Highlight
                vm.enterTool(doc, ViewerTool.Markup)
            },
            StudyButton(stringResource(R.string.photo_erase), LucideIcons.BrushCleaning, inDraw && ctl.drawMode == DrawMode.Eraser) {
                vm.enterTool(doc, ViewerTool.Draw)
                if (doc.controller.tool == ViewerTool.Draw) ctl.drawMode = DrawMode.Eraser
            },
            StudyButton(stringResource(R.string.toolbar_tool_text), LucideIcons.Type, ctl.tool == ViewerTool.Text) { vm.enterTool(doc, ViewerTool.Text) },
            StudyButton(stringResource(R.string.tool_shapes), LucideIcons.Shapes, ctl.tool == ViewerTool.Shape) { vm.enterTool(doc, ViewerTool.Shape) },
        ),
        listOf(
            StudyButton(stringResource(R.string.tool_picture), LucideIcons.ImagePlus, false) { vm.placePicture(doc, small = false) },
            StudyButton(stringResource(R.string.tool_sticker), LucideIcons.Smile, false) { vm.placePicture(doc, small = true) },
            StudyButton(stringResource(R.string.common_tool_comment), LucideIcons.MessageSquareText, ctl.tool == ViewerTool.Comment && ctl.commentMode == CommentMode.Text) {
                ctl.commentMode = CommentMode.Text
                vm.enterTool(doc, ViewerTool.Comment)
            },
            StudyButton(stringResource(R.string.toolbar_voice_comment), LucideIcons.MicAudioLines, ctl.tool == ViewerTool.Comment && ctl.commentMode == CommentMode.Voice) {
                ctl.commentMode = CommentMode.Voice
                vm.enterTool(doc, ViewerTool.Comment)
            },
            StudyButton(stringResource(R.string.word_undo), LucideIcons.Undo2, false) { vm.undo(doc) },
            StudyButton(stringResource(R.string.word_redo), LucideIcons.Redo2, false) { vm.redo(doc) },
        ),
    )
    val ink = rememberGlassInk(clear.ink)
    var moreRect by remember { mutableStateOf(Rect.Zero) }
    Row(
        Modifier.fillMaxWidth().screenColumn().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f).then(ink.modifier).glassBar(edge = ink.edge, lift = ink.lift).padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            for (row in rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    for (b in row) StudyToolButton(b, Modifier.weight(1f))
                }
            }
        }
        if (more.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            GlassCircle(
                onClick = { onMenuAt(moreRect) },
                size = 48.dp,
                tint = Candy.Sky,
                solid = true,
                label = stringResource(R.string.common_tool_more),
                modifier = Modifier.onGloballyPositioned { moreRect = it.boundsInWindow() },
            ) { GlassIcon(LucideIcons.LayoutGrid, null, Modifier.size(22.dp)) }
        }
    }
    menuAt?.let { anchor ->
        GlassMenu(anchor, { onMenuAt(null) }, more.map { tool ->
            GlassMenuItem(
                stringResource(labelOf(tool)), tool.icon,
                section = tool.group?.let { stringResource(it.label) },
                trail = if (tool.subTools) MenuTrail.Chevron else MenuTrail.None,
            ) { onMenuAt(null); onTool(tool) }
        })
    }
}

/** One study tool: a glyph on its disc while it is out, its word under it, never cut off. */
@Composable
private fun StudyToolButton(b: StudyButton, modifier: Modifier) {
    val disc by animateColorAsState(if (b.on) Candy.Sky else Color.Transparent, GlassMotion.settle(), label = "study")
    val ink = com.chethan616.clearpdf.ui.glass.LocalGlassInk.current.takeIf { it != Color.Unspecified } ?: clear.ink
    val glyph by animateColorAsState(if (b.on) Color.White else ink, GlassMotion.settle(), label = "studyInk")
    Column(
        modifier.height(52.dp).pressable(b.go, pressedScale = 0.88f).semantics { contentDescription = b.label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(disc), contentAlignment = Alignment.Center) {
            Icon(b.icon, null, Modifier.size(19.dp), tint = glyph)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            b.label,
            style = ClearType.Caption.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = if (b.on) Candy.Sky else ink,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
        )
    }
}

@Composable
private fun LabeledDockItem(icon: ImageVector, label: String, modifier: Modifier, lit: Boolean, showLabel: Boolean, onClick: () -> Unit) {
    val c = clear
    Column(
        modifier.fillMaxHeight().clip(RoundedRectangle(12.dp))
            .background(if (lit) Candy.Sky.copy(alpha = 0.16f) else Color.Transparent)
            .pressable(onClick).padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(if (showLabel) 20.dp else 24.dp), tint = c.ink)
        if (showLabel) Text(
            label, style = ClearType.Caption, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

private fun Modifier.androidxRotate(degrees: Float) = this.graphicsLayer { rotationZ = degrees }

/**
 * A tool of the dock: its glyph in the bar's ink over its name, so five look-alike glyphs (edit, comment,
 * eraser, highlighter, scribble) are told apart without trying each (#158); [lit], white on a blue pill.
 */
@Composable
private fun DockItem(icon: ImageVector, label: String, lit: Boolean, showLabel: Boolean, onClick: () -> Unit) {
    val disc by animateColorAsState(if (lit) Candy.Sky else Color.Transparent, GlassMotion.settle(), label = "dock")
    val ink = com.chethan616.clearpdf.ui.glass.LocalGlassInk.current.takeIf { it != Color.Unspecified } ?: clear.ink
    val glyph by animateColorAsState(if (lit) Color.White else ink, GlassMotion.settle(), label = "dockInk")
    Column(
        // as wide as its name needs, so no dock name is cut to fit a cell
        Modifier.widthIn(min = 54.dp).padding(horizontal = 2.dp).fillMaxHeight().pressable(onClick, pressedScale = 0.86f).semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(width = 44.dp, height = 28.dp).clip(Capsule).background(disc), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = glyph, modifier = Modifier.size(21.dp))
        }
        if (showLabel) {
            Spacer(Modifier.height(2.dp))
            Text(
                label, style = ClearType.Caption.copy(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                color = ink, maxLines = 1, softWrap = false,
            )
        }
    }
}

/** Whether the bars name each tool under its glyph (Settings ▸ Toolbar labels). */
val LocalToolbarLabels = androidx.compose.runtime.compositionLocalOf { true }

/** No line along bars any more: glass floats. Kept so the tools' own bars can call it. */
fun Modifier.barTopLine(): Modifier = this

/**
 * A tool's sub-toolbar: its buttons on a floating glass capsule, centred, sliding sideways when they
 * don't all fit (to a tool when it's chosen).
 */
@Composable
fun SubToolbar(content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    val c = clear
    BoxWithConstraints(Modifier.fillMaxWidth().height(BottomBarHeight).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        // solid, and the ink is the theme's own: sampling the glass for the labels left them dark
        // on a dark bar, which is what he could not read
        Row(
            Modifier.widthIn(max = maxWidth).fillMaxHeight()
                .clip(Capsule)
                .background(c.solidPanel)
                .border(1.dp, c.line, Capsule)
                .horizontalScroll(scroll).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) { CompositionLocalProvider(LocalSubToolbarScroll provides scroll, LocalGlassInk provides c.ink) { content() } }
    }
}

/** The scrolling bar a sub-toolbar tool sits in (none outside one). */
private val LocalSubToolbarScroll = staticCompositionLocalOf<androidx.compose.foundation.ScrollState?> { null }

/** When the tool becomes the chosen one, the bar scrolls to bring it to the start (as far as it goes). */
@Composable
private fun Modifier.slideToWhenChosen(selected: Boolean): Modifier {
    val scroll = LocalSubToolbarScroll.current ?: return this
    var x by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(selected) {
        if (!selected) return@LaunchedEffect
        val at = snapshotFlow { x }.first { it != null } ?: return@LaunchedEffect
        scroll.animateScrollTo(at)
    }
    return onPlaced { x = it.positionInParent().x.toInt() }
}

/** A sub-toolbar tool; the chosen one sits on a candy disc. */
@Composable
fun SubTool(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    SubButton(icon, description, selected, onClick, enabled, width = 54.dp)
}

/** Fill & Sign's text tool: an "A" in a dashed box (a field to type in). */
@Composable
fun SubTextField(description: String, selected: Boolean, onClick: () -> Unit) {
    SubFace(description, selected, onClick, 54.dp) { tint ->
        Box(
            Modifier.size(22.dp).drawBehind {
                val w = 1.6.dp.toPx()
                drawRect(
                    tint, topLeft = Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
                    style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.dp.toPx()))),
                )
            },
            contentAlignment = Alignment.Center,
        ) { Text("A", color = tint, fontSize = 13.sp, style = ClearType.Tile.copy(fontSize = 13.sp)) }
    }
}

/** A sub-toolbar tool drawn as a filled dot (Fill & Sign's dot mark). */
@Composable
fun SubDot(description: String, selected: Boolean, onClick: () -> Unit) {
    SubFace(description, selected, onClick, 54.dp) { tint -> Box(Modifier.size(9.dp).background(tint, CircleShape)) }
}

/** A sub-toolbar property (line thickness, text size): narrower, a soft disc while its picker is open. */
@Composable
fun SubProperty(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    SubButton(icon, description, selected, onClick, true, width = 46.dp, shaded = true)
}

@Composable
private fun SubButton(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean, width: Dp, shaded: Boolean = false) {
    SubFace(description, selected, onClick, width, enabled, shaded) { tint -> Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** The face every sub-toolbar button shares: a jelly press and, chosen, a candy disc with white ink. */
@Composable
private fun SubFace(description: String, selected: Boolean, onClick: () -> Unit, width: Dp, enabled: Boolean = true, shaded: Boolean = false, glyph: @Composable (Color) -> Unit) {
    val c = clear
    val ink = com.chethan616.clearpdf.ui.glass.LocalGlassInk.current.takeIf { it != Color.Unspecified } ?: c.ink
    val vivid = selected && !shaded
    val disc by animateColorAsState(
        when {
            vivid -> Candy.Sky
            selected -> (com.chethan616.clearpdf.ui.glass.LocalGlassInk.current.takeIf { it != Color.Unspecified } ?: c.ink).copy(alpha = 0.10f)
            else -> Color.Transparent
        },
        GlassMotion.settle(), label = "sub",
    )
    val named = LocalToolbarLabels.current
    Column(
        // as wide as its name needs: a fixed cell cut names like "Add image" to "Add ima…"
        Modifier.widthIn(min = width).padding(horizontal = 2.dp).fillMaxHeight().slideToWhenChosen(vivid).pressable(onClick, enabled = enabled, pressedScale = 0.86f).semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(disc))
            glyph(if (!enabled) ink.copy(alpha = 0.38f) else if (vivid) Color.White else ink)
        }
        // the tool's name under its glyph: five look-alike glyphs are told apart without trying each
        if (named) Text(
            description,
            style = ClearType.Caption.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = if (!enabled) ink.copy(alpha = 0.38f) else ink,
            maxLines = 1, softWrap = false,
        )
    }
}

/** A sub-toolbar divider. */
@Composable
fun SubDivider() {
    Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(28.dp).background(clear.line))
}

/** The colour button of a sub-toolbar: a bead of the tool's colour, ringed while its picker is open. */
@Composable
fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    val c = clear
    val colourLabel = stringResource(R.string.viewer_colour)
    Box(
        Modifier.width(46.dp).fillMaxHeight().pressable(onClick, pressedScale = 0.86f).semantics { contentDescription = colourLabel },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(38.dp).border(2.dp, c.ink.copy(alpha = 0.5f), CircleShape))
        Box(Modifier.size(26.dp).clip(CircleShape).background(color).border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape))
    }
}
