package com.chethan616.clearpdf.ui.notes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.chethan616.clearpdf.ui.glass.pressable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.notes.NoteAlign
import com.chethan616.clearpdf.notes.NoteLine
import com.chethan616.clearpdf.notes.NoteNumbers
import com.chethan616.clearpdf.notes.noteBlockName
import com.chethan616.clearpdf.notes.noteChecklist
import com.chethan616.clearpdf.notes.noteLineRtl
import com.chethan616.clearpdf.ui.home.NoteImage
import com.chethan616.clearpdf.ui.noteWebLinks
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.glass.RoundedRectangle
import com.chethan616.clearpdf.ui.theme.clear

/**
 * A note's words, a line at a time.
 *
 * A note used to be one field, and a field has one direction, one alignment and one line height for
 * every line in it: an Arabic line sat on the left, and the leading could not be set per line. Each
 * line is now its own field, so it carries its own direction (from its first strong letter, or the
 * one he chose), its own alignment, colour and size, and its own leading at 1.3 of that size. Enter
 * makes the next line, backspace at the start of a line joins it to the one before, and the whole
 * body is still one string: [onText] gets it after every change.
 */
@Composable
internal fun NoteBody(
    text: String,
    lines: Map<Int, NoteLine>,
    numbers: NoteNumbers,
    numberStart: Int,
    style: TextStyle,
    hint: String,
    linkColour: Color,
    onText: (String) -> Unit,
    onCaret: (line: Int, offset: Int) -> Unit,
    onLink: (String) -> Unit,
    onImage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = clear
    var fields by remember { mutableStateOf(text.split('\n').map { TextFieldValue(it) }) }
    // a change from outside (the Format sheet adding a heading's "# ") replaces the lines
    LaunchedEffect(text) {
        val joined = fields.joinToString("\n") { it.text }
        if (joined != text) fields = text.split('\n').map { TextFieldValue(it) }
    }
    var focusAt by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var focused by remember { mutableStateOf(-1) }

    fun emit() = onText(fields.joinToString("\n") { it.text })

    /** The marker a list line hands the line after it. */
    fun nextMarker(line: String): String? {
        val match = Regex("""^([ \t]*)([-+*]|[0-9]{1,9}[.)])[ \t]+(\[[ xX]\][ \t]+)?""").find(line) ?: return null
        val indent = match.groupValues[1]
        val marker = match.groupValues[2]
        val task = match.groupValues[3]
        val next = marker.dropLast(1).toIntOrNull()?.let { "${it + 1}${marker.last()}" } ?: marker
        return "$indent$next " + if (task.isEmpty()) "" else "[ ] "
    }

    fun change(i: Int, v: TextFieldValue) {
        onCaret(i, v.selection.start)
        val cut = v.text.indexOf('\n')
        if (cut < 0) {
            fields = fields.toMutableList().also { it[i] = v }
            emit()
            return
        }
        // Enter: this line keeps what came before, the next one takes what came after
        val head = v.text.substring(0, cut)
        var tail = v.text.substring(cut + 1).replace('\n', ' ')
        if (tail.isEmpty()) nextMarker(fields[i].text)?.let { tail = it }
        val next = fields.toMutableList()
        next[i] = TextFieldValue(head, TextRange(head.length))
        next.add(i + 1, TextFieldValue(tail, TextRange(tail.length)))
        fields = next
        focusAt = (i + 1) to tail.length
        emit()
    }

    /** Backspace at the start of a line joins it to the line before, as one paragraph would; a
     *  picture's line is not words, so the line under it does not swallow it. */
    fun joinUp(i: Int) {
        if (i == 0) return
        if (noteBlockName(fields[i - 1].text) != null) return
        val before = fields[i - 1].text
        val next = fields.toMutableList()
        next[i - 1] = TextFieldValue(before + fields[i].text, TextRange(before.length))
        next.removeAt(i)
        fields = next
        focusAt = (i - 1) to before.length
        emit()
    }

    /** Tick or untick a checklist line from its box. */
    fun tick(i: Int) {
        val line = fields[i].text
        val at = (line.length - line.trimStart().length) + 3
        if (at >= line.length) return
        val next = line.substring(0, at) + (if (line[at] == ' ') 'x' else ' ') + line.substring(at + 1)
        fields = fields.toMutableList().also { it[i] = TextFieldValue(next, TextRange(fields[i].selection.start.coerceIn(0, next.length))) }
        emit()
    }

    fun addLine() {
        val next = fields.toMutableList()
        next.add(TextFieldValue(""))
        fields = next
        focusAt = (next.lastIndex) to 0
        emit()
    }

    var number = numberStart
    Column(modifier) {
        fields.forEachIndexed { i, value ->
            val fr = remember(i) { FocusRequester() }
            LaunchedEffect(focusAt) {
                if (focusAt?.first == i) {
                    focusAt = null
                    runCatching { fr.requestFocus() }
                }
            }
            val own = lines[i]
            val rtl = own?.rtl ?: noteLineRtl(value.text)
            val size = own?.size ?: 18f
            val colour = own?.colour?.let { Color(it) } ?: style.color
            val lineStyle = style.copy(
                fontSize = size.sp,
                // the line's leading follows its own size, so a bigger line never opens a gap under it
                lineHeight = (size * (own?.spacing ?: 1.3f)).sp,
                color = colour,
                textDirection = if (rtl == true) TextDirection.Rtl else TextDirection.Ltr,
                textAlign = when (own?.align) {
                    NoteAlign.Right -> TextAlign.Right
                    NoteAlign.Centre -> TextAlign.Center
                    NoteAlign.Left -> TextAlign.Left
                    null -> TextAlign.Start
                },
            )
            val marked = numbers != NoteNumbers.Off && value.text.isNotBlank()
            val block = noteBlockName(value.text)
            if (block != null) {
                // a picture in the middle of the note: it stays on its own line, and the words go on under it
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    NoteImage(
                        block,
                        Modifier.size(230.dp, 180.dp).clip(RoundedRectangle(18.dp)).pressable({ onImage(block) }, pressedScale = 0.97f),
                    )
                }
                return@forEachIndexed
            }
            val check = noteChecklist(value.text)
            Row(Modifier.fillMaxWidth().padding(top = (own?.para ?: 0f).dp), verticalAlignment = Alignment.Top) {
                // a checklist item's box is a box to tap, not a symbol he has to edit
                if (check != null) {
                    Box(
                        Modifier.padding(end = 8.dp, top = 2.dp).size(24.dp).clickable { tick(i) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (check) "\u2611" else "\u2610",
                            style = lineStyle.copy(fontSize = 21.sp, lineHeight = 24.sp),
                            color = if (check) colour.copy(alpha = 0.7f) else colour,
                            maxLines = 1,
                        )
                    }
                }
                if (marked) {
                    Text(
                        if (numbers == NoteNumbers.Numbers) "${number++}. " else "\u2022 ",
                        style = lineStyle,
                        color = colour.copy(alpha = 0.75f),
                        modifier = Modifier.width(if (numbers == NoteNumbers.Numbers) 30.dp else 18.dp),
                    )
                }
                // the line's links stay drawn over the field, unseen while he types in it: a tap on a
                // link opens it even then, and a tap anywhere else still puts the caret in the line
                val links = remember(value.text) { noteWebLinks(value.text) }
                // keyed on the words alone: a style that is a new instance every recomposition would
                // rebuild the drawn line mid-tap and the link would never see the finger lift
                val drawn = remember(value.text, linkColour) {
                    if (links.isEmpty()) null else buildAnnotatedString {
                        append(value.text)
                        for ((range, url) in links) {
                            // a Markdown link's label is the link, and its "[" and "(address)" belong
                            // to it too: a finger anywhere on the construct opens it
                            var from = range.first
                            var to = range.last + 1
                            if (from > 0 && value.text[from - 1] == '[') from -= 1
                            if (to < length && value.text[to] == '(') {
                                val close = value.text.indexOf(')', to)
                                if (close >= 0) to = close + 1
                            }
                            if (to > from && to <= length) addLink(
                                LinkAnnotation.Clickable(url, TextLinkStyles(style = SpanStyle(color = linkColour, textDecoration = TextDecoration.Underline))) { onLink(url) },
                                from, to,
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    BasicTextField(
                        value,
                        { change(i, it) },
                        textStyle = lineStyle,
                        cursorBrush = SolidColor(Candy.Sky),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        visualTransformation = MarkdownLite(colour),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(fr)
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    focused = i
                                    onCaret(i, value.selection.start)
                                } else if (focused == i) {
                                    focused = -1
                                }
                            }
                            .onPreviewKeyEvent { e ->
                                if (e.type == KeyEventType.KeyDown && e.key == Key.Backspace &&
                                    value.text.isEmpty() && i > 0
                                ) {
                                    joinUp(i)
                                    true
                                } else false
                            }
                            .then(if (drawn == null) Modifier else Modifier.alpha(if (focused == i) 1f else 0f)),
                    )
                    if (drawn != null) {
                        // the tap is read from the laid-out line itself, so a finger anywhere on a
                        // link opens it whatever the field under it is doing
                        var laid by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
                        Text(
                            drawn,
                            style = lineStyle,
                            onTextLayout = { laid = it },
                            modifier = Modifier
                                .alpha(if (focused == i) 0f else 1f)
                                .pointerInput(drawn) {
                                    detectTapGestures { at ->
                                        val layout = laid ?: return@detectTapGestures
                                        val offset = runCatching { layout.getOffsetForPosition(at) }.getOrNull() ?: return@detectTapGestures
                                        links.firstOrNull { offset >= it.first.first && offset <= it.first.last }?.let { onLink(it.second) }
                                    }
                                },
                        )
                    }
                }
            }
        }
        // the room under the last line: a tap there starts a new one
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).pointerInput(Unit) { detectTapGestures { addLine() } }) {
            if (fields.size == 1 && fields[0].text.isEmpty()) {
                Text(hint, style = style.copy(color = c.ink.copy(alpha = 0.66f)))
            }
            Box(Modifier.fillMaxWidth().padding(top = 190.dp))
        }
        trailing?.invoke()
    }
}
