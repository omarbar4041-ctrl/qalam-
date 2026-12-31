package com.qalam.app

import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.qalam.app.core.Section
import java.io.OutputStream

/** An A4 book: a title page, contents with page numbers, then the text, numbered. */
internal fun bookPdf(title: String, sections: List<Section>, out: OutputStream) {
    val width = 595
    val height = 842
    val margin = 56
    val room = height - margin * 2

    fun layout(text: String, size: Float, bold: Boolean = false, centre: Boolean = false): StaticLayout {
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width - margin * 2)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .setAlignment(if (centre) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.3f).build()
    }

    /** One stretch of lines placed on one page. */
    data class Piece(val block: StaticLayout, val from: Int, val to: Int, val y: Int)

    val pages = ArrayList<ArrayList<Piece>>()
    var y = 0
    fun newPage() { pages.add(ArrayList()); y = 0 }
    fun place(block: StaticLayout) {
        var line = 0
        while (line < block.lineCount) {
            var end = line
            while (end < block.lineCount && y + block.getLineBottom(end) - block.getLineTop(line) <= room) end++
            if (end == line) {
                if (y > 0) { newPage(); continue }
                end = line + 1
            }
            pages.last().add(Piece(block, line, end, y))
            y += block.getLineBottom(end - 1) - block.getLineTop(line)
            line = end
        }
    }

    val starts = ArrayList<Int>()
    for (s in sections) {
        if (pages.isEmpty() || s.level <= 3) newPage()
        starts.add(pages.size)
        place(layout(s.title, (24 - s.level * 2).coerceAtLeast(13).toFloat(), bold = true))
        y += 14
        if (s.text.isNotBlank()) s.text.lines().forEach { place(layout(it.ifEmpty { " " }, 13f)) }
    }
    val body = ArrayList(pages)
    pages.clear()
    newPage()
    place(layout(L("المحتويات", "Contents"), 20f, bold = true))
    y += 14
    sections.forEachIndexed { i, s -> place(layout("  ".repeat((s.level - 1).coerceAtLeast(0)) + s.title + "  —  " + starts[i], 13f)) }
    val contents = ArrayList(pages)

    val document = PdfDocument()
    var number = 0
    fun page(pieces: List<Piece>, footer: String) {
        val page = document.startPage(PdfDocument.PageInfo.Builder(width, height, ++number).create())
        val canvas = page.canvas
        for (p in pieces) {
            canvas.save()
            val top = p.block.getLineTop(p.from)
            canvas.translate(margin.toFloat(), (margin + p.y - top).toFloat())
            canvas.clipRect(-margin, top, width, p.block.getLineBottom(p.to - 1))
            p.block.draw(canvas)
            canvas.restore()
        }
        if (footer.isNotEmpty()) canvas.drawText(footer, width / 2f, height - 28f, TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = 10f; textAlign = android.graphics.Paint.Align.CENTER })
        document.finishPage(page)
    }
    try {
        pages.clear()
        newPage()
        y = room / 3
        place(layout(title, 30f, bold = true, centre = true))
        page(pages.first(), "")
        contents.forEach { page(it, "") }
        body.forEachIndexed { i, p -> page(p, (i + 1).toString()) }
        document.writeTo(out)
    } finally {
        document.close()
    }
}
