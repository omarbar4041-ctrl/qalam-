package com.qalam.app.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupTest {
    private fun temp() = Files.createTempDirectory("backup").toFile()
    private fun restore(root: File, bytes: ByteArray) = Backup.restore(root, ByteArrayInputStream(bytes), File(temp(), "work"))

    @Test fun roundTripNeverOverwrites() {
        val source = temp()
        val library = Library(File(source, "notebooks"))
        val n = library.create("a", "b", Paper.WHITE)
        val bytes = ByteArrayOutputStream().also { Backup.write(source, it) }.toByteArray()

        val target = temp()
        assertEquals(1, restore(target, bytes))
        val restored = Library(File(target, "notebooks"))
        assertEquals(listOf(n), restored.list())
        restored.save(n.copy(title = "edited"))
        assertEquals(0, restore(target, bytes))
        assertEquals("edited", restored.list().single().title)
    }

    @Test fun rejectsForeignAndEscapingFiles() {
        for (name in listOf("../evil", "notebooks/../../evil", "other/file")) {
            val bytes = ByteArrayOutputStream().also { out ->
                ZipOutputStream(out).use { it.putNextEntry(ZipEntry(name)); it.write(1); it.closeEntry() }
            }.toByteArray()
            assertThrows(IllegalArgumentException::class.java) { restore(temp(), bytes) }
        }
        assertThrows(IllegalArgumentException::class.java) { restore(temp(), "junk".toByteArray()) }
    }
}
