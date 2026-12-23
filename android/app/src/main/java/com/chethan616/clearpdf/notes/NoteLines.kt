package com.chethan616.clearpdf.notes

import org.json.JSONObject

/**
 * How one line of a note is set, on its own: its colour, its size, and how it sits on the page.
 *
 * A note used to have one colour, one size and one alignment for all its words. He wanted a line
 * at a time, as a word processor does, so the look is kept per line. Nothing here is in the text:
 * the note's own words stay plain, and a line's look is stored beside them, keyed by its number.
 * Everything unset falls back to the note's own ink, size and language.
 */
data class NoteLine(
    /** The line's colour as packed ARGB, or null for the note's own ink. */
    val colour: Int? = null,
    /** The line's size in sp, or null for the note's own size. */
    val size: Float? = null,
    /** Where the line sits, or null to follow the language it is written in. */
    val align: NoteAlign? = null,
    /** Which way the line runs, or null to follow its first strong letter. */
    val rtl: Boolean? = null,
    /** The line's leading as a multiple of its size, or null for the note's own 1.3. */
    val spacing: Float? = null,
    /** The room above the line, in dp, or null for none. */
    val para: Float? = null,
) {
    val blank: Boolean get() = colour == null && size == null && align == null && rtl == null && spacing == null && para == null
}

/** A line's own alignment, apart from the language's. */
enum class NoteAlign { Right, Centre, Left }

/** The marks a note's lines can carry: none, numbers from [Note.numberStart], or bullets. */
enum class NoteNumbers { Off, Numbers, Bullets }

/** The sizes a line can take, in sp: the note's own, or one of these. */
internal val NoteLineSizes = listOf(14f, 18f, 24f, 30f)

/** The line [offset] falls in: its first character up to, not including, the newline that ends it. */
internal fun noteLineSpan(s: String, offset: Int): IntRange {
    val at = offset.coerceIn(0, s.length)
    val start = if (at == 0) 0 else s.lastIndexOf('\n', at - 1).let { if (it < 0) 0 else it + 1 }
    val end = s.indexOf('\n', start).let { if (it < 0) s.length else it }
    return start until maxOf(start, end)
}

/** Where line [line] starts in [s], counting from 0. */
internal fun noteLineStart(s: String, line: Int): Int {
    var at = 0
    var n = 0
    while (n < line) {
        val next = s.indexOf('\n', at)
        if (next < 0) return s.length
        at = next + 1
        n++
    }
    return at.coerceIn(0, s.length)
}

/** Which line [offset] falls on, counting from 0. */
internal fun noteLineIndex(s: String, offset: Int): Int {
    val at = offset.coerceIn(0, s.length)
    var n = 0
    for (i in 0 until at) if (s[i] == '\n') n++
    return n
}

/**
 * Carry each line's own look onto the same words after [old] became [new].
 *
 * The words before the change keep their lines as they are, and the lines under it move by as many
 * lines as the change added or took away; a line split in two hands its look to both halves, as a
 * word processor does. Without this, colouring the third line and typing above it would colour
 * whatever line drifted into third place.
 */
internal fun shiftNoteLines(lines: Map<Int, NoteLine>, old: String, new: String): Map<Int, NoteLine> {
    if (lines.isEmpty() || old == new) return lines
    var prefix = 0
    val shortest = minOf(old.length, new.length)
    while (prefix < shortest && old[prefix] == new[prefix]) prefix++
    var suffix = 0
    while (suffix < shortest - prefix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
    val oldFirst = noteLineIndex(old, prefix)
    val oldLast = noteLineIndex(old, old.length - suffix)
    val newLast = noteLineIndex(new, new.length - suffix)
    val delta = newLast - oldLast
    val out = LinkedHashMap<Int, NoteLine>(lines.size)
    for ((index, line) in lines) {
        val moved = when {
            index < oldFirst -> index
            index > oldLast -> index + delta
            else -> oldFirst
        }
        if (moved >= 0) out[moved] = line
    }
    // a line made by pressing Enter takes the look of the line it came from, so the colour, size
    // and alignment he chose go on into what he types next instead of stopping at the line break
    if (delta > 0) {
        val inherited = lines[oldLast] ?: lines[oldFirst]
        if (inherited != null) {
            for (i in (oldLast + 1)..newLast) if (out[i] == null) out[i] = inherited
        }
    }
    return out
}

/** Which way a line runs from its first strong letter: true for right-to-left, false for
 *  left-to-right, null when it has neither (an empty line, or digits and punctuation only). */
internal fun noteLineRtl(line: String): Boolean? {
    for (ch in line) {
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_LEFT_TO_RIGHT, Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE,
            -> return false
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING, Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE,
            -> return true
            else -> continue
        }
    }
    return null
}

