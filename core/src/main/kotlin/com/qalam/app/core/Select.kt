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
        else strokes.filter { s -> s.points.count { inside(it.x, it.y, polygon) } * 2 >= s.points.size }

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

    fun duplicate(page: Page, strokes: List<Stroke>, offset: Float = 30f) = Change(
        emptyList(),
        strokes.map { s ->
            val id = page.newId()
            s.copy(id = id, order = id, points = s.points.map { it.copy(x = it.x + offset, y = it.y + offset) })
        },
    )
}
