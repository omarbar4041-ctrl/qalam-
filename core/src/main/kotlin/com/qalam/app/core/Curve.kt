package com.qalam.app.core

import kotlin.math.ceil
import kotlin.math.hypot

object Curve {
    /** The pen turns by more than about 60 degrees at [p]. */
    private fun sharp(a: Point, p: Point, b: Point): Boolean {
        val ux = p.x - a.x
        val uy = p.y - a.y
        val vx = b.x - p.x
        val vy = b.y - p.y
        val lengths = hypot(ux, uy) * hypot(vx, vy)
        return lengths > 0f && (ux * vx + uy * vy) / lengths < 0.5f
    }

    /** Averages out hand shake; long shape edges and both ends stay where they are. */
    fun steady(points: List<Point>, longest: Float = 14f): List<Point> {
        if (points.size < 3) return points
        return points.mapIndexed { i, p ->
            val a = points.getOrNull(i - 1)
            val b = points.getOrNull(i + 1)
            if (a == null || b == null || hypot(p.x - a.x, p.y - a.y) > longest || hypot(p.x - b.x, p.y - b.y) > longest) p
            // the tip of a tooth (س, ٣, a tick) is meant to be sharp
            else if (sharp(a, p, b)) p
            else p.copy(x = (a.x + 2 * p.x + b.x) / 4, y = (a.y + 2 * p.y + b.y) / 4)
        }
    }

    /**
     * [steady] repeated, but no point may end up farther from where the pen really was than a share of
     * the mark's own size, so a small ع, همزة or tick keeps its shape while long lines are still cleaned.
     */
    fun faithful(points: List<Point>, passes: Int, longest: Float): List<Point> {
        if (points.size < 3) return points
        val size = hypot(points.maxOf { it.x } - points.minOf { it.x }, points.maxOf { it.y } - points.minOf { it.y })
        val limit = minOf(1.2f, size * 0.01f)
        var out = points
        repeat(passes) { out = steady(out, longest) }
        return out.mapIndexed { i, p ->
            val raw = points[i]
            val away = hypot(p.x - raw.x, p.y - raw.y)
            if (away <= limit) p else p.copy(x = raw.x + (p.x - raw.x) * limit / away, y = raw.y + (p.y - raw.y) * limit / away)
        }
    }

    /**
     * Catmull-Rom curve through the samples, so handwriting has no visible corners.
     * Long segments (shapes, tables) stay perfectly straight.
     */
    fun smooth(points: List<Point>, step: Float = 1.5f, longest: Float = 14f): List<Point> {
        if (points.size < 3) return points
        fun short(a: Point, b: Point) = hypot(b.x - a.x, b.y - a.y) <= longest
        val out = ArrayList<Point>(points.size * 3)
        out.add(points[0])
        for (i in 0 until points.size - 1) {
            val b = points[i]
            val c = points[i + 1]
            val length = hypot(c.x - b.x, c.y - b.y)
            if (short(b, c) && length > step) {
                // a long neighbour is a straight edge: do not let it bend this segment
                val a = points.getOrNull(i - 1)?.takeIf { short(it, b) } ?: b
                val d = points.getOrNull(i + 2)?.takeIf { short(c, it) } ?: c
                val n = ceil(length / step).toInt()
                for (k in 1 until n) {
                    val t = k.toFloat() / n
                    fun at(p0: Float, p1: Float, p2: Float, p3: Float) = 0.5f * (
                        2 * p1 + (p2 - p0) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t +
                            (3 * p1 - p0 - 3 * p2 + p3) * t * t * t
                        )
                    out.add(Point(at(a.x, b.x, c.x, d.x), at(a.y, b.y, c.y, d.y),
                        b.pressure + (c.pressure - b.pressure) * t, b.tilt + (c.tilt - b.tilt) * t))
                }
            }
            out.add(c)
        }
        return out
    }
}
