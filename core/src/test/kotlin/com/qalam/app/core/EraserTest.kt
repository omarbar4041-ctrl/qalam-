package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class EraserTest {
    private fun stroke(id: Long, tool: Tool, text: String = "") =
        Stroke(id, id, tool, 0, 2f, listOf(Point(0f, 0f), Point(10f, 10f)), text)

    @Test fun filtersNeverTouchPictures() {
        val ink = stroke(1, Tool.TEACHER)
        val mark = stroke(2, Tool.HIGHLIGHTER)
        val image = stroke(3, Tool.IMAGE, "img.png")
        val all = listOf(ink, mark, image)
        assertEquals(listOf(ink, mark), all.filter { EraseFilter.ALL.allows(it) })
        assertEquals(listOf(mark), all.filter { EraseFilter.HIGHLIGHTER.allows(it) })
        assertEquals(listOf(ink), all.filter { EraseFilter.PEN.allows(it) })
    }

    @Test fun eraserReachesAWideHighlightAndLeavesTheCircleClean() {
        val mark = Stroke(1, 1, Tool.HIGHLIGHTER, 0, 10f, listOf(Point(0f, 0f), Point(200f, 0f)), "")
        // 20 units off the centre line is still on the painted highlight (half width 25)
        assertTrue(Eraser.hits(mark, 100f, 20f, 2f))
        val pieces = Eraser.split(mark, 100f, 0f, 5f)
        assertEquals(2, pieces.size)
        assertTrue(pieces.flatten().all { kotlin.math.abs(it.x - 100f) > 30f })
    }

    @Test fun pictureNameSurvivesSaving() {
        val file = File.createTempFile("image", ".qlm").apply { delete(); deleteOnExit() }
        val image = stroke(1, Tool.IMAGE, "img-1.png")
        Journal(file).append(Op.Commit(Change(emptyList(), listOf(image))))
        assertEquals(listOf(image), Journal(file).load().strokes())
    }
}
