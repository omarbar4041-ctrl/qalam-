package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CoreTest {
    private fun stroke(page: Page, vararg xy: Pair<Float, Float>, tool: Tool = Tool.INK) =
        page.newId().let { id -> Stroke(id, id, tool, -1, 2f, xy.map { Point(it.first, it.second) }) }

    private fun add(page: Page, s: Stroke) = page.commit(Change(emptyList(), listOf(s)))
    private fun temp() = File.createTempFile("page", ".qlm").apply { delete(); deleteOnExit() }

    @Test fun undoRedo() {
        val page = Page()
        add(page, stroke(page, 0f to 0f, 10f to 0f))
        assertTrue(page.undo())
        assertTrue(page.strokes().isEmpty())
        assertTrue(page.redo())
        assertEquals(1, page.strokes().size)
        assertFalse(page.redo())
    }

    @Test fun newStrokeClearsRedo() {
        val page = Page()
        add(page, stroke(page, 0f to 0f))
        page.undo()
        add(page, stroke(page, 1f to 1f))
        assertFalse(page.canRedo)
    }

    @Test fun partialEraseSplitsAndOneUndoRestores() {
        val page = Page()
        val line = stroke(page, 0f to 0f, 100f to 0f)
        add(page, line)
        val session = EraseSession(page, partial = true, highlighterOnly = false)
        assertTrue(session.erase(50f, 0f, 5f))
        page.commit(session.result())
        assertEquals(2, page.strokes().size)
        assertTrue(page.strokes().all { s -> s.points.none { it.x in 45.5f..54.5f } })
        page.undo()
        assertEquals(listOf(line), page.strokes())
    }

    @Test fun wholeEraseAndHighlighterOnly() {
        val page = Page()
        add(page, stroke(page, 0f to 0f, 100f to 0f))
        add(page, stroke(page, 0f to 0f, 100f to 0f, tool = Tool.HIGHLIGHTER))
        val session = EraseSession(page, partial = false, highlighterOnly = true)
        session.erase(50f, 0f, 5f)
        page.commit(session.result())
        assertEquals(listOf(Tool.INK), page.strokes().map { it.tool })
    }

    @Test fun dotSurvivesSmoothingAndCanBeErased() {
        assertEquals(Point(3f, 4f), Smoother(1f).add(Point(3f, 4f)))
        val page = Page()
        val dot = stroke(page, 3f to 4f)
        assertEquals(1, Eraser.split(dot, 100f, 100f, 2f).size)
        assertEquals(0, Eraser.split(dot, 3f, 4f, 2f).size)
    }

    @Test fun predictionIsCapped() {
        val p = Predictor.predict(Point(0f, 0f), 0, Point(100f, 0f), 4)!!
        assertEquals(120f, p.x, 0.01f)
        assertNull(Predictor.predict(Point(0f, 0f), 0, Point(1f, 0f), 0))
    }

    @Test fun journalRoundTripIncludingUndo() {
        val file = temp()
        val journal = Journal(file)
        val page = Page()
        val a = stroke(page, 0f to 0f, 1f to 1f)
        val b = stroke(page, 2f to 2f)
        journal.append(Op.Commit(Change(emptyList(), listOf(a))))
        journal.append(Op.Commit(Change(emptyList(), listOf(b))))
        journal.append(Op.Undo)
        val loaded = journal.load()
        assertEquals(listOf(a), loaded.strokes())
        assertTrue(loaded.canRedo)
        assertTrue(loaded.nextId > b.id)
    }

    @Test fun truncatedTailLosesOnlyLastStroke() {
        val file = temp()
        val journal = Journal(file)
        val page = Page()
        val a = stroke(page, 0f to 0f)
        journal.append(Op.Commit(Change(emptyList(), listOf(a))))
        journal.append(Op.Commit(Change(emptyList(), listOf(stroke(page, 1f to 1f)))))
        file.writeBytes(file.readBytes().dropLast(3).toByteArray())
        assertEquals(listOf(a), journal.load().strokes())
        // writing continues cleanly after recovery
        val c = stroke(page, 5f to 5f)
        journal.append(Op.Commit(Change(emptyList(), listOf(c))))
        assertEquals(listOf(a, c), journal.load().strokes())
        File(file.path + ".damaged").delete()
    }

    @Test fun fiveThousandStrokes() {
        val page = Page()
        repeat(5000) { i -> add(page, stroke(page, 0f to i.toFloat() * 10, 50f to i.toFloat() * 10)) }
        val session = EraseSession(page, partial = false, highlighterOnly = false)
        assertTrue(session.erase(25f, 100f, 2f))
        page.commit(session.result())
        assertEquals(4999, page.strokes().size)
    }
}
