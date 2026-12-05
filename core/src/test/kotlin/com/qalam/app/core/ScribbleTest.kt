package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test

class ScribbleTest {
    private fun path(vararg xy: Pair<Float, Float>) = (1 until xy.size).flatMap { i ->
        (0..10).map { k ->
            Point(xy[i - 1].first + (xy[i].first - xy[i - 1].first) * k / 10, xy[i - 1].second + (xy[i].second - xy[i - 1].second) * k / 10)
        }
    }

    @Test fun backAndForthIsAScribble() {
        assertTrue(Scribble.isScribble(path(0f to 0f, 100f to 4f, 5f to 8f, 95f to 12f, 0f to 16f, 100f to 20f, 10f to 24f)))
    }

    @Test fun aShortScribbleIsEnough() {
        assertTrue(Scribble.isScribble(path(0f to 0f, 60f to 3f, 5f to 6f, 55f to 9f, 8f to 12f)))
    }

    @Test fun levelChangesHowEagerItIs() {
        val short = path(0f to 0f, 60f to 3f, 5f to 6f, 55f to 9f)
        assertTrue(Scribble.isScribble(short, level = 2))
        assertFalse(Scribble.isScribble(short, level = 1))
        assertFalse(Scribble.isScribble(short, level = 0))
    }

    @Test fun writingIsNot() {
        // teeth like سـ moving leftwards, a straight line, and a circle-like loop
        assertFalse(Scribble.isScribble(path(100f to 20f, 90f to 0f, 80f to 20f, 70f to 0f, 60f to 20f, 50f to 0f, 40f to 20f, 0f to 20f)))
        assertFalse(Scribble.isScribble(path(0f to 0f, 100f to 0f)))
        assertFalse(Scribble.isScribble(path(0f to 0f, 50f to 0f, 50f to 50f, 0f to 50f, 0f to 0f)))
    }

    @Test fun erasesOnlyWhatItCovers() {
        fun line(id: Long, y: Float, tool: Tool = Tool.INK) =
            Stroke(id, id, tool, 0, 2f, listOf(Point(0f, y), Point(100f, y)))
        val strokes = listOf(line(1, 10f), line(2, 200f), line(3, 10f, Tool.HIGHLIGHTER))
        val scribble = path(10f to 0f, 12f to 20f, 14f to 0f)
        assertEquals(listOf(1L), Scribble.covered(strokes, scribble, Tool.INK).map { it.id })
    }
}
