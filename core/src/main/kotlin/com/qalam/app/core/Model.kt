package com.qalam.app.core

data class Point(val x: Float, val y: Float, val pressure: Float = 0.5f, val tilt: Float = 0f)

enum class Tool { INK, BALLPOINT, PENCIL, CALLIGRAPHY, HIGHLIGHTER, TEXT, COVER }

/** [order] is the drawing order; pieces left by the partial eraser keep their parent's order. */
data class Stroke(
    val id: Long,
    val order: Long,
    val tool: Tool,
    val color: Int,
    val width: Float,
    val points: List<Point>,
    /** Only for [Tool.TEXT]; its two points are the box and [width] is the text size. */
    val text: String = "",
) {
    /** Text and covers are rectangles given by two opposite corners. */
    val isBox get() = tool == Tool.TEXT || tool == Tool.COVER

    fun boxContains(x: Float, y: Float, margin: Float = 0f) =
        x >= points.minOf { it.x } - margin && x <= points.maxOf { it.x } + margin &&
            y >= points.minOf { it.y } - margin && y <= points.maxOf { it.y } + margin
}

/** One reversible edit of the page. */
data class Change(val removed: List<Stroke>, val added: List<Stroke>) {
    val isEmpty get() = removed.isEmpty() && added.isEmpty()
    fun inverse() = Change(added, removed)
}
