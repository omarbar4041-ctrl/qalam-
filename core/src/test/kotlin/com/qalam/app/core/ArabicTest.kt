package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ArabicTest {
    private val label = Stroke(1, 1, Tool.TEXT, 0, 30f, listOf(Point(0f, 0f), Point(100f, 40f)), "فَاعِلٌ")

    @Test fun textSurvivesSaving() {
        val file = File.createTempFile("text", ".qlm").apply { delete(); deleteOnExit() }
        Journal(file).append(Op.Commit(Change(emptyList(), listOf(label))))
        assertEquals(listOf(label), Journal(file).load().strokes())
    }

    @Test fun boxesAreErasedWhole() {
        assertTrue(Eraser.hits(label, 50f, 20f, 1f))
        assertTrue(Eraser.split(label, 50f, 20f, 1f).isEmpty())
    }

    @Test fun templatesStayOnThePage() {
        for (t in Template.entries) {
            val change = Templates.build(Page(), t, 100f)
            assertTrue(change.added.isNotEmpty())
            assertTrue(change.added.flatMap { it.points }.all { it.x in 0f..1000f })
        }
    }

    @Test fun snippetsAreCentredCopies() {
        val snippets = Snippets(Files.createTempDirectory("s").toFile())
        snippets.save("جدول", listOf(label))
        assertEquals(listOf("جدول"), snippets.list())
        val copy = snippets.insert("جدول", Page(), 500f, 500f).added.single()
        assertEquals(450f, copy.points[0].x, 0.001f)
        assertEquals(label.text, copy.text)
    }

    @Test fun chaptersSkipPauses() {
        val c = Chapters(1000)
        c.mark(1000, "1")
        c.pause(11000)
        c.resume(71000)
        c.mark(76000, "2")
        assertEquals("00:00 1\n00:15 2", c.text())
    }
}
