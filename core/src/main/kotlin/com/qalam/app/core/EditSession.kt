package com.qalam.app.core

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * One visit to a notebook. Writing is saved as it happens, so a crash loses nothing; a copy of how
 * the notebook was on the way in lets the person leave without keeping the changes.
 *
 * The imported PDF or HTML file (source.*) is never written to, so it is not copied.
 * All calls must come from the thread that writes the pages, so they run after pending writes.
 */
class EditSession(private val notebook: File, private val backup: File) {
    private var files: Set<String> = emptySet()

    fun begin() {
        backup.deleteRecursively()
        check(backup.mkdirs()) { "cannot create $backup" }
        files = names(notebook)
        files.filter(::edited).forEach { File(notebook, it).copyTo(File(backup, it)) }
    }

    /** True when the writing, the pages or the attached sounds differ from the way in. */
    fun changed(): Boolean {
        val now = names(notebook)
        if (now.filter(::sound).toSet() != files.filter(::sound).toSet()) return true
        if (!bytes(File(notebook, META)).contentEquals(bytes(File(backup, META)))) return true
        // compared by what is on the page, because a long history may be shortened without any change
        return (now + files).filter(::page).any {
            Journal(File(notebook, it)).load().strokes() != Journal(File(backup, it)).load().strokes()
        }
    }

    /** The changes stay. */
    fun keep() {
        backup.deleteRecursively()
    }

    /** Puts the notebook back the way it was on the way in. */
    fun discard() {
        check(backup.isDirectory) { "no copy to return to" }
        (backup.listFiles() ?: emptyArray()).forEach { copy ->
            val temp = File(notebook, copy.name + ".tmp")
            copy.copyTo(temp, overwrite = true)
            Files.move(temp.toPath(), File(notebook, copy.name).toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
        (names(notebook) - files).forEach { File(notebook, it).delete() }
        backup.deleteRecursively()
    }

    private fun names(dir: File) = (dir.listFiles() ?: emptyArray()).filter { it.isFile }.map { it.name }.toSet()
    private fun bytes(file: File) = if (file.isFile) file.readBytes() else ByteArray(0)
    private fun page(name: String) = name.startsWith("p") && name.endsWith(".qlm")
    private fun sound(name: String) = name.startsWith("audio")
    private fun edited(name: String) = name == META || page(name)

    private companion object { const val META = "meta" }
}
