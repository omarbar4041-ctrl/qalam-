package com.qalam.app

import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.qalam.app.core.*
import java.io.OutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The handwritten notebook written out again as a clean PDF: typed words, a highlighted title and
 * headings, lists, and the drawings kept as drawings with their lines straightened.
 */
object Tidy {
    enum class Kind { TITLE, HEADING, TEXT, BULLET, DRAWING }

    /** One piece of the clean copy. A drawing keeps the [page] and the [box] of the page it came from. */
    class Block(val kind: Kind, val text: String = "", val page: Int = 0, val box: RectF = RectF())

    private fun strokesOf(library: Library, notebook: Notebook, info: PageInfo) =
        Journal(library.journalFile(notebook.id, info.id)).load().strokes()

    private val Stroke.tall get() = bounds.bottom - bounds.top
    private val Stroke.wide get() = bounds.right - bounds.left
    private fun rect(s: Stroke) = RectF(s.bounds.left, s.bounds.top, s.bounds.right, s.bounds.bottom)

    private fun around(strokes: List<Stroke>) = rect(strokes.first()).also { box -> strokes.forEach { box.union(rect(it)) } }

    private suspend fun words(line: List<Stroke>): String? = suspendCoroutine { c ->
        Handwriting.read(line, {}) { c.resume(it?.replace('\n', ' ')?.trim()) }
    }

    /** Reads the handwriting on the device itself, with no key and, after the first time, no internet. */
    suspend fun onDevice(library: Library, notebook: Notebook, progress: (String) -> Unit): List<Block> {
        val out = ArrayList<Block>()
        var written = false
        var read = false
        notebook.pages.forEachIndexed { at, info ->
            progress(L("بقرأ صفحة ${at + 1} من ${notebook.pages.size}", "Reading page ${at + 1} of ${notebook.pages.size}"))
            val all = withContext(Dispatchers.IO) { strokesOf(library, notebook, info) }
            val pen = all.filter { !it.isBox && !it.isFill && it.tool != Tool.HIGHLIGHTER }
            val found = ArrayList<Pair<Float, Block>>()
            all.filter { it.tool == Tool.TEXT }.forEach {
                found.add(rect(it).top to Block(Kind.TEXT, TextFonts.read(it.text).second, at))
            }
            all.filter { it.tool == Tool.IMAGE && !it.isFill }.forEach {
                found.add(rect(it).top to Block(Kind.DRAWING, page = at, box = rect(it)))
            }
            if (pen.isNotEmpty()) {
                // the height of an ordinary letter on this page
                val heights = pen.map { it.tall }.sorted()
                val letter = heights[heights.size * 3 / 4].coerceIn(14f, 90f)
                val big = pen.filter { it.tall > letter * 3.2f || (it.wide > 350f && it.tall > letter * 2f) }
                // a long flat line under words is only an underline
                val rules = pen.filter { it.tall < letter * 0.35f && it.wide > letter * 5f }
                val drawings = ArrayList<RectF>()
                big.forEach { s ->
                    val box = rect(s).apply { inset(-letter * 0.6f, -letter * 0.6f) }
                    var i = 0
                    while (i < drawings.size) {
                        if (RectF.intersects(drawings[i], box)) { box.union(drawings.removeAt(i)); i = 0 } else i++
                    }
                    drawings.add(box)
                }
                drawings.forEach { found.add(it.top to Block(Kind.DRAWING, page = at, box = it)) }
                val rest = pen.filter { s -> s !in rules && drawings.none { it.contains(rect(s).centerX(), rect(s).centerY()) } }
                for (line in Handwriting.lines(rest)) {
                    written = true
                    val text = words(line) ?: continue
                    if (text.isBlank()) continue
                    read = true
                    val box = around(line)
                    val bullet = Regex("^\\s*([-•*–]|[0-9٠-٩]+\\s*[-.)])\\s*")
                    val kind = when {
                        bullet.containsMatchIn(text) -> Kind.BULLET
                        box.height() > letter * 2.3f || text.endsWith(":") -> Kind.HEADING
                        else -> Kind.TEXT
                    }
                    found.add(box.top to Block(kind, if (kind == Kind.BULLET) text.replace(bullet, "") else text, at))
                }
            }
            out.addAll(found.sortedBy { it.first }.map { it.second })
        }
        if (written && !read) error(L("قراءة الخط محتاجة نت أول مرة بس، عشان تنزّل ملف العربي"))
        // the first words of the notebook are its title
        val first = out.indexOfFirst { it.kind != Kind.DRAWING }
        if (first >= 0) out[first] = Block(Kind.TITLE, out[first].text, out[first].page)
        return out
    }