/**
 * Where the bold words are, in the note's own characters.
 *
 * `**bold**` bolds what it holds, and a mark left open at the end of a line bolds the rest of that
 * line while a stray closing mark at a line's end bolds what came before it: he bolded two lines
 * with one mark at each end, and saw the marks instead of the weight.
 */
internal fun noteBoldRanges(s: String): List<IntRange> {
    val out = ArrayList<IntRange>()
    var start = 0
    while (start <= s.length) {
        val end = s.indexOf('\n', start).let { if (it < 0) s.length else it }
        var i = start
        var opened = -1
        while (i < end) {
            if (s.startsWith("**", i)) {
                if (opened < 0) {
                    opened = i
                } else {
                    if (i > opened + 2) out += (opened + 2) until i
                    opened = -1
                }
                i += 2
            } else {
                i++
            }
        }
        if (opened >= 0) {
            if (s.substring(opened + 2, end).isBlank()) {
                if (opened > start) out += start until opened
            } else if (end > opened + 2) {
                out += (opened + 2) until end
            }
        }
        start = end + 1
    }
    return out
}

/** Whether the caret at [offset] sits in bold words. */
internal fun noteBoldAt(s: String, offset: Int): Boolean =
    noteBoldRanges(s).any { offset >= it.first && offset <= it.last + 1 }

/** One change to the note's text: at [at], take [removed] characters out and put [inserted] in. */
private data class NoteMark(val at: Int, val removed: Int = 0, val inserted: Int = 0)

/** Apply [marks] to [s] and move [caret] with them, so the cursor stays on the same word. */
private fun marked(s: String, marks: List<NoteMark>, caret: Int): Pair<String, IntRange> {
    val out = StringBuilder(s)
    var shift = 0
    var at = caret
    for (mark in marks.sortedBy { it.at }) {
        out.replace(mark.at + shift, mark.at + shift + mark.removed, "**".take(mark.inserted))
        shift += mark.inserted - mark.removed
        if (mark.at <= caret) at += mark.inserted - mark.removed
    }
    val text = out.toString()
    val caret2 = at.coerceIn(0, text.length)
    return text to IntRange(caret2, caret2)
}

/**
 * Bold or unbold the words the selection covers, or the line the caret is in when nothing is
 * selected, and give back the text with the cursor on the same word: the marks are put only where
 * they belong, so the note's own text keeps no stray `**` for the page to show.
 */
