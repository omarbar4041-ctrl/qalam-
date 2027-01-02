package com.qalam.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class HandLinesTest {
    private var n = 0L
    private fun stroke(vararg xy: Float): Stroke {
        val id = ++n
        return Stroke(id, id, Tool.BALLPOINT, 0, 2f, xy.toList().chunked(2).map { Point(it[0], it[1]) })
    }
    private fun word(left: Float, top: Float) = stroke(left, top + 40f, left + 30f, top, left + 60f, top + 40f)

    @Test fun twoLinesStayTwo() {
        val lines = HandLines.lines(listOf(word(0f, 0f), word(100f, 0f), word(0f, 100f)))
        assertEquals(listOf(2, 1), lines.map { it.size })
    }

    @Test fun aMarkBelowTheWritingJoinsItsLine() {
        val lines = HandLines.lines(listOf(word(100f, 0f), stroke(80f, 55f, 81f, 56f), word(0f, 100f)))
        assertEquals(listOf(2, 1), lines.map { it.size })
    }

    @Test fun aLoneDotEndsTheSentence() {
        val parts = HandLines.parts(listOf(word(200f, 0f), word(100f, 0f), stroke(80f, 37f, 81f, 38f)), true)
        assertEquals(listOf("."), parts.map { it.mark })
        assertEquals(2, parts[0].strokes.size)
    }

    @Test fun aCommaBetweenWordsCutsTheLine() {
        val parts = HandLines.parts(listOf(word(200f, 0f), stroke(180f, 32f, 178f, 40f, 174f, 46f), word(100f, 0f)), true)
        assertEquals(listOf("،", ""), parts.map { it.mark })
    }

    @Test fun theDotsOfALetterAreNotPunctuation() {
        val parts = HandLines.parts(listOf(word(100f, 0f), stroke(130f, 48f, 131f, 49f)), true)
        assertEquals(listOf(""), parts.map { it.mark })
        assertEquals(2, parts[0].strokes.size)
    }
}
