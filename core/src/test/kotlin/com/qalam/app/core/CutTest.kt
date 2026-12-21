package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test

class CutTest {
    private fun stroke(page: Page, vararg xy: Pair<Float, Float>, tool: Tool = Tool.INK) =
        page.newId().let { id -> Stroke(id, id, tool, -1, 2f, xy.map { Point(it.first, it.second) }) }

    private fun square(l: Float, t: Float, r: Float, b: Float) =
        listOf(Point(l, t), Point(r, t), Point(r, b), Point(l, b))

    @Test fun strokeCrossingTheEdgeIsCutThere() {
        val page = Page()
        val line = stroke(page, 0f to 50f, 100f to 50f)
        val change = Selection.cut(page, listOf(line), square(40f, 0f, 60f, 100f))
        assertEquals(listOf(line), change.removed)
        assertEquals(2, change.added.size)
        // nothing that stays lies inside the cut, and both ends of the line survive
        assertTrue(change.added.all { s -> s.points.none { it.x in 40f..60f } })
        assertEquals(0f, change.added.minOf { it.points.first().x }, 0.01f)
        assertTrue(change.added.maxOf { s -> s.points.maxOf { it.x } } >= 99f)
        assertTrue(change.added.all { it.order == line.order })
    }

    @Test fun strokeWhollyInsideIsRemoved() {
        val page = Page()
        val dot = stroke(page, 45f to 50f, 55f to 50f)
        val change = Selection.cut(page, listOf(dot), square(40f, 0f, 60f, 100f))
        assertEquals(listOf(dot), change.removed)
        assertTrue(change.added.isEmpty())
    }

    @Test fun strokeOutsideIsLeftAlone() {
        val page = Page()
        val far = stroke(page, 0f to 0f, 10f to 10f)
        assertTrue(Selection.cut(page, listOf(far), square(40f, 0f, 60f, 100f)).isEmpty)
    }

    @Test fun boxesGoWhenTheirMiddleIsInside() {
        val page = Page()
        val inside = stroke(page, 45f to 45f, 55f to 55f, tool = Tool.TEXT)
        val outside = stroke(page, 80f to 80f, 95f to 95f, tool = Tool.TEXT)
        val change = Selection.cut(page, listOf(inside, outside), square(40f, 40f, 60f, 60f))
        assertEquals(listOf(inside), change.removed)
    }

    @Test fun oneUndoBringsEverythingBack() {
        val page = Page()
        val line = stroke(page, 0f to 50f, 100f to 50f)
        page.commit(Change(emptyList(), listOf(line)))
        page.commit(Selection.cut(page, page.strokes(), square(40f, 0f, 60f, 100f)))
        assertEquals(2, page.strokes().size)
        assertTrue(page.undo())
        assertEquals(listOf(line), page.strokes())
    }

    @Test fun patchesAreNeverLassoedOrCut() {
        val page = Page()
        val patch = stroke(page, 0f to 0f, 100f to 0f, 100f to 100f, 0f to 100f, tool = Tool.PATCH)
        assertTrue(Selection.lasso(listOf(patch), square(-10f, -10f, 110f, 110f)).isEmpty())
        assertTrue(Selection.cut(page, listOf(patch), square(-10f, -10f, 110f, 110f)).isEmpty)
        assertFalse(EraseFilter.ALL.allows(patch))
    }

    @Test fun patchSurvivesSaving() {
        val file = java.io.File.createTempFile("page", ".qlm").apply { delete(); deleteOnExit() }
        val page = Page()
        val patch = stroke(page, 0f to 0f, 100f to 0f, 100f to 100f, 0f to 100f, tool = Tool.PATCH)
        val journal = Journal(file)
        journal.append(Op.Commit(Change(emptyList(), listOf(patch))))
        assertEquals(Tool.PATCH, journal.load().strokes().single().tool)
    }

    @Test fun simplifyKeepsOutlineSmall() {
        val big = List(1000) { Point(it.toFloat(), 0f) }
        assertEquals(160, Selection.simplify(big).size)
        assertEquals(4, Selection.simplify(square(0f, 0f, 1f, 1f)).size)
    }
}
