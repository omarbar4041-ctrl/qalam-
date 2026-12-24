package com.qalam.app.core

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
    fun intersects(o: Box) = left <= o.right && right >= o.left && top <= o.bottom && bottom >= o.top
    fun union(o: Box) = Box(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))
}

object Selection {
    fun inside(x: Float, y: Float, polygon: List<Point>): Boolean {
        var result = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[j]
            if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) result = !result
            j = i
        }
        return result
    }

    /** A stroke is selected when at least half of its points are inside the lasso. */
    fun lasso(strokes: List<Stroke>, polygon: List<Point>): List<Stroke> =
        if (polygon.size < 3) emptyList()
        else strokes.filter { s -> s.tool != Tool.PATCH && !s.isFill && s.points.count { inside(it.x, it.y, polygon) } * 2 >= s.points.size }

    fun bounds(strokes: List<Stroke>): Box? {
        val p = strokes.flatMap { it.points }
        if (p.isEmpty()) return null
        return Box(p.minOf { it.x }, p.minOf { it.y }, p.maxOf { it.x }, p.maxOf { it.y })
    }

    private fun replace(page: Page, old: List<Stroke>, edit: (Stroke) -> Stroke) =
        Change(old, old.map { edit(it).copy(id = page.newId()) })

    fun move(page: Page, strokes: List<Stroke>, dx: Float, dy: Float) =
        replace(page, strokes) { s -> s.copy(points = s.points.map { it.copy(x = it.x + dx, y = it.y + dy) }) }

    fun scale(page: Page, strokes: List<Stroke>, factor: Float): Change {
        val box = bounds(strokes) ?: return Change(emptyList(), emptyList())
        return replace(page, strokes) { s ->
            s.copy(width = s.width * factor, points = s.points.map {
                it.copy(x = box.centerX + (it.x - box.centerX) * factor, y = box.centerY + (it.y - box.centerY) * factor)
            })
        }
    }

    /** Highlighter strokes keep their own density (the alpha byte). */
    fun recolor(page: Page, strokes: List<Stroke>, color: Int) = replace(page, strokes) {
        it.copy(color = if (it.tool == Tool.HIGHLIGHTER) (it.color and 0xFF000000.toInt()) or (color and 0x00FFFFFF) else color)
    }

    /**
     * Cuts the part inside [polygon] out of the page. A stroke that crosses the edge is cut exactly there
     * (the pieces outside stay, with the order of the stroke they came from); a stroke wholly inside, and a
     * text, picture or cover whose middle is inside, are removed. One [Change], so one undo brings it all back.
     */
    fun cut(page: Page, strokes: List<Stroke>, polygon: List<Point>): Change {
        if (polygon.size < 3) return Change(emptyList(), emptyList())
        val area = Box(polygon.minOf { it.x }, polygon.minOf { it.y }, polygon.maxOf { it.x }, polygon.maxOf { it.y })
        val removed = ArrayList<Stroke>()
        val added = ArrayList<Stroke>()
        for (s in strokes) {
            if (s.tool == Tool.PATCH || s.isFill || !s.reach.intersects(area)) continue
            if (s.isBox) {
                val b = s.bounds
                if (inside(b.centerX, b.centerY, polygon)) removed.add(s)
                continue
            }
            val dense = ArrayList<Point>()
            dense.add(s.points.first())
            for (i in 1 until s.points.size) {
                val a = s.points[i - 1]
                val b = s.points[i]
                // long segments get extra points, so the cut falls on the edge and not at the far end of the segment
                val n = minOf(64, kotlin.math.ceil(kotlin.math.hypot(b.x - a.x, b.y - a.y) / 3f).toInt())
                for (k in 1 until n) {
                    val t = k.toFloat() / n
                    dense.add(Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t,
                        a.pressure + (b.pressure - a.pressure) * t, a.tilt + (b.tilt - a.tilt) * t))
                }
                dense.add(b)
            }
            if (dense.none { inside(it.x, it.y, polygon) }) continue
            removed.add(s)
            var run = ArrayList<Point>()
            for (p in dense) {
                if (inside(p.x, p.y, polygon)) {
                    if (run.size > 1) added.add(s.copy(id = page.newId(), points = run))
                    run = ArrayList()
                } else run.add(p)
            }
            if (run.size > 1) added.add(s.copy(id = page.newId(), points = run))
        }
        return Change(removed, added)
    }

    /** At most [limit] points of an outline, evenly spread, so a long scribbled lasso stays small to store. */
    fun simplify(polygon: List<Point>, limit: Int = 160): List<Point> {
        if (polygon.size <= limit) return polygon
        val step = polygon.size.toFloat() / limit
        return List(limit) { polygon[(it * step).toInt()] }
    }

    /** The pen writing (not highlighter, text, pictures or covers) that the finger's [path] passes over. */
    fun touched(strokes: List<Stroke>, path: List<Point>, radius: Float): List<Stroke> {
        if (path.isEmpty()) return emptyList()
        val area = Box(path.minOf { it.x } - radius, path.minOf { it.y } - radius, path.maxOf { it.x } + radius, path.maxOf { it.y } + radius)
        // the path is filled in, so a quick movement does not jump over thin writing
        val dense = ArrayList<Point>()
        dense.add(path.first())
        for (i in 1 until path.size) {
            val a = path[i - 1]
            val b = path[i]
            val n = maxOf(1, kotlin.math.ceil(kotlin.math.hypot(b.x - a.x, b.y - a.y) / radius).toInt())
            for (k in 1..n) dense.add(Point(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n))
        }
        return strokes.filter { s ->
            !s.isBox && !s.isFill && s.tool != Tool.HIGHLIGHTER && s.reach.intersects(area) && dense.any { p -> near(s, p, radius) }
        }
    }

    private fun near(s: Stroke, p: Point, radius: Float): Boolean {
        val reach = radius + s.width / 2
        if (s.points.size == 1) return kotlin.math.hypot(p.x - s.points[0].x, p.y - s.points[0].y) <= reach
        for (i in 1 until s.points.size) {
            val a = s.points[i - 1]
            val b = s.points[i]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = dx * dx + dy * dy
            val t = if (len == 0f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / len).coerceIn(0f, 1f)
            if (kotlin.math.hypot(p.x - a.x - dx * t, p.y - a.y - dy * t) <= reach) return true
        }
        return false
    }

    /** Gives the writing one colour and thickness; it keeps its place in the drawing order. */
    fun restyle(page: Page, strokes: List<Stroke>, color: Int, width: Float): Change {
        val changing = strokes.filter { it.color != color || it.width != width }
        return replace(page, changing) { it.copy(color = color, width = width) }
    }

    fun duplicate(page: Page, strokes: List<Stroke>, offset: Float = 30f) = Change(
        emptyList(),
        strokes.map { s ->
            val id = page.newId()
            s.copy(id = id, order = id, points = s.points.map { it.copy(x = it.x + offset, y = it.y + offset) })
        },
    )
}