internal fun toggleNoteBold(s: String, selection: IntRange): Pair<String, IntRange> {
    var a: Int
    var b: Int
    if (!selection.isEmpty()) {
        a = selection.first
        b = selection.last + 1
    } else {
        val span = noteLineSpan(s, selection.first)
        val line = s.substring(span.first, span.last + 1)
        val lead = line.length - line.trimStart().length
        val trail = line.length - line.trimEnd().length
        a = span.first + lead
        b = span.last + 1 - trail
        // a line already bold as a whole: its own marks sit just outside the words
        if (b - 2 > a && s.startsWith("**", a) && s.substring(b - 2, b) == "**") {
            a += 2
            b -= 2
        }
        if (b <= a) {
            val at = selection.first
            return marked(s, listOf(NoteMark(at, inserted = 2)), at)
        }
    }
    val bold = noteBoldRanges(s).any { it.first <= a && it.last + 1 >= b }
    if (!bold) return marked(s, listOf(NoteMark(a, inserted = 2), NoteMark(b, inserted = 2)), selection.first)
    val opens = a >= 2 && s.substring(a - 2, a) == "**"
    val closes = b + 2 <= s.length && s.substring(b, b + 2) == "**"
    val marks = ArrayList<NoteMark>(2)
    if (opens) marks += NoteMark(a - 2, removed = 2)
    if (closes) marks += NoteMark(b, removed = 2)
    return if (marks.isEmpty()) s to selection else marked(s, marks, selection.first)
}

internal fun NoteLine.toJson(): JSONObject = JSONObject().apply {
    colour?.let { put("colour", it) }
    size?.let { put("size", it.toDouble()) }
    align?.let { put("align", it.name) }
    rtl?.let { put("rtl", it) }
    spacing?.let { put("spacing", it.toDouble()) }
    para?.let { put("para", it.toDouble()) }
}

internal fun JSONObject.toNoteLine(): NoteLine = NoteLine(
    colour = if (has("colour")) optInt("colour") else null,
    size = if (has("size")) optDouble("size").toFloat() else null,
    align = optString("align").takeIf { it.isNotEmpty() }?.let { name -> NoteAlign.values().firstOrNull { it.name == name } },
    rtl = if (has("rtl")) optBoolean("rtl") else null,
    spacing = if (has("spacing")) optDouble("spacing").toFloat() else null,
    para = if (has("para")) optDouble("para").toFloat() else null,
)

/** The inline marks a note's words can carry, each with the token that sets it. */
enum class NoteInline(val token: String) {
    Bold("**"),
    Italic("*"),
    Underline("__"),
    Strike("~~"),
}

/** Where [token] marks words on the line at [offset]: true when the caret sits inside one. */
internal fun noteInlineAt(s: String, offset: Int, mark: NoteInline): Boolean {
    val t = mark.token
    val span = noteLineSpan(s, offset)
    val line = s.substring(span.first, span.last + 1)
    if (line.isEmpty()) return false
    val at = (offset - span.first).coerceIn(0, line.length)
    var i = 0
    var open = -1
    while (i < line.length) {
        // a single star is italic, but the stars of a bold pair are not
        val single = t == "*" && (line.startsWith("*", i + 1) || (i > 0 && line[i - 1] == '*'))
        if (!single && line.startsWith(t, i)) {
            if (open < 0) {
                open = i
            } else {
                if (at in (open + t.length)..i) return true
                open = -1
            }
            i += t.length
            continue
        }
        i++
    }
    return false
}

/**
 * Set or take off one inline mark for the words he selected, or for the line he is on when nothing
 * is selected. The marks are put only where they belong, so the note keeps no stray symbols.
 */
internal fun toggleNoteInline(s: String, selection: IntRange, mark: NoteInline): Pair<String, IntRange> {
    val t = mark.token
    var a: Int
    var b: Int
    if (!selection.isEmpty()) {
        a = selection.first
        b = selection.last + 1
    } else {
        val span = noteLineSpan(s, selection.first)
        val line = s.substring(span.first, span.last + 1)
        val lead = line.length - line.trimStart().length
        val trail = line.length - line.trimEnd().length
        a = span.first + lead
        b = span.last + 1 - trail
    }
    val caret0 = selection.first
    if (b <= a) {
        // nothing to wrap: the pair waits at the caret for the words he types next
        val text = s.substring(0, caret0) + t + t + s.substring(caret0)
        val caret = (caret0 + t.length).coerceIn(0, text.length)
        return text to IntRange(caret, caret)
    }
    val opens = a >= t.length && s.substring(a - t.length, a) == t
    val closes = b + t.length <= s.length && s.substring(b, b + t.length) == t
    if (opens && closes) {
        val text = s.removeRange(b, b + t.length).removeRange(a - t.length, a)
        val caret = (caret0 - t.length).coerceIn(0, text.length)
        return text to IntRange(caret, caret)
    }
    val text = s.substring(0, a) + t + s.substring(a, b) + t + s.substring(b)
    val caret = (caret0 + t.length).coerceIn(0, text.length)
    return text to IntRange(caret, caret)
}

