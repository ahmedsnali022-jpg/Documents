package com.chethan616.clearpdf.notes

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A note written out as a file: its text, a Word document with the note's own structure, or the
 * blocks it is made of for the page a PDF is drawn on.
 *
 * The note's body is light Markdown — `# ` headings, `**bold**`, `*italic*`, `- ` and `1. ` lists —
 * and a checklist note is its items. Everything here works from that: nothing is invented, and a
 * note written in one style comes out as plain paragraphs.
 */
object NoteExport {
    /** One piece of a note, as it is laid out: a heading, a paragraph, a list item or a task. */
    sealed interface Block {
        data class Heading(val level: Int, val text: String) : Block
        data class Paragraph(val text: String) : Block
        data class Bullet(val text: String, val number: Int?) : Block
        data class Task(val text: String, val done: Boolean) : Block
    }

    /** One run of text inside a block: the words and whether they are bold or italic. */
    data class Run(val text: String, val bold: Boolean = false, val italic: Boolean = false)

    /** The note's title and the blocks under it, in the order they are read. */
    fun blocks(note: Note): List<Block> {
        val out = mutableListOf<Block>()
        val title = note.title.trim()
        if (title.isNotEmpty()) out += Block.Heading(1, title)
        when (note.kind) {
            NoteKind.List -> for (item in note.items) if (item.text.isNotBlank()) out += Block.Task(item.text.trim(), item.done)
            else -> {}
        }
        var number = 0
        for (raw in note.body.lines()) {
            val line = raw.trimEnd()
            val trimmed = line.trimStart()
            if (trimmed.isEmpty()) {
                number = 0
                continue
            }
            val heading = headingLevel(trimmed)
            if (heading > 0) {
                out += Block.Heading(heading, trimmed.substring(heading + 1).trim())
                number = 0
                continue
            }
            val bullet = bulletText(trimmed)
            if (bullet != null) {
                out += Block.Bullet(bullet, null)
                number = 0
                continue
            }
            val numbered = numberedText(trimmed)
            if (numbered != null) {
                number += 1
                out += Block.Bullet(numbered, number)
                continue
            }
            number = 0
            out += Block.Paragraph(trimmed)
        }
        return out
    }

    private fun headingLevel(line: String): Int {
        var level = 0
        while (level < line.length && level < 6 && line[level] == '#') level++
        if (level == 0 || level >= line.length || line[level] != ' ') return 0
        return level
    }

    private fun bulletText(line: String): String? {
        if (line.length < 3) return null
        val c = line[0]
        if (c != '-' && c != '*' && c != '•') return null
        if (line[1] != ' ') return null
        return line.substring(2).trim().ifEmpty { null }
    }

    private fun numberedText(line: String): String? {
        val digits = line.takeWhile { it.isDigit() }
        if (digits.isEmpty() || digits.length > 3) return null
        val rest = line.substring(digits.length)
        if (!(rest.startsWith(". ") || rest.startsWith(") "))) return null
        return rest.substring(2).trim().ifEmpty { null }
    }

