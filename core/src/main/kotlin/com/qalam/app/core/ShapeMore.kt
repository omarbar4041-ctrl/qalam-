package com.qalam.app.core

import kotlin.math.*

/** Arrows and stars, and joining a new shape to the ones already drawn. */
object ShapeMore {
    private fun far(a: Point, b: Point) = hypot(b.x - a.x, b.y - a.y)
    private fun length(p: List<Point>) = (1 until p.size).sumOf { far(p[it - 1], p[it]).toDouble() }.toFloat()

    /** An arrow drawn in one go: the shaft, then the two sides of the head. */
    fun arrow(raw: List<Point>): List<Point>? {
        if (raw.size < 6) return null
        val a = raw.first()
        // the tip is where the straight shaft ends: the first point farthest from the start
        val most = raw.maxOf { far(a, it) }
        val at = raw.indexOfFirst { far(a, it) >= most * 0.95f }
        if (at < 2 || at > raw.size - 3) return null
        var tipAt = at
        while (tipAt + 1 < raw.size && far(a, raw[tipAt + 1]) > far(a, raw[tipAt])) tipAt++
        val tip = raw[tipAt]
        val shaft = far(a, tip)
        if (shaft < 40f || shaft < 0.95f * length(raw.subList(0, tipAt + 1))) return null
        val head = raw.subList(tipAt, raw.size)
        if (head.any { far(tip, it) > shaft * 0.45f }) return null
        // both sides of the line must be visited, each some way back from the tip
        val ux = (tip.x - a.x) / shaft
        val uy = (tip.y - a.y) / shaft
        var left = 0f
        var right = 0f
        for (q in head) {
            val side = ux * (q.y - tip.y) - uy * (q.x - tip.x)
            left = max(left, side)
            right = max(right, -side)
        }
        if (min(left, right) < shaft * 0.06f) return null
        val angle = atan2(uy, ux)
        val size = (head.maxOf { far(tip, it) }).coerceIn(shaft * 0.12f, shaft * 0.3f)
        fun side(turn: Float) = Point(tip.x - size * cos(angle + turn), tip.y - size * sin(angle + turn))
        return listOf(Point(a.x, a.y), Point(tip.x, tip.y), side(0.5f), Point(tip.x, tip.y), side(-0.5f))
    }

    /** A five pointed star, drawn either as five crossing lines or as its ten sided outline. */
    fun star(raw: List<Point>): List<Point>? {
        if (raw.size < 12) return null
        val w = raw.maxOf { it.x } - raw.minOf { it.x }
        val h = raw.maxOf { it.y } - raw.minOf { it.y }
        val diag = hypot(w, h)
        if (diag < 40f || far(raw.first(), raw.last()) > diag * 0.2f) return null
        var cx = (raw.maxOf { it.x } + raw.minOf { it.x }) / 2
        var cy = (raw.maxOf { it.y } + raw.minOf { it.y }) / 2
        val rough = raw.map { hypot(it.x - cx, it.y - cy) }
        val reach = rough.max()
        // the farthest point of every run away from the middle is a tip of the star
        val tips = ArrayList<Point>()
        var best: Point? = null
        var bestR = 0f
        // start between two tips, so that no tip is cut in half
        val from = rough.indexOfFirst { it < reach * 0.6f }
        if (from < 0) return null
        for (n in raw.indices) {
            val i = (from + n) % raw.size
            if (rough[i] > reach * 0.7f) { if (rough[i] > bestR) { bestR = rough[i]; best = raw[i] } }
            else if (rough[i] < reach * 0.6f) { best?.let { tips.add(it) }; best = null; bestR = 0f }
        }
        best?.let { tips.add(it) }
        if (tips.size != 5) return null
        // the middle of the five tips is the middle of the star; the box around it sits lower
        cx = tips.map { it.x }.average().toFloat()
        cy = tips.map { it.y }.average().toFloat()
        val big = tips.map { hypot(it.x - cx, it.y - cy) }.average().toFloat()
        val tip = tips.minByOrNull { it.y }!!
        val top = atan2(tip.y - cy, tip.x - cx)
        val crossing = length(raw) > 3.2f * diag
        fun at(r: Float, k: Float) = Point(cx + r * cos(top + k * 2 * PI.toFloat() / 5), cy + r * sin(top + k * 2 * PI.toFloat() / 5))
        return if (crossing) listOf(0, 2, 4, 1, 3, 0).map { at(big, it.toFloat()) }
        else (0..10).map { at(if (it % 2 == 0) big else big * 0.42f, it / 2f) }
    }

    /**
     * Moves the ends and corners of a straightened shape onto the corners of shapes already on the page
     * that are within [reach], so that separate strokes make one joined figure.
     */
    fun join(shape: List<Point>, corners: List<Point>, reach: Float): List<Point> {
        // an oval has no corners to join
        if (shape.size > 11 || corners.isEmpty()) return shape
        return shape.map { q ->
            val near = corners.minByOrNull { far(q, it) }!!
            if (far(q, near) <= reach) q.copy(x = near.x, y = near.y) else q
        }
    }
}