    private const val ASK = "دي صورة صفحة ملاحظات بخط اليد. انسخ محتواها مرتبًا من فوق لتحت، وصحّح الأخطاء الإملائية الواضحة فقط من غير ما تغيّر المعنى أو تضيف كلام. " +
        "رد بـ JSON فقط بالشكل ده: {\"blocks\":[{\"type\":\"title|heading|text|bullet|drawing\",\"text\":\"...\",\"box\":[x0,y0,x1,y1]}]}. " +
        "لكل رسمة أو جدول أو شكل استخدم type=drawing مع box بنسب من 0 إلى 1 من الصورة، ومن غير text."

    /** The same, read by the assistant whose key the person entered: better with hard handwriting. */
    suspend fun withAssistant(library: Library, notebook: Notebook, prefs: SharedPreferences, progress: (String) -> Unit): List<Block> {
        val out = ArrayList<Block>()
        notebook.pages.forEachIndexed { at, info ->
            progress(L("المساعد بيقرأ صفحة ${at + 1} من ${notebook.pages.size}", "The assistant is reading page ${at + 1} of ${notebook.pages.size}"))
            withContext(Dispatchers.IO) {
                val strokes = strokesOf(library, notebook, info)
                if (strokes.isEmpty()) return@withContext
                val frame = frameOf(info, strokes)
                val picture = Ai.jpeg(thumbnail(library, notebook.id, info, 1400))
                val answer = Ai.ask(Ai.config(prefs), Ai.SYSTEM, ASK, listOf(picture)).getOrThrow()
                val blocks = Ai.json(answer)?.optJSONArray("blocks") ?: error(L("الرد مش مفهوم، جرّب تاني"))
                for (i in 0 until blocks.length()) {
                    val b = blocks.getJSONObject(i)
                    val kind = runCatching { Kind.valueOf(b.optString("type").uppercase()) }.getOrDefault(Kind.TEXT)
                    val box = b.optJSONArray("box")
                    if (kind == Kind.DRAWING) {
                        if (box == null || box.length() < 4) continue
                        fun x(n: Int) = frame.left + box.getDouble(n).toFloat().coerceIn(0f, 1f) * frame.width()
                        fun y(n: Int) = frame.top + box.getDouble(n).toFloat().coerceIn(0f, 1f) * frame.height()
                        out.add(Block(kind, page = at, box = RectF(x(0), y(1), x(2), y(3))))
                    } else if (b.optString("text").isNotBlank()) out.add(Block(kind, b.optString("text"), at))
                }
            }
        }
        return out
    }

    private const val WIDE = 595
    private const val HIGH = 842
    private const val EDGE = 48f

