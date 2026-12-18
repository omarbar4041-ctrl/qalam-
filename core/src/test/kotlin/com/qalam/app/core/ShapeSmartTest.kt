package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ShapeSmartTest {
    /** Points along the corners, a little shaky, as a hand would leave them. */
    private fun along(corners: List<Point>, per: Int = 14): List<Point> {
        val out = ArrayList<Point>()
        for (i in 0 until corners.size - 1) for (k in 0 until per) {
            val t = k / per.toFloat()
            val j = out.size
            out.add(Point(
                corners[i].x + (corners[i + 1].x - corners[i].x) * t + sin(j * 1.7f) * 1.5f,
                corners[i].y + (corners[i + 1].y - corners[i].y) * t + cos(j * 2.3f) * 1.5f,
            ))
        }
        out.add(corners.last())
        return out
    }

    private fun turned(x: Float, y: Float, degrees: Double): Point {
        val t = Math.toRadians(degrees)
        return Point((x * cos(t) - y * sin(t)).toFloat() + 300f, (x * sin(t) + y * cos(t)).toFloat() + 300f)
    }

    @Test fun tiltedRectangleBecomesAnExactRectangle() {
        val v = listOf(turned(-120f, -60f, 30.0), turned(120f, -60f, 30.0), turned(120f, 60f, 30.0), turned(-120f, 60f, 30.0), turned(-120f, -60f, 30.0))
        val fixed = Shapes.recognize(along(v))
        assertEquals(5, fixed.size)
        val a = fixed[1].x - fixed[0].x to fixed[1].y - fixed[0].y
        val b = fixed[2].x - fixed[1].x to fixed[2].y - fixed[1].y
        assertEquals(0f, a.first * b.first + a.second * b.second, 1f)
        assertEquals(fixed.first().x, fixed.last().x, 0.01f)
    }

    @Test fun nearlyLevelRectangleIsLevel() {
        val v = listOf(turned(-100f, -50f, 3.0), turned(100f, -50f, 3.0), turned(100f, 50f, 3.0), turned(-100f, 50f, 3.0), turned(-100f, -50f, 3.0))
        val fixed = Shapes.recognize(along(v))
        assertEquals(5, fixed.size)
        assertEquals(fixed[0].y, fixed[1].y, 0.01f)
        assertEquals(fixed[1].x, fixed[2].x, 0.01f)
    }

    @Test fun roundDrawingBecomesACircle() {
        val raw = (0..60).map { val t = it * 2 * PI / 60; Point(300f + 100f * cos(t).toFloat() + (it % 3), 300f + 104f * sin(t).toFloat()) }
        val fixed = Shapes.recognize(raw)
        assertEquals(73, fixed.size)
        val ring = fixed.dropLast(1) // the last point repeats the first
        val cx = ring.map { it.x }.average().toFloat()
        val cy = ring.map { it.y }.average().toFloat()
        val radii = ring.map { hypot(it.x - cx, it.y - cy) }
        assertTrue(radii.max() - radii.min() < 2f)
    }

    @Test fun fiveSidedShapeBecomesAPentagon() {
        val v = (0..5).map { val t = Math.toRadians(-90.0 + it * 72.0); Point(300f + 120f * cos(t).toFloat(), 300f + 120f * sin(t).toFloat()) }
        assertEquals(6, Shapes.recognize(along(v, 16)).size)
    }

    @Test fun aTickIsStraightenedOnlyWhenAskedTo() {
        val tick = along(listOf(Point(0f, 0f), Point(40f, 50f), Point(130f, -60f)), 12)
        assertEquals(3, Shapes.recognize(tick, 0.9f, open = true).size)
        assertEquals(tick, Shapes.recognize(tick, 0.9f, open = false))
    }

    @Test fun aCurlyOpenDrawingIsNotTouched() {
        val curl = (0..40).map { Point(it * 4f, 30f * sin(it / 4f)) }
        assertEquals(curl, Shapes.recognize(curl, 0.9f, open = true))
    }

    @Test fun nearlyLevelOrUprightLineSnaps() {
        val level = Shapes.recognize(listOf(Point(0f, 0f), Point(200f, 7f)))
        assertEquals(level[0].y, level[1].y, 0.01f)
        val upright = Shapes.recognize(listOf(Point(0f, 0f), Point(6f, 200f)))
        assertEquals(upright[0].x, upright[1].x, 0.01f)
        val slanted = Shapes.recognize(listOf(Point(0f, 0f), Point(200f, 60f)))
        assertEquals(60f, slanted[1].y - slanted[0].y, 0.01f)
    }

    @Test fun pageColourSurvivesSaving() {
        val root = java.nio.file.Files.createTempDirectory("tint").toFile().apply { deleteOnExit() }
        val lib = Library(root)
        lib.newTint = 3
        var n = lib.create("a", "", Paper.LINED)
        assertEquals(3, lib.list().single().pages[0].tint)
        n = lib.addPage(n, 0, Paper.WHITE, 5)
        n = lib.setTint(n, 0, 2, all = true)
        assertEquals(listOf(2, 2), lib.list().single().pages.map { it.tint })
        assertEquals(listOf(1L, 2L), n.pages.map { it.id })
    }
}
