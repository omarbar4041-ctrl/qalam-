package com.qalam.app.core

data class Point(val x: Float, val y: Float, val pressure: Float = 0.5f, val tilt: Float = 0f)

const val LINE_SOLID = 0
const val LINE_DASHED = 1
const val LINE_DOTTED = 2
/** A solid line whose thickness at each point, as a share of the size, is its pressure (see [Nib]). */
const val LINE_SHAPED = 4

enum class Tool { INK, BALLPOINT, PENCIL, CALLIGRAPHY, HIGHLIGHTER, TEXT, COVER, TEACHER, IMAGE, RUQAA, THULUTH, PATCH }

/** [order] is the drawing order; pieces left by the partial eraser keep their parent's order. */
data class Stroke(
    val id: Long,
    val order: Long,
    val tool: Tool,
    val color: Int,
    val width: Float,
    val points: List<Point>,
    /** The words of a [Tool.TEXT], or the file name of a [Tool.IMAGE]; their two points are the box. */
    val text: String = "",
    /** The line type: [LINE_SOLID], [LINE_DASHED] or [LINE_DOTTED]. */
    val style: Int = 0,
) {
    /**
     * Text, covers and pictures are rectangles given by two opposite corners. A [Tool.PATCH] (a part of the
     * page cut out and filled with the colour of the paper) is handled the same way: whole, never rubbed in pieces.
     */
    val isBox get() = tool == Tool.TEXT || tool == Tool.COVER || tool == Tool.IMAGE || tool == Tool.PATCH
    /** A part cut out of the page, kept as a picture of its rebuilt background; handled like a [Tool.PATCH]. */
    val isFill get() = tool == Tool.IMAGE && text.startsWith("fill-")
    val hasText get() = tool == Tool.TEXT || tool == Tool.IMAGE

    /** The box around the points, worked out once: it lets erasing and drawing skip strokes that are far away. */
    val bounds: Box by lazy {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (p in points) {
            if (p.x < l) l = p.x
            if (p.x > r) r = p.x
            if (p.y < t) t = p.y
            if (p.y > b) b = p.y
        }
        Box(l, t, r, b)
    }

    /** Everything the stroke can paint: [bounds] widened by the thickest any pen draws it. */
    val reach: Box get() {
        val m = when (tool) {
            Tool.TEXT -> width * 2
            Tool.COVER, Tool.IMAGE, Tool.PATCH -> 4f
            else -> width * 3 + 8f
        }
        return Box(bounds.left - m, bounds.top - m, bounds.right + m, bounds.bottom + m)
    }

    fun boxContains(x: Float, y: Float, margin: Float = 0f) =
        x >= points.minOf { it.x } - margin && x <= points.maxOf { it.x } + margin &&
            y >= points.minOf { it.y } - margin && y <= points.maxOf { it.y } + margin
}

/** One reversible edit of the page. */
data class Change(val removed: List<Stroke>, val added: List<Stroke>) {
    val isEmpty get() = removed.isEmpty() && added.isEmpty()
    fun inverse() = Change(added, removed)
}
