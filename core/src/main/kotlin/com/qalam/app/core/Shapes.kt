package com.qalam.app.core

import kotlin.math.*

enum class Shape { AUTO, ARROW, TABLE, BRACKET, LINK, COVER, RECT, CIRCLE, TRIANGLE, AXES, CUBE, CONE, TETRA, QUADS, NUMBER_LINE }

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
            Shape.RECT -> listOf(listOf(p(a.x, a.y), p(b.x, a.y), p(b.x, b.y), p(a.x, b.y), p(a.x, a.y)))
            Shape.CIRCLE -> listOf((0..48).map {
                val t = it / 48f * 6.2831855f
                p((a.x + b.x) / 2 + abs(b.x - a.x) / 2 * cos(t), (a.y + b.y) / 2 + abs(b.y - a.y) / 2 * sin(t))
            })
            Shape.TRIANGLE -> {
                val top = p((a.x + b.x) / 2, minOf(a.y, b.y))
                val low = maxOf(a.y, b.y)
                listOf(listOf(top, p(maxOf(a.x, b.x), low), p(minOf(a.x, b.x), low), top))
            }
            Shape.AXES -> {
                val o = p(minOf(a.x, b.x), maxOf(a.y, b.y))
                arrow(o, p(maxOf(a.x, b.x), o.y)) + arrow(o, p(o.x, minOf(a.y, b.y)))
            }
            Shape.CUBE, Shape.CONE, Shape.TETRA -> solid(shape, a, b).first
            Shape.QUADS -> {
                val cx = (a.x + b.x) / 2
                val cy = (a.y + b.y) / 2
                arrow(p(minOf(a.x, b.x), cy), p(maxOf(a.x, b.x), cy)) + arrow(p(cx, maxOf(a.y, b.y)), p(cx, minOf(a.y, b.y)))
            }
            Shape.NUMBER_LINE -> {
                val l = minOf(a.x, b.x)
                val r = maxOf(a.x, b.x)
                val y = a.y
                val tick = minOf(10f, (r - l) / 30)
                arrow(p((l + r) / 2, y), p(r, y)) + arrow(p((l + r) / 2, y), p(l, y)) +
                    (1..9).map { val x = l + (r - l) * it / 10; listOf(p(x, y - tick), p(x, y + tick)) }
            }
        }
    }

    /** The lines of a solid that cannot be seen; they are drawn dashed. */
    fun hidden(shape: Shape, raw: List<Point>): List<List<Point>> =
        if (raw.size < 2 || (shape != Shape.CUBE && shape != Shape.CONE && shape != Shape.TETRA)) emptyList()
        else solid(shape, raw.first(), raw.last()).second

    /** A solid inside the dragged box: the seen lines, then the hidden ones. */
    private fun solid(shape: Shape, a: Point, b: Point): Pair<List<List<Point>>, List<List<Point>>> {
        val l = minOf(a.x, b.x)
        val r = maxOf(a.x, b.x)
        val t = minOf(a.y, b.y)
        val d = maxOf(a.y, b.y)
        val mid = (l + r) / 2
        return when (shape) {
            Shape.CONE -> {
                val rx = (r - l) / 2
                val ry = minOf(rx * 0.2f, (d - t) / 4)
                val cy = d - ry
                // half of the base: the near half runs from 0 to half a turn, the far one the rest of the way
                fun half(from: Float) = (0..24).map { val at = from + it / 24f * 3.1415927f; p(mid + rx * cos(at), cy + ry * sin(at)) }
                listOf(half(0f), listOf(p(l, cy), p(mid, t), p(r, cy))) to listOf(half(3.1415927f))
            }
            Shape.TETRA -> {
                val top = p(mid, t)
                val left = p(l, d)
                val right = p(r, d)
                val back = p(mid, d - (d - t) * 0.2f)
                listOf(listOf(top, left, right, top)) to listOf(listOf(left, back, right), listOf(back, top))
            }
            else -> {
                val dx = (r - l) * 0.2f
                val dy = (d - t) * 0.17f
                val w = r - l - dx
                val h = d - t - dy
                val one = listOf(p(l, t), p(l + w, t), p(l + w, t + h), p(l, t + h))
                val two = one.map { p(it.x + dx, it.y + dy) }
                listOf(one + one[0], listOf(two[1], two[2], two[3]), listOf(one[1], two[1]), listOf(one[2], two[2]), listOf(one[3], two[3])) to
                    listOf(listOf(two[3], two[0], two[1]), listOf(one[0], two[0]))
            }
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

    private fun dist(px: Float, py: Float, a: Point, b: Point): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = dx * dx + dy * dy
        val t = if (len == 0f) 0f else (((px - a.x) * dx + (py - a.y) * dy) / len).coerceIn(0f, 1f)
        return hypot(px - a.x - t * dx, py - a.y - t * dy)
    }

    /** How far the drawing strays from a shape's outline on average, as a part of the drawing's size. */
    private fun outlineError(raw: List<Point>, outline: List<Point>, diag: Float): Float {
        var sum = 0f
        for (q in raw) {
            var best = Float.MAX_VALUE
            for (i in 1 until outline.size) best = min(best, dist(q.x, q.y, outline[i - 1], outline[i]))
            sum += best
        }
        return sum / raw.size / diag
    }

    /** A line within about five degrees of level or upright becomes exactly level or upright. */
    private fun straight(a: Point, b: Point): List<Point> {
        val dx = b.x - a.x
        val dy = b.y - a.y
        return when {
            abs(dy) <= abs(dx) * 0.0875f -> { val y = (a.y + b.y) / 2; listOf(p(a.x, y), p(b.x, y)) }
            abs(dx) <= abs(dy) * 0.0875f -> { val x = (a.x + b.x) / 2; listOf(p(x, a.y), p(x, b.y)) }
            else -> listOf(p(a.x, a.y), p(b.x, b.y))
        }
    }

    /** A turn too slight to be a corner is not one: the point is dropped. */
    private fun withoutFlatCorners(v: List<Point>): List<Point> {
        var out = v
        var changed = true
        while (changed && out.size > 3) {
            changed = false
            for (i in out.indices) {
                val a = out[(i + out.size - 1) % out.size]
                val b = out[i]
                val c = out[(i + 1) % out.size]
                val turn = abs(atan2(b.x - a.x, b.y - a.y) - atan2(c.x - b.x, c.y - b.y)).toDouble().let { if (it > PI) 2 * PI - it else it }
                if (turn < 0.35) { out = out.filterIndexed { j, _ -> j != i }; changed = true; break }
            }
        }
        return out
    }

    /** Closed drawings read as polygons of three to six sides, at several levels of detail. */
    private fun polygons(raw: List<Point>, diag: Float): List<List<Point>> {
        var far = 0
        var best = 0f
        raw.forEachIndexed { i, q -> val d = hypot(q.x - raw[0].x, q.y - raw[0].y); if (d > best) { best = d; far = i } }
        if (far < 2 || far > raw.size - 3) return emptyList()
        val out = ArrayList<List<Point>>()
        for (k in listOf(0.04f, 0.06f, 0.08f, 0.11f)) {
            val eps = k * diag
            val all = (rdp(raw.subList(0, far + 1), eps) + rdp(raw.subList(far, raw.size), eps).drop(1)).dropLast(1)
            val v = withoutFlatCorners(all)
            if (v.size !in 3..6) continue
            if (v.indices.any { hypot(v[(it + 1) % v.size].x - v[it].x, v[(it + 1) % v.size].y - v[it].y) < 0.12f * diag }) continue
            out.add((v + v.first()).map { p(it.x, it.y) })
        }
        return out
    }

    private class Frame(val cx: Float, val cy: Float, val a: Float, val b: Float, val theta: Float)

    /** The box around the drawing when turned by [theta]: its centre and half sizes. */
    private fun frame(raw: List<Point>, theta: Float): Frame {
        val c = cos(theta); val s = sin(theta)
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE; var vlo = Float.MAX_VALUE; var vhi = -Float.MAX_VALUE
        for (q in raw) {
            val u = q.x * c + q.y * s
            val v = -q.x * s + q.y * c
            lo = min(lo, u); hi = max(hi, u); vlo = min(vlo, v); vhi = max(vhi, v)
        }
        val cu = (lo + hi) / 2
        val cv = (vlo + vhi) / 2
        return Frame(cu * c - cv * s, cu * s + cv * c, (hi - lo) / 2, (vhi - vlo) / 2, theta)
    }

    /** The smallest rectangle, at any angle, that holds the drawing. Close to level counts as level. */
    private fun rectangle(raw: List<Point>): Frame {
        fun area(t: Float) = frame(raw, t).let { it.a * it.b }
        var best = 0f
        var bestArea = Float.MAX_VALUE
        for (d in 0 until 90 step 5) { val t = (d * PI / 180).toFloat(); val a = area(t); if (a < bestArea) { bestArea = a; best = t } }
        for (d in -4..4) { val t = best + (d * PI / 180).toFloat(); val a = area(t); if (a < bestArea) { bestArea = a; best = t } }
        val degrees = best * 180 / PI
        val turn = degrees - 90 * Math.round(degrees / 90)
        if (abs(turn) <= 6) best = 0f
        var f = frame(raw, best)
        // nearly equal sides are the sides of a square
        if (abs(f.a - f.b) <= 0.12f * max(f.a, f.b)) { val m = (f.a + f.b) / 2; f = Frame(f.cx, f.cy, m, m, f.theta) }
        return f
    }

    private fun rectanglePoints(f: Frame): List<Point> {
        val c = cos(f.theta); val s = sin(f.theta)
        fun at(u: Float, v: Float) = p(f.cx + u * c - v * s, f.cy + u * s + v * c)
        return listOf(at(-f.a, -f.b), at(f.a, -f.b), at(f.a, f.b), at(-f.a, f.b), at(-f.a, -f.b))
    }

    private fun rectangleError(raw: List<Point>, f: Frame, diag: Float): Float {
        val c = cos(f.theta); val s = sin(f.theta)
        var sum = 0f
        for (q in raw) {
            val u = abs((q.x - f.cx) * c + (q.y - f.cy) * s)
            val v = abs(-(q.x - f.cx) * s + (q.y - f.cy) * c)
            sum += if (u <= f.a && v <= f.b) min(f.a - u, f.b - v) else hypot(max(u - f.a, 0f), max(v - f.b, 0f))
        }
        return sum / raw.size / diag
    }

    /** The oval along the drawing's own long axis; a circle when the two halves are nearly equal. */
    private fun oval(raw: List<Point>): Frame {
        val mx = raw.map { it.x }.average().toFloat()
        val my = raw.map { it.y }.average().toFloat()
        var sxx = 0f; var syy = 0f; var sxy = 0f
        for (q in raw) { sxx += (q.x - mx) * (q.x - mx); syy += (q.y - my) * (q.y - my); sxy += (q.x - mx) * (q.y - my) }
        var theta = 0.5f * atan2(2 * sxy, sxx - syy)
        val degrees = theta * 180 / PI
        if (abs(degrees) <= 8 || abs(abs(degrees) - 90) <= 8) theta = 0f
        var f = frame(raw, theta)
        if (abs(f.a - f.b) <= 0.12f * max(f.a, f.b)) { val m = (f.a + f.b) / 2; f = Frame(f.cx, f.cy, m, m, 0f) }
        return f
    }

    private fun ovalError(raw: List<Point>, f: Frame, diag: Float): Float {
        val c = cos(f.theta); val s = sin(f.theta)
        val size = (f.a + f.b) / 2
        var sum = 0f
        for (q in raw) {
            val u = (q.x - f.cx) * c + (q.y - f.cy) * s
            val v = -(q.x - f.cx) * s + (q.y - f.cy) * c
            sum += abs(hypot(u / f.a, v / f.b) - 1f) * size
        }
        return sum / raw.size / diag
    }

    private fun ovalPoints(f: Frame): List<Point> {
        val c = cos(f.theta); val s = sin(f.theta)
        return (0..72).map {
            val t = (it * 5 * PI / 180).toFloat()
            val u = f.a * cos(t)
            val v = f.b * sin(t)
            p(f.cx + u * c - v * s, f.cy + u * s + v * c)
        }
    }

    /**
     * An open drawing made of two to four straight strokes (a tick, a V, an L, a zigzag) is redrawn with
     * straight sides. Anything with curves is left alone.
     */
    private fun openShape(raw: List<Point>, diag: Float): List<Point>? {
        val v = rdp(raw, 0.06f * diag)
        if (v.size !in 3..5) return null
        for (i in 1 until v.size) if (hypot(v[i].x - v[i - 1].x, v[i].y - v[i - 1].y) < 0.18f * diag) return null
        // each stroke must really be straight: a curve cut into pieces is still a curve
        val at = v.map { q -> raw.indexOfFirst { it === q } }
        if (at.any { it < 0 }) return null
        for (i in 1 until v.size) {
            val part = raw.subList(at[i - 1], at[i] + 1)
            val len = hypot(v[i].x - v[i - 1].x, v[i].y - v[i - 1].y)
            if (part.size >= 3 && part.map { dist(it.x, it.y, v[i - 1], v[i]) }.average() > 0.022f * len) return null
        }
        return v.map { p(it.x, it.y) }
    }

    /**
     * Line, rectangle or square at any angle, triangle, polygon of up to six sides, ellipse or circle.
     * With [open], a drawing of a few straight strokes (a tick, an L) is straightened too.
     * Anything else is returned unchanged.
     */
    fun recognize(raw: List<Point>, lineRatio: Float = 0.95f, open: Boolean = false, tolerance: Float = 0.05f): List<Point> {
        if (raw.size < 2) return raw
        ShapeMore.star(raw)?.let { return it }
        if (open) ShapeMore.arrow(raw)?.let { return it }
        val a = raw.first()
        val b = raw.last()
        val length = (1 until raw.size).sumOf { hypot(raw[it].x - raw[it - 1].x, raw[it].y - raw[it - 1].y).toDouble() }.toFloat()
        val chord = hypot(b.x - a.x, b.y - a.y)
        if (chord > lineRatio * length) return straight(a, b)
        val width = raw.maxOf { it.x } - raw.minOf { it.x }
        val height = raw.maxOf { it.y } - raw.minOf { it.y }
        val diag = hypot(width, height)
        if (diag <= 0f) return raw
        if (chord > 0.2f * length) return if (open) openShape(raw, diag) ?: raw else raw
        if (width < 10f || height < 10f) return raw
        val candidates = ArrayList<Pair<Float, List<Point>>>()
        val box = rectangle(raw)
        // a drawn rectangle is meant to be a rectangle, so it is favoured over a free four-sided shape
        candidates.add(rectangleError(raw, box, diag) * 0.6f to rectanglePoints(box))
        val round = oval(raw)
        candidates.add(ovalError(raw, round, diag) to ovalPoints(round))
        for (poly in polygons(raw, diag)) {
            val sides = poly.size - 1
            candidates.add(outlineError(raw, poly, diag) + 0.015f * max(sides - 4, 0) to poly)
        }
        var best = candidates.minByOrNull { it.first } ?: return raw
        // four sides that fit a straight, right-angled rectangle well are that rectangle, not a loose quadrilateral
        if (best.second.size == 5 && best.second !== candidates[0].second && rectangleError(raw, box, diag) < 0.035f) best = candidates[0]
        return if (best.first < tolerance) best.second else raw
    }
}
