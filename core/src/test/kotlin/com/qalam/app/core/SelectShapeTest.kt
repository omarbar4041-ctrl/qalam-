package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SelectShapeTest {
    private val square = listOf(Point(0f, 0f), Point(10f, 0f), Point(10f, 10f), Point(0f, 10f))
    private fun add(page: Page, x: Float): Stroke {
        val id = page.newId()
        val s = Stroke(id, id, Tool.INK, 0, 2f, listOf(Point(x, 2f), Point(x + 2, 4f)))
        page.commit(Change(emptyList(), listOf(s)))
        return s
    }

    @Test fun lassoPicksOnlyInside() {
        val page = Page()
        val a = add(page, 2f)
        add(page, 50f)
        assertEquals(listOf(a), Selection.lasso(page.strokes(), square))
    }

    private fun line(page: Page, x1: Float, x2: Float): Stroke {
        val id = page.newId()
        val s = Stroke(id, id, Tool.INK, 0, 2f, listOf(Point(x1, 5f), Point(x2, 5f)))
        page.commit(Change(emptyList(), listOf(s)))
        return s
    }

    @Test fun pickTakesAPartOfALongLine() {
        val page = Page()
        val long = line(page, -100f, 100f)
        assertEquals(listOf(long), Selection.pick(page.strokes(), square, 1f))
    }

    @Test fun pickPrefersWhatIsMostlyInside() {
        val page = Page()
        line(page, -100f, 100f)
        val small = add(page, 2f)
        assertEquals(listOf(small), Selection.pick(page.strokes(), square, 1f))
    }

    @Test fun pickTakesTheWritingUnderATap() {
        val page = Page()
        val long = line(page, 0f, 100f)
        assertEquals(listOf(long), Selection.pick(page.strokes(), listOf(Point(50f, 6f)), 8f))
        assertTrue(Selection.pick(page.strokes(), listOf(Point(50f, 60f)), 8f).isEmpty())
    }

    @Test fun pickTouchedTakesEverythingReached() {
        val page = Page()
        val long = line(page, -100f, 100f)
        val small = add(page, 2f)
        assertEquals(listOf(long, small), Selection.pick(page.strokes(), square, 1f, touched = true))
        assertTrue(Selection.pick(page.strokes(), square, 1f, touched = true, kind = PickKind.HIGHLIGHT).isEmpty())
    }

    @Test fun rotateFlipReorderPaste() {
        val page = Page()
        val a = line(page, 0f, 10f)
        val b = add(page, 2f)
        page.commit(Selection.rotate(page, listOf(a)))
        assertEquals(5f, page.strokes().first().points[0].x, 0.001f)
        assertEquals(0f, page.strokes().first().points[0].y, 0.001f)
        page.undo()
        page.commit(Selection.flip(page, listOf(a), sideways = true))
        assertEquals(10f, page.strokes().first().points[0].x, 0.001f)
        page.undo()
        page.commit(Selection.reorder(page, listOf(a), front = true))
        assertEquals(b, page.strokes().first())
        page.undo()
        page.commit(Selection.reorder(page, listOf(b), front = false))
        assertEquals(a, page.strokes().last())
        page.undo()
        page.commit(Selection.paste(page, listOf(a), 0f, 20f))
        assertEquals(25f, page.strokes().last().points[0].y, 0.001f)
    }

    @Test fun moveScaleCopyAreUndoable() {
        val page = Page()
        val a = add(page, 2f)
        page.commit(Selection.move(page, listOf(a), 5f, 0f))
        assertEquals(7f, page.strokes().single().points[0].x, 0.001f)
        page.commit(Selection.scale(page, page.strokes(), 2f))
        assertEquals(4f, page.strokes().single().width, 0.001f)
        page.commit(Selection.duplicate(page, page.strokes()))
        assertEquals(2, page.strokes().size)
        repeat(3) { page.undo() }
        assertEquals(listOf(a), page.strokes())
    }

    @Test fun recognizesShapes() {
        val line = (0..20).map { Point(it * 5f, if (it % 2 == 0) 0f else 0.5f) }
        assertEquals(2, Shapes.recognize(line).size)
        val circle = (0..60).map { val t = it * 2 * PI / 60; Point((100 + 50 * cos(t)).toFloat(), (100 + 50 * sin(t)).toFloat()) }
        assertEquals(73, Shapes.recognize(circle).size)
        val rect = (0..20).map { Point(it * 5f, 0f) } + (1..20).map { Point(100f, it * 3f) } +
            (1..20).map { Point(100f - it * 5, 60f) } + (1..20).map { Point(0f, 60f - it * 3) }
        assertEquals(5, Shapes.recognize(rect).size)
        assertEquals(8, Shapes.build(Shape.TABLE, listOf(square[0], square[2])).size)
        assertEquals(2, Shapes.build(Shape.ARROW, listOf(square[0], square[2])).size)
    }
}
