package com.qalam.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.qalam.app.core.*
import kotlin.math.PI
import kotlin.math.hypot

/** What the circle has chosen; the sheet reads it at every touch. */
class FloatPen {
    var tool = Tool.TEACHER
    var color = 0
    var width = 2f
    var smoothing = 0.3f
    var style = LINE_SOLID
    var erasing = false
    var partial = false
    var eraseArea = false
    var filter = EraseFilter.ALL
    var eraserSize = 14f
    var scribble = true
    var scribbleLevel = 1
    var shaping = false
    var shape = Shape.RECT
    var restyling = false
    var styleColor = 0
    var styleWidth = 4f
}

/**
 * The writing over other apps, made of the same parts as a page in قلم: the same pens drawn by the
 * same renderer, the same eraser, scratching out, shapes and undo. Widths are in page units, a page
 * being as wide as the screen, so a pen looks exactly as it does inside the app.
 */
@SuppressLint("ViewConstructor")
class FloatInk(context: Context, private val pen: FloatPen) : View(context) {
    /** The writing of one screen of the phone, and how far that screen has scrolled. */
    private class Screen { val page = Page(); var x = 0f; var y = 0f }
    private val screens = HashMap<String, Screen>()
    private var screen = Screen()
    private val page get() = screen.page

    /** Another screen is shown: its own writing comes back, and the rest is put away. */
    fun show(key: String) {
        if (penId != -1) return
        val next = screens.getOrPut(key) { if (screens.isEmpty()) screen else Screen() }
        if (next !== screen) { screen = next; redraw() }
    }

    /** The screen underneath scrolled by this many pixels: the writing goes with it. */
    fun scrolled(dx: Int, dy: Int) {
        if (penId != -1) return
        screen.x += dx / k
        screen.y += dy / k
        redraw()
    }

    /** Two fingers moved on the sheet: their two paths on the screen, and how long it took. */
    var passGesture: (List<PointF>, List<PointF>, Long) -> Unit = { _, _, _ -> }
    private val one = ArrayList<PointF>()
    private val two = ArrayList<PointF>()
    private var firstId = -1
    private var secondId = -1
    private var secondAt = 0L

    private fun follow(e: MotionEvent) {
        val at = IntArray(2)
        getLocationOnScreen(at)
        fun put(id: Int, into: ArrayList<PointF>) {
            val i = e.findPointerIndex(id)
            if (i >= 0) into.add(PointF(e.getX(i) + at[0], e.getY(i) + at[1]))
        }
        put(firstId, one)
        put(secondId, two)
    }

