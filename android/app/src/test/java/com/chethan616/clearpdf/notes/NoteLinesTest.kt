package com.chethan616.clearpdf.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A note's lines: the bold marks he writes, the way each line runs, and each line keeping its own look. */
class NoteLinesTest {
    @Test fun boldsAPairOnOneLine() {
        assertEquals(listOf(4..7), noteBoldRanges("a **bold** b"))
    }

    @Test fun boldsTwoLinesMarkedAtTheirEnds() {
        // he bolded two lines with one mark at each end: the marks are on different lines
        val s = "**first line\nsecond line**"
        val ranges = noteBoldRanges(s)
        assertEquals(2, ranges.size)
        assertEquals(2..11, ranges[0])
        assertEquals(13..23, ranges[1])
    }

    @Test fun knowsWhetherTheCaretIsInBoldWords() {
        assertTrue(noteBoldAt("**bold** plain", 3))
        assertFalse(noteBoldAt("**bold** plain", 10))
    }

    @Test fun boldsTheLineTheCaretIsInAndUnboldsItAgain() {
        val (bold, caret) = toggleNoteBold("hello world", 3..2)
        assertEquals("**hello world**", bold)
        assertEquals(5, caret.first)

        val (plain, _) = toggleNoteBold("**hello world**", 4..3)
        assertEquals("hello world", plain)
    }

    @Test fun boldsJustTheSelectionWhenThereIsOne() {
        val (text, _) = toggleNoteBold("one two three", 4..6)
        assertEquals("one **two** three", text)
    }

    @Test fun readsEachLinesWayRoundFromItsFirstStrongLetter() {
        assertTrue(noteLineRtl("الحمد لله") == true)
        assertFalse(noteLineRtl("hello there") == true)
        assertNull(noteLineRtl("1234"))
        assertTrue(noteLineRtl("1. الحمد لله") == true)
    }

    @Test fun aLineKeepsItsLookWhenALineIsAddedAbove() {
        val look = NoteLine(colour = 0xFFFF0000.toInt())
        val shifted = shiftNoteLines(mapOf(1 to look), "one\ntwo", "zero\none\ntwo")
        assertEquals(mapOf(2 to look), shifted)
    }

    @Test fun aLineKeepsItsLookWhenWordsChangeOnIt() {
        val look = NoteLine(size = 24f)
        val shifted = shiftNoteLines(mapOf(1 to look), "one\ntwo", "one\ntwo more")
        assertEquals(mapOf(1 to look), shifted)
    }
}
