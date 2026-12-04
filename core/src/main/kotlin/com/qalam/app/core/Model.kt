package com.qalam.app.core

data class Point(val x: Float, val y: Float, val pressure: Float = 0.5f, val tilt: Float = 0f)

enum class Tool { INK, BALLPOINT, PENCIL, CALLIGRAPHY, HIGHLIGHTER }

/** [order] is the drawing order; pieces left by the partial eraser keep their parent's order. */
data class Stroke(
    val id: Long,
    val order: Long,
    val tool: Tool,
    val color: Int,
    val width: Float,
    val points: List<Point>,
)

/** One reversible edit of the page. */
data class Change(val removed: List<Stroke>, val added: List<Stroke>) {
    val isEmpty get() = removed.isEmpty() && added.isEmpty()
    fun inverse() = Change(added, removed)
}
