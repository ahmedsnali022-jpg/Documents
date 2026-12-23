package com.chethan616.clearpdf.ui.notes

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chethan616.clearpdf.R
import com.chethan616.clearpdf.notes.CheckItem
import com.chethan616.clearpdf.notes.Note
import com.chethan616.clearpdf.notes.NoteAlign
import com.chethan616.clearpdf.notes.NoteKind
import com.chethan616.clearpdf.notes.NoteLine
import com.chethan616.clearpdf.notes.NoteNumbers
import com.chethan616.clearpdf.notes.checkItem
import com.chethan616.clearpdf.notes.noteBoldAt
import com.chethan616.clearpdf.notes.noteBoldRanges
import com.chethan616.clearpdf.notes.noteLineIndex
import com.chethan616.clearpdf.notes.noteLineStart
import com.chethan616.clearpdf.notes.noteLineRtl
import com.chethan616.clearpdf.notes.noteTakeIn
import com.chethan616.clearpdf.notes.shiftNoteLines
import com.chethan616.clearpdf.notes.NoteInline
import com.chethan616.clearpdf.notes.indentNoteLine
import com.chethan616.clearpdf.notes.noteChecklist
import com.chethan616.clearpdf.notes.noteHeadingLevel
import com.chethan616.clearpdf.notes.noteInlineAt
import com.chethan616.clearpdf.notes.setNoteHeading
import com.chethan616.clearpdf.notes.tickNoteChecklist
import com.chethan616.clearpdf.notes.toggleNoteBold
import com.chethan616.clearpdf.notes.toggleNoteChecklist
import com.chethan616.clearpdf.notes.toggleNoteInline
import com.chethan616.clearpdf.notes.withBodyBlocks
import com.chethan616.clearpdf.ui.AppViewModel
import com.chethan616.clearpdf.ui.LucideIcons
import com.chethan616.clearpdf.ui.WebLinkPreview
import com.chethan616.clearpdf.ui.glass.Capsule
import com.chethan616.clearpdf.ui.glass.GlassCircle
import com.chethan616.clearpdf.ui.glass.GlassIcon
import com.chethan616.clearpdf.ui.glass.GlassMenu
import com.chethan616.clearpdf.ui.glass.GlassMenuItem
import com.chethan616.clearpdf.ui.glass.GlassMotion
import com.chethan616.clearpdf.ui.glass.RoundedRectangle
import com.chethan616.clearpdf.ui.glass.glass
import com.chethan616.clearpdf.ui.glass.pressable
import com.chethan616.clearpdf.ui.home.NoteImage
import com.chethan616.clearpdf.ui.noteWebLinks
import com.chethan616.clearpdf.ui.screenColumn
import com.chethan616.clearpdf.ui.theme.Candy
import com.chethan616.clearpdf.ui.theme.ClearType
import com.chethan616.clearpdf.ui.theme.Tone
import com.chethan616.clearpdf.ui.theme.clear
import java.text.DateFormat
import java.util.Date

/**
 * A note open for writing, as the mock's editor: round glass Back and More, the title big and
 * bold, the words under it (light Markdown: `**bold**` shows bold), the list's items with round
 * ticks, its pictures, and a dark glass toolbar riding above the keyboard.
 */
