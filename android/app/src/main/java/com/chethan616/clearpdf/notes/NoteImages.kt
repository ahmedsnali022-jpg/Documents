package com.chethan616.clearpdf.notes

/**
 * A picture, a sticker or a voice note in the middle of a note's words.
 *
 * They used to be kept beside the words and drawn after them, so a picture always landed at the end
 * of the note however far down he was writing. Each is now a line of its own in the note's text,
 * `![](name)`, put at the line he is on with an empty line under it to write on; the page draws the
 * line as the picture and never as its words, and an export takes the lines out and hands the
 * pictures over as pictures.
 */
private val noteBlockLine = Regex("""^\s*!\[[^\]]*\]\(([^)\s]+)\)\s*$""")

/** The name of the picture a line holds, or null when the line is words. */
internal fun noteBlockName(line: String): String? = noteBlockLine.matchEntire(line)?.groupValues?.get(1)

/** The note with its blocks' lines taken out and the pictures they name kept as pictures. */
internal fun Note.withBodyBlocks(): Note {
    val named = body.lineSequence().mapNotNull { noteBlockName(it) }.toList()
    if (named.isEmpty()) return this
    return copy(
        body = body.lineSequence().filter { noteBlockName(it) == null }.joinToString("\n"),
        images = named + images,
    )
}

/** The note with [block] put on the line he is writing on, and an empty line under it to go on in. */
internal fun Note.insertBlock(block: String, at: Int): Note {
    val lines = body.split('\n').toMutableList()
    if (lines.isEmpty()) lines.add("")
    val line = at.coerceIn(0, lines.lastIndex)
    if (lines[line].isBlank()) {
        lines[line] = block
        lines.add(line + 1, "")
    } else {
        lines.addAll(line + 1, listOf(block, ""))
    }
    return copy(body = lines.joinToString("\n"))
}

/**
 * The note's words as the editor should now show them, and where the caret goes.
 *
 * A picture, a sticker or a voice note is put into the note by the store, not by the field he is
 * typing in, so the field keeps the words it had and the block stays invisible until the note is
 * reopened. Taking the store's words in as soon as they differ fixes that; a change before the
 * caret carries the caret along with it, and a change after it leaves the caret where it was.
 */
internal fun noteTakeIn(stored: String, shown: String, caret: Int): Pair<String, Int> {
    val at = caret.coerceIn(0, shown.length)
    if (stored == shown) return shown to at
    val prefix = shown.commonPrefixWith(stored).length
    val delta = stored.length - shown.length
    val moved = if (at >= prefix) at + delta else at
    return stored to moved.coerceIn(0, stored.length)
}
