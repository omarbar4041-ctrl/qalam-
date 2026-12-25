package com.qalam.app.core

import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object Eraser {
    private fun distance(px: Float, py: Float, a: Point, b: Point): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = dx * dx + dy * dy
        val t = if (len == 0f) 0f else (((px - a.x) * dx + (py - a.y) * dy) / len).coerceIn(0f, 1f)
        return hypot(px - a.x - t * dx, py - a.y - t * dy)
    }

    /** Half of the thickness a stroke is painted with; a highlighter is painted five times its width. */
    private fun half(s: Stroke) = if (s.tool == Tool.HIGHLIGHTER) s.width * 2.5f else s.width / 2

    fun hits(s: Stroke, x: Float, y: Float, radius: Float): Boolean {
        if (s.isBox) return s.boxContains(x, y, radius)
        val r = radius + half(s)
        val box = s.bounds
        if (x < box.left - r || x > box.right + r || y < box.top - r || y > box.bottom + r) return false
        val p = s.points
        if (p.size == 1) return distance(x, y, p[0], p[0]) <= r
        for (i in 1 until p.size) {
            val a = p[i - 1]
            val b = p[i]
            // cheap bounding-box rejection first
            if (x < min(a.x, b.x) - r || x > max(a.x, b.x) + r || y < min(a.y, b.y) - r || y > max(a.y, b.y) + r) continue
            if (distance(x, y, a, b) <= r) return true
        }
        return false
    }

    /** Removes only the part under the eraser. Returns the surviving pieces as point lists. */
    fun split(s: Stroke, x: Float, y: Float, radius: Float): List<List<Point>> {
        if (s.isBox) return emptyList() // boxes are erased whole
        // a wide highlighter's round end reaches far past its last point, so more of it is taken away
        // for the eraser's circle to come out clean
        val cut = if (s.tool == Tool.HIGHLIGHTER) radius + half(s) else radius
        val step = max(cut / 4, 0.1f)
        val dense = ArrayList<Point>()
        dense.add(s.points.first())
        for (i in 1 until s.points.size) {
            val a = s.points[i - 1]
            val b = s.points[i]
            // only add detail to segments that pass under the eraser
            if (distance(x, y, a, b) <= cut) {
                val n = ceil(hypot(b.x - a.x, b.y - a.y) / step).toInt()
                for (k in 1 until n) {
                    val t = k.toFloat() / n
                    dense.add(
                        Point(
                            a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t,
                            a.pressure + (b.pressure - a.pressure) * t, a.tilt + (b.tilt - a.tilt) * t,
                        )
                    )
                }
            }
            dense.add(b)
        }
        val pieces = ArrayList<List<Point>>()
        var run = ArrayList<Point>()
        for (p in dense) {
            if (hypot(p.x - x, p.y - y) <= cut) {
                if (run.size > 1) pieces.add(run)
                run = ArrayList()
            } else run.add(p)
        }
        // a single leftover sample is kept only if the stroke was a dot to begin with
        if (run.size > 1 || (run.size == 1 && s.points.size == 1)) pieces.add(run)
        return pieces
    }
}

/** Accumulates a whole eraser drag so that one undo restores it. */
enum class EraseFilter { ALL, HIGHLIGHTER, PEN }

/** Pasted pictures and cut-out patches are never erased by rubbing; they are removed with the selection tool or undo. */
fun EraseFilter.allows(s: Stroke) = s.tool != Tool.IMAGE && s.tool != Tool.PATCH && when (this) {
    EraseFilter.ALL -> true
    EraseFilter.HIGHLIGHTER -> s.tool == Tool.HIGHLIGHTER
    EraseFilter.PEN -> s.tool != Tool.HIGHLIGHTER
}

class EraseSession(
    private val page: Page,
    private val partial: Boolean,
    private val highlighterOnly: Boolean,
    private val filter: EraseFilter = if (highlighterOnly) EraseFilter.HIGHLIGHTER else EraseFilter.ALL,
) {
    private val removed = LinkedHashMap<Long, Stroke>()
    private val added = LinkedHashMap<Long, Stroke>()
    private val live = LinkedHashMap<Long, Stroke>().apply { page.strokes().forEach { put(it.id, it) } }

    private var dirty: Box? = null

    /** The area that changed since the last call, so only that part needs drawing again. */
    fun takeDirty(): Box? = dirty.also { dirty = null }

    /** Returns true if something changed. */
    fun erase(x: Float, y: Float, radius: Float): Boolean {
        val hit = live.values.filter {
            filter.allows(it) && Eraser.hits(it, x, y, radius)
        }
        var changed = false
        for (s in hit) {
            val pieces = if (partial) Eraser.split(s, x, y, radius) else emptyList()
            if (pieces.size == 1 && pieces[0] == s.points) continue
            changed = true
            dirty = dirty?.union(s.reach) ?: s.reach
            live.remove(s.id)
            if (added.remove(s.id) == null) removed[s.id] = s
            for (points in pieces) {
                val piece = s.copy(id = page.newId(), points = points)
                added[piece.id] = piece
                live[piece.id] = piece
            }
        }
        return changed
    }

    fun visible(): List<Stroke> = live.values.sortedWith(compareBy<Stroke>({ it.order }, { it.id }))

    /** The strokes that paint inside [area], in drawing order. */
    fun visible(area: Box): List<Stroke> =
        live.values.filter { it.reach.intersects(area) }.sortedWith(compareBy<Stroke>({ it.order }, { it.id }))

    fun result() = Change(removed.values.toList(), added.values.toList())
}

/** The "A" button's drag: writing changes as it is touched, and the whole drag is one step to undo. */
class StyleSession(private val page: Page, private val color: Int, private val width: Float) {
    private val before = LinkedHashMap<Long, Stroke>()
    private val after = LinkedHashMap<Long, Stroke>()
    private val live = LinkedHashMap<Long, Stroke>().apply { page.strokes().forEach { put(it.id, it) } }
    private var dirty: Box? = null

    fun takeDirty(): Box? = dirty.also { dirty = null }

    /** Returns true if something changed. */
    fun touch(from: Point, to: Point, radius: Float): Boolean {
        val hit = Selection.touched(live.values.toList(), listOf(from, to), radius).filter { it.color != color || it.width != width }
        for (s in hit) {
            val styled = s.copy(color = color, width = width)
            before.getOrPut(s.id) { s }
            after[s.id] = styled
            live[s.id] = styled
            val both = s.reach.union(styled.reach)
            dirty = dirty?.union(both) ?: both
        }
        return hit.isNotEmpty()
    }

    fun visible(): List<Stroke> = live.values.sortedWith(compareBy<Stroke>({ it.order }, { it.id }))

    fun visible(area: Box): List<Stroke> =
        live.values.filter { it.reach.intersects(area) }.sortedWith(compareBy<Stroke>({ it.order }, { it.id }))

    fun result() = Change(before.values.toList(), after.values.toList())
}