/** The caret line's heading level: 0 for body text, 1 to 4 for a heading. */
internal fun noteHeadingLevel(line: String): Int {
    val hashes = line.takeWhile { it == '#' }.length
    return if (hashes > 0 && line.getOrNull(hashes) == ' ') hashes else 0
}

/** Set the caret line's heading level, taking off the one it had. */
internal fun setNoteHeading(s: String, offset: Int, level: Int): Pair<String, IntRange> {
    val span = noteLineSpan(s, offset)
    val line = s.substring(span.first, span.last + 1)
    val had = noteHeadingLevel(line).let { if (it > 0) it + 1 else 0 }
    val mark = if (level <= 0) "" else "#".repeat(level) + " "
    val text = s.substring(0, span.first) + mark + s.substring(span.first + had)
    val caret = (offset + mark.length - had).coerceIn(0, text.length)
    return text to IntRange(caret, caret)
}

/** Move the caret line in by two spaces, or back out by the spaces it has. */
internal fun indentNoteLine(s: String, offset: Int, inward: Boolean): Pair<String, IntRange> {
    val span = noteLineSpan(s, offset)
    val line = s.substring(span.first, span.last + 1)
    val spaces = line.takeWhile { it == ' ' }.length
    if (inward) {
        val text = s.substring(0, span.first) + "  " + s.substring(span.first)
        val caret = (offset + 2).coerceIn(0, text.length)
        return text to IntRange(caret, caret)
    }
    val cut = minOf(spaces, 2)
    if (cut == 0) return s to IntRange(offset, offset)
    val text = s.removeRange(span.first, span.first + cut)
    val caret = (offset - cut).coerceIn(0, text.length)
    return text to IntRange(caret, caret)
}

/** Whether a line is a checklist item, and whether its box is ticked. */
internal fun noteChecklist(line: String): Boolean? {
    val t = line.trimStart()
    val bullet = t.firstOrNull()?.let { it == '-' || it == '*' || it == '+' } ?: return null
    if (!bullet) return null
    return when {
        t.startsWith("[ ] ", 1) -> false
        t.startsWith("[x] ", 1) || t.startsWith("[X] ", 1) -> true
        else -> null
    }
}

/** Make the caret line a checklist item, or take the box off it. */
internal fun toggleNoteChecklist(s: String, offset: Int): Pair<String, IntRange> {
    val span = noteLineSpan(s, offset)
    val line = s.substring(span.first, span.last + 1)
    val lead = line.length - line.trimStart().length
    return if (noteChecklist(line) == null) {
        val text = s.substring(0, span.first + lead) + "- [ ] " + s.substring(span.first + lead)
        val caret = (offset + 6).coerceIn(0, text.length)
        text to IntRange(caret, caret)
    } else {
        val text = s.removeRange(span.first + lead, span.first + lead + 6)
        val caret = (offset - 6).coerceIn(0, text.length)
        text to IntRange(caret, caret)
    }
}

/** Tick or untick a checklist line. */
internal fun tickNoteChecklist(s: String, offset: Int): Pair<String, IntRange> {
    val span = noteLineSpan(s, offset)
    val line = s.substring(span.first, span.last + 1)
    val lead = line.length - line.trimStart().length
    val ticked = noteChecklist(line) ?: return s to IntRange(offset, offset)
    val at = span.first + lead + 3
    val text = s.substring(0, at) + (if (ticked) ' ' else 'x') + s.substring(at + 1)
    return text to IntRange(offset, offset)
}
