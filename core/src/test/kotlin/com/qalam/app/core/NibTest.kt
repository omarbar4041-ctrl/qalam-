package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class NibTest {
    private val line = (0..20).map { Point(it * 10f, 0f) }

    @Test fun theStartIsNarrowerAndTheEndStaysFull() {
        val out = Nib.shape(line, 5f, 1, 0.6f, 0.59f)
        assertTrue(out.first().pressure < 0.8f)
        assertEquals(1f, out.last().pressure, 0.001f)
        assertEquals(200f, out.last().x, 0.01f)
    }

    @Test fun whatIsDrawnDoesNotChangeAsTheLineGrows() {
        val short = Nib.shape(line.take(8), 5f, 0, 0.6f, 0.59f)
        val long = Nib.shape(line, 5f, 0, 0.6f, 0.59f)
        short.forEachIndexed { i, p -> assertEquals(p.pressure, long[i].pressure, 0.001f) }
    }

    @Test fun aDotStaysFull() = assertTrue(Nib.shape(listOf(Point(0f, 0f), Point(2f, 2f)), 5f, 1, 1f, 0f).all { it.pressure == 1f })

    @Test fun anArrowIsRecognised() {
        val path = (0..20).map { Point(it * 10f, 0f) } +
            (1..5).map { Point(200f - it * 6f, -it * 5f) } + (4 downTo 0).map { Point(200f - it * 6f, -it * 5f) } +
            (1..5).map { Point(200f - it * 6f, it * 5f) }
        assertEquals(5, ShapeMore.arrow(path)!!.size)
        assertNull(ShapeMore.arrow(line))
    }

    @Test fun aFivePointedStarIsRecognised() {
        fun at(k: Int) = Point((100 * cos(-PI / 2 + k * 2 * PI / 5)).toFloat(), (100 * sin(-PI / 2 + k * 2 * PI / 5)).toFloat())
        val corners = listOf(0, 2, 4, 1, 3, 0).map(::at)
        val raw = (1 until corners.size).flatMap { i ->
            (0 until 15).map { val t = it / 15f; Point(corners[i - 1].x + (corners[i].x - corners[i - 1].x) * t, corners[i - 1].y + (corners[i].y - corners[i - 1].y) * t) }
        } + corners.last()
        assertEquals(6, ShapeMore.star(raw)!!.size)
        val circle = (0..60).map { Point((100 * cos(it * PI / 30)).toFloat(), (100 * sin(it * PI / 30)).toFloat()) }
        assertNull(ShapeMore.star(circle))
    }

    @Test fun endsJoinNearbyCorners() {
        val out = ShapeMore.join(listOf(Point(3f, 2f), Point(100f, 0f)), listOf(Point(0f, 0f)), 10f)
        assertEquals(0f, out[0].x, 0f)
        assertEquals(100f, out[1].x, 0f)
    }
}