    private fun moved(path: List<PointF>) =
        path.size > 1 && hypot(path.last().x - path[0].x, path.last().y - path[0].y) > 24 * dp
    private val renderer = Renderer()
    private val dp = resources.displayMetrics.density
    private val k = minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) / PAGE_W
    private var cache: Bitmap? = null
    private var dirty = true

    private val points = ArrayList<Point>()
    private var smoother = Smoother(0f)
    private var lastRaw: Point? = null
    private var rawBefore: Point? = null
    private var erase: EraseSession? = null
    private var restyle: StyleSession? = null
    private var penId = -1
    private var holdAnchor: Point? = null
    private var holdAt = 0L
    private var moveStart = 0L
    private var lastTime = 0L
    private var mostFingers = 0
    private var downAt = 0L

    /** True where the circle is, in this view's coordinates: nothing is written there. */
    var blocked: (Float, Float) -> Boolean = { _, _ -> false }
    private var wroteAt = -10_000L

    /** A line is being written, or was a moment ago. */
    val writing get() = penId != -1 || android.os.SystemClock.uptimeMillis() - wroteAt < 500

    fun undo() { if (penId == -1 && page.undo()) redraw() }
    fun redo() { if (penId == -1 && page.redo()) redraw() }
    fun clear() { if (penId == -1) { page.commit(Change(page.strokes(), emptyList())); redraw() } }

    /** Typed words, in the middle of the screen, in the font of the pen in hand. */
    fun type(words: String) {
        if (words.isBlank()) return
        val size = TextFonts.sizeFor(pen.width)
        val marked = TextFonts.mark(pen.tool, words.trim())
        val w = TextFonts.measure(marked, size) + 20f
        val h = words.trim().split('\n').size * size * 1.4f
        val x = width / k / 2 + screen.x
        val y = height / k / 2 + screen.y
        val id = page.newId()
        page.commit(Change(emptyList(), listOf(Stroke(id, id, Tool.TEXT, pen.color or 0xFF000000.toInt(), size,
            listOf(Point(x - w / 2, y - h / 2), Point(x + w / 2, y + h / 2)), marked))))
        redraw()
    }

    private fun redraw() { dirty = true; invalidate() }

    private fun point(e: MotionEvent, i: Int, h: Int = -1): Point {
        val x = if (h < 0) e.getX(i) else e.getHistoricalX(i, h)
        val y = if (h < 0) e.getY(i) else e.getHistoricalY(i, h)
        val pressure = if (h < 0) e.getPressure(i) else e.getHistoricalPressure(i, h)
        val stylus = e.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS
        return Point(x / k + screen.x, y / k + screen.y, if (stylus) pressure.coerceIn(0f, 1f) else 0.5f,
            (e.getAxisValue(MotionEvent.AXIS_TILT, i) / (PI.toFloat() / 2)).coerceIn(0f, 1f))
    }

    private fun start(e: MotionEvent, i: Int) {
        val rubs = pen.erasing || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER
        if (!rubs && blocked(e.getX(i), e.getY(i))) return
        penId = e.getPointerId(i)
        requestUnbufferedDispatch(e)
        points.clear()
        lastRaw = null
        rawBefore = null
        holdAnchor = null
        moveStart = 0L
        val rubbing = pen.erasing || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER
        erase = if (rubbing && !pen.eraseArea) EraseSession(page, pen.partial, false, pen.filter) else null
        restyle = if (!rubbing && pen.restyling) StyleSession(page, pen.styleColor, pen.styleWidth) else null
        smoother = Smoother(pen.smoothing)
        add(point(e, i), e.eventTime)
    }

    private fun add(p: Point, time: Long) {
        val from = lastRaw ?: p
        val rub = erase
        val change = restyle
        if (rub != null) {
            val radius = pen.eraserSize * dp / k
            val steps = (hypot(p.x - from.x, p.y - from.y) / radius).toInt() + 1
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                if (rub.erase(from.x + (p.x - from.x) * t, from.y + (p.y - from.y) * t, radius)) dirty = true
            }
        } else if (change != null) {
            if (change.touch(from, p, 10f * dp / k)) dirty = true
        } else {
            // where the pen turns back, the tip it reached is kept, so small strokes are not smoothed away
            val tip = lastRaw
            val before = rawBefore
            if (tip != null && before != null &&
                (tip.x - before.x) * (p.x - tip.x) + (tip.y - before.y) * (p.y - tip.y) < 0f &&
                hypot(tip.x - before.x, tip.y - before.y) * k > 1.5f && hypot(p.x - tip.x, p.y - tip.y) * k > 1.5f
            ) points.add(tip)
            rawBefore = lastRaw
            points.add(if (pen.shaping || pen.erasing) p else smoother.add(p))
            val anchor = holdAnchor
            if (anchor == null || hypot(p.x - anchor.x, p.y - anchor.y) * k > 8f) {
                if (anchor != null && moveStart == 0L) moveStart = lastTime
                holdAnchor = p
                holdAt = time
            }
        }
        lastRaw = p
        lastTime = time
    }

    private fun made(line: List<Point>, tool: Tool, style: Int): Stroke {
        val id = page.newId()
        return Stroke(id, id, tool, pen.color, pen.width, line, style = if (tool == Tool.HIGHLIGHTER) 0 else style)
    }

    private fun finish(cancelled: Boolean) {
        if (penId == -1) return
        val rub = erase
        val change = restyle
        if (!cancelled) {
            lastRaw?.let { if (points.isNotEmpty() && it != points.last()) points.add(it) }
            val result = when {
                rub != null -> rub.result()
                change != null -> change.result()
                points.isEmpty() -> null
                pen.erasing -> Change(Selection.lasso(page.strokes().filter { pen.filter.allows(it) }, points), emptyList())
                pen.shaping -> {
                    val hidden = Shapes.hidden(pen.shape, points)
                    val lines = Shapes.build(pen.shape, points)
                    Change(emptyList(), lines.map { made(it, Tool.BALLPOINT, pen.style) } + hidden.map { made(it, Tool.BALLPOINT, LINE_DASHED) })
                }
                else -> {
                    val scratched = if (pen.scribble && moveStart > 0L && pen.tool != Tool.HIGHLIGHTER && Scribble.isScribble(
                            points, durationMs = holdAt - moveStart, dpPerUnit = k / dp, minSize = 16f, level = pen.scribbleLevel,
                        )) Scribble.covered(page.strokes(), points, pen.tool) else emptyList()
                    if (scratched.isNotEmpty()) Change(scratched, emptyList())
                    else Change(emptyList(), listOf(made(points.toList(), pen.tool, pen.style)))
                }
            }
            if (result != null) page.commit(result)
        }
        penId = -1
        wroteAt = android.os.SystemClock.uptimeMillis()
        erase = null
        restyle = null
        points.clear()
        redraw()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        val stylus = e.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS || e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mostFingers = 1; downAt = e.eventTime
                firstId = e.getPointerId(i); secondId = -1; one.clear(); two.clear()
                follow(e)
                start(e, i)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                mostFingers = maxOf(mostFingers, e.pointerCount)
                // the pen wins over a resting hand; a second finger right at the start is a tap gesture
                if (stylus) { finish(cancelled = true); mostFingers = 0; secondId = -1; start(e, i) }
                else if (e.eventTime - downAt < 300) {
                    finish(cancelled = true)
                    if (secondId == -1 && e.pointerCount == 2) {
                        secondId = e.getPointerId(i); secondAt = e.eventTime
                        one.clear(); two.clear()
                        follow(e)
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (secondId != -1 && e.findPointerIndex(firstId) >= 0 && e.findPointerIndex(secondId) >= 0) follow(e)
                val at = if (penId == -1) -1 else e.findPointerIndex(penId)
                if (at >= 0) {
                    // only a touch that starts at the circle is shut out: a line under way is never cut
                    for (h in 0 until e.historySize) add(point(e, at, h), e.getHistoricalEventTime(h))
                    add(point(e, at), e.eventTime)
                    invalidate()
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(i) == penId) finish(e.flags and MotionEvent.FLAG_CANCELED != 0)
            MotionEvent.ACTION_UP -> {
                if (penId != -1) finish(cancelled = false)
                else if (mostFingers == 2 && secondId != -1 && (moved(one) || moved(two))) {
                    if (two.isNotEmpty()) passGesture(one.toList(), two.toList(), e.eventTime - secondAt)
                } else if (e.eventTime - downAt < 300) { if (mostFingers == 2) undo() else if (mostFingers == 3) redo() }
                secondId = -1
            }
            MotionEvent.ACTION_CANCEL -> { secondId = -1; finish(cancelled = true) }
        }
        return true
    }

    private val info = PageInfo(1, Paper.WHITE, aspect = 0f)

    private fun paint(canvas: Canvas, strokes: List<Stroke>) {
        canvas.scale(k, k)
        canvas.translate(-screen.x, -screen.y)
        renderer.view = RectF(screen.x, screen.y, screen.x + width / k, screen.y + height / k)
        renderer.page(canvas, info, null, strokes, sheet = false)
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        var picture = cache
        if (picture == null || picture.width != width || picture.height != height) {
            picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            cache = picture
            dirty = true
        }
        if (dirty) {
            picture.eraseColor(0)
            paint(Canvas(picture), erase?.visible() ?: restyle?.visible() ?: page.strokes())
            dirty = false
        }
        canvas.drawBitmap(picture, 0f, 0f, null)
        if (penId != -1 && erase == null && restyle == null && points.isNotEmpty()) {
            canvas.save()
            canvas.scale(k, k)
            canvas.translate(-screen.x, -screen.y)
            renderer.live = true
            when {
                pen.erasing -> renderer.stroke(canvas, Tool.BALLPOINT, android.graphics.Color.RED, 2f, points)
                pen.shaping -> Shapes.build(pen.shape, points).forEach { renderer.stroke(canvas, Tool.BALLPOINT, pen.color, pen.width, it) }
                else -> renderer.stroke(canvas, pen.tool, pen.color, pen.width, points, if (pen.tool == Tool.HIGHLIGHTER) 0 else pen.style)
            }
            renderer.live = false
            canvas.restore()
        }
    }
}