@Composable
fun NoteEditor(vm: AppViewModel, id: String) {
    val note = vm.notes.get(id) ?: run {
        LaunchedEffect(id) { vm.openNote = null }
        return
    }
    if (note.kind == NoteKind.Map) {
        MindMapEditor(vm, id)
        return
    }
    if (note.kind == NoteKind.Draw) {
        DrawingNoteEditor(vm, id)
        return
    }
    BackHandler { vm.closeNote() }
    val c = clear
    var title by remember(id) { mutableStateOf(TextFieldValue(note.title)) }
    var body by remember(id) { mutableStateOf(TextFieldValue(note.body)) }
    // each line's own look, and the marks the lines carry: kept beside the words, not in them
    var lines by remember(id) { mutableStateOf(note.lines) }
    var numbers by remember(id) { mutableStateOf(note.numbers) }
    var numberStart by remember(id) { mutableStateOf(note.numberStart) }
    var formatOpen by remember(id) { mutableStateOf(false) }
    // the quick style panel, open over the writing while he sets the line's look. The line it acts
    // on is taken when it opens: the caret can move while the panel is up, and a choice he made
    // must stay on the line he made it for instead of jumping to wherever the caret went.
    var styleOpen by remember(id) { mutableStateOf(false) }
    var styleLine by remember(id) { mutableStateOf(0) }
    // the line the Format sheet is about: taken when it opens, because the body's caret can move
    // (or be lost when the sheet takes focus) while the sheet is up, and Apply must land on the
    // line he opened it for
    var formatLine by remember(id) { mutableStateOf(0) }
    // the note drawn as a mind map, over the whole screen
    var mindMap by remember(id) { mutableStateOf(false) }
    if (mindMap) com.chethan616.clearpdf.ui.glass.GlassOverlay { MindMapScreen(vm, title.text, body.text) { mindMap = false } }
    val archivedByTime = remember(note.archived) { note.archived.sortedByDescending { it.completedAt } }
    val items = note.items
    fun updateItems(change: (List<CheckItem>) -> List<CheckItem>) {
        vm.notes.get(id)?.let { vm.notes.put(it.copy(items = change(it.items))) }
    }
    var expanded by rememberSaveable(id) { mutableStateOf(false) }
    val archivedMessage = stringResource(R.string.notes_tasks_archived)
    val undoLabel = stringResource(R.string.common_undo)
    var focusItem by remember { mutableStateOf<String?>(null) }
    val titleFocus = remember { FocusRequester() }
    var bodyFocused by remember(id) { mutableStateOf(false) }
    var preview by remember(id) { mutableStateOf<String?>(null) }
    preview?.let { WebLinkPreview(it) { preview = null } }
    val bodyFocus = remember { FocusRequester() }
    var menu by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(Rect.Zero) }
    // the note's own paper, type and ink, kept for the next note
    val lookState = rememberNoteLook()
    val look = lookState.look
    var lookOpen by remember(id) { mutableStateOf(false) }
    if (lookOpen) NoteLookSheet(lookState) { lookOpen = false }
    val isList = note.kind == NoteKind.List
    // a thought of the day not yet written on: its words show, with a line inviting you to go on
    val seed = remember(id) { note.title to note.body }
    val reading = note.thought != 0L && title.text == seed.first && body.text == seed.second && note.images.isEmpty()

    fun commit() {
        val n = vm.notes.get(id) ?: return
        if (n.title != title.text || n.body != body.text || n.lines != lines || n.numbers != numbers || n.numberStart != numberStart) {
            vm.notes.put(n.copy(title = title.text, body = body.text, lines = lines, numbers = numbers, numberStart = numberStart))
        }
    }
    /** Apply a change to the note's words, and keep every line's own look on its own words. */
    fun retype(change: (String) -> Pair<String, IntRange>) {
        val was = body.text
        val (next, caret) = change(was)
        if (next == was) return
        lines = shiftNoteLines(lines, was, next)
        val at = caret.first.coerceIn(0, next.length)
        body = TextFieldValue(next, TextRange(at))
    }

    /** Change the look of one line. */
    fun setLine(at: Int, change: (NoteLine) -> NoteLine) {
        val next = change(lines[at] ?: NoteLine())
        lines = if (next.blank) lines - at else lines + (at to next)
    }

    // a picture put in from the picker or the camera is written to the note in the store, not into
    // this field: take the note's words in so it shows at once, at the caret, instead of only when
    // the note is opened again
    LaunchedEffect(note.body) {
        if (note.body != body.text) {
            val shown = body.text
            val (text, caret) = noteTakeIn(note.body, shown, body.selection.start)
            lines = shiftNoteLines(lines, shown, text)
            body = TextFieldValue(text, TextRange(caret))
        }
    }
    LaunchedEffect(title.text, body.text, lines, numbers, numberStart) { commit() }
    LaunchedEffect(id) { if (note.isEmpty) runCatching { titleFocus.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        look.brush()?.let { b -> Box(Modifier.fillMaxSize().background(b)) }
        ReadingVeil()
        LazyColumn(
            Modifier.fillMaxSize().screenColumn().imePadding(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 140.dp),
        ) {
            item(key = "top") {
                Column {
                    Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.chethan616.clearpdf.ui.glass.SolidCircle(onClick = { vm.closeNote() }, label = stringResource(R.string.common_back)) { GlassIcon(LucideIcons.ChevronLeft, null, Modifier.size(22.dp)) }
                        Spacer(Modifier.weight(1f))
                        com.chethan616.clearpdf.ui.glass.HeaderGlassButton(
                            onClick = { lookOpen = true }, label = stringResource(R.string.note_look_title),
                        ) { GlassIcon(LucideIcons.Palette, null, Modifier.size(20.dp)) }
                        Spacer(Modifier.width(8.dp))
                        com.chethan616.clearpdf.ui.glass.HeaderGlassButton(
                            onClick = { menu = true }, label = stringResource(R.string.common_more_options),
                            modifier = Modifier.onGloballyPositioned { anchor = it.boundsInWindow() },
                        ) { GlassIcon(LucideIcons.Ellipsis, null, Modifier.size(20.dp)) }
                    }
                }
            }
            item(key = "title") {
                BasicTextField(
                    title, { title = it },
                    textStyle = ClearType.Headline.copy(
                        fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold,
                        color = look.inkColour(c.ink), fontFamily = look.fontFamily(), shadow = legibleShadow(c),
                        // an Arabic title sits on the right from its first letter, without being told
                        textDirection = if (noteLineRtl(title.text) == true) TextDirection.Rtl else TextDirection.Ltr,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                    ),
                    cursorBrush = SolidColor(Candy.Sky),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = {
                        if (isList) {
                            val first = items.firstOrNull() ?: checkItem("").also { added -> updateItems { it + added } }
                            focusItem = first.id
                        } else {
                            runCatching { bodyFocus.requestFocus() }
                        }
                    }),
                    modifier = Modifier.fillMaxWidth().padding(top = 34.dp).focusRequester(titleFocus),
                    decorationBox = { inner ->
                        Box {
                            // told from typed text by its weight, not only by faintness
                            if (title.text.isEmpty()) Text(stringResource(if (isList) R.string.notes_list_title_hint else R.string.notes_title_hint), style = ClearType.Headline.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, shadow = legibleShadow(c)), color = c.ink.copy(alpha = 0.62f))
                            inner()
                        }
                    },
                )
            }
            item(key = "date") {
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.updated)),
                    style = ClearType.Caption.copy(fontSize = 13.sp, shadow = legibleShadow(c)), color = c.ink.copy(alpha = 0.75f), modifier = Modifier.padding(top = 10.dp, bottom = 18.dp),
                )
            }
            if (isList) {
                itemsIndexed(items, key = { _, it -> it.id }) { i, item ->
                    ItemRow(
                        item, focus = focusItem == item.id,
                        onChange = { t -> updateItems { rows -> rows.map { if (it.id == item.id) it.copy(text = t) else it } } },
                        onToggle = { vm.notes.toggle(id, item.id) },
                        onNext = {
                            val n = checkItem("")
                            updateItems { rows ->
                                val index = rows.indexOfFirst { it.id == item.id }
                                if (index < 0) rows else rows.toMutableList().apply { add(index + 1, n) }
                            }
                            focusItem = n.id
                        },
                        onRemove = {
                            if (items.size > 1) {
                                val prev = items.getOrNull(i - 1)
                                updateItems { rows -> rows.filter { it.id != item.id } }
                                focusItem = prev?.id
                            }
                        },
                    )
                    if (item.done) CompletionTime(item)
                }
                item(key = "add") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp).pressable({ val n = checkItem(""); updateItems { it + n }; focusItem = n.id }).padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(LucideIcons.Plus, null, tint = c.ink.copy(alpha = 0.75f), modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.notes_add_item), style = ClearType.Body.copy(fontSize = 17.sp, shadow = legibleShadow(c)), color = c.ink.copy(alpha = 0.75f))
                    }
                }
                if (note.archived.isNotEmpty()) {
                    item(key = "archive") {
                        ArchiveHeader(note.archived.size, expanded) { expanded = !expanded }
                    }
                    if (expanded) {
                        items(archivedByTime, key = { it.id }) { task ->
                            ArchivedTask(task)
                        }
                    }
                }
            } else {
                item(key = "body") {
                    // the body reads in the app's own ink, whatever paper the note wears: a muted
                    // tone on a dark page was hard to read for the words he writes himself
                    val style = ClearType.Body.copy(
                        fontSize = 18.sp, lineHeight = 23.sp,
                        color = c.ink, fontFamily = look.fontFamily(),
                        shadow = legibleShadow(c),
                    )
                    val linkColor = if (c.clean) c.tone(Tone.Paper).accent else Candy.Sky
                    NoteBody(
                        text = body.text,
                        lines = lines,
                        numbers = numbers,
                        numberStart = numberStart,
                        style = style,
                        hint = stringResource(R.string.notes_body_hint),
                        linkColour = linkColor,
                        onText = { next ->
                            val was = body.text
                            if (next != was) {
                                lines = shiftNoteLines(lines, was, next)
                                val caret = body.selection.start.coerceIn(0, next.length)
                                body = TextFieldValue(next, TextRange(caret))
                            }
                        },
                        onCaret = { line, offset ->
                            // the caret in the whole body, so the bold key and the Format sheet know the line
                            val start = body.text.split('\n').take(line).sumOf { it.length + 1 }
                            val at = (start + offset).coerceIn(0, body.text.length)
                            if (body.selection.start != at) body = body.copy(selection = TextRange(at))
                            // a picture added now goes on the line he is writing on, not at the end
                            vm.noteCaretLine = line
                        },
                        onLink = { preview = it },
                        onImage = { name -> vm.editingPhoto = id to name },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
                        trailing = if (reading) {
                            {
                                Text(
                                    stringResource(R.string.notes_body_hint), style = ClearType.Body.copy(fontSize = 18.sp, lineHeight = 23.sp, shadow = legibleShadow(c)), color = c.ink.copy(alpha = 0.66f),
                                    modifier = Modifier.padding(top = 30.dp).pressable({
                                        val text = body.text + "\n\n"
                                        body = TextFieldValue(text, TextRange(text.length))
                                    }, pressedScale = 0.98f),
                                )
                            }
                        } else null,
                    )
                }
            }
            if (note.images.isNotEmpty()) {
                item(key = "images") {
                    LazyRow(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(note.images, key = { it }) { name ->
                            Box {
                                // a tap develops the picture with LightCraft (PhotoEditScreen)
                                NoteImage(name, Modifier.size(150.dp, 120.dp).clip(RoundedRectangle(22.dp)).pressable({ vm.editingPhoto = id to name }))
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp)
                                        .pressable({ vm.notes.get(id)?.let { n -> vm.notes.put(n.copy(images = n.images - name)) } })
                                        .clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(LucideIcons.X, stringResource(R.string.notes_remove_picture), tint = Color.White, modifier = Modifier.size(15.dp)) }
                            }
                        }
                    }
                }
            }
        }

        // the toolbar, above the keyboard
        // opened from the desk, this is the dock's capsule grown into place: unseen until it has
        val iconsIn by androidx.compose.animation.core.animateFloatAsState(if (vm.noteBarHidden) 0f else 1f, com.chethan616.clearpdf.ui.glass.Fluid.quick(), label = "bar")
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        if (styleOpen && !isList) {
            // the line the panel is about, and where it starts in the note
            val at = styleLine.coerceIn(0, body.text.count { it == '\n' })
            val start = noteLineStart(body.text, at)
            val lineText = body.text.split('\n').getOrNull(at).orEmpty()
            NoteStylePanel(
                line = lines[at] ?: NoteLine(),
                heading = noteHeadingLevel(lineText),
                checklist = noteChecklist(lineText) != null,
                marks = setOfNotNull(
                    NoteInline.Bold.takeIf { noteInlineAt(body.text, start, it) },
                    NoteInline.Italic.takeIf { noteInlineAt(body.text, start, it) },
                    NoteInline.Underline.takeIf { noteInlineAt(body.text, start, it) },
                    NoteInline.Strike.takeIf { noteInlineAt(body.text, start, it) },
                ),
                numbers = numbers,
                font = look.font,
                onHeading = { level -> retype { setNoteHeading(body.text, start, level) } },
                onMark = { mark -> retype { toggleNoteInline(body.text, start until start, mark) } },
                onIndent = { inward -> retype { indentNoteLine(body.text, start, inward) } },
                onChecklist = { retype { toggleNoteChecklist(body.text, start) } },
                onNumbers = { numbers = it },
                onAlign = { align -> setLine(at) { it.copy(align = align) } },
                onColour = { argb -> setLine(at) { it.copy(colour = argb) } },
                onFont = { f -> lookState.set(font = f) },
                onSpacing = { v -> setLine(at) { it.copy(spacing = v) } },
                onPara = { v -> setLine(at) { it.copy(para = v) } },
                onMore = { formatLine = at; formatOpen = true },
                onDone = { styleOpen = false },
            )
            Spacer(Modifier.height(8.dp))
        }
        Row(
            Modifier
                .onGloballyPositioned { vm.noteBarSize = it.size; vm.noteBarBottom = it.boundsInWindow().bottom }
                .graphicsLayer { alpha = if (vm.noteBarHidden) 0f else 1f }
                // the very glass of the desk's dock it grew out of: same wash, frost, lens and shade
                .background(if (c.dark) Color(0xFF17171B) else Color.White, Capsule)
                .graphicsLayer { clip = true; shape = Capsule }
                .drawBehind { drawRect(c.capsule, alpha = 0.5f) }
                .padding(6.dp)
                .graphicsLayer { alpha = iconsIn },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isList) {
                ToolButton(LucideIcons.Plus, stringResource(R.string.notes_add_item), stringResource(R.string.note_bar_add), primary = true) { val n = checkItem(""); updateItems { it + n }; focusItem = n.id }
                ToolButton(LucideIcons.BrushCleaning, stringResource(R.string.notes_clear_done), stringResource(R.string.note_bar_clear)) {
                    val current = vm.notes.get(id)
                    if (current != null && current.items.any { it.done }) {
                        vm.notes.put(current.archiveCompleted())
                        vm.tell(archivedMessage, undoLabel) {
                            vm.notes.get(id)?.let { vm.notes.put(it.undoArchive(current.items)) }
                        }
                    }
                }
            } else {
                // B shows what the words at the caret are, not a button that always looks pressed
                val boldAt = noteBoldAt(body.text, body.selection.min)
                ToolButton(LucideIcons.Bold, stringResource(R.string.notes_bold), stringResource(R.string.notes_bold), on = boldAt) {
                    val (text, caret) = toggleNoteBold(body.text, body.selection.min until body.selection.max)
                    body = TextFieldValue(text, TextRange(caret.first.coerceIn(0, text.length)))
                }
                ToolButton(LucideIcons.ALargeSmall, stringResource(R.string.note_bar_format), stringResource(R.string.note_bar_format), on = styleOpen) {
                    // the line he is on when he opens it is the line the panel works on
                    styleLine = noteLineIndex(body.text, body.selection.min)
                    formatLine = styleLine
                    styleOpen = !styleOpen
                }
                ToolButton(LucideIcons.Network, stringResource(R.string.mindmap_title), stringResource(R.string.note_bar_map)) { mindMap = true }
            }
            ToolButton(LucideIcons.Camera, stringResource(R.string.notes_take_photo), stringResource(R.string.note_bar_photo)) { commit(); vm.takeNotePhoto() }
            ToolButton(LucideIcons.ImagePlus, stringResource(R.string.notes_add_photo), stringResource(R.string.note_bar_add)) { commit(); vm.pickNotePhoto() }
        }
        }
    }

    if (formatOpen) {
        val at = formatLine
        val line = lines[at] ?: NoteLine()
        val lineText = body.text.split('\n').getOrNull(at).orEmpty()
        val isHeading = lineText.trimStart().startsWith("# ")
        /** What the note looks like with [d] in force, for the line at the caret or for every line. */
        fun withDraft(d: NoteFormatDraft): Map<Int, NoteLine> {
            if (d.whole) {
                val count = body.text.count { it == '\n' } + 1
                return if (d.line.blank) emptyMap() else (0 until count).associateWith { d.line }
            }
            return if (d.line.blank) lines - at else lines + (at to d.line)
        }
        NoteFormatSheet(
            look = line,
            numbers = numbers,
            numberStart = numberStart,
            heading = isHeading,
            onApply = { draft ->
                // one write to the line model, then the note is laid out once
                lines = withDraft(draft)
                numbers = draft.numbers
                numberStart = draft.numberStart
                if (draft.heading != isHeading) body = toggleHeading(body)
                formatOpen = false
            },
            onCancel = { formatOpen = false },
        )
    }

    if (menu) {
        GlassMenu(
            anchor, { menu = false },
            listOf(
                GlassMenuItem(stringResource(if (note.pinned) R.string.notes_unpin else R.string.notes_pin), LucideIcons.Pin) { vm.notes.put(note.copy(pinned = !note.pinned)) },
                GlassMenuItem(stringResource(R.string.common_share), LucideIcons.Share2) { commit(); share(vm, vm.notes.get(id) ?: note) },
                GlassMenuItem(stringResource(R.string.notes_export_word), LucideIcons.FileText) { commit(); vm.exportNote(vm.notes.get(id) ?: note, "docx") },
                GlassMenuItem(stringResource(R.string.notes_export_pdf), LucideIcons.FilePdf) { commit(); vm.exportNote(vm.notes.get(id) ?: note, "pdf") },
                GlassMenuItem(stringResource(R.string.notes_export_text), LucideIcons.FileOutput) { commit(); vm.exportNote(vm.notes.get(id) ?: note, "txt") },
                // where the note's file is, so he knows it is a real file he can find
                GlassMenuItem(stringResource(R.string.notes_saved_in, com.chethan616.clearpdf.notes.NotesFolder.shown), LucideIcons.FolderOpen, enabled = false) {},
                GlassMenuItem(stringResource(R.string.common_delete), LucideIcons.Trash2, destructive = true) { vm.openNote = null; vm.notes.delete(id) },
            ),
        )
    }
}

