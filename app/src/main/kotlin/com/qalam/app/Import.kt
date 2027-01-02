package com.qalam.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipFile

/**
 * Turns pictures, text files and office files into a PDF. The words and pictures are kept;
 * the exact layout of Word, PowerPoint and Excel files is not.
 */
object Import {
    enum class Kind { PICTURE, TEXT, WORD, SLIDES, TABLE }

    private val pictures = listOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    private val texts = listOf("txt", "md", "csv", "tsv", "json", "xml", "log", "srt", "kt", "java", "py", "js", "css", "c", "cpp")
    val names = pictures + texts + listOf("docx", "pptx", "xlsx")

    fun kindOf(extension: String, type: String): Kind? = when {
        extension == "docx" || type.endsWith("wordprocessingml.document") -> Kind.WORD
        extension == "pptx" || type.endsWith("presentationml.presentation") -> Kind.SLIDES
        extension == "xlsx" || type.endsWith("spreadsheetml.sheet") -> Kind.TABLE
        extension in pictures || type.startsWith("image/") -> Kind.PICTURE
        extension in texts || type.startsWith("text/") -> Kind.TEXT
        else -> null
    }

    /** A piece of a document: words, or a picture. */
    private class Block(val text: String? = null, val picture: ByteArray? = null, val big: Boolean = false)

    fun toPdf(kind: Kind, source: File, out: File) {
        val document = PdfDocument()
        try {
            when (kind) {
                Kind.PICTURE -> picture(document, source)
                Kind.TEXT -> Flow(document).run { add(Block(source.readText().take(600_000))); finish() }
                Kind.WORD -> ZipFile(source).use { zip -> Flow(document).run { word(zip).forEach(this::add); finish() } }
                Kind.SLIDES -> ZipFile(source).use { zip -> slides(document, zip) }
                Kind.TABLE -> ZipFile(source).use { zip -> Flow(document).run { table(zip).forEach(this::add); finish() } }
            }
            out.outputStream().use { document.writeTo(it) }
        } finally {
            document.close()
        }
    }

