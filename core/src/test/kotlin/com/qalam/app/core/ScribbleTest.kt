package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test

class ScribbleTest {
    private fun path(vararg xy: Pair<Float, Float>) = (1 until xy.size).flatMap { i ->
        (0..10).map { k ->
            Point(xy[i - 1].first + (xy[i].first - xy[i - 1].first) * k / 10, xy[i - 1].second + (xy[i].second - xy[i - 1].second) * k / 10)
        }
    }

    private val zigzag = path(0f to 0f, 100f to 4f, 5f to 8f, 95f to 12f, 0f to 16f)

    @Test fun aFastBackAndForthIsAScribble() {
        assertTrue(Scribble.isScribble(zigzag, durationMs = 300))
    }

    @Test fun theSameShapeDrawnSlowlyIsNot() {
        assertFalse(Scribble.isScribble(zigzag, durationMs = 2000))
    }

    @Test fun aFastLetterWithTeethStays() {
        val three = path(100f to 0f, 80f to 30f, 60f to 0f, 45f to 25f, 30f to 0f, 30f to 90f)
        assertFalse(Scribble.isScribble(three, durationMs = 100))
        // two turns, as in a fast Z
        assertFalse(Scribble.isScribble(path(0f to 0f, 100f to 0f, 0f to 60f, 100f to 60f), durationMs = 100))
    }

    @Test fun aSmallMarkOnTheScreenIsNotAScribble() {
        assertFalse(Scribble.isScribble(zigzag, durationMs = 100, dpPerUnit = 0.3f))
    }

    @Test fun levelChangesTheSpeedNeeded() {
        // about 380 units in 0.6 seconds
        assertTrue(Scribble.isScribble(zigzag, durationMs = 600, level = 2))
        assertFalse(Scribble.isScribble(zigzag, durationMs = 600, level = 1))
        assertFalse(Scribble.isScribble(zigzag, durationMs = 600, level = 0))
    }

    @Test fun writingIsNot() {
        // even when fast: teeth like سـ moving leftwards, a straight line, and a loop
        assertFalse(Scribble.isScribble(path(100f to 20f, 90f to 0f, 80f to 20f, 70f to 0f, 60f to 20f, 50f to 0f, 40f to 20f, 0f to 20f), 100))
        assertFalse(Scribble.isScribble(path(0f to 0f, 100f to 0f), 50))
        assertFalse(Scribble.isScribble(path(0f to 0f, 50f to 0f, 50f to 50f, 0f to 50f, 0f to 0f), 100))
    }

    private fun line(id: Long, from: Pair<Float, Float>, to: Pair<Float, Float>, tool: Tool = Tool.INK) =
        Stroke(id, id, tool, 0, 2f, listOf(Point(from.first, from.second), Point(to.first, to.second)))

    @Test fun erasesOnlyWhatItCovers() {
        val strokes = listOf(
            line(1, 0f to 10f, 100f to 10f), line(2, 0f to 200f, 100f to 200f),
            line(3, 0f to 10f, 100f to 10f, Tool.HIGHLIGHTER),
        )
        val scribble = path(10f to 0f, 12f to 20f, 14f to 0f)
        assertEquals(listOf(1L), Scribble.covered(strokes, scribble, Tool.INK).map { it.id })
    }

    @Test fun neighboursThatAreOnlyTouchedSurvive() {
        val scribble = path(0f to 0f, 100f to 6f, 0f to 12f, 100f to 18f, 0f to 24f)
        val strokes = listOf(
            line(1, 40f to 8f, 60f to 16f), // inside: the word being scratched out
            line(2, 101f to -30f, 101f to 60f), // the letter beside it, touched by the ends
            line(3, 30f to -40f, 30f to 1f), // the line above, touched once
        )
        assertEquals(listOf(1L), Scribble.covered(strokes, scribble, Tool.INK).map { it.id })
    }
}