@Composable
private fun ArchiveHeader(count: Int, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(
            onClickLabel = stringResource(if (expanded) R.string.comments_collapse else R.string.comments_expand),
            role = androidx.compose.ui.semantics.Role.Button,
            onClick = onClick,
        ).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.notes_archive_count, count), Modifier.weight(1f), color = clear.ink, style = ClearType.Body)
        Icon(if (expanded) LucideIcons.ChevronUp else LucideIcons.ChevronDown, null, tint = clear.ink)
    }
}

@Composable
private fun ArchivedTask(task: CheckItem) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(task.text, color = clear.ink, style = ClearType.Body)
        CompletionTime(task)
    }
}

@Composable
private fun CompletionTime(task: CheckItem) {
    val time = task.completedAt?.let {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
    }
    Text(
        if (time == null) stringResource(R.string.notes_completion_unknown) else stringResource(R.string.notes_completed_at, time),
        color = clear.ink, style = ClearType.Caption,
    )
}

/**
 * A soft shade under the editor's words: over a wallpaper with fine detail (the skeleton's wings and
 * chains) the veil alone can leave a letter broken up, and a shadow binds it back together. Of the
 * opposite tone to the ink: dark under the dark theme's light words, light under the light theme's
 * dark ones (a black shade made those look heavier and smudged). None in Clean, whose page is solid.
 */
