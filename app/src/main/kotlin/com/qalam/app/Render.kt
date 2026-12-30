package com.qalam.app

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.qalam.app.core.*
import com.qalam.app.core.Point
import java.io.File
import java.io.OutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

const val PAGE_W = 1000f

fun paperColor(paper: Paper) = when (paper) {
    Paper.BLACKBOARD -> Color.rgb(28, 28, 30)
    Paper.GREENBOARD -> Color.rgb(35, 78, 58)
    else -> Color.WHITE
}

/** The tinted papers. Number 0 is plain white; the others get a paper grain and soft shaded edges. */
object Tints {
    val names = listOf("أبيض", "كريمي", "رملي قديم", "نعناعي", "سماوي", "وردي", "بنفسجي فاتح", "رمادي")
    val colors = intArrayOf(
        Color.WHITE, Color.rgb(252, 245, 224), Color.rgb(240, 226, 192), Color.rgb(223, 241, 228),
        Color.rgb(222, 237, 250), Color.rgb(251, 228, 233), Color.rgb(232, 227, 248), Color.rgb(229, 230, 234),
    )

    /** Boards keep their own colour, and a PDF page keeps the PDF's. */
    fun applies(info: PageInfo) = info.tint in 1 until colors.size && info.pdfPage < 0 && info.fill == 0 && info.bg.isEmpty() &&
        info.paper != Paper.BLACKBOARD && info.paper != Paper.GREENBOARD

    /** A small tile of speckles and short fibres, made once and repeated over the sheet. */
    val grain: Bitmap by lazy {
        val n = 256
        val rnd = java.util.Random(7)
        val pixels = IntArray(n * n) {
            val v = rnd.nextInt(100)
            when {
                v < 34 -> Color.argb(5 + rnd.nextInt(11), 110, 85, 50)
                v < 58 -> Color.argb(8 + rnd.nextInt(14), 255, 255, 255)
                else -> 0
            }
        }
        // a bitmap made straight from pixels cannot be drawn on, so the pixels are set on one that can
        val bitmap = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, n, 0, 0, n, n)
        val canvas = Canvas(bitmap)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.9f; strokeCap = Paint.Cap.ROUND }
        repeat(90) {
            val x = 32f + rnd.nextInt(192)
            val y = 32f + rnd.nextInt(192)
            val angle = rnd.nextFloat() * 6.2832f
            val length = 8f + rnd.nextInt(20)
            val bend = (rnd.nextFloat() - 0.5f) * 10f
            pen.color = if (it % 3 == 0) Color.argb(26, 255, 255, 255) else Color.argb(14, 120, 95, 60)
            val path = Path().apply {
                moveTo(x, y)
                quadTo(x + cos(angle) * length / 2 - sin(angle) * bend, y + sin(angle) * length / 2 + cos(angle) * bend,
                    x + cos(angle) * length, y + sin(angle) * length)
            }
            canvas.drawPath(path, pen)
        }
        bitmap
    }
}

/** What the sheet is painted with (the page's own colour when it has one). */
fun paperColorOf(info: PageInfo): Int {
    if (info.pdfPage >= 0) return paperColor(info.paper)
    if (info.fill != 0) return info.fill
    Backdrops.byId(info.bg)?.base?.let { if (it != 0) return it }
    return if (Tints.applies(info)) Tints.colors[info.tint] else paperColor(info.paper)
}

/** Dark enough that lines and highlights have to be light. */
fun isDark(color: Int) = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color) < 110

/** What to draw when a page is exported: the sheet, or for an infinite page the writing with a margin. */
fun frameOf(info: PageInfo, strokes: List<Stroke>): RectF {
    if (info.aspect > 0f) return RectF(0f, 0f, PAGE_W, PAGE_W * info.aspect)
    val box = Selection.bounds(strokes) ?: return RectF(0f, 0f, PAGE_W, PAGE_W * 1.414f)
    var l = box.left - 60f
    var t = box.top - 60f
    var r = box.right + 60f
    var b = box.bottom + 60f
    if (r - l < 700f) { val c = (l + r) / 2; l = c - 350f; r = c + 350f }
    if (b - t < 500f) { val c = (t + b) / 2; t = c - 250f; b = c + 250f }
    return RectF(l, t, r, b)
}

