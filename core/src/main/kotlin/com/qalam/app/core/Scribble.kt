package com.qalam.app.core

import kotlin.math.hypot

object Scribble {
    /**
     * True for a quick back-and-forth along the longer side of the drawing.
     * Only that side is checked, so the teeth of س and ش (which go up and down
     * while moving steadily sideways) are not mistaken for scratching out.
     */
    fun isScribble(points: List<Point>, minSize: Float = 16f, level: Int = 1): Boolean {
        // level 0: only a clear scratch; 1: normal; 2: very eager
        val minTurns = when (level) { 0 -> 4; 1 -> 3; else -> 2 }
        val minLength = when (level) { 0 -> 3.5f; 1 -> 2.8f; else -> 2.1f }
        if (points.size < 8) return false
        val width = points.maxOf { it.x } - points.minOf { it.x }
        val height = points.maxOf { it.y } - points.minOf { it.y }
        val size = maxOf(width, height)
        if (size < minSize) return false
        val horizontal = width >= height
        // a turn counts only after travelling back a good part of the whole size
        val swing = size * (if (level == 0) 0.4f else 0.3f)
        var direction = 0
        var extreme = if (horizontal) points[0].x else points[0].y
        var turns = 0
        for (p in points) {
            val v = if (horizontal) p.x else p.y
            if (direction == 0) {
                val start = if (horizontal) points[0].x else points[0].y
                if (v - start > swing) { direction = 1; extreme = v } else if (start - v > swing) { direction = -1; extreme = v }
                continue
            }
            // remember the farthest point reached in the current direction
            if ((direction == 1 && v > extreme) || (direction == -1 && v < extreme)) extreme = v
            if (direction == 1 && extreme - v > swing) {
                direction = -1; extreme = v; turns++
            } else if (direction == -1 && v - extreme > swing) {
                direction = 1; extreme = v; turns++
            }
        }
        val length = (1 until points.size).sumOf {
            hypot(points[it].x - points[it - 1].x, points[it].y - points[it - 1].y).toDouble()
        }
        return turns >= minTurns && length > size * minLength
    }

    /** What a scribble scratches out: highlighter removes highlighter, a pen removes writing. */
    fun covered(strokes: List<Stroke>, scribble: List<Point>, tool: Tool, radius: Float = 4f): List<Stroke> {
        val highlighter = tool == Tool.HIGHLIGHTER
        // sample along the path so a fast movement does not jump over thin lines
        val path = ArrayList<Pair<Float, Float>>()
        for (i in 1 until scribble.size) {
            val a = scribble[i - 1]
            val b = scribble[i]
            val n = (hypot(b.x - a.x, b.y - a.y) / radius).toInt() + 1
            for (k in 0..n) path.add(a.x + (b.x - a.x) * k / n to a.y + (b.y - a.y) * k / n)
        }
        return strokes.filter { s ->
            !s.isBox && (s.tool == Tool.HIGHLIGHTER) == highlighter && path.any { Eraser.hits(s, it.first, it.second, radius) }
        }
    }
}