internal fun legibleShadow(c: com.chethan616.clearpdf.ui.theme.ClearColors): Shadow? =
    if (c.clean) null
    else if (c.dark) Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1.5f), 6f)
    else Shadow(Color.White.copy(alpha = 0.6f), Offset(0f, 1.5f), 8f)

/**
 * A reading veil over the wallpaper, behind the editor's words only: the light ink sits on a calmer
 * surface without the wallpaper leaving. Only over a picture of the user's own (a bright one is what
 * washed the words out): the app's own wallpapers are calm and keep their look. Steady: read from the
 * window's sampler, the veil darkened what it read, read darker, eased off, and stepped as it settled.
 * Not in the light theme (whose ink is dark) or Clean appearance (already a solid page).
 */
@Composable
internal fun ReadingVeil() {
    val c = clear
    if (c.clean || !c.dark || com.chethan616.clearpdf.ui.glass.GlassSettings.wallpaper != com.chethan616.clearpdf.ui.glass.Wallpaper.Custom) return
    val top = 0.42f
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = top),
                0.6f to Color.Black.copy(alpha = top * 0.88f),
                1f to Color.Black.copy(alpha = top * 0.45f),
            )
        )
    )
}

/** A list item being written: its round tick and its words; Enter makes the next, Backspace on nothing removes it. */
@Composable
private fun ItemRow(item: CheckItem, focus: Boolean, onChange: (String) -> Unit, onToggle: () -> Unit, onNext: () -> Unit, onRemove: () -> Unit) {
    val c = clear
    val fr = remember { FocusRequester() }
    LaunchedEffect(focus) { if (focus) runCatching { fr.requestFocus() } }
    var value by remember(item.id) { mutableStateOf(TextFieldValue(item.text, TextRange(item.text.length))) }
    val tick by animateFloatAsState(if (item.done) 1f else 0f, com.chethan616.clearpdf.ui.glass.Fluid.quick(), label = "tick")
    val ink by animateColorAsState(if (item.done) c.ink.copy(alpha = 0.45f) else c.ink, GlassMotion.settle(), label = "ink")
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).pressable(onToggle, pressedScale = 0.8f).semantics { contentDescription = item.text }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(26.dp).border(2.dp, c.ink.copy(alpha = 0.5f * (1f - tick)), CircleShape))
            Box(Modifier.size(26.dp).graphicsLayer { scaleX = tick; scaleY = tick }.clip(CircleShape).background(Candy.Mint), contentAlignment = Alignment.Center) {
                Icon(LucideIcons.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        BasicTextField(
            value,
            { v ->
                if (v.text.contains('\n')) {
                    onNext()
                } else {
                    value = v
                    onChange(v.text)
                }
            },
            textStyle = ClearType.Body.copy(fontSize = 18.sp, lineHeight = 26.sp, color = ink, textDecoration = if (item.done) TextDecoration.LineThrough else null, shadow = legibleShadow(c)),
            cursorBrush = SolidColor(Candy.Mint),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { onNext() }),
            singleLine = true,
            modifier = Modifier.weight(1f).focusRequester(fr).onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.Backspace && value.text.isEmpty()) {
                    onRemove()
                    true
                } else false
            },
        )
    }
}

