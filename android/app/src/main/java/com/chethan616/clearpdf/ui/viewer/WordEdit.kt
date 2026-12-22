package com.chethan616.clearpdf.ui.viewer

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.chethan616.clearpdf.R
import com.chethan616.clearpdf.ui.AppViewModel
import com.chethan616.clearpdf.ui.LucideIcons
import com.chethan616.clearpdf.ui.OpenDocument
import com.chethan616.clearpdf.ui.glass.GlassCircle
import com.chethan616.clearpdf.ui.glass.GlassIcon
import com.chethan616.clearpdf.ui.glass.InkOnLight
import com.chethan616.clearpdf.ui.glass.LocalGlassInk
import com.chethan616.clearpdf.ui.glass.glassBar
import com.chethan616.clearpdf.ui.glass.pressable
import com.chethan616.clearpdf.ui.glass.rememberGlassInk
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.theme.clear

/**
 * Word editing as a PDF's text is edited: the paragraph tapped opens in a box over the page, at the
 * document's size and weight, outlined in the selection blue; typing happens right there, and the
 * text goes into the document when another paragraph is tapped or Done is.
 */
@Composable
fun WordEditLayer(vm: AppViewModel, doc: OpenDocument) {
    val para = vm.wordPara ?: return
    val v = doc.viewer
    val density = androidx.compose.ui.platform.LocalDensity.current
    val a = v.pageToScreen(para.page.toInt(), para.x0, para.y0)
    val b = v.pageToScreen(para.page.toInt(), para.x1, para.y1)
    val f = vm.wordFormat
    val points = f.optDouble("size", 11.0).toFloat().takeIf { it > 0f } ?: 11f
    val px = points * v.pixelsPerPoint(para.page.toInt())
    val sp = with(density) { (px / fontScale).toSp() }
    val focus = remember(para) { FocusRequester() }
    // the caret starts where he tapped, not at the paragraph's end
    var value by remember(para) {
        mutableStateOf(
            TextFieldValue(
                vm.wordDraft,
                TextRange(vm.wordCaretOffset.coerceIn(0, vm.wordDraft.length)),
            ),
        )
    }
    LaunchedEffect(para) { focus.requestFocus() }
    // The caret kept in sight above the keyboard and the dock, the way the PDF text editor does it:
    // through reveal(), which also makes room past the end of a page that fits the screen. A plain
    // scroll could not move a one-page document at all, and the box grew as he typed without the
    // scroll ever running again.
    val imeBottom = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
    val dockPx = doc.controller.toolBarPx
    val engineCaret = vm.wordCaret
    val caretBottomPx = engineCaret?.takeIf { it.page.toInt() == para.page.toInt() }?.let {
        v.pageToScreen(it.page.toInt(), it.x, it.top).y + it.height * v.pixelsPerPoint(it.page.toInt())
    } ?: (a.y + (b.y - a.y))
    LaunchedEffect(para, imeBottom, dockPx, caretBottomPx, v.viewH) {
        if (imeBottom <= 0) v.endTyping()
        if (imeBottom <= 0 && dockPx <= 0f) return@LaunchedEffect
        v.reveal(caretBottomPx + with(density) { 6.dp.toPx() }, imeBottom.toFloat(), dockPx)
    }
    androidx.compose.runtime.DisposableEffect(para) { onDispose { v.endTyping() } }
    // No field over the page at all. The keyboard writes into the paragraph itself through the
    // engine, so the page re-lays the paragraph out with its own margins, line height, font and bidi
    // on every keystroke; the caret drawn is the document's own, not a field's.
    val caret = vm.wordCaret
    // the invisible sink the keyboard types into: one pixel in the paragraph's corner, so it never
    // swallows a tap meant for the page
    Box(
        Modifier.offset { androidx.compose.ui.unit.IntOffset(a.x.toInt(), a.y.toInt()) }
            .size(1.dp)
            .alpha(0f),
    ) {
        BasicTextField(
            value = value,
            onValueChange = { v2 ->
                value = v2
                vm.wordReplaceParagraph(doc, v2.text, v2.selection.end)
            },
            textStyle = TextStyle(color = Color.Transparent, fontSize = sp),
            cursorBrush = SolidColor(Color.Transparent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.size(1.dp).focusRequester(focus),
        )
    }
    // the caret, where the document puts it
    if (caret != null && caret.page.toInt() == para.page.toInt()) {
        val p0 = v.pageToScreen(caret.page.toInt(), caret.x, caret.top)
        val hPx = caret.height * v.pixelsPerPoint(caret.page.toInt())
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(p0.x.toInt(), p0.y.toInt()) }
                .width(with(density) { 2.dp })
                .height(with(density) { hPx.toDp() })
                .background(Candy.Sky),
        )
    }
}

