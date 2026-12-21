package com.chethan616.clearpdf.notes

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A note written out: its text, its blocks, its runs and the Word document it makes. */
class NoteExportTest {
    private fun note(title: String = "Report", body: String = "", items: List<CheckItem> = emptyList(), kind: NoteKind = NoteKind.Text) =
        Note(id = "n1", kind = kind, title = title, body = body, items = items)

    private fun unzip(bytes: ByteArray): Map<String, String> {
        val out = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                out[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        return out
    }

    @Test
    fun the_title_is_the_first_heading_and_the_body_keeps_its_structure() {
        val blocks = NoteExport.blocks(note(body = "# Overview\nSome words here.\n- first point\n1. step one\n**bold** and *italic*"))
        assertEquals(NoteExport.Block.Heading(1, "Report"), blocks[0])
        assertEquals(NoteExport.Block.Heading(1, "Overview"), blocks[1])
        assertEquals(NoteExport.Block.Paragraph("Some words here."), blocks[2])
        assertEquals(NoteExport.Block.Bullet("first point", null), blocks[3])
        assertEquals(NoteExport.Block.Bullet("step one", 1), blocks[4])
        assertEquals(NoteExport.Block.Paragraph("**bold** and *italic*"), blocks[5])
    }

    @Test
    fun a_checklist_note_is_its_items() {
        val blocks = NoteExport.blocks(note(items = listOf(CheckItem("a", "buy milk", true), CheckItem("b", "call back", false)), kind = NoteKind.List))
        assertEquals(NoteExport.Block.Task("buy milk", true), blocks[1])
        assertEquals(NoteExport.Block.Task("call back", false), blocks[2])
    }

    @Test
    fun bold_and_italic_are_real_runs() {
        val runs = NoteExport.runs("plain **strong** and *slanted* end")
        assertEquals(NoteExport.Run("plain "), runs[0])
        assertEquals(NoteExport.Run("strong", bold = true), runs[1])
        assertEquals(NoteExport.Run(" and "), runs[2])
        assertEquals(NoteExport.Run("slanted", italic = true), runs[3])
        assertEquals(NoteExport.Run(" end"), runs[4])
    }

    @Test
    fun the_text_keeps_line_breaks_and_ticks_its_tasks() {
        val text = NoteExport.text(note(title = "Report", body = "first line\nsecond line", items = listOf(CheckItem("a", "done thing", true)), kind = NoteKind.List))
        assertTrue(text, text.contains("Report\n"))
        assertTrue(text, text.contains("[x] done thing\n"))
        assertTrue(text, text.contains("first line\nsecond line\n"))
    }

    @Test
    fun the_file_name_is_the_title_cleaned() {
        assertEquals("Report.docx", NoteExport.fileName(note(title = "Report"), "docx"))
        assertEquals("a_b_c.pdf", NoteExport.fileName(note(title = "a/b:c"), "pdf"))
        assertEquals("تقرير.pdf", NoteExport.fileName(note(title = "تقرير"), "pdf"))
        assertEquals("Note.txt", NoteExport.fileName(note(title = "   "), "txt"))
    }

    @Test
    fun the_word_document_is_a_zip_with_real_bold_a_heading_and_a_list() {
        val parts = unzip(NoteExport.docx(note(body = "# Overview\n**bold** words\n- a point")))
        assertTrue(parts.keys.contains("word/document.xml"))
        assertTrue(parts.keys.contains("word/styles.xml"))
        assertTrue(parts.keys.contains("word/numbering.xml"))
        val doc = parts.getValue("word/document.xml")
        assertTrue(doc, doc.contains("<w:b/>"))
        assertTrue(doc, doc.contains("Heading1"))
        assertTrue(doc, doc.contains("w:numPr"))
    }

    @Test
    fun arabic_is_set_right_to_left() {
        val doc = unzip(NoteExport.docx(note(title = "تقرير", body = "نص عربي هنا"))).getValue("word/document.xml")
        assertTrue(doc, doc.contains("<w:bidi/>"))
        assertTrue(doc, doc.contains("<w:rtl/>"))
        assertTrue(NoteExport.rightToLeft("تقرير"))
        assertTrue(!NoteExport.rightToLeft("Report"))
    }
}