    /** A block's text split into runs of bold, italic and plain words. */
    fun runs(text: String): List<Run> {
        val out = mutableListOf<Run>()
        var i = 0
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                out += Run(plain.toString())
                plain.clear()
            }
        }
        while (i < text.length) {
            if (text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    flush()
                    out += Run(text.substring(i + 2, end), bold = true)
                    i = end + 2
                    continue
                }
            }
            if (text[i] == '*' || text[i] == '_') {
                val mark = text[i]
                val end = text.indexOf(mark, i + 1)
                if (end > i + 1 && end < text.length && text.substring(i + 1, end).isNotBlank()) {
                    flush()
                    out += Run(text.substring(i + 1, end), italic = true)
                    i = end + 1
                    continue
                }
            }
            plain.append(text[i])
            i++
        }
        flush()
        return out
    }

    /** True when the text is written in Arabic (or another right-to-left script). */
    fun rightToLeft(text: String): Boolean = text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF' }

    /** The note as plain text: its title, its words and its checklist, line breaks and nothing else. */
    fun text(note: Note): String {
        val out = StringBuilder()
        val title = note.title.trim()
        if (title.isNotEmpty()) out.append(title).append('\n')
        if (note.kind == NoteKind.List) {
            if (out.isNotEmpty() && note.items.isNotEmpty()) out.append('\n')
            for (item in note.items) if (item.text.isNotBlank()) out.append(if (item.done) "[x] " else "[ ] ").append(item.text.trim()).append('\n')
        }
        val body = note.body.trimEnd()
        if (body.isNotEmpty()) {
            if (out.isNotEmpty()) out.append('\n')
            out.append(body).append('\n')
        }
        return out.toString()
    }

    /** The exported file's name: the note's title cleaned of what a file name cannot hold. */
    fun fileName(note: Note, extension: String): String {
        val cleaned = note.title.trim().map { c ->
            when {
                c.isLetterOrDigit() -> c
                c == ' ' || c == '-' || c == '_' -> c
                c in '\u0600'..'\u06FF' -> c
                else -> '_'
            }
        }.joinToString("").trim('_', ' ', '.').replace(Regex("\\s+"), " ").take(60).trim()
        val stem = cleaned.ifEmpty { "Note" }
        return "$stem.$extension"
    }

    /** The note as a Word document: headings, real bold and italic, lists, and Arabic set right to left. */
    fun docx(note: Note): ByteArray {
        val document = StringBuilder()
        document.append(
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>",
        )
        var listId = 0
        for (block in blocks(note)) {
            val rtl = rightToLeft(blockText(block))
            val pPr = StringBuilder("<w:pPr>")
            when (block) {
                is Block.Heading -> pPr.append("<w:pStyle w:val=\"Heading").append(block.level.coerceIn(1, 3)).append("\"/>")
                is Block.Bullet -> {
                    if (listId == 0) listId = 1
                    val numId = if (block.number == null) 1 else 2
                    pPr.append("<w:pStyle w:val=\"ListParagraph\"/><w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"").append(numId).append("\"/></w:numPr>")
                }
                is Block.Task -> pPr.append("<w:pStyle w:val=\"ListParagraph\"/>")
                is Block.Paragraph -> {}
            }
            if (rtl) pPr.append("<w:bidi/>")
            pPr.append("</w:pPr>")
            document.append("<w:p>").append(pPr)
            val text = when (block) {
                is Block.Task -> (if (block.done) "☒ " else "☐ ") + block.text
                else -> blockText(block)
            }
            for (run in if (block is Block.Task) listOf(Run(text)) else runs(text)) {
                document.append("<w:r><w:rPr>")
                if (run.bold) document.append("<w:b/>")
                if (run.italic) document.append("<w:i/>")
                if (rtl) document.append("<w:rtl/>")
                document.append("</w:rPr><w:t xml:space=\"preserve\">").append(xml(run.text)).append("</w:t></w:r>")
            }
            document.append("</w:p>")
        }
        document.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\"/></w:sectPr>")
        document.append("</w:body></w:document>")

        val styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<w:styles xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
            "<w:docDefaults><w:rPrDefault><w:rPr><w:sz w:val=\"24\"/></w:rPr></w:rPrDefault></w:docDefaults>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:pPr><w:spacing w:before=\"240\" w:after=\"120\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"48\"/></w:rPr></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Heading2\"><w:name w:val=\"heading 2\"/><w:pPr><w:spacing w:before=\"200\" w:after=\"100\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"36\"/></w:rPr></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Heading3\"><w:name w:val=\"heading 3\"/><w:pPr><w:spacing w:before=\"160\" w:after=\"80\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"28\"/></w:rPr></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"ListParagraph\"><w:name w:val=\"List Paragraph\"/><w:pPr><w:ind w:left=\"720\"/></w:pPr></w:style>" +
            "</w:styles>"

        val numbering = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<w:numbering xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
            "<w:abstractNum w:abstractNumId=\"0\"><w:lvl w:ilvl=\"0\"><w:numFmt w:val=\"bullet\"/><w:lvlText w:val=\"•\"/><w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum>" +
            "<w:abstractNum w:abstractNumId=\"1\"><w:lvl w:ilvl=\"0\"><w:numFmt w:val=\"decimal\"/><w:lvlText w:val=\"%1.\"/><w:pPr><w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum>" +
            "<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num>" +
            "<w:num w:numId=\"2\"><w:abstractNumId w:val=\"1\"/></w:num>" +
            "</w:numbering>"

        val contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
            "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
            "<Override PartName=\"/word/numbering.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml\"/>" +
            "</Types>"

        val rels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
            "</Relationships>"

        val documentRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>" +
            "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering\" Target=\"numbering.xml\"/>" +
            "</Relationships>"

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun add(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            add("[Content_Types].xml", contentTypes)
            add("_rels/.rels", rels)
            add("word/document.xml", document.toString())
            add("word/styles.xml", styles)
            add("word/numbering.xml", numbering)
            add("word/_rels/document.xml.rels", documentRels)
        }
        return out.toByteArray()
    }

    private fun blockText(block: Block): String = when (block) {
        is Block.Heading -> block.text
        is Block.Paragraph -> block.text
        is Block.Bullet -> block.text
        is Block.Task -> block.text
    }

    private fun xml(text: String): String = buildString {
        for (c in text) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            else -> append(c)
        }
    }
}
