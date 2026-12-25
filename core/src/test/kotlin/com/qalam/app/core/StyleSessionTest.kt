package com.qalam.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StyleSessionTest {
    @Test fun aDragChangesWhatItTouchesAsOneStep() {
        val page = Page()
        fun line(y: Float) = page.newId().let { Stroke(it, it, Tool.BALLPOINT, 1, 2f, listOf(Point(0f, y), Point(100f, y))) }
        val first = line(0f)
        val second = line(100f)
        page.commit(Change(emptyList(), listOf(first, second)))
        val session = StyleSession(page, 7, 5f)
        assertTrue(session.touch(Point(50f, 0f), Point(50f, 0f), 4f))
        // shown at once, saved only when the pen lifts
        assertEquals(7, session.visible().first().color)
        assertFalse(session.touch(Point(50f, 0f), Point(50f, 1f), 4f))
        assertTrue(session.touch(Point(50f, 1f), Point(50f, 100f), 4f))
        page.commit(session.result())
        assertTrue(page.strokes().all { it.color == 7 && it.width == 5f })
        page.undo()
        assertTrue(page.strokes().all { it.color == 1 && it.width == 2f })
    }
}