/**
 * A toolbar circle; the first is white, as the mock's. Each carries a one-word caption under it:
 * a bare B and T left him asking what they did.
 */
@Composable
private fun ToolButton(icon: ImageVector, label: String, caption: String = "", primary: Boolean = false, on: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
    if (primary || on) {
        Box(
            Modifier.size(56.dp).pressable(onClick, pressedScale = 0.86f).clip(CircleShape).background(Color.White).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = Color(0xFF1C2433), modifier = Modifier.size(22.dp)) }
    } else {
        GlassCircle(onClick = onClick, size = 52.dp, surface = Color.White.copy(alpha = 0.14f), label = label) {
            GlassIcon(icon, null, Modifier.size(21.dp), tint = Color.White)
        }
    }
    if (caption.isNotEmpty()) {
        Text(caption, color = clear.ink.copy(alpha = 0.8f), fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
    }
    }
}

/**
 * Format note text while keeping every character at its original cursor offset. The marks are not
 * drawn at all: `**bold**` reads as bold, `*italic*` as italic, a heading's `#` goes and its line is
 * set larger and heavier, and a "- " line starts with a bullet instead of the dash. He wrote Markdown
 * to get the formatting, not to read the symbols.
 *
 * Each line also takes its own look ([lines]: colour, size, alignment), its own way round from its
 * first strong letter (an Arabic line runs right to left and sits on the right without being told),
 * and the marks its note carries ([numbers]) drawn in front of it without becoming part of the text.
 */