    /** Writes the clean copy. Blocking: call it away from the main thread. */
    fun write(library: Library, notebook: Notebook, blocks: List<Block>, out: OutputStream) {
        val document = PdfDocument()
        val room = WIDE - 2 * EDGE
        var number = 0
        var page: PdfDocument.Page? = null
        var y = EDGE
        fun fresh(): Canvas {
            page?.let(document::finishPage)
            number++
            y = EDGE
            return document.startPage(PdfDocument.PageInfo.Builder(WIDE, HIGH, number).create()).also { page = it }.canvas
        }
        var canvas = fresh()
        val images = Pdf.images(library, notebook.id)
        val drawn = HashMap<Int, List<Stroke>>()
        val pen = Renderer().apply { this.images = images }
        val band = Paint(Paint.ANTI_ALIAS_FLAG)
        try {
            for (b in blocks) {
                if (b.kind == Kind.DRAWING) {
                    if (b.box.width() < 4f || b.box.height() < 4f) continue
                    val k = minOf(room / b.box.width(), 320f / b.box.height(), 0.75f)
                    val h = b.box.height() * k
                    if (y + h > HIGH - EDGE) canvas = fresh()
                    val strokes = drawn.getOrPut(b.page) { strokesOf(library, notebook, notebook.pages[b.page]) }
                    canvas.save()
                    canvas.translate((WIDE - b.box.width() * k) / 2f, y)
                    canvas.scale(k, k)
                    canvas.translate(-b.box.left, -b.box.top)
                    canvas.clipRect(b.box)
                    strokes.filter { RectF.intersects(rect(it), b.box) || b.box.contains(rect(it)) }.forEach { s ->
                        if (s.tool == Tool.IMAGE) images(s.text)?.let { canvas.drawBitmap(it, null, rect(s), null) }
                        else if (!s.isBox && !s.isFill) {
                            // lines and shapes drawn by hand are straightened
                            val points = if (s.tool == Tool.HIGHLIGHTER || s.points.size < 6) s.points
                            else Shapes.recognize(s.points, lineRatio = 0.93f)
                            pen.stroke(canvas, s.tool, s.color, s.width, points, s.style)
                        }
                    }
                    canvas.restore()
                    y += h + 14f
                    continue
                }
                val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = when (b.kind) { Kind.TITLE -> 24f; Kind.HEADING -> 17f; else -> 13.5f }
                    typeface = Typeface.create(TextFonts.face(Tool.CALLIGRAPHY), if (b.kind == Kind.TITLE || b.kind == Kind.HEADING) Typeface.BOLD else Typeface.NORMAL)
                    color = if (b.kind == Kind.HEADING) Color.rgb(20, 70, 160) else Color.rgb(28, 30, 36)
                }
                val text = if (b.kind == Kind.BULLET) "•  ${b.text}" else b.text
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, room.toInt())
                    .setAlignment(if (b.kind == Kind.TITLE) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setLineSpacing(3f, 1f).build()
                if (b.kind == Kind.HEADING) y += 8f
                for (line in 0 until layout.lineCount) {
                    val top = layout.getLineTop(line).toFloat()
                    val h = layout.getLineBottom(line) - top
                    if (y + h > HIGH - EDGE) canvas = fresh()
                    canvas.save()
                    canvas.translate(EDGE, y - top)
                    canvas.clipRect(-6f, top, room + 6f, top + h)
                    if (b.kind == Kind.TITLE || b.kind == Kind.HEADING) {
                        // the highlighter under the title and the headings
                        band.color = if (b.kind == Kind.TITLE) Color.rgb(255, 232, 110) else Color.rgb(199, 236, 214)
                        canvas.drawRoundRect(layout.getLineLeft(line) - 5f, top + h * 0.45f, layout.getLineRight(line) + 5f, top + h * 0.9f, 4f, 4f, band)
                    }
                    layout.draw(canvas)
                    canvas.restore()
                    y += h
                }
                y += if (b.kind == Kind.TITLE) 16f else 6f
            }
            page?.let(document::finishPage)
            document.writeTo(out)
        } finally {
            document.close()
        }
    }
}

/** Reads the notebook and hands the clean copy to [save], which asks where to keep it. */
@Composable
fun TidyDialog(library: Library, notebook: Notebook, prefs: SharedPreferences, close: () -> Unit, save: (List<Tidy.Block>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val assistant = remember { Ai.ready(prefs) }
    fun run(smart: Boolean) {
        busy = true
        state = L("لحظة...")
        TextFonts.load(context)
        scope.launch {
            runCatching {
                val blocks = if (smart) Tidy.withAssistant(library, notebook, prefs) { state = it }
                else Tidy.onDevice(library, notebook) { state = it }
                if (blocks.isEmpty()) error(L("مفيش كتابة في الدفتر"))
                blocks
            }.onSuccess(save).onFailure { busy = false; state = it.message ?: L("حصلت مشكلة") }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(L("حفظ PDF مرتّب")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L("خط اليد يتكتب بخط مطبوع، والعنوان يتحدد بالهايلايتر، والرسومات تتظبط. راجع الكلام بعد الحفظ."))
                if (state.isNotEmpty()) Text(state)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (assistant) TextButton(onClick = { run(true) }, enabled = !busy) { Text(L("بالذكاء الاصطناعي (أدق، محتاج نت)")) }
            }
        },
        confirmButton = { TextButton(onClick = { run(false) }, enabled = !busy) { Text(if (assistant) L("على الجهاز") else L("ابدأ")) } },
        dismissButton = { TextButton(onClick = close, enabled = !busy) { Text(L("إلغاء")) } },
    )
}
