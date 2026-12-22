package com.qalam.app.core

import kotlin.math.hypot

object Scribble {
    /**
     * True for a FAST back-and-forth along the longer side of the drawing.
     * Speed decides: the same shape drawn at writing speed stays as ink.
     * Only the longer side is checked, so the teeth of س and ش (which go up and down
     * while moving steadily sideways) are not mistaken for scratching out.
     *
     * [durationMs] is the time the pen was moving, [dpPerUnit] the size of one page
     * unit on the screen, so that zooming does not change how fast the hand must be.
     */
    fun isScribble(
        points: List<Point>,
        durationMs: Long,
        dpPerUnit: Float = 1f,
        minSize: Float = 16f,
        level: Int = 1,
    ): Boolean {
        if (points.size < 8 || durationMs <= 0) return false
        val width = points.maxOf { it.x } - points.minOf { it.x }
        val height = points.maxOf { it.y } - points.minOf { it.y }
        val size = maxOf(width, height)
        if (size < minSize) return false
        val length = (1 until points.size).sumOf {
            hypot(points[it].x - points[it - 1].x, points[it].y - points[it - 1].y).toDouble()
        }.toFloat()
        // average speed on the screen, in dp per second (level 0 needs the fastest hand)
        val minSpeed = when (level) { 0 -> 1200f; 1 -> 800f; else -> 500f }
        val speed = length * dpPerUnit * 1000f / durationMs
        // letters like ٣ and س turn twice when written fast, so scratching out takes three turns,
        // and something as small as a letter on the screen is never a scratch
        return speed >= minSpeed && size * dpPerUnit >= 48f && turns(points).size >= 3 && length > size * 2.8f
    }

    /** Indices of the points where the pen turned back along the longer side. */
    private fun turns(points: List<Point>): List<Int> {
        val width = points.maxOf { it.x } - points.minOf { it.x }
        val height = points.maxOf { it.y } - points.minOf { it.y }
        val horizontal = width >= height
        // a turn counts only after travelling back a good part of the whole size
        val swing = maxOf(width, height) * 0.3f
        fun along(p: Point) = if (horizontal) p.x else p.y
        val out = ArrayList<Int>()
        var direction = 0
        var extreme = along(points[0])
        var at = 0
        for ((i, p) in points.withIndex()) {
            val v = along(p)
            if (direction == 0) {
                if (v - extreme > swing) { direction = 1; extreme = v; at = i }
                else if (extreme - v > swing) { direction = -1; extreme = v; at = i }
                continue
            }
            // remember the farthest point reached in the current direction
            if ((direction == 1 && v > extreme) || (direction == -1 && v < extreme)) { extreme = v; at = i }
            if ((direction == 1 && extreme - v > swing) || (direction == -1 && v - extreme > swing)) {
                out.add(at)
                direction = -direction
                extreme = v
                at = i
            }
        }
        return out
    }

    /**
     * What a scribble scratches out: highlighter removes highlighter, a pen removes writing.
     * Touching is not enough, so that neighbours survive: most of the stroke must lie inside
     * the scratched area, or at least two passes must cross it away from the turning ends.
     */
    fun covered(strokes: List<Stroke>, scribble: List<Point>, tool: Tool, radius: Float = 3f): List<Stroke> {
        if (scribble.size < 2) return emptyList()
        val highlighter = tool == Tool.HIGHLIGHTER
        val width = scribble.maxOf { it.x } - scribble.minOf { it.x }
        val height = scribble.maxOf { it.y } - scribble.minOf { it.y }
        val horizontal = width >= height
        val low = if (horizontal) scribble.minOf { it.x } else scribble.minOf { it.y }
        val long = maxOf(width, height)
        val core = (low + long * 0.12f)..(low + long * 0.88f)

        // the passes between turns, sampled so a fast movement does not jump over thin lines
        val cuts = listOf(0) + turns(scribble) + (scribble.size - 1)
        val passes = cuts.zipWithNext { from, to -> sample(scribble.subList(from, to + 1), radius) }
        val hull = hull(scribble)

        return strokes.filter { s ->
            if (s.isBox || (s.tool == Tool.HIGHLIGHTER) != highlighter) return@filter false
            var touched = false
            var crossing = 0
            for (pass in passes) {
                var inCore = false
                for (p in pass) {
                    if (!Eraser.hits(s, p.x, p.y, radius)) continue
                    touched = true
                    if ((if (horizontal) p.x else p.y) in core) { inCore = true; break }
                }
                if (inCore) crossing++
            }
            if (!touched) return@filter false
            if (crossing >= 2) return@filter true
            val body = sample(s.points, 2f)
            body.count { inside(hull, it, s.width / 2 + radius) } >= body.size * 0.6f
        }
    }

    private fun sample(points: List<Point>, step: Float): List<Point> {
        val out = ArrayList<Point>()
        out.add(points[0])
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val n = (hypot(b.x - a.x, b.y - a.y) / step).toInt() + 1
            for (k in 1..n) out.add(Point(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n))
        }
        return out
    }

    private fun cross(o: Point, a: Point, b: Point) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

    /** Convex outline of the scribble (monotone chain), counter-clockwise. */
    private fun hull(points: List<Point>): List<Point> {
        val sorted = points.sortedWith(compareBy<Point>({ it.x }, { it.y }))
        fun half(input: List<Point>): List<Point> {
            val out = ArrayList<Point>()
            for (p in input) {
                while (out.size >= 2 && cross(out[out.size - 2], out[out.size - 1], p) <= 0f) out.removeAt(out.lastIndex)
                out.add(p)
            }
            return out.dropLast(1)
        }
        return half(sorted) + half(sorted.asReversed())
    }

    /** Inside the outline, or no farther than [margin] from it. */
    private fun inside(hull: List<Point>, p: Point, margin: Float): Boolean {
        if (hull.size < 2) return false
        var inside = hull.size > 2
        var near = false
        for (i in hull.indices) {
            val a = hull[i]
            val b = hull[(i + 1) % hull.size]
            if (cross(a, b, p) < 0f) inside = false
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = dx * dx + dy * dy
            val t = if (len == 0f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / len).coerceIn(0f, 1f)
            if (hypot(p.x - a.x - t * dx, p.y - a.y - t * dy) <= margin) near = true
        }
        return inside || near
    }
}
