package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test

class ShapeFixTest {
    private fun line(a: Point, b: Point, n: Int = 12, wobble: Float = 2f) =
        (0 until n).map { i -> val t = i / n.toFloat(); Point(a.x + (b.x - a.x) * t + (if (i % 2 == 0) wobble else -wobble), a.y + (b.y - a.y) * t + (if (i % 3 == 0) wobble else -wobble)) }

    @Test fun roughTriangleBecomesThreeSidedShape() {
        val a = Point(100f, 300f); val b = Point(300f, 300f); val c = Point(200f, 120f)
        val raw = line(a, b) + line(b, c) + line(c, a) + Point(101f, 302f)
        val fixed = Shapes.recognize(raw)
        assertEquals(4, fixed.size)
        assertEquals(fixed.first().x, fixed.last().x, 0f)
    }

    @Test fun wobblyLineBecomesStraightWithLooserRatio() {
        val raw = (0..40).map { Point(it * 5f, if (it % 2 == 0) 0f else 12f) }
        assertEquals(2, Shapes.recognize(raw, lineRatio = 0.4f).size)
        assertTrue(Shapes.recognize(raw).size > 2)
    }
}