    private fun picture(document: PdfDocument, source: File) {
        // the decoder turns a photo the right way up by itself
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(source)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 2400) decoder.setTargetSampleSize((longest + 2399) / 2400)
        }
        val w = 595
        val h = (w.toLong() * bitmap.height / bitmap.width).toInt().coerceIn(1, 14000)
        val page = document.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
        page.canvas.drawBitmap(bitmap, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        document.finishPage(page)
        bitmap.recycle()
    }

    /** Lays blocks down page after page. */
    private class Flow(
        private val document: PdfDocument, private val width: Int = 595, private val height: Int = 842,
    ) {
        private val margin = 40
        private var number = 0
        private var page: PdfDocument.Page? = null
        private var y = margin

        private fun canvas(): Canvas {
            page?.let { return it.canvas }
            val next = document.startPage(PdfDocument.PageInfo.Builder(width, height, ++number).create())
            page = next
            y = margin
            return next.canvas
        }

        fun turn() {
            page?.let(document::finishPage)
            page = null
        }

        fun add(block: Block) {
            val wide = width - margin * 2
            block.picture?.let { bytes ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0) return
                val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, bounds.outWidth / 1200) }
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return
                var w = minOf(wide, bounds.outWidth)
                var h = w * bitmap.height / bitmap.width
                val most = height - margin * 2
                if (h > most) { w = w * most / h; h = most }
                canvas()
                if (y + h > height - margin) turn()
                val c = canvas()
                val left = margin + (wide - w) / 2
                c.drawBitmap(bitmap, null, Rect(left, y, left + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG))
                y += h + 10
                bitmap.recycle()
                return
            }
            val text = block.text ?: return
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = if (block.big) 18f else 12f; isFakeBoldText = block.big }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, wide)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.25f).build()
            var line = 0
            while (line < layout.lineCount) {
                val c = canvas()
                val top = layout.getLineTop(line)
                var end = line
                while (end < layout.lineCount && y + layout.getLineBottom(end) - top <= height - margin) end++
                if (end == line) { if (y == margin) end = line + 1 else { turn(); continue } }
                val tall = layout.getLineBottom(end - 1) - top
                c.save()
                c.translate(margin.toFloat(), (y - top).toFloat())
                c.clipRect(0, top, wide, top + tall)
                layout.draw(c)
                c.restore()
                y += tall
                line = end
                if (line < layout.lineCount) turn()
            }
            y += 6
        }

        fun finish() {
            if (number == 0) canvas()
            turn()
        }
    }

    private fun ZipFile.bytes(path: String): ByteArray? = getEntry(path)?.let { e -> getInputStream(e).use { it.readBytes() } }

    private fun ZipFile.parse(path: String, event: XmlPullParser.(Int) -> Unit) {
        val entry = getEntry(path) ?: return
        getInputStream(entry).use { input ->
            val parser = Xml.newPullParser()
            parser.setInput(input, null)
            var type = parser.next()
            while (type != XmlPullParser.END_DOCUMENT) {
                parser.event(type)
                type = parser.next()
            }
        }
    }

    private fun XmlPullParser.value(name: String): String? =
        (0 until attributeCount).firstOrNull { getAttributeName(it) == name || getAttributeName(it).endsWith(":$name") }?.let { getAttributeValue(it) }

    /** The files a part points to, by their ids. */
    private fun ZipFile.links(part: String): Map<String, String> {
        val folder = part.substringBeforeLast('/')
        val found = HashMap<String, String>()
        parse("$folder/_rels/${part.substringAfterLast('/')}.rels") { type ->
            if (type == XmlPullParser.START_TAG && name.endsWith("Relationship")) {
                val id = value("Id") ?: return@parse
                val target = value("Target") ?: return@parse
                val path = if (target.startsWith("/")) target.drop(1) else "$folder/$target"
                val parts = ArrayList<String>()
                path.split('/').forEach { if (it == "..") parts.removeLastOrNull() else parts.add(it) }
                found[id] = parts.joinToString("/")
            }
        }
        return found
    }

    /** Paragraphs and pictures of a part, in the order they are written. */
    private fun ZipFile.read(part: String): List<Block> {
        val links = links(part)
        val out = ArrayList<Block>()
        val words = StringBuilder()
        var inText = false
        var big = false
        parse(part) { type ->
            val tag = if (type == XmlPullParser.TEXT) "" else name.orEmpty().substringAfterLast(':')
            when (type) {
                XmlPullParser.START_TAG -> when (tag) {
                    "t" -> inText = true
                    "tab" -> words.append('\t')
                    "br" -> words.append('\n')
                    "pStyle" -> value("val")?.let { if (it.startsWith("Heading") || it == "Title") big = true }
                    "blip" -> value("embed")?.let { links[it] }?.let { bytes(it) }?.let { out.add(Block(picture = it)) }
                }
                XmlPullParser.TEXT -> if (inText) words.append(text)
                XmlPullParser.END_TAG -> when (tag) {
                    "t" -> inText = false
                    "p" -> {
                        if (words.isNotEmpty()) out.add(Block(words.toString(), big = big))
                        words.clear()
                        big = false
                    }
                }
            }
        }
        return out
    }

    private fun word(zip: ZipFile) = zip.read("word/document.xml")

    private fun slides(document: PdfDocument, zip: ZipFile) {
        val parts = zip.entries().asSequence().map { it.name }
            .filter { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
            .sortedBy { it.filter(Char::isDigit).toInt() }.toList()
        val flow = Flow(document, 842, 595)
        parts.forEach { part ->
            val blocks = zip.read(part)
            if (blocks.isEmpty()) flow.add(Block(" ")) else blocks.forEach(flow::add)
            flow.turn()
        }
        flow.finish()
    }

    private fun table(zip: ZipFile): List<Block> {
        val shared = ArrayList<String>()
        var words = StringBuilder()
        var inText = false
        zip.parse("xl/sharedStrings.xml") { type ->
            when {
                type == XmlPullParser.START_TAG && name == "si" -> words = StringBuilder()
                type == XmlPullParser.START_TAG && name == "t" -> inText = true
                type == XmlPullParser.TEXT && inText -> words.append(text)
                type == XmlPullParser.END_TAG && name == "t" -> inText = false
                type == XmlPullParser.END_TAG && name == "si" -> shared.add(words.toString())
            }
        }
        val out = ArrayList<Block>()
        zip.entries().asSequence().map { it.name }.filter { it.matches(Regex("xl/worksheets/sheet\\d+\\.xml")) }
            .sortedBy { it.filter(Char::isDigit).toInt() }.forEach { part ->
                val row = ArrayList<String>()
                var kind: String? = null
                var inValue = false
                val cell = StringBuilder()
                zip.parse(part) { type ->
                    when {
                        type == XmlPullParser.START_TAG && name == "c" -> { kind = value("t"); cell.clear() }
                        type == XmlPullParser.START_TAG && (name == "v" || name == "t") -> inValue = true
                        type == XmlPullParser.TEXT && inValue -> cell.append(text)
                        type == XmlPullParser.END_TAG && (name == "v" || name == "t") -> inValue = false
                        type == XmlPullParser.END_TAG && name == "c" -> if (cell.isNotEmpty()) {
                            row.add(if (kind == "s") shared.getOrElse(cell.toString().toIntOrNull() ?: -1) { "" } else cell.toString())
                        }
                        type == XmlPullParser.END_TAG && name == "row" -> {
                            if (row.isNotEmpty()) out.add(Block(row.joinToString("   |   ")))
                            row.clear()
                        }
                    }
                }
            }
        return out
    }
}
