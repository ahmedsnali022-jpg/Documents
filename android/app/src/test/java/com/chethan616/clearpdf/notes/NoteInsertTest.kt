package com.chethan616.clearpdf.notes

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A picture put into a note while he is writing: it lands on the line he is on, with an empty line
 * under it, and the editor takes it in at once instead of only after the note is opened again.
 */
class NoteInsertTest {
    private fun note(body: String) = Note("n1", NoteKind.Text, body = body)

    @Test fun putsThePictureUnderTheLineHeIsOn() {
        // it goes in as its own line, under the words he is writing on, never at the end of the note
        val n = note("first line\nsecond line").insertBlock("![](a.png)", 0)
        assertEquals("first line\n![](a.png)\n\nsecond line", n.body)
    }

    @Test fun putsThePictureOnAnEmptyLineWithoutLeavingAGap() {
        val n = note("first\n\nlast").insertBlock("![](a.png)", 1)
        assertEquals("first\n![](a.png)\n\nlast", n.body)
    }

    @Test fun theLineUnderTheBlockIsEmptySoHeCanGoOnWriting() {
        val n = note("only line").insertBlock("![](a.png)", 0)
        val lines = n.body.split('\n')
        assertEquals("only line", lines[0])
        assertEquals("![](a.png)", lines[1])
        assertEquals("", lines[2])
    }

    @Test fun theEditorTakesInAPicturePutInByTheStore() {
        // the field shows the words he had; the store now has the block line in them
        val shown = "first line\nsecond line"
        val stored = "first line\n![](a.png)\n\nsecond line"
        val caretInLine = shown.indexOf("second")
        val (text, caret) = noteTakeIn(stored, shown, caretInLine)
        assertEquals(stored, text)
        // the caret stays with the line he was on, which the block pushed down
        assertEquals(stored.indexOf("second"), caret)
    }

    @Test fun theEditorLeavesTheCaretAloneWhenNothingChanged() {
        val text = "hello world"
        val (out, caret) = noteTakeIn(text, text, 4)
        assertEquals(text, out)
        assertEquals(4, caret)
    }

    @Test fun theCaretIsKeptInsideTheWords() {
        val (text, caret) = noteTakeIn("short", "a much longer line", 99)
        assertEquals("short", text)
        assertEquals(5, caret)
    }

    @Test fun aChangeAfterTheCaretDoesNotMoveIt() {
        val shown = "hello"
        val stored = "hello\n![](a.png)\n"
        val (text, caret) = noteTakeIn(stored, shown, 2)
        assertEquals(stored, text)
        assertEquals(2, caret)
    }

    @Test fun aNewLineKeepsTheLookHeChoseFirst() {
        // he picks a colour and a size, then types and presses Enter: the new line goes on in them
        val red = NoteLine(colour = 0xFFE52237.toInt())
        val shifted = shiftNoteLines(mapOf(0 to red), "hello", "hello\n")
        assertEquals(red, shifted[0])
        assertEquals(red, shifted[1])
    }

    @Test fun splittingALineLeavesBothHalvesInItsLook() {
        val big = NoteLine(size = NoteLineSizes.last())
        val shifted = shiftNoteLines(mapOf(0 to big), "hello", "hel\nlo")
        assertEquals(big, shifted[0])
        assertEquals(big, shifted[1])
    }
}
