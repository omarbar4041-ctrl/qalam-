package com.qalam.app.core

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
    fun intersects(o: Box) = left <= o.right && right >= o.left && top <= o.bottom && bottom >= o.top
    fun union(o: Box) = Box(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))
}

/** Which kinds of things the selection tool takes. */
enum class PickKind {
    ALL, PEN, HIGHLIGHT, PICTURE, TEXT;

    fun allows(s: Stroke) = when (this) {
        ALL -> true
        PEN -> !s.isBox && s.tool != Tool.HIGHLIGHTER
        HIGHLIGHT -> s.tool == Tool.HIGHLIGHTER
        PICTURE -> s.tool == Tool.IMAGE
        TEXT -> s.tool == Tool.TEXT
    }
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

    /**
     * What the selection tool takes. Writing is measured along its length, not by its stored points (a ruled
     * line has only two), and is taken when a good part of it is inside. When nothing is, whatever the
     * outline reaches is taken, so marking a part of a long word or line still picks it; a tap picks the
     * writing under it. [reach] is how near a tap has to be.
     */
    fun pick(
        strokes: List<Stroke>, polygon: List<Point>, reach: Float = 12f,
        /** Take everything the outline reaches, however small the part inside it. */
        touched: Boolean = false, kind: PickKind = PickKind.ALL,
    ): List<Stroke> {
        if (polygon.isEmpty()) return emptyList()
        val own = strokes.filter { it.tool != Tool.PATCH && !it.isFill && kind.allows(it) }
        val left = polygon.minOf { it.x }; val right = polygon.maxOf { it.x }
        val top = polygon.minOf { it.y }; val bottom = polygon.maxOf { it.y }
        val middle = Point((left + right) / 2, (top + bottom) / 2)
        fun holds(s: Stroke, p: Point) = s.isBox && s.bounds.contains(p.x, p.y)
        if (right - left <= reach && bottom - top <= reach) {
            // the one on top: written last
            val hit = own.lastOrNull { if (it.isBox) holds(it, middle) else near(it, middle, reach) }
            return listOfNotNull(hit)
        }
        if (polygon.size < 3) return emptyList()
        val area = Box(left, top, right, bottom)
        val shares = own.filter { it.reach.intersects(area) }.map { it to share(it, polygon) }
        if (touched) return shares.filter { (s, part) -> part > 0f || holds(s, middle) }.map { it.first }
        val good = shares.filter { it.second >= 0.4f }.map { it.first }
        if (good.isNotEmpty()) return good
        // typed text circled in its middle counts too
        return shares.filter { (s, part) -> part > 0.02f || (s.tool == Tool.TEXT && holds(s, middle)) }.map { it.first }
    }

    /** How much of a stroke is inside, from 0 to 1. A box (text, picture, cover) is measured over its face. */
    private fun share(s: Stroke, polygon: List<Point>): Float {
        var all = 0
        var within = 0
        fun count(x: Float, y: Float) { all++; if (inside(x, y, polygon)) within++ }
        if (s.isBox) {
            val b = s.bounds
            for (i in 0..4) for (j in 0..4) count(b.left + (b.right - b.left) * (i + 0.5f) / 5.001f, b.top + (b.bottom - b.top) * (j + 0.5f) / 5.001f)
        } else if (s.points.size == 1) count(s.points[0].x, s.points[0].y)
        else for (i in 1 until s.points.size) {
            val a = s.points[i - 1]
            val b = s.points[i]
            val n = maxOf(1, kotlin.math.ceil(kotlin.math.hypot(b.x - a.x, b.y - a.y) / 3f).toInt())
            for (k in 0 until n) count(a.x + (b.x - a.x) * (k + 0.5f) / n, a.y + (b.y - a.y) * (k + 0.5f) / n)
        }
        return if (all == 0) 0f else within.toFloat() / all
    }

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

