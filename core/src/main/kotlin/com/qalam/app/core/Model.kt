package com.qalam.app.core

data class Point(val x: Float, val y: Float, val pressure: Float = 0.5f, val tilt: Float = 0f)

enum class Tool { INK, BALLPOINT, PENCIL, CALLIGRAPHY, HIGHLIGHTER, TEXT, COVER, TEACHER, IMAGE, RUQAA, THULUTH }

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
) {
    /** Text and covers are rectangles given by two opposite corners. */
    val isBox get() = tool == Tool.TEXT || tool == Tool.COVER || tool == Tool.IMAGE
    val hasText get() = tool == Tool.TEXT || tool == Tool.IMAGE

    fun boxContains(x: Float, y: Float, margin: Float = 0f) =
        x >= points.minOf { it.x } - margin && x <= points.maxOf { it.x } + margin &&
            y >= points.minOf { it.y } - margin && y <= points.maxOf { it.y } + margin
}

/** One reversible edit of the page. */
data class Change(val removed: List<Stroke>, val added: List<Stroke>) {
    val isEmpty get() = removed.isEmpty() && added.isEmpty()
    fun inverse() = Change(added, removed)
}
