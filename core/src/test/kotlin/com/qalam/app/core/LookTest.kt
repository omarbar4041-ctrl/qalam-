package com.qalam.app.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class LookTest {
    @Test fun lineTypeAndBackgroundSurviveSaving() {
        val dir = Files.createTempDirectory("look").toFile()
        val journal = Journal(java.io.File(dir, "p1.qlm"))
        val stroke = Stroke(1, 1, Tool.BALLPOINT, -1, 2f, listOf(Point(1f, 2f), Point(3f, 4f)), style = LINE_DOTTED)
        journal.append(Op.Commit(Change(emptyList(), listOf(stroke))))
        assertEquals(listOf(stroke), journal.load().strokes())
        val library = Library(dir)
        val book = library.create("x", "", Paper.WHITE)
        val changed = library.setLook(book, 0, false) { it.copy(bg = "graph", fill = -5, fillType = 3, grid = true) }
        assertEquals(changed.pages, library.list().first { it.id == book.id }.pages)
    }
}
