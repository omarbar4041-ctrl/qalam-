package com.qalam.app.core

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditSessionTest {
    private val root = Files.createTempDirectory("session").toFile()
    private val library = Library(File(root, "notebooks"))
    private val pdf = "%PDF-1.4 original".toByteArray()
    private var notebook = library.create("lesson", "", Paper.WHITE)

    init {
        library.pdfFile(notebook.id).writeBytes(pdf)
        notebook = library.addPage(notebook, 0, Paper.WHITE)
    }

    @AfterTest fun clean() { root.deleteRecursively() }

    private fun session() = EditSession(library.dir(notebook.id), File(root, "session")).apply { begin() }
    private fun journal(page: Int) = Journal(library.journalFile(notebook.id, notebook.pages[page].id))
    private fun write(page: Int, id: Long) = journal(page).append(
        Op.Commit(Change(emptyList(), listOf(Stroke(id, id, Tool.BALLPOINT, -1, 2f, listOf(Point(1f, 1f, 1f, 0f)))))),
    )
    private fun written(page: Int) = journal(page).load().strokes().map { it.id }

    @Test fun nothingWrittenIsNoChange() {
        write(0, 1)
        assertFalse(session().changed())
    }

    @Test fun undoneWritingIsNoChange() {
        val s = session()
        write(0, 1)
        journal(0).append(Op.Undo)
        assertFalse(s.changed())
    }

    @Test fun keepingLeavesEveryPageAndReopeningContinues() {
        val s = session()
        write(0, 1)
        write(1, 2)
        assertTrue(s.changed())
        s.keep()
        val again = session()
        assertEquals(listOf(1L), written(0))
        assertEquals(listOf(2L), written(1))
        assertFalse(again.changed())
        assertEquals(1, library.list().size)
    }

    @Test fun discardingReturnsEveryPageAndThePageList() {
        write(0, 1)
        val s = session()
        write(0, 2)
        write(1, 3)
        library.addPage(notebook, 1, Paper.WHITE)
        assertTrue(s.changed())
        s.discard()
        assertEquals(listOf(1L), written(0))
        assertEquals(emptyList(), written(1))
        assertEquals(2, library.list().single().pages.size)
    }

    @Test fun discardingBringsBackADeletedPage() {
        write(1, 5)
        val s = session()
        library.deletePage(notebook, 1)
        s.discard()
        assertEquals(listOf(5L), written(1))
        assertEquals(2, library.list().single().pages.size)
    }

    @Test fun theOriginalFileIsNeverTouched() {
        val s = session()
        write(0, 1)
        s.discard()
        assertContentEquals(pdf, library.pdfFile(notebook.id).readBytes())
        val kept = session()
        write(0, 1)
        kept.keep()
        assertContentEquals(pdf, library.pdfFile(notebook.id).readBytes())
    }

    @Test fun nothingIsWrittenInsideAZone() {
        val zones = NoWriteZones()
        zones.put("circle", 100f, 100f, 40f)
        assertTrue(zones.covers(100f, 100f))
        assertTrue(zones.covers(128f, 128f))
        assertFalse(zones.covers(141f, 100f))
        zones.remove("circle")
        assertFalse(zones.covers(100f, 100f))
    }
}
