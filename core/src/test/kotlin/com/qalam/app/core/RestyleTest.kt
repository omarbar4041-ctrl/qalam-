package com.qalam.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RestyleTest {
    private fun line(id: Long, y: Float, tool: Tool = Tool.BALLPOINT) =
        Stroke(id, id, tool, 1, 2f, listOf(Point(0f, y), Point(100f, y)))

    @Test fun touchChangesOnlyTheTouchedPenLine() {
        val page = Page()
        page.commit(Change(emptyList(), listOf(line(1, 0f), line(2, 50f), line(3, 0f, Tool.HIGHLIGHTER))))
        val hit = Selection.touched(page.strokes(), listOf(Point(50f, -20f), Point(50f, 20f)), 5f)
        assertEquals(listOf(1L), hit.map { it.id })
        page.commit(Selection.restyle(page, hit, 7, 6f))
        val changed = page.strokes().single { it.color == 7 }
        assertEquals(6f, changed.width)
        assertEquals(1L, changed.order)
        assertTrue(Selection.restyle(page, listOf(changed), 7, 6f).isEmpty)
        page.undo()
        assertEquals(3, page.strokes().count { it.color == 1 })
    }
}
