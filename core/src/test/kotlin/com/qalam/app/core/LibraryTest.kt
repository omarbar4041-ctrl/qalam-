package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class LibraryTest {
    private fun library() = Library(Files.createTempDirectory("lib").toFile().apply { deleteOnExit() })

    @Test fun createSearchAndReload() {
        val lib = library()
        val n = lib.create("المبتدأ والخبر", "نحو", Paper.LINED)
        assertEquals(listOf(n), lib.list())
        assertEquals(listOf(n), lib.search("نحو"))
        assertTrue(lib.search("بلاغة").isEmpty())
        lib.delete(n.id)
        assertTrue(lib.list().isEmpty())
    }

    @Test fun addAndDeletePages() {
        val lib = library()
        var n = lib.create("a", "b", Paper.WHITE)
        n = lib.addPage(n, 0, Paper.GRID)
        n = lib.addPage(n, 0, Paper.LINED)
        assertEquals(listOf(1L, 3L, 2L), n.pages.map { it.id })
        lib.journalFile(n.id, 3).writeText("x")
        n = lib.deletePage(n, 1)
        assertFalse(lib.journalFile(n.id, 3).exists())
        assertEquals(n, lib.list().single())
        n = lib.deletePage(lib.deletePage(n, 0), 0)
        assertEquals(1, n.pages.size)
    }

    @Test fun duplicateCopiesWriting() {
        val lib = library()
        var n = lib.create("a", "b", Paper.WHITE)
        lib.journalFile(n.id, 1).writeText("x")
        n = lib.duplicatePage(n, 0)
        assertEquals(listOf(1L, 2L), n.pages.map { it.id })
        assertEquals("x", lib.journalFile(n.id, 2).readText())
        assertEquals(Paper.GRID, lib.setPaper(n, 1, Paper.GRID).pages[1].paper)
    }

    @Test fun movingTitlingAndCopyingPages() {
        val lib = library()
        var a = lib.create("a", "f", Paper.WHITE)
        a = lib.addPage(a, 0, Paper.GRID)
        a = lib.setTitle(a, 1, " مقدمة ")
        a = lib.movePage(a, 1, 0)
        assertEquals(listOf(2L, 1L), a.pages.map { it.id })
        assertEquals("مقدمة", lib.list().first { it.id == a.id }.pages[0].title)
        lib.journalFile(a.id, 2).writeText("x")
        val b = lib.create("b", "f", Paper.WHITE)
        val copy = lib.copyPageTo(a, 0, b.id)
        assertEquals(2, copy.pages.size)
        assertEquals("x", lib.journalFile(b.id, 2).readText())
        assertEquals(Paper.GRID, copy.pages[1].paper)
    }

    @Test fun damagedNotebookDoesNotHideOthers() {
        val lib = library()
        val good = lib.create("a", "", Paper.WHITE)
        lib.dir("broken").resolve("meta").writeText("??")
        assertEquals(listOf(good), lib.list())
    }
}