    /**
     * Stretches by [sx], [sy] about ([px], [py]), turns by [degrees] about the same point, then shifts by
     * ([dx], [dy]): what dragging the selection by hand does. Typed words stay upright and keep their shape,
     * covers stay straight; [picture] gives the name of the turned picture.
     */
    fun transform(
        page: Page, strokes: List<Stroke>, px: Float, py: Float, sx: Float, sy: Float, degrees: Float,
        dx: Float, dy: Float, picture: (Stroke) -> String = { it.text },
    ): Change {
        val rad = Math.toRadians(degrees.toDouble())
        val cos = kotlin.math.cos(rad).toFloat()
        val sin = kotlin.math.sin(rad).toFloat()
        fun map(x: Float, y: Float): Pair<Float, Float> {
            val a = (x - px) * sx
            val b = (y - py) * sy
            return px + a * cos - b * sin + dx to py + a * sin + b * cos + dy
        }
        return replace(page, strokes) { s ->
            if (!s.isBox) s.copy(
                width = s.width * kotlin.math.sqrt(sx * sy),
                points = s.points.map { val (x, y) = map(it.x, it.y); it.copy(x = x, y = y) },
            )
            else {
                val old = s.bounds
                val (cx, cy) = map(old.centerX, old.centerY)
                val words = s.tool == Tool.TEXT
                val k = minOf(sx, sy)
                var w = (old.right - old.left) * if (words) k else sx
                var h = (old.bottom - old.top) * if (words) k else sy
                var name = s.text
                if (s.tool == Tool.IMAGE && degrees != 0f) {
                    name = picture(s)
                    // the turned picture is saved with clear corners, so its frame grows to hold them
                    val wide = kotlin.math.abs(w * cos) + kotlin.math.abs(h * sin)
                    h = kotlin.math.abs(w * sin) + kotlin.math.abs(h * cos)
                    w = wide
                } else if (s.tool == Tool.COVER && kotlin.math.abs(sin) > 0.7f) {
                    w = h.also { h = w }
                }
                s.copy(
                    width = if (words) s.width * k else s.width,
                    points = listOf(Point(cx - w / 2, cy - h / 2), Point(cx + w / 2, cy + h / 2)),
                    text = name,
                )
            }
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

    /**
     * A quarter turn to the right about the middle of what is chosen. Typed words stay upright and only move;
     * pictures and covers trade width for height ([picture] gives the name of the turned picture).
     */
    fun rotate(page: Page, strokes: List<Stroke>, picture: (Stroke) -> String = { it.text }): Change {
        val box = bounds(strokes) ?: return Change(emptyList(), emptyList())
        fun x(p: Point) = box.centerX - (p.y - box.centerY)
        fun y(p: Point) = box.centerY + (p.x - box.centerX)
        return replace(page, strokes) { s ->
            if (!s.isBox) s.copy(points = s.points.map { it.copy(x = x(it), y = y(it)) })
            else {
                val b = s.bounds
                val middle = Point(b.centerX, b.centerY)
                val turns = s.tool != Tool.TEXT
                val w = if (turns) b.bottom - b.top else b.right - b.left
                val h = if (turns) b.right - b.left else b.bottom - b.top
                s.copy(
                    points = listOf(Point(x(middle) - w / 2, y(middle) - h / 2), Point(x(middle) + w / 2, y(middle) + h / 2)),
                    text = if (s.tool == Tool.IMAGE) picture(s) else s.text,
                )
            }
        }
    }

    /** Mirrors what is chosen, left to right or top to bottom. Typed words only move to the other side. */
    fun flip(page: Page, strokes: List<Stroke>, sideways: Boolean, picture: (Stroke) -> String = { it.text }): Change {
        val box = bounds(strokes) ?: return Change(emptyList(), emptyList())
        fun turned(p: Point) = if (sideways) p.copy(x = 2 * box.centerX - p.x) else p.copy(y = 2 * box.centerY - p.y)
        return replace(page, strokes) { s ->
            if (!s.isBox) s.copy(points = s.points.map(::turned))
            else {
                val a = turned(Point(s.bounds.left, s.bounds.top))
                val b = turned(Point(s.bounds.right, s.bounds.bottom))
                s.copy(
                    points = listOf(Point(minOf(a.x, b.x), minOf(a.y, b.y)), Point(maxOf(a.x, b.x), maxOf(a.y, b.y))),
                    text = if (s.tool == Tool.IMAGE) picture(s) else s.text,
                )
            }
        }
    }

    /** Thicker or thinner writing; boxes are resized by their corner instead. */
    fun thicken(page: Page, strokes: List<Stroke>, factor: Float) =
        replace(page, strokes) { s -> if (s.isBox) s else s.copy(width = (s.width * factor).coerceIn(0.1f, 150f)) }

    /** Puts what is chosen above everything else, or below it, keeping its own order. */
    fun reorder(page: Page, strokes: List<Stroke>, front: Boolean): Change {
        val own = strokes.sortedWith(compareBy<Stroke>({ it.order }, { it.id }))
        val lowest = page.strokes().minOfOrNull { it.order } ?: 0L
        return Change(own, own.mapIndexed { i, s ->
            val id = page.newId()
            s.copy(id = id, order = if (front) id else lowest - own.size + i)
        })
    }

    /** Copied writing put on a page, moved by [dx] and [dy]. */
    fun paste(page: Page, strokes: List<Stroke>, dx: Float, dy: Float) = Change(
        emptyList(),
        strokes.sortedWith(compareBy<Stroke>({ it.order }, { it.id })).map { s ->
            val id = page.newId()
            s.copy(id = id, order = id, points = s.points.map { it.copy(x = it.x + dx, y = it.y + dy) })
        },
    )

    fun duplicate(page: Page, strokes: List<Stroke>, offset: Float = 30f) = Change(
        emptyList(),
        strokes.map { s ->
            val id = page.newId()
            s.copy(id = id, order = id, points = s.points.map { it.copy(x = it.x + offset, y = it.y + offset) })
        },
    )
}
