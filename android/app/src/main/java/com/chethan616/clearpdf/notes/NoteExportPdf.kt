package com.chethan616.clearpdf.notes

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.StyleSpan
import java.io.File
import java.io.FileOutputStream

/**
 * A note drawn onto A4 pages as the app lays it out: the title large, headings larger and bold,
 * bold and italic kept, lists bulleted and numbered, tasks ticked, and Arabic set right to left.
 *
 * It is drawn with the platform's own text layout, so Arabic joins and shapes correctly and the
 * page is a real, searchable PDF rather than a picture.
 */
object NoteExportPdf {
    private const val A4_WIDTH = 595
    private const val A4_HEIGHT = 842
    private const val MARGIN = 56f

    private fun textOf(block: NoteExport.Block): String = when (block) {
        is NoteExport.Block.Heading -> block.text
        is NoteExport.Block.Paragraph -> block.text
        is NoteExport.Block.Bullet -> block.text
        is NoteExport.Block.Task -> block.text
    }

    /** Write [note] as a PDF at [file]. Returns the page count. */
    fun write(note: Note, file: File): Int {
        val doc = PdfDocument()
        val width = (A4_WIDTH - 2 * MARGIN).toInt()
        var page = doc.startPage(PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, 1).create())
        var canvas: Canvas = page.canvas
        var y = MARGIN

        for (block in NoteExport.blocks(note)) {
            val plain = textOf(block)
            val rtl = NoteExport.rightToLeft(plain)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                if (block is NoteExport.Block.Heading) {
                    textSize = when (block.level) {
                        1 -> 22f
                        2 -> 17f
                        else -> 14f
                    }
                    typeface = Typeface.DEFAULT_BOLD
                } else {
                    textSize = 12f
                    typeface = Typeface.DEFAULT
                }
            }
            val text = when (block) {
                is NoteExport.Block.Bullet -> (block.number?.let { "$it. " } ?: "\u2022 ") + block.text
                is NoteExport.Block.Task -> (if (block.done) "\u2612 " else "\u2610 ") + block.text
                else -> plain
            }
            val spannable = SpannableString(text).apply {
                val start = text.length - plain.length
                for (run in NoteExport.runs(plain)) {
                    val at = text.indexOf(run.text, start)
                    if (at < 0) continue
                    if (run.bold) setSpan(StyleSpan(Typeface.BOLD), at, at + run.text.length, 0)
                    if (run.italic) setSpan(StyleSpan(Typeface.ITALIC), at, at + run.text.length, 0)
                }
            }
            val layout = StaticLayout.Builder.obtain(spannable, 0, spannable.length, paint, width)
                .setAlignment(if (rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                .setLineSpacing(0f, 1.15f)
                .setIncludePad(false)
                .build()
            val gap = if (block is NoteExport.Block.Heading) 10f else 4f
            if (y + layout.height + gap > A4_HEIGHT - MARGIN) {
                doc.finishPage(page)
                page = doc.startPage(PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, doc.pages.size + 1).create())
                canvas = page.canvas
                y = MARGIN
            }
            canvas.save()
            canvas.translate(MARGIN, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + gap
        }
        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return doc.pages.size
    }
}