/** The shape of the platforms pen. */
object PenTune {
    const val body = 1.1f // thickness compared with the chosen size
    const val tip = 0.4f // thickness at the two ends
    const val reach = 2.4f // how long each end is, in thicknesses
    const val pressure = 0f
    const val down = 0f
}

/** Draws in page coordinates. Not thread safe: use one instance per thread. */
class Renderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private var darkPaper = false

    /** The thickness of the line last drawn, when the short predicted stretch has to match it. */
    private var tipWidth = 0f

    /** Finds a pasted picture by its file name. */
    var images: (String) -> Bitmap? = { null }

    /** Distance between curve points; the stroke being written uses a coarser one to keep up. */
    var step = 1.5f

    /** The zoom of the view drawn for: very close in, the points must be nearer or curves show corners. */
    var closeness = 1f
    private val fine get() = step / maxOf(1f, closeness / 8f)

    /** True while the stroke is still being drawn: no end taper, so nothing changes under the pen. */
    var live = false

    /** The part of an infinite page being drawn; its paper and ruling fill exactly this. */
    var view: RectF? = null

    fun page(
        canvas: Canvas, info: PageInfo, background: Bitmap?, strokes: List<Stroke>,
        revealed: Set<Long> = emptySet(), covers: Boolean = true,
        detail: Bitmap? = null, detailMatrix: Matrix? = null,
        sheet: Boolean = true,
    ) {
        darkPaper = background == null && isDark(paperColorOf(info))
        if (sheet) paper(canvas, info, background)
        if (detail != null && detailMatrix != null) {
            // [detail] is in screen pixels, so undo the page transform to place it
            val back = Matrix()
            detailMatrix.invert(back)
            canvas.drawBitmap(detail, back, null)
        }
        // pictures and cut-out patches lie on the paper, under any writing, in the order they were made
        strokes.forEach {
            if (it.tool == Tool.IMAGE) images(it.text)?.let { picture ->
                paint.color = Color.BLACK
                canvas.drawBitmap(picture, null, bounds(it), paint)
            } else if (it.tool == Tool.PATCH) patch(canvas, it)
        }
        // highlighter first, so it sits behind the writing
        highlighters(canvas, strokes.filter { it.tool == Tool.HIGHLIGHTER })
        strokes.forEach {
            if (it.tool == Tool.TEXT) text(canvas, it)
            else if (it.tool != Tool.HIGHLIGHTER && !it.isBox) stroke(canvas, it.tool, it.color, it.width, it.points, it.style)
        }
        // covers go on top of everything they hide
        if (covers) strokes.forEach { if (it.tool == Tool.COVER) cover(canvas, it, it.id in revealed) }
    }

    /** True: a newer highlight hides the older ones under it instead of mixing colours with them. */
    var layeredHighlighter = true

    private fun highlighters(canvas: Canvas, list: List<Stroke>) {
        if (list.isEmpty()) return
        // only the paper takes the colour: DARKEN leaves dark writing and PDF text untouched
        val blend = if (darkPaper) BlendMode.LIGHTEN else BlendMode.DARKEN
        // one stroke, or a target that cannot clear (a PDF being written): plain blending is already right
        if (list.size == 1 || !layeredHighlighter) {
            list.forEach { marker(canvas, it.color, it.width, it.points, blend) }
            return
        }
        // one layer for each colour: its own strokes build up on one another, so going over a line again
        // makes it denser, while a newer stroke of another colour still hides what is under it
        list.map { it.color and 0xFFFFFF }.distinct().forEach { shade ->
            val saved = canvas.saveLayer(null, Paint().apply { blendMode = blend })
            var laid: RectF? = null
            list.forEach {
                val box = RectF(it.reach.left, it.reach.top, it.reach.right, it.reach.bottom)
                if (it.color and 0xFFFFFF == shade) {
                    marker(canvas, it.color, it.width, it.points, null)
                    laid = laid?.apply { union(box) } ?: box
                } else if (laid?.let { under -> RectF.intersects(under, box) } == true) {
                    marker(canvas, it.color, it.width, it.points, BlendMode.CLEAR)
                }
            }
            canvas.restoreToCount(saved)
        }
    }

    /** One highlighter stroke. [mode] null paints it normally; CLEAR removes whatever is under it. */
    private fun marker(canvas: Canvas, color: Int, width: Float, points: List<Point>, mode: BlendMode?) {
        paint.color = color
        // the chosen density travels in the colour's alpha; old strokes are opaque
        val density = Color.alpha(color)
        paint.alpha = if (mode == BlendMode.CLEAR) 255 else if (density == 255) 90 else density
        val w = width * 5
        paint.blendMode = mode
        if (points.size == 1) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(points[0].x, points[0].y, w / 2, paint)
        } else {
            val path = Path().apply {
                moveTo(points[0].x, points[0].y)
                for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = w
            canvas.drawPath(path, paint)
        }
        paint.blendMode = null
    }

    private fun bounds(s: Stroke) = RectF(
        s.points.minOf { it.x }, s.points.minOf { it.y }, s.points.maxOf { it.x }, s.points.maxOf { it.y },
    )

    /** One typed text or picture by itself, for showing it while it is being dragged. */
    fun box(canvas: Canvas, s: Stroke) {
        if (s.tool == Tool.TEXT) text(canvas, s)
        else if (s.tool == Tool.IMAGE) images(s.text)?.let { picture ->
            paint.color = Color.BLACK
            canvas.drawBitmap(picture, null, bounds(s), paint)
        }
    }

    private fun text(canvas: Canvas, s: Stroke) {
        val box = bounds(s)
        paint.style = Paint.Style.FILL
        paint.color = s.color
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = s.width
        val (face, words) = TextFonts.read(s.text)
        paint.typeface = face
        val lines = words.split('\n')
        val height = s.width * 1.4f
        var y = box.centerY() - height * (lines.size - 1) / 2 + s.width * 0.35f
        for (line in lines) {
            canvas.drawText(line, box.centerX(), y, paint)
            y += height
        }
        paint.typeface = null
    }

    /** A part cut out of the page: the outline filled with the colour of the paper, as if nothing was ever there. */
    private fun patch(canvas: Canvas, s: Stroke) {
        if (s.points.size < 3) return
        val path = Path().apply {
            moveTo(s.points[0].x, s.points[0].y)
            for (i in 1 until s.points.size) lineTo(s.points[i].x, s.points[i].y)
            close()
        }
        paint.color = s.color or 0xFF000000.toInt()
        // the outline too, so no thin line of the old page shows along the edge
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeWidth = 2f
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }

    private fun cover(canvas: Canvas, s: Stroke, revealed: Boolean) {
        paint.color = Color.rgb(120, 130, 150)
        paint.style = if (revealed) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = 2f
        canvas.drawRoundRect(bounds(s), 8f, 8f, paint)
    }

    private var grainOk = true
    private val grainPaint by lazy {
        Paint().apply { shader = BitmapShader(Tints.grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    }

    /** Paper grain over the whole sheet, and on a sheet of fixed size a soft darkening towards the edges. */
    private fun texture(canvas: Canvas, info: PageInfo, r: RectF, infinite: Boolean) {
        // the paper must still show its colour if the grain cannot be made
        if (grainOk) runCatching { canvas.drawRect(r, grainPaint) }.onFailure { grainOk = false }
        if (infinite) return
        val base = Tints.colors[info.tint]
        val edge = Color.argb(46, Color.red(base) * 6 / 10, Color.green(base) * 6 / 10, Color.blue(base) * 6 / 10)
        val clear = Color.argb(0, Color.red(base), Color.green(base), Color.blue(base))
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(r.centerX(), r.centerY(), hypot(r.width(), r.height()) / 2f,
            intArrayOf(clear, clear, edge), floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(r, paint)
        paint.shader = null
    }

    private fun paper(canvas: Canvas, info: PageInfo, background: Bitmap?) {
        val infinite = info.aspect <= 0f
        val r = if (infinite) (view ?: RectF(0f, 0f, PAGE_W, PAGE_W * 1.414f)) else RectF(0f, 0f, PAGE_W, PAGE_W * info.aspect)
        val h = r.bottom
        paint.style = Paint.Style.FILL
        paint.color = paperColorOf(info)
        canvas.drawRect(r, paint)
        if (background == null && Tints.applies(info)) texture(canvas, info, r, infinite)
        if (background != null) {
            paint.color = Color.BLACK
            canvas.drawBitmap(background, null, RectF(0f, 0f, PAGE_W, h), paint)
            return
        }
        if (info.pdfPage < 0) {
            if (info.fill != 0 && info.fillType != 0) gradient(canvas, r, info.fill, info.fillType)
            val dark = isDark(paperColorOf(info))
            val drawn = if (info.bg.startsWith("img:")) picture(canvas, info.bg.drop(4), r, infinite)
                else Backdrops.byId(info.bg)?.also { Backdrops.draw(canvas, it, r, infinite, dark) } != null
            if (info.grid) Backdrops.squares(canvas, r, 40f, dark)
            if (drawn) return
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = Color.rgb(190, 205, 225)
        if (infinite) {
            fun lines(gap: Float, offset: Float = 0f, vertical: Boolean = false) {
                val lo = if (vertical) r.left else r.top
                val hi = if (vertical) r.right else r.bottom
                // the ruling stays at every zoom; only something far finer than the screen shows is thinned
                val step = Backdrops.thinned(hi - lo, gap)
                var v = Math.floor(((lo - offset) / step).toDouble()).toFloat() * step + offset
                while (v <= hi) {
                    if (vertical) canvas.drawLine(v, r.top, v, r.bottom, paint) else canvas.drawLine(r.left, v, r.right, v, paint)
                    v += step
                }
            }
            when (info.paper) {
                Paper.LINED -> lines(50f)
                Paper.CALLIGRAPHY -> { lines(80f); paint.color = Color.rgb(235, 200, 200); lines(80f, 50f) }
                Paper.GRID -> { lines(40f); lines(40f, vertical = true) }
                else -> {}
            }
            return
        }
        fun rows(gap: Float) {
            var y = gap * 2
            while (y < h) { canvas.drawLine(0f, y, PAGE_W, y, paint); y += gap }
        }
        when (info.paper) {
            Paper.LINED -> rows(50f)
            Paper.CALLIGRAPHY -> { rows(80f); paint.color = Color.rgb(235, 200, 200); var y = 130f
                while (y < h) { canvas.drawLine(0f, y, PAGE_W, y, paint); y += 80f } }
            Paper.GRID -> {
                rows(40f)
                var x = 40f
                while (x < PAGE_W) { canvas.drawLine(x, 0f, x, h, paint); x += 40f }
            }
            else -> {}
        }
    }

    private fun gradient(canvas: Canvas, r: RectF, color: Int, type: Int) {
        // from a pale shade of the colour to the colour itself
        fun pale(c: Int) = c + ((255 - c) * 0.7f).toInt()
        val light = Color.rgb(pale(Color.red(color)), pale(Color.green(color)), pale(Color.blue(color)))
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        paint.shader = when (type) {
            1 -> LinearGradient(0f, r.top, 0f, r.bottom, light, color, Shader.TileMode.CLAMP)
            2 -> LinearGradient(r.left, 0f, r.right, 0f, color, light, Shader.TileMode.CLAMP)
            3 -> LinearGradient(r.left, r.top, r.right, r.bottom, light, color, Shader.TileMode.CLAMP)
            else -> RadialGradient(r.centerX(), r.centerY(), hypot(r.width(), r.height()) / 2f, light, color, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(r, paint)
        paint.shader = null
    }

    /** A picture from the device: fitted whole on a sheet, or repeated for ever on an endless page. */
    private fun picture(canvas: Canvas, name: String, r: RectF, infinite: Boolean): Boolean {
        val image = Backdrops.picture(name, images) ?: return false
        paint.color = Color.BLACK
        paint.style = Paint.Style.FILL
        if (infinite) {
            val h = (PAGE_W * image.height / image.width).coerceAtLeast(50f)
            Backdrops.tiles(r, PAGE_W, h, 24f) { x, y -> canvas.drawBitmap(image, null, RectF(x, y, x + PAGE_W, y + h), paint) }
        } else {
            val k = minOf(r.width() / image.width, r.height() / image.height)
            val w = image.width * k
            val h = image.height * k
            canvas.drawBitmap(image, null, RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2), paint)
        }
        return true
    }

    /** Fountain pen: thick when slow or pressed, thin when fast, with fine ends. */
    /**
     * The platforms pen: one even thickness from start to end, whatever the pressure or direction,
     * narrowing smoothly only at the two tips.
     */
    private fun teacher(canvas: Canvas, width: Float, points: List<Point>) {
        val n = points.size
        val travelled = FloatArray(n)
        for (i in 1 until n) travelled[i] = travelled[i - 1] + hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        val total = travelled[n - 1]
        val body = width * PenTune.body
        tipWidth = body
        // the tips are narrower; a dot or a very short mark stays full
        val share = ((total - 20f) / 60f).coerceIn(0f, 1f)
        val reach = minOf(maxOf(10f, PenTune.reach * body), total * 0.3f) * share
        fun widthAt(at: Float): Float {
            if (reach <= 0f) return body
            // while the pen is down the far end is still being written, so only the start is narrowed
            val fromEnd = if (live) reach else total - at
            val t = (minOf(at, fromEnd) / reach).coerceIn(0f, 1f)
            return body * (PenTune.tip + (1f - PenTune.tip) * t * (2f - t))
        }
        // pressure and direction change the line only gradually, so it never jumps in the middle of a stroke
        var swell = 1f
        for (i in 1 until n) {
            val a = points[i - 1]
            val b = points[i]
            val step = travelled[i] - travelled[i - 1]
            val goingDown = if (step > 0.01f) kotlin.math.abs(b.y - a.y) / step else 0.5f
            val wanted = (1f + PenTune.pressure * (b.pressure - 0.6f)) * (1f + PenTune.down * (goingDown - 0.5f))
            swell += (wanted - swell) * 0.12f
            val from = travelled[i - 1]
            val length = travelled[i] - from
            val inTip = from < reach || (!live && travelled[i] > total - reach)
            // in the tips the segment is cut finely, so the narrowing shows no steps even zoomed in
            val pieces = if (inTip) kotlin.math.ceil(length / 0.6f).toInt().coerceAtLeast(1) else 1
            for (k in 0 until pieces) {
                val s = k.toFloat() / pieces
                val e = (k + 1f) / pieces
                paint.strokeWidth = widthAt(from + length * (s + e) / 2) * swell
                canvas.drawLine(a.x + (b.x - a.x) * s, a.y + (b.y - a.y) * s,
                    a.x + (b.x - a.x) * e, a.y + (b.y - a.y) * e, paint)
            }
        }
    }

    private fun fountain(canvas: Canvas, width: Float, points: List<Point>) {
        val total = (1 until points.size).sumOf {
            hypot(points[it].x - points[it - 1].x, points[it].y - points[it - 1].y).toDouble()
        }.toFloat()
        val tip = minOf(14f, total * 0.2f).coerceAtLeast(0.1f)
        var travelled = 0f
        // starts from a steady width: the first samples have unreliable pressure
        var smooth = width
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            travelled += hypot(b.x - a.x, b.y - a.y)
            val wanted = width * (0.25f + b.pressure * 1.8f)
            smooth = smooth * 0.85f + wanted * 0.15f
            val head = (0.45f + 0.55f * travelled / tip).coerceAtMost(1f)
            val tail = if (live || total < 24f) 1f else (0.45f + 0.55f * (total - travelled) / tip).coerceAtMost(1f)
            paint.strokeWidth = smooth * head * tail
            canvas.drawLine(a.x, a.y, b.x, b.y, paint)
        }
    }

    /** The short predicted stretch ahead of the pen: a plain line that is never part of the curve. */
    fun tip(canvas: Canvas, color: Int, width: Float, from: Point, to: Point) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        // the same thickness as the line it continues, so the end under the pen does not change size
        paint.strokeWidth = if (tipWidth > 0f) tipWidth else width * 0.8f
        canvas.drawLine(from.x, from.y, to.x, to.y, paint)
    }

    /** A dashed or dotted line: one even path, broken at regular steps. */
    private fun broken(canvas: Canvas, tool: Tool, width: Float, points: List<Point>, style: Int) {
        val steady = Curve.faithful(points, 2, 24f)
        val smooth = Curve.smooth(steady, fine)
        val w = if (tool == Tool.TEACHER) width * PenTune.body else width
        tipWidth = w
        val path = Path().apply {
            moveTo(smooth[0].x, smooth[0].y)
            for (i in 1 until smooth.size) lineTo(smooth[i].x, smooth[i].y)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (style == LINE_DOTTED) w * 1.25f else w
        // the round ends add one thickness to every dash, so the gaps are written longer by that much
        paint.pathEffect = if (style == LINE_DOTTED) DashPathEffect(floatArrayOf(0.01f, w * 2.8f), 0f)
            else DashPathEffect(floatArrayOf(w * 2.4f, w * 2.8f), 0f)
        canvas.drawPath(path, paint)
        paint.pathEffect = null
    }

    fun stroke(canvas: Canvas, tool: Tool, color: Int, width: Float, points: List<Point>, style: Int = 0) {
        if (points.isEmpty()) return
        paint.color = color
        tipWidth = 0f
        if (tool == Tool.HIGHLIGHTER) {
            marker(canvas, color, width, points, if (darkPaper) BlendMode.LIGHTEN else BlendMode.DARKEN)
            return
        }
        if (style != LINE_SOLID && points.size > 1) {
            broken(canvas, tool, width, points, style)
            return
        }
        if (tool == Tool.PENCIL) {
            paint.color = Color.rgb(
                (Color.red(color) * 2 + 255) / 3,
                (Color.green(color) * 2 + 255) / 3,
                (Color.blue(color) * 2 + 255) / 3,
            )
        }
        fun widthAt(p: Point) = when (tool) {
            Tool.BALLPOINT -> width
            Tool.PENCIL -> width * (0.5f + p.pressure * 0.5f + p.tilt)
            else -> width * (0.35f + p.pressure * 1.3f)
        }
        if (points.size == 1) {
            paint.style = Paint.Style.FILL
            val dot = if (tool == Tool.TEACHER) width * PenTune.body else widthAt(points[0])
            if (tool == Tool.TEACHER) tipWidth = dot
            canvas.drawCircle(points[0].x, points[0].y, dot / 2, paint)
            return
        }
        if (tool == Tool.CALLIGRAPHY || tool == Tool.RUQAA || tool == Tool.THULUTH) {
            // naskh is the classic nib; ruqaa is thin and steep; thuluth is broad and flat
            val (degrees, scale) = when (tool) { Tool.RUQAA -> -30.0 to 0.55f; Tool.THULUTH -> -60.0 to 1.6f; else -> -45.0 to 1f }
            val angle = Math.toRadians(degrees)
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                val h = width * scale * (0.8f + b.pressure)
                val dx = (cos(angle) * h).toFloat()
                val dy = (sin(angle) * h).toFloat()
                val quad = Path().apply {
                    moveTo(a.x - dx, a.y - dy); lineTo(a.x + dx, a.y + dy)
                    lineTo(b.x + dx, b.y + dy); lineTo(b.x - dx, b.y - dy); close()
                }
                paint.style = Paint.Style.FILL_AND_STROKE
                paint.strokeWidth = width * 0.3f
                canvas.drawPath(quad, paint)
            }
            return
        }
        paint.style = Paint.Style.STROKE
        if (tool == Tool.TEACHER) {
            // steadied the same way while writing and after, so the line does not jump when the pen lifts
            val steady = Curve.faithful(points, 3, 40f)
            teacher(canvas, width, Curve.smooth(steady, fine, longest = 40f))
            return
        }
        if (tool == Tool.INK) {
            fountain(canvas, width, Curve.smooth(points, fine))
            return
        }
        if (tool == Tool.BALLPOINT) {
            // one path of constant width: no joints and no pressure, like a real ballpoint. Hand shake
            // is taken out the same way while writing and after, so the line stays clean and never jumps
            val steady = Curve.faithful(points, 3, 24f)
            val smooth = Curve.smooth(steady, fine, longest = 24f)
            val path = Path().apply {
                moveTo(smooth[0].x, smooth[0].y)
                for (i in 1 until smooth.size) lineTo(smooth[i].x, smooth[i].y)
            }
            paint.strokeWidth = width
            canvas.drawPath(path, paint)
            return
        }
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            paint.strokeWidth = (widthAt(a) + widthAt(b)) / 2
            canvas.drawLine(a.x, a.y, b.x, b.y, paint)
        }
    }
}

object Pdf {
    fun images(library: Library, notebook: String): (String) -> Bitmap? {
        val cache = HashMap<String, Bitmap?>()
        return { name -> cache.getOrPut(name) { BitmapFactory.decodeFile(File(library.dir(notebook), name).path) } }
    }

    private class Doc(file: File) {
        val fd: ParcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer: PdfRenderer = try { PdfRenderer(fd) } catch (e: Exception) { fd.close(); throw e }
        var closed = false
        fun close() { closed = true; runCatching { renderer.close() }; runCatching { fd.close() } }
    }

    private class Answer<T>(val value: T)

    // Reading a big PDF's structure for every page is what made flipping slow, so the last few
    // documents stay open. A renderer holds one page at a time, hence the lock on each.
    private val docs = object : LinkedHashMap<String, Doc>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Doc>): Boolean {
            if (size <= 3) return false
            val old = eldest.value
            synchronized(old) { old.close() }
            return true
        }
    }

    private fun <T> use(file: File, block: (PdfRenderer) -> T): T {
        while (true) {
            val doc = synchronized(docs) { docs.getOrPut(file.path) { Doc(file) } }
            // a document closed by the cache between the two steps is simply opened again
            val answer = synchronized(doc) { if (doc.closed) null else Answer(block(doc.renderer)) }
            if (answer != null) return answer.value
        }
    }

    private fun <T> open(file: File, block: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use(block)
        }

    fun pages(file: File): List<PageInfo> = open(file) { pdf ->
        List(pdf.pageCount) { i ->
            pdf.openPage(i).use { PageInfo(i + 1L, Paper.WHITE, i, it.height.toFloat() / it.width) }
        }
    }

    fun background(library: Library, notebook: String, info: PageInfo, width: Int = 2200): Bitmap? {
        if (info.pdfPage < 0) return null
        return use(library.pdfFile(notebook)) { pdf ->
            pdf.openPage(info.pdfPage).use { page ->
                val bitmap = Bitmap.createBitmap(width, (width * info.aspect).toInt(), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                bitmap
            }
        }
    }

    /** The visible rectangle of a PDF page; [scale] and offsets map page units to screen pixels. */
    fun region(
        library: Library, notebook: String, info: PageInfo, width: Int, height: Int,
        scale: Float, offX: Float, offY: Float,
    ): Bitmap = use(library.pdfFile(notebook)) { pdf ->
        pdf.openPage(info.pdfPage).use { page ->
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val k = PAGE_W * scale / page.width
            val matrix = Matrix().apply { setScale(k, k); postTranslate(offX, offY) }
            val visible = Rect(
                offX.toInt().coerceAtLeast(0), offY.toInt().coerceAtLeast(0),
                (offX + PAGE_W * scale).toInt().coerceAtMost(width),
                (offY + PAGE_W * info.aspect * scale).toInt().coerceAtMost(height),
            )
            // white paper only where the page is
            Canvas(bitmap).drawRect(visible, Paint().apply { color = Color.WHITE })
            page.render(bitmap, visible, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    }

    /** Writing stays vector; imported PDF pages are embedded as images. */
    fun export(library: Library, notebook: Notebook, out: OutputStream, watermark: String = "") {
        val document = PdfDocument()
        try {
            val renderer = Renderer().apply { images = images(library, notebook.id); layeredHighlighter = false }
            notebook.pages.forEachIndexed { i, info ->
                val strokes = Journal(library.journalFile(notebook.id, info.id)).load().strokes()
                val frame = frameOf(info, strokes)
                val w = 595
                val k = w / frame.width()
                val size = PdfDocument.PageInfo.Builder(w, (frame.height() * k).toInt().coerceIn(1, 14000), i + 1).create()
                val page = document.startPage(size)
                page.canvas.scale(k, k)
                page.canvas.translate(-frame.left, -frame.top)
                renderer.view = frame
                // the student's summary shows the answers, so it leaves the covers out
                renderer.page(page.canvas, info, background(library, notebook.id, info, 1200), strokes,
                    covers = watermark.isEmpty())
                if (watermark.isNotEmpty()) mark(page.canvas, watermark, frame)
                document.finishPage(page)
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    private fun mark(canvas: Canvas, name: String, frame: RectF) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(45, 120, 120, 120)
            textAlign = Paint.Align.CENTER
            textSize = 80f
        }
        canvas.save()
        canvas.rotate(-35f, frame.centerX(), frame.centerY())
        canvas.drawText(name, frame.centerX(), frame.centerY(), paint)
        canvas.restore()
    }

    fun exportImage(library: Library, notebook: String, info: PageInfo, out: OutputStream) {
        val strokes = Journal(library.journalFile(notebook, info.id)).load().strokes()
        val frame = frameOf(info, strokes)
        val k = minOf(2000f / frame.width(), 12000f / frame.height())
        val bitmap = Bitmap.createBitmap((frame.width() * k).toInt().coerceAtLeast(1), (frame.height() * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(k, k)
        canvas.translate(-frame.left, -frame.top)
        Renderer().apply { images = images(library, notebook); view = frame }
            .page(canvas, info, background(library, notebook, info), strokes)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
    }
}
