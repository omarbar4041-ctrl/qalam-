package com.qalam.app.core

import kotlin.math.*

enum class Shape { AUTO, ARROW, TABLE, BRACKET, LINK, COVER }

object Shapes {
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

    /** Line, rectangle or ellipse; anything else is returned unchanged. */
    fun recognize(raw: List<Point>): List<Point> {
        val a = raw.first()
        val b = raw.last()
        val length = (1 until raw.size).sumOf { hypot(raw[it].x - raw[it - 1].x, raw[it].y - raw[it - 1].y).toDouble() }.toFloat()
        val chord = hypot(b.x - a.x, b.y - a.y)
        if (chord > 0.95f * length) return listOf(p(a.x, a.y), p(b.x, b.y))
        if (chord > 0.2f * length) return raw
        val left = raw.minOf { it.x }
        val right = raw.maxOf { it.x }
        val top = raw.minOf { it.y }
        val bottom = raw.maxOf { it.y }
        val rx = (right - left) / 2
        val ry = (bottom - top) / 2
        if (rx < 5 || ry < 5) return raw
        val cx = left + rx
        val cy = top + ry
        // mean distance of the drawing from each candidate, relative to its size
        val ellipseError = raw.map { abs(hypot((it.x - cx) / rx, (it.y - cy) / ry) - 1f) }.average()
        val boxError = raw.map {
            min(min(it.x - left, right - it.x) / rx, min(it.y - top, bottom - it.y) / ry)
        }.average()
        return when {
            boxError < ellipseError && boxError < 0.15 ->
                listOf(p(left, top), p(right, top), p(right, bottom), p(left, bottom), p(left, top))
            ellipseError < 0.15 -> (0..72).map {
                val t = (it * 5 * PI / 180).toFloat()
                p(cx + rx * cos(t), cy + ry * sin(t))
            }
            else -> raw
        }
    }
}
