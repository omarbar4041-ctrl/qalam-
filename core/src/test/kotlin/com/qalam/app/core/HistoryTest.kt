package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class HistoryTest {
    private fun temp() = File.createTempFile("history", ".qlm").apply { delete(); deleteOnExit() }

    private fun line(id: Long, y: Float) = Stroke(id, id, Tool.INK, -1, 2f, listOf(Point(0f, y), Point(100f, y)))

    private fun write(journal: Journal, page: Page, change: Change) {
        page.commit(change)
        journal.append(Op.Commit(change))
    }

    @Test fun longHistoryIsShortenedWithoutLosingWriting() {
        val file = temp()
        val journal = Journal(file)
        val page = Page()
        repeat(600) { write(journal, page, Change(emptyList(), listOf(line(page.newId(), it * 10f)))) }
        repeat(100) { write(journal, page, Change(listOf(page.strokes().first()), emptyList())) }
        val before = file.length()
        val loaded = journal.load()
        assertEquals(page.strokes(), loaded.strokes())
        assertTrue(file.length() < before)
        // the shortened file reads the same and still undoes the last steps only
        val again = journal.load()
        assertEquals(page.strokes(), again.strokes())
        var steps = 0
        while (again.undo()) { steps++; assertTrue(page.undo()) }
        assertEquals(Page.UNDO_LIMIT, steps)
        assertEquals(page.strokes(), again.strokes())
        assertFalse(File(file.path + ".tmp").exists())
    }

    @Test fun nothingIsRewrittenWhileRedoIsPossible() {
        val file = temp()
        val journal = Journal(file)
        val page = Page()
        repeat(500) { write(journal, page, Change(emptyList(), listOf(line(page.newId(), it * 10f)))) }
        journal.append(Op.Undo)
        val before = file.length()
        assertTrue(journal.load().canRedo)
        assertEquals(before, file.length())
    }

    @Test fun erasingReportsOnlyTheChangedArea() {
        val page = Page()
        page.commit(Change(emptyList(), listOf(line(page.newId(), 0f), line(page.newId(), 500f))))
        val session = EraseSession(page, partial = true, highlighterOnly = false)
        assertNull(session.takeDirty())
        assertTrue(session.erase(50f, 0f, 5f))
        val area = session.takeDirty()!!
        assertTrue(area.bottom < 100f)
        assertEquals(2, session.visible(area).size)
        assertNull(session.takeDirty())
    }

    @Test fun notebookTakesAnyName() {
        val root = java.nio.file.Files.createTempDirectory("lib").toFile().apply { deleteOnExit() }
        val lib = Library(root)
        val n = lib.create("old", "", Paper.WHITE)
        val named = lib.rename(n, "  ملف ١ / test & \"x\" 😀  ")
        assertEquals("ملف ١ / test & \"x\" 😀", named.title)
        assertEquals(named.title, lib.list().first { it.id == n.id }.title)
        assertEquals(named, lib.rename(named, "   "))
    }
}
