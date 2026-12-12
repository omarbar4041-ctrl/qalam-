package com.qalam.app.core

import kotlin.math.*

enum class Shape { AUTO, ARROW, TABLE, BRACKET, LINK, COVER }

object Shapes {
    /**
     * A nearly horizontal line becomes exactly horizontal, at the height it was mostly drawn.
     * Anything steeper than about 10 degrees, or not a line, is returned unchanged.
     */
    fun level(points: List<Point>): List<Point> {
        if (points.size < 2) return points
        val a = points.first()
        val b = points.last()
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length = kotlin.math.hypot(dx, dy)
        if (length < 20f || kotlin.math.abs(dy) > kotlin.math.abs(dx) * 0.18f) return points
        val wobble = maxOf(8f, length * 0.05f)
        if (points.any { kotlin.math.abs(dx * (it.y - a.y) - dy * (it.x - a.x)) / length > wobble }) return points
        // the middle of the chord for a straight line, the average height for a shaky hand
        val y = if (points.size == 2) (a.y + b.y) / 2 else points.map { it.y }.average().toFloat()
        return listOf(a.copy(y = y), b.copy(y = y))
    }

    private fun p(x: Float, y: Float) = Point(x, y)

    /** Turns a drag or freehand drawing into one or more polylines. */
    fun build(shape: Shape, raw: List<Point>): List<List<Point>> {
        if (raw.size < 2) return emptyList()
        val a = raw.first()
        val b = raw.last()
        return when (shape) {
            Shape.ARROW -> arrow(a, b)
            Shape.TABLE -> table(a, b)
            Shape.AUTO -> listOf(recognize(raw))
            // a bracket under a group of words
            Shape.BRACKET -> listOf(listOf(p(a.x, a.y - 14), p(a.x, a.y), p(b.x, a.y), p(b.x, a.y - 14)))
            Shape.LINK -> link(a, b)
            Shape.COVER -> listOf(listOf(p(a.x, a.y), p(b.x, b.y)))
        }
    }

    private fun arrow(a: Point, b: Point): List<List<Point>> {
        val angle = atan2(b.y - a.y, b.x - a.x)
        val size = min(24f, hypot(b.x - a.x, b.y - a.y) / 3)
        fun head(turn: Float) = p(b.x - size * cos(angle + turn), b.y - size * sin(angle + turn))
        return listOf(listOf(p(a.x, a.y), p(b.x, b.y)), listOf(head(0.5f), p(b.x, b.y), head(-0.5f)))
    }

    /** An arc joining two words, ending in an arrow head. */
    private fun link(a: Point, b: Point): List<List<Point>> {
        val rise = min(90f, abs(b.x - a.x) / 3 + 20f)
        val cx = (a.x + b.x) / 2
        val cy = min(a.y, b.y) - rise
        val arc = (0..24).map {
            val t = it / 24f
            val u = 1 - t
            p(u * u * a.x + 2 * u * t * cx + t * t * b.x, u * u * a.y + 2 * u * t * cy + t * t * b.y)
        }
        return listOf(arc) + arrow(p(cx, cy), b).drop(1)
    }

    private fun table(a: Point, b: Point, rows: Int = 3, columns: Int = 3): List<List<Point>> =
        (0..rows).map { r ->
            val y = a.y + (b.y - a.y) * r / rows
            listOf(p(a.x, y), p(b.x, y))
        } + (0..columns).map { c ->
            val x = a.x + (b.x - a.x) * c / columns
            listOf(p(x, a.y), p(x, b.y))
        }

    private fun rdp(pts: List<Point>, eps: Float): List<Point> {
        if (pts.size < 3) return pts
        val a = pts.first()
        val b = pts.last()
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        var far = 0f
        var at = -1
        for (i in 1 until pts.size - 1) {
            val d = if (len == 0f) hypot(pts[i].x - a.x, pts[i].y - a.y)
            else abs(dy * (pts[i].x - a.x) - dx * (pts[i].y - a.y)) / len
            if (d > far) { far = d; at = i }
        }
        if (at < 0 || far <= eps) return listOf(a, b)
        return rdp(pts.subList(0, at + 1), eps).dropLast(1) + rdp(pts.subList(at, pts.size), eps)
    }

    /** A closed drawing with three straight sides is a triangle; four sides, a quadrilateral. */
    private fun corners(raw: List<Point>, length: Float): List<Point>? {
        val diag = hypot(raw.maxOf { it.x } - raw.minOf { it.x }, raw.maxOf { it.y } - raw.minOf { it.y })
        if (diag <= 0f) return null
        var far = 0
        var best = 0f
        raw.forEachIndexed { i, q -> val d = hypot(q.x - raw[0].x, q.y - raw[0].y); if (d > best) { best = d; far = i } }
        if (far < 2 || far > raw.size - 3) return null
        val eps = 0.07f * diag
        val vertices = (rdp(raw.subList(0, far + 1), eps) + rdp(raw.subList(far, raw.size), eps).drop(1)).dropLast(1)
        if (vertices.size != 3 && vertices.size != 4) return null
        for (i in vertices.indices) {
            val v = vertices[i]
            val w = vertices[(i + 1) % vertices.size]
            if (hypot(w.x - v.x, w.y - v.y) < 0.15f * diag) return null
        }
        return (vertices + vertices.first()).map { p(it.x, it.y) }
    }

    /** Line, rectangle, triangle or ellipse; anything else is returned unchanged. */
    fun recognize(raw: List<Point>, lineRatio: Float = 0.95f): List<Point> {
        val a = raw.first()
        val b = raw.last()
        val length = (1 until raw.size).sumOf { hypot(raw[it].x - raw[it - 1].x, raw[it].y - raw[it - 1].y).toDouble() }.toFloat()
        val chord = hypot(b.x - a.x, b.y - a.y)
        if (chord > lineRatio * length) return listOf(p(a.x, a.y), p(b.x, b.y))
        if (chord > 0.2f * length) return raw
        val left = raw.minOf { it.x }
        val right = raw.maxOf { it.x }
        val top = raw.minOf { it.y }
        val bottom = raw.maxOf { it.y }
        val rx = (right - left) / 2
        val ry = (bottom - top) / 2
        if (rx < 5 || ry < 5) return raw
        val cx = left + rx
        val cy = top + ry
        corners(raw, length)?.let { return it }
        // mean distance of the drawing from each candidate, relative to its size
        val ellipseError = raw.map { abs(hypot((it.x - cx) / rx, (it.y - cy) / ry) - 1f) }.average()
        val boxError = raw.map {
            min(min(it.x - left, right - it.x) / rx, min(it.y - top, bottom - it.y) / ry)
        }.average()
        return when {
            boxError < ellipseError && boxError < 0.15 ->
                listOf(p(left, top), p(right, top), p(right, bottom), p(left, bottom), p(left, top))
            ellipseError < 0.15 -> (0..72).map {
                val t = (it * 5 * PI / 180).toFloat()
                p(cx + rx * cos(t), cy + ry * sin(t))
            }
            else -> raw
        }
    }
}