internal class MarkdownLite(
    private val ink: Color,
    private val lines: Map<Int, NoteLine> = emptyMap(),
    private val numbers: NoteNumbers = NoteNumbers.Off,
    private val numberStart: Int = 1,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val hidden = BooleanArray(s.length)
        val swapped = HashMap<Int, Char>()
        val styles = ArrayList<Triple<Int, Int, SpanStyle>>()
        val paragraphs = ArrayList<Triple<Int, Int, ParagraphStyle>>()
        fun hide(a: Int, b: Int) {
            for (i in a until b) if (i in hidden.indices) hidden[i] = true
        }
        fun lineEnd(after: Int): Int = s.indexOf('\n', after).let { if (it < 0) s.length else it }

        // bold: a pair on one line, or a mark left open at one line's end and closed at another's,
        // and the marks themselves never show
        noteBoldRanges(s).forEach { r -> styles += Triple(r.first, r.last + 1, SpanStyle(fontWeight = FontWeight.Bold)) }
        Regex("""\*\*""").findAll(s).forEach { m -> hide(m.range.first, m.range.last + 1) }
        Regex("""(?<![*\w])\*(?!\*)([^*\n]+?)\*(?!\*)""").findAll(s).forEach { m ->
            styles += Triple(m.range.first + 1, m.range.last, SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
            hide(m.range.first, m.range.first + 1)
            hide(m.range.last, m.range.last + 1)
        }
        Regex("""`([^`\n]+)`""").findAll(s).forEach { m ->
            styles += Triple(m.range.first + 1, m.range.last, SpanStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
            hide(m.range.first, m.range.first + 1)
            hide(m.range.last, m.range.last + 1)
        }
        Regex("""~~([^~\n]+?)~~""").findAll(s).forEach { m ->
            styles += Triple(m.range.first + 2, m.range.last - 1, SpanStyle(textDecoration = TextDecoration.LineThrough))
            hide(m.range.first, m.range.first + 2)
            hide(m.range.last - 1, m.range.last + 1)
        }
        // a heading's "### " goes; its line is set as a heading
        Regex("""(?m)^(#{1,6}) """).findAll(s).forEach { m ->
            val level = m.groupValues[1].length
            hide(m.range.first, m.range.last + 1)
            val size = when (level) { 1 -> 26f; 2 -> 22f; 3 -> 20f; else -> 18.5f }
            styles += Triple(m.range.last + 1, lineEnd(m.range.last + 1), SpanStyle(fontWeight = FontWeight.ExtraBold, fontSize = size.sp, color = ink))
        }

        // each line's own look, its way round and its alignment, and the marks in front of it
        val prefixes = HashMap<Int, String>()
        var lineNo = 0
        var start = 0
        while (start <= s.length) {
            val end = lineEnd(start)
            val line = s.substring(start, end)
            val own = lines[lineNo]
            if (own != null && (own.colour != null || own.size != null)) {
                styles += Triple(
                    start, end,
                    SpanStyle(
                        color = own.colour?.let { Color(it) } ?: Color.Unspecified,
                        fontSize = own.size?.sp ?: TextUnit.Unspecified,
                    ),
                )
            }
            if (end > start) {
                val rtl = own?.rtl ?: noteLineRtl(line)
                // the line's leading is 1.3 of its own size: a heading or a bigger line grows with it,
                // and a size chosen for one line never leaves a gap under it
                val headingSize = when {
                    line.startsWith("# ") -> 26f
                    line.startsWith("## ") -> 22f
                    line.startsWith("### ") -> 20f
                    line.startsWith("####") -> 18.5f
                    else -> 0f
                }
                val leading = (own?.size ?: headingSize.takeIf { it > 0f } ?: 18f) * (own?.spacing ?: 1.3f)
                val align = when (own?.align) {
                    NoteAlign.Right -> androidx.compose.ui.text.style.TextAlign.Right
                    NoteAlign.Centre -> androidx.compose.ui.text.style.TextAlign.Center
                    NoteAlign.Left -> androidx.compose.ui.text.style.TextAlign.Left
                    null -> androidx.compose.ui.text.style.TextAlign.Start
                }
                paragraphs += Triple(
                    start, end,
                    ParagraphStyle(
                        textAlign = align,
                        textDirection = if (rtl == true) TextDirection.Rtl else TextDirection.Ltr,
                        lineHeight = leading.sp,
                    ),
                )
            }
            if (numbers != NoteNumbers.Off && line.isNotBlank()) {
                prefixes[start] = if (numbers == NoteNumbers.Numbers) "${numberStart + prefixes.size}. " else "\u2022 "
            }
            lineNo++
            start = end + 1
        }
        // a bullet's dash becomes a dot; the character count stays, so the caret keeps its place
        Regex("""(?m)^[-*+] """).findAll(s).forEach { m -> if (!prefixes.containsKey(m.range.first)) swapped[m.range.first] = '\u2022' }
        // a checklist item's dash becomes a box and its "[ ] " goes: the note keeps no symbols to read
        Regex("""(?m)^[-*+] \[[ xX]\] """).findAll(s).forEach { m ->
            swapped[m.range.first] = if (s[m.range.first + 3] == ' ') '\u2610' else '\u2611'
            hide(m.range.first + 1, m.range.last + 1)
        }

        val origToNew = IntArray(s.length + 1)
        val newToOrig = ArrayList<Int>(s.length + 1)
        // where each marked line starts once its marks are drawn in front of it
        val markedStarts = HashMap<Int, Int>()
        val out = StringBuilder(s.length)
        for (i in s.indices) {
            val prefix = prefixes[i]
            if (prefix != null) {
                markedStarts[i] = out.length
                for (ch in prefix) {
                    out.append(ch)
                    newToOrig.add(i)
                }
            }
            origToNew[i] = out.length
            if (!hidden[i]) {
                out.append(swapped[i] ?: s[i])
                newToOrig.add(i)
            }
        }
        origToNew[s.length] = out.length
        newToOrig.add(s.length)
        val shown = buildAnnotatedString {
            append(out.toString())
            for ((a, b, st) in styles) {
                val from = origToNew[a.coerceIn(0, s.length)]
                val to = origToNew[b.coerceIn(0, s.length)]
                if (to > from) addStyle(st, from, to)
            }
            for ((a, b, para) in paragraphs) {
                val from = markedStarts[a] ?: origToNew[a.coerceIn(0, s.length)]
                val to = origToNew[b.coerceIn(0, s.length)]
                if (to > from) addStyle(para, from, to)
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = origToNew[offset.coerceIn(0, s.length)]
            override fun transformedToOriginal(offset: Int): Int = newToOrig[offset.coerceIn(0, newToOrig.size - 1)]
        }
        return TransformedText(shown, mapping)
    }
}

/** Make the cursor's line a heading, or a heading plain again. */
private fun toggleHeading(v: TextFieldValue): TextFieldValue {
    val s = v.text
    val start = s.lastIndexOf('\n', (v.selection.min - 1).coerceAtLeast(0)).let { if (it < 0 || v.selection.min == 0) 0 else it + 1 }
    return if (s.startsWith("# ", start)) {
        TextFieldValue(s.removeRange(start, start + 2), TextRange((v.selection.start - 2).coerceAtLeast(start), (v.selection.end - 2).coerceAtLeast(start)))
    } else {
        TextFieldValue(s.substring(0, start) + "# " + s.substring(start), TextRange(v.selection.start + 2, v.selection.end + 2))
    }
}

/** A note to the share sheet as plain text. */
private fun share(vm: AppViewModel, n: Note) {
    val plain = n.withBodyBlocks()
    val text = buildString {
        if (plain.title.isNotBlank()) appendLine(plain.title).appendLine()
        if (plain.kind == NoteKind.List) plain.items.filter { it.text.isNotBlank() }.forEach { appendLine((if (it.done) "☑ " else "☐ ") + it.text) }
        else append(plain.body.replace("**", ""))
    }.trim()
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, plain.title)
    vm.intents.trySend(Intent.createChooser(send, null))
}