/**
 * The formatting dock while a Word document is edited: Done, undo and redo, then WordCraft's
 * Home tab: bold, italic, underline, bullets, numbering, alignment, heading, in one glass capsule.
 */
@Composable
fun WordEditDock(vm: AppViewModel, doc: OpenDocument) {
    val f = vm.wordFormat
    Row(
        Modifier
            .fillMaxWidth()
            .height(BottomBarHeight)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            // the caret scroll measures this bar instead of guessing at it
            .onSizeChanged { doc.controller.toolBarPx = it.height.toFloat() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassCircle(onClick = { vm.stopWordEdit() }, size = 48.dp, tint = Candy.Sky, label = stringResource(R.string.common_done)) {
            GlassIcon(LucideIcons.Check, null, Modifier.size(19.dp))
        }
        // the pill is opaque, so its icons take the theme's ink: InkOnLight over the dark pill drew
        // dark glyphs on a dark bar, which is the empty black pill he saw
        val probe = rememberGlassInk(InkOnLight)
        CompositionLocalProvider(LocalGlassInk provides clear.ink) {
            Row(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .then(probe.modifier)
                    // solid, not glass: the page read through it and he could not read the keys
                    .background(
                        if (clear.dark) Color(0xFF17171B) else Color.White,
                        androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                    )
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                EditKey(LucideIcons.Undo2, stringResource(R.string.word_undo), doc.info.undo != null) { vm.wordRun(doc, "edit.undo") }
                EditKey(LucideIcons.Redo2, stringResource(R.string.word_redo), doc.info.redo != null) { vm.wordRun(doc, "edit.redo") }
                EditKey(LucideIcons.Bold, stringResource(R.string.word_bold), on = f.optBoolean("bold")) { vm.wordRun(doc, "format.bold") }
                EditKey(LucideIcons.Italic, stringResource(R.string.word_italic), on = f.optBoolean("italic")) { vm.wordRun(doc, "format.italic") }
                EditKey(LucideIcons.Underline, stringResource(R.string.common_tool_underline), on = f.opt("underline").let { it != null && it != false && it != "none" && it != org.json.JSONObject.NULL }) { vm.wordRun(doc, "format.underline") }
                EditKey(LucideIcons.List, stringResource(R.string.word_bullets)) { vm.wordRun(doc, "para.bullets") }
                EditKey(LucideIcons.ListOrdered, stringResource(R.string.word_numbering)) { vm.wordRun(doc, "para.numbering") }
                EditKey(LucideIcons.AlignLeft, stringResource(R.string.word_align_left)) { vm.wordRun(doc, "para.alignLeft") }
                EditKey(LucideIcons.AlignCenter, stringResource(R.string.word_align_center)) { vm.wordRun(doc, "para.alignCenter") }
                EditKey(LucideIcons.AlignRight, stringResource(R.string.word_align_right)) { vm.wordRun(doc, "para.alignRight") }
                EditKey(LucideIcons.Heading, stringResource(R.string.word_heading)) { vm.wordRun(doc, "para.style", mapOf("style" to "Heading1")) }
                EditKey(LucideIcons.Type, stringResource(R.string.word_body_text)) { vm.wordRun(doc, "para.normal") }
                // the paragraph's own direction, as Word's: Arabic sets right-to-left by itself from
                // its first strong letter, and this flips it when that guess is not what he wants
                DirectionKey(rtl = vm.wordParaRtl, onFlip = { vm.wordFlipDirection(doc) })
            }
        }
    }
}

/** The dock's direction key: RTL or LTR, in the same ink as the glyph keys. */
@Composable
private fun DirectionKey(rtl: Boolean, onFlip: () -> Unit) {
    val inkColor = LocalGlassInk.current.takeIf { it.isSpecified } ?: InkOnLight
    Box(
        Modifier.size(40.dp).pressable(onFlip).semantics { contentDescription = if (rtl) "RTL" else "LTR" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (rtl) "RTL" else "LTR",
            color = if (rtl) Candy.Sky else inkColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** One glyph of the dock: in the glass's ink, lit by a soft accent while its formatting is on. */
@Composable
private fun EditKey(icon: ImageVector, label: String, enabled: Boolean = true, on: Boolean = false, onClick: () -> Unit) {
    val inkColor = if (on) Candy.Sky else LocalGlassInk.current.takeIf { it.isSpecified } ?: InkOnLight
    Box(
        Modifier
            .size(40.dp)
            .pressable({ if (enabled) onClick() })
            .then(
                if (on) Modifier.padding(4.dp).glassBar(surface = Candy.Sky.copy(alpha = 0.28f)) else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlassIcon(
            icon,
            label,
            Modifier.size(21.dp).graphicsLayer { alpha = if (enabled) 1f else 0.38f },
            tint = inkColor,
        )
    }
}
