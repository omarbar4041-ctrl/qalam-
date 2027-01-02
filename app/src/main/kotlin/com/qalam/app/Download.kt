package com.qalam.app

import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.qalam.app.core.Library
import com.qalam.app.core.Notebook
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A whole notebook, with its writing, in the format the person wants. */
private object Formats {
    private fun bytes(library: Library, n: Notebook, i: Int, format: Bitmap.CompressFormat): Pair<ByteArray, Pair<Int, Int>> {
        val bitmap = Pdf.pageImage(library, n.id, n.pages[i])
        val out = ByteArrayOutputStream()
        bitmap.compress(format, 92, out)
        val size = bitmap.width to bitmap.height
        bitmap.recycle()
        return out.toByteArray() to size
    }

    fun images(library: Library, n: Notebook, out: OutputStream, format: Bitmap.CompressFormat, ending: String) {
        ZipOutputStream(out).use { zip ->
            n.pages.indices.forEach { i ->
                zip.putNextEntry(ZipEntry("page-${(i + 1).toString().padStart(3, '0')}.$ending"))
                zip.write(bytes(library, n, i, format).first)
                zip.closeEntry()
            }
        }
    }

    fun html(library: Library, n: Notebook, out: OutputStream) {
        val w = out.bufferedWriter()
        val title = n.title.replace("&", "&amp;").replace("<", "&lt;")
        w.write("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><title>$title</title>")
        w.write("<style>body{margin:0;background:#eee}img{display:block;width:100%;max-width:900px;margin:12px auto;background:#fff}</style></head><body>")
        n.pages.indices.forEach { i ->
            w.write("<img alt=\"${i + 1}\" src=\"data:image/jpeg;base64,")
            w.write(Base64.encodeToString(bytes(library, n, i, Bitmap.CompressFormat.JPEG).first, Base64.NO_WRAP))
            w.write("\">")
        }
        w.write("</body></html>")
        w.flush()
    }

    /** A Word file with one page picture on each of its pages. */
    fun word(library: Library, n: Notebook, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            fun put(name: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
            val body = StringBuilder()
            val links = StringBuilder()
            n.pages.indices.forEach { i ->
                val (data, size) = bytes(library, n, i, Bitmap.CompressFormat.JPEG)
                val id = i + 1
                put("word/media/page$id.jpg", data)
                links.append("<Relationship Id=\"rId$id\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/page$id.jpg\"/>")
                // as large as fits inside an A4 page, in Word's own units
                var cx = 7_100_000L
                var cy = cx * size.second / size.first
                if (cy > 10_100_000L) { cx = cx * 10_100_000L / cy; cy = 10_100_000L }
                body.append("<w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr><w:r>")
                if (i > 0) body.append("<w:br w:type=\"page\"/>")
                body.append("<w:drawing><wp:inline><wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:docPr id=\"$id\" name=\"page$id\"/>")
                    .append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic>")
                    .append("<pic:nvPicPr><pic:cNvPr id=\"$id\" name=\"page$id.jpg\"/><pic:cNvPicPr/></pic:nvPicPr>")
                    .append("<pic:blipFill><a:blip r:embed=\"rId$id\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                    .append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>")
                    .append("</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>")
            }
            val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            put("[Content_Types].xml", (head + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
                "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>").toByteArray())
            put("_rels/.rels", (head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>").toByteArray())
            put("word/_rels/document.xml.rels", (head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">$links</Relationships>").toByteArray())
            put("word/document.xml", (head + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
                "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
                "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" " +
                "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
                "xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><w:body>$body" +
                "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"360\" w:right=\"360\" w:bottom=\"360\" w:left=\"360\"/></w:sectPr></w:body></w:document>").toByteArray())
        }
    }
}

private const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

/**
 * Returns what opens the "download" choices for a notebook. It must live as long as its screen,
 * so that the place chosen in the system's file picker comes back to it.
 */
@Composable
fun rememberDownloader(library: Library): (Notebook) -> Unit {
    var asking by remember { mutableStateOf<Notebook?>(null) }
    var chosen by remember { mutableStateOf<Notebook?>(null) }
    fun target() = chosen!!
    val pdf = rememberExporter("application/pdf") { Pdf.export(library, target(), it) }
    val word = rememberExporter(DOCX) { Formats.word(library, target(), it) }
    val png = rememberExporter("application/zip") { Formats.images(library, target(), it, Bitmap.CompressFormat.PNG, "png") }
    val jpg = rememberExporter("application/zip") { Formats.images(library, target(), it, Bitmap.CompressFormat.JPEG, "jpg") }
    val html = rememberExporter("text/html") { Formats.html(library, target(), it) }
    val original = rememberExporter("*/*") { out ->
        val n = target()
        (if (library.isHtml(n.id)) library.htmlFile(n.id) else library.pdfFile(n.id)).inputStream().use { it.copyTo(out) }
    }
    asking?.let { n ->
        val name = n.title.replace(Regex("[\\\\/:*?\"<>|]"), " ")
        val web = library.isHtml(n.id)
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(L("تنزيل الملف")) },
            text = {
                Column {
                    @Composable
                    fun row(label: String, save: () -> Unit) =
                        TextButton({ chosen = n; asking = null; save() }, Modifier.fillMaxWidth()) { Text(label) }
                    // an interactive page is only itself; the rest are drawn from the pages
                    if (!web) {
                        row("PDF") { pdf("$name.pdf") }
                        row("Word (DOCX)") { word("$name.docx") }
                        row(L("صور PNG (ملف مضغوط)")) { png("$name-png.zip") }
                        row(L("صور JPG (ملف مضغوط)")) { jpg("$name-jpg.zip") }
                        row(L("صفحة ويب (HTML)")) { html("$name.html") }
                    }
                    if (web) row(L("الملف الأصلي")) { original("$name.html") }
                    else if (library.pdfFile(n.id).exists()) row(L("ملف PDF الأصلي دون تعديل")) { original("$name.pdf") }
                }
            },
            confirmButton = { TextButton({ asking = null }) { Text(L("إلغاء")) } },
        )
    }
    return { asking = it }
}
