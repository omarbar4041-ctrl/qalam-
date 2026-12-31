package com.qalam.app.core

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** All notebooks, snippets and books in one zip file. */
object Backup {
    private val folders = listOf("notebooks", "snippets", "books")

    fun write(root: File, out: OutputStream, only: List<String> = folders) {
        ZipOutputStream(out.buffered()).use { zip ->
            for (folder in only) {
                File(root, folder).walkTopDown()
                    .filter { it.isFile && !it.name.endsWith(".tmp") && !it.name.endsWith(".damaged") }
                    .forEach { file ->
                        zip.putNextEntry(ZipEntry(file.relativeTo(root).invariantSeparatorsPath))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
            }
        }
    }

    /**
     * Adds what is missing and never overwrites an existing notebook or snippet.
     * Everything is unpacked aside first, so a broken file changes nothing.
     * Returns the number of notebooks added.
     */
    fun restore(root: File, input: InputStream, work: File): Int {
        work.deleteRecursively()
        try {
            val base = work.apply { mkdirs() }.canonicalPath + File.separator
            var entries = 0
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val target = File(work, entry.name)
                    require(target.canonicalPath.startsWith(base) && entry.name.substringBefore('/') in folders) {
                        "Not a Qalam backup"
                    }
                    if (entry.isDirectory) continue
                    target.parentFile!!.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                    entries++
                }
            }
            require(entries > 0) { "Not a Qalam backup" }
            var added = 0
            for (folder in folders) {
                for (item in File(work, folder).listFiles() ?: emptyArray()) {
                    val target = File(File(root, folder).apply { mkdirs() }, item.name)
                    if (target.exists()) continue
                    check(item.renameTo(target)) { "Could not restore ${item.name}" }
                    if (folder == "notebooks") added++
                }
            }
            return added
        } finally {
            work.deleteRecursively()
        }
    }
}
