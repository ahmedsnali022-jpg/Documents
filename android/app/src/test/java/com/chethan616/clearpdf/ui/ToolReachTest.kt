package com.chethan616.clearpdf.ui

import com.chethan616.clearpdf.ui.viewer.QuickTool
import com.chethan616.clearpdf.ui.viewer.appliesTo
import com.chethan616.clearpdf.ui.viewer.ToolDocKind
import com.chethan616.clearpdf.ui.viewer.toolLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every tool an open file has, in the one list he asked for: the dock and the header keep their
 * own few, and everything else is in More, with nothing in two places and nothing missing.
 */
class ToolReachTest {
    private val pdf = toolLayout(ToolDocKind.Pdf, QuickTool.DEFAULT_BAR, 4)

    @Test fun everyToolOfAnOpenPdfIsSomewhereHeCanReach() {
        val shown = (pdf.dock + pdf.header + pdf.more).toSet()
        val missing = QuickTool.entries.filter { it.appliesTo(ToolDocKind.Pdf) && it !in shown }
        assertTrue("no way to reach these from the open file: $missing", missing.isEmpty())
    }

    @Test fun noToolHasTwoHomes() {
        val all = pdf.dock + pdf.header + pdf.more
        assertEquals("a tool is listed twice: $all", all.size, all.toSet().size)
    }

    @Test fun theToolsThatOnlyLivedOnTheDeskAreInTheOpenFilesList() {
        val more = pdf.more.toSet()
        val moved = listOf(
            QuickTool.PageNumbers, QuickTool.Watermark, QuickTool.Trim, QuickTool.Split, QuickTool.ExtractPages,
            QuickTool.Resize, QuickTool.Compare, QuickTool.PdfToImages, QuickTool.OfficeToPdf,
            QuickTool.PdfToMarkdown, QuickTool.Photos, QuickTool.Codes, QuickTool.EditPhoto,
        )
        for (tool in moved) assertTrue("$tool is not in the open file's More list", tool in more)
    }

    @Test fun pagesPerSheetIsNearTheTopOfThePagesItEdits() {
        // it was in the list before but below the fold; it must stay easy to find
        val pages = pdf.more.filter { it.group == QuickTool.PagesPerSheet.group }
        assertTrue("pages per sheet fell too far down the Pages group: $pages", pages.indexOf(QuickTool.PagesPerSheet) <= 3)
    }
}
