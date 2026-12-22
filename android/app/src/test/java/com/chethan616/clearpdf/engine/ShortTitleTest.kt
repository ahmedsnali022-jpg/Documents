package com.chethan616.clearpdf.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A document's name in a bar: the middle goes before either end, so a hash-named file still says
 * what it is and how it starts, and a short name is never touched.
 */
class ShortTitleTest {
    @Test
    fun aShortNameIsUntouched() {
        assertEquals("Report.docx", DocumentTypes.shortTitle("Report.docx"))
        assertEquals("", DocumentTypes.shortTitle(""))
    }

    @Test
    fun aLongHashNameKeepsBothEndsAndItsExtension() {
        val name = "e2a4e4a4b1c9d2e5f7a0b3c6d9e2f5a8.docx"
        val short = DocumentTypes.shortTitle(name, 26)
        assertTrue(short, short.length <= 26)
        assertTrue(short, short.startsWith("e2a4"))
        assertTrue(short, short.endsWith("f5a8.docx"))
        assertTrue(short, short.contains("\u2026"))
    }

    @Test
    fun aLongNameWithoutAnExtensionIsStillShortened() {
        val short = DocumentTypes.shortTitle("Quarterly review of the northern region", 20)
        assertTrue(short, short.length <= 20)
        assertTrue(short, short.contains("\u2026"))
    }

    @Test
    fun aShortCutOffNeverOverrunsItsRoom() {
        val short = DocumentTypes.shortTitle("notes about everything else", 12)
        assertTrue(short, short.length <= 12)
    }
}
