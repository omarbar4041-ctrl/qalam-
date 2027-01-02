package com.qalam.app.core

import kotlin.math.hypot

/**
 * Arranges handwriting before it is read: which strokes make a line, and which small marks standing
 * alone are commas and full stops. Dots belonging to a letter stay with their letter.
 */
object HandLines {
    /** A run of words and the mark written after it ("" when none). */
    data class Part(val strokes: List<Stroke>, val mark: String)

    /** The usual height of a letter in this writing. */
    fun usual(strokes: List<Stroke>): Float {
        val tall = strokes.map { it.bounds.bottom - it.bounds.top }.sorted()
        return tall.getOrElse(tall.size * 3 / 4) { 20f }.coerceAtLeast(12f)
    }

    /** Lines from the top down. Letters make the lines first; each small mark then joins the nearest one. */
    fun lines(strokes: List<Stroke>): List<List<Stroke>> {
        if (strokes.isEmpty()) return emptyList()
        val usual = usual(strokes)
        val (small, big) = strokes.partition {
            it.bounds.bottom - it.bounds.top < usual * 0.45f && it.bounds.right - it.bounds.left < usual * 0.8f
        }
        val rows = ArrayList<MutableList<Stroke>>()
        var last = 0f
        big.ifEmpty { strokes }.sortedBy { it.bounds.centerY }.forEach { s ->
            if (rows.isEmpty() || s.bounds.centerY - last > usual) rows.add(mutableListOf())
            rows.last().add(s)
            last = s.bounds.centerY
        }
        if (big.isNotEmpty()) {
            val middles = rows.map { row -> row.map { it.bounds.centerY }.average().toFloat() }
            small.forEach { s ->
                val nearest = middles.indices.minBy { kotlin.math.abs(middles[it] - s.bounds.centerY) }
                if (kotlin.math.abs(middles[nearest] - s.bounds.centerY) <= usual * 1.5f) rows[nearest].add(s)
                else rows.add(mutableListOf(s))
            }
        }
        return rows.sortedBy { row -> row.map { it.bounds.centerY }.average() }.map { row -> row.sortedBy { it.order } }
    }

    /**
     * Cuts one line at its commas and full stops, in reading order ([rightToLeft] for Arabic).
     * A mark counts only when it stands clear of every letter and sits low on the line.
     */
    fun parts(line: List<Stroke>, rightToLeft: Boolean): List<Part> {
        val usual = usual(line)
        fun tiny(s: Stroke) = s.bounds.right - s.bounds.left < usual * 0.3f && s.bounds.bottom - s.bounds.top < usual * 0.45f
        val letters = line.filterNot(::tiny)
        if (letters.isEmpty()) return listOf(Part(line, ""))
        val bottom = letters.map { it.bounds.bottom }.sorted()[letters.size / 2]
        val top = letters.map { it.bounds.top }.sorted()[letters.size / 2]
        val low = top + (bottom - top) * 0.6f
        val gap = usual * 0.08f
        val marks = line.filter { m ->
            tiny(m) && m.bounds.centerY > low && m.bounds.centerY < bottom + usual * 0.5f &&
                letters.none { m.bounds.left < it.bounds.right + gap && m.bounds.right > it.bounds.left - gap }
        }
        if (marks.isEmpty()) return listOf(Part(line, ""))
        fun place(s: Stroke) = if (rightToLeft) -s.bounds.centerX else s.bounds.centerX
        val out = ArrayList<Part>()
        var rest = line.filter { it !in marks }
        marks.sortedBy(::place).forEach { m ->
            val (before, after) = rest.partition { place(it) < place(m) }
            rest = after
            // a comma is a short drawn line; a full stop is hardly more than a touch
            val length = (1 until m.points.size).sumOf {
                hypot(m.points[it].x - m.points[it - 1].x, m.points[it].y - m.points[it - 1].y).toDouble()
            }.toFloat()
            val comma = length > usual * 0.2f && m.bounds.bottom - m.bounds.top > usual * 0.12f
            out.add(Part(before, if (!comma) "." else if (rightToLeft) "،" else ","))
        }
        if (rest.isNotEmpty()) out.add(Part(rest, ""))
        return out
    }
}
