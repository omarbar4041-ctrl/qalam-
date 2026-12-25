package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test

class SolidShapeTest {
    private val drag = listOf(Point(100f, 100f), Point(0f, 0f))

    @Test fun shapesStayInsideTheDraggedBox() {
        for (shape in listOf(Shape.RECT, Shape.CIRCLE, Shape.TRIANGLE, Shape.CUBE, Shape.CONE, Shape.TETRA)) {
            val points = (Shapes.build(shape, drag) + Shapes.hidden(shape, drag)).flatten()
            assertTrue(shape.name, points.all { it.x in -0.01f..100.01f && it.y in -0.01f..100.01f })
        }
        assertEquals(5, Shapes.build(Shape.CUBE, drag).size)
        assertEquals(2, Shapes.hidden(Shape.CUBE, drag).size)
        assertEquals(4, Shapes.build(Shape.AXES, drag).size)
    }
}
