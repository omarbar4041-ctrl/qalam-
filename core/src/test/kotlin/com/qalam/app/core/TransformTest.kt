package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test

class TransformTest {
    private fun add(page: Page, tool: Tool, a: Point, b: Point): Stroke {
        val id = page.newId()
        val s = Stroke(id, id, tool, 0, 2f, listOf(a, b))
        page.commit(Change(emptyList(), listOf(s)))
        return s
    }

    @Test fun quarterTurnAboutThePivot() {
        val page = Page()
        val s = add(page, Tool.INK, Point(0f, 0f), Point(10f, 0f))
        val out = Selection.transform(page, listOf(s), 0f, 0f, 1f, 1f, 90f, 0f, 0f).added.single()
        assertEquals(0f, out.points[1].x, 0.001f)
        assertEquals(10f, out.points[1].y, 0.001f)
    }

    @Test fun stretchOneWayFromTheFarSide() {
        val page = Page()
        val s = add(page, Tool.INK, Point(10f, 0f), Point(20f, 10f))
        val out = Selection.transform(page, listOf(s), 10f, 0f, 2f, 1f, 0f, 0f, 0f).added.single()
        assertEquals(10f, out.points[0].x, 0.001f)
        assertEquals(30f, out.points[1].x, 0.001f)
        assertEquals(10f, out.points[1].y, 0.001f)
    }

    @Test fun aPictureGrowsItsFrameWhenTurned() {
        val page = Page()
        val s = add(page, Tool.IMAGE, Point(0f, 0f), Point(10f, 20f))
        val out = Selection.transform(page, listOf(s), 5f, 10f, 1f, 1f, 90f, 0f, 0f).added.single()
        assertEquals(20f, out.bounds.right - out.bounds.left, 0.001f)
        assertEquals(10f, out.bounds.bottom - out.bounds.top, 0.001f)
    }
}
