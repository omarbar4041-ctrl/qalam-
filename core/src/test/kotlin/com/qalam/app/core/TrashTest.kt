package com.qalam.app.core

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashTest {
    @Test fun deletedNotebooksAndPagesComeBack() {
        val library = Library(File(Files.createTempDirectory("lib").toFile(), "notebooks"))
        var n = library.create("a", "", Paper.WHITE)
        n = library.addPage(n, 0, Paper.WHITE)
        library.journalFile(n.id, n.pages[1].id).writeText("ink")
        library.trashPage(n, 1, "page")
        n = library.deletePage(n, 1)
        val page = library.trashed().single().first
        library.restoreTrashed(page.id)
        assertEquals("ink", library.journalFile(page.id, page.pages[0].id).readText())
        library.trash(n.id, now = 0)
        assertEquals(1, library.list().size)
        library.purge(30)
        assertTrue(library.trashed().isEmpty())
    }
}
