package com.qalam.app.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class Paper { WHITE, LINED, GRID, CALLIGRAPHY, BLACKBOARD, GREENBOARD, DOTS }

/** [aspect] is height / width. [pdfPage] is -1 when the page has no PDF behind it. */
data class PageInfo(
    val id: Long, val paper: Paper, val pdfPage: Int = -1, val aspect: Float = 1.414f, val title: String = "",
    /** Colour of the sheet: 0 is plain white, the others are the tinted papers. */
    val tint: Int = 0,
    /** A ready-made background ("name"), a picture from the device ("img:file"), or nothing. */
    val bg: String = "",
    /** A colour chosen for the whole page; 0 is none. */
    val fill: Int = 0,
    /** How [fill] is laid: 0 flat, 1 downwards, 2 sideways, 3 slanted, 4 from the middle. */
    val fillType: Int = 0,
    /** Squares drawn over the background. */
    val grid: Boolean = false,
)

/** A page with no fixed size: it goes on forever in every direction. */
val PageInfo.infinite get() = aspect <= 0f

data class Notebook(val id: String, val title: String, val folder: String, val pages: List<PageInfo>)

/** One directory per notebook: a "meta" index, one journal per page, and an optional source.pdf. */
class Library(private val root: File) {
    /** Shape of new blank pages: 0 is the endless page, 1.4142 is A4. */
    var newPageAspect = 0f

    /** Same, for pages added to a notebook made from a PDF. */
    var newPdfPageAspect = 1.4142f

    /** Colour of new blank pages. */
    var newTint = 0
    fun dir(id: String) = File(root, id).apply { mkdirs() }
    fun journalFile(notebook: String, page: Long) = File(dir(notebook), "p$page.qlm")
    fun pdfFile(notebook: String) = File(dir(notebook), "source.pdf")
    fun htmlFile(notebook: String) = File(dir(notebook), "source.html")
    /** Sound files that belong to the notebook, in the order they were added. */
    fun audioFiles(notebook: String): List<File> =
        (File(root, notebook).listFiles() ?: emptyArray()).filter { it.isFile && it.name.startsWith("audio") }.sortedBy { it.name }

    fun addAudio(notebook: String, extension: String, bytes: ByteArray): File {
        val dir = dir(notebook)
        var n = audioFiles(notebook).size + 1
        while (File(dir, "audio$n.$extension").exists()) n++
        return File(dir, "audio$n.$extension").also { it.writeBytes(bytes) }
    }

    /** An interactive page rather than sheets of paper. */
    fun isHtml(notebook: String) = File(File(root, notebook), "source.html").isFile

    fun list(): List<Notebook> = (root.listFiles() ?: emptyArray())
        .mapNotNull { runCatching { read(File(it, "meta"), it.name) }.getOrNull() }
        .sortedWith(compareBy<Notebook>({ it.folder }, { it.title }))

    /** The notebook already made from exactly this PDF, if there is one. */
    fun withPdf(file: File): Notebook? = withSource("source.pdf", file)
    fun withHtml(file: File): Notebook? = withSource("source.html", file)

    private fun withSource(name: String, file: File): Notebook? = list().firstOrNull {
        val own = File(File(root, it.id), name)
        own.isFile && own.length() == file.length() && sameBytes(own, file)
    }

    private fun sameBytes(a: File, b: File): Boolean = a.inputStream().buffered().use { x ->
        b.inputStream().buffered().use { y ->
            var same: Int
            do { same = x.read(); if (same != y.read()) return false } while (same != -1)
            true
        }
    }

    /** When something in the notebook was last written. */
    fun modified(n: Notebook): Long = (dir(n.id).listFiles() ?: emptyArray()).maxOfOrNull { it.lastModified() } ?: 0L

    fun search(query: String) = list().filter { query.isBlank() || query.trim() in it.title || query.trim() in it.folder }

    fun create(title: String, folder: String, paper: Paper, id: String = newNotebookId()): Notebook =
        Notebook(id, title, folder, listOf(PageInfo(1, paper, aspect = newPageAspect, tint = newTint))).also(::save)

    fun newNotebookId() = "n" + System.currentTimeMillis().toString(36) + (0..999).random()

    /** [like] is the page whose background the new one repeats. */
    fun addPage(n: Notebook, afterIndex: Int, paper: Paper, tint: Int = newTint, like: PageInfo? = null): Notebook {
        val id = (n.pages.maxOfOrNull { it.id } ?: 0) + 1
        val pages = n.pages.toMutableList().apply { add((afterIndex + 1).coerceIn(0, size), PageInfo(id, paper, aspect = if (n.pages.any { it.pdfPage >= 0 }) newPdfPageAspect else newPageAspect, tint = tint,
            bg = like?.bg ?: "", fill = like?.fill ?: 0, fillType = like?.fillType ?: 0, grid = like?.grid ?: false)) }
        return n.copy(pages = pages).also(::save)
    }

    fun duplicatePage(n: Notebook, index: Int): Notebook {
        val source = n.pages[index]
        val id = n.pages.maxOf { it.id } + 1
        journalFile(n.id, source.id).takeIf { it.exists() }?.copyTo(journalFile(n.id, id), overwrite = true)
        return n.copy(pages = n.pages.toMutableList().apply { add(index + 1, source.copy(id = id)) }).also(::save)
    }

    fun movePage(n: Notebook, from: Int, to: Int): Notebook {
        if (from !in n.pages.indices || to !in n.pages.indices || from == to) return n
        val pages = n.pages.toMutableList()
        pages.add(to, pages.removeAt(from))
        return n.copy(pages = pages).also(::save)
    }

    /** A second copy of a whole notebook, with everything in it. */
    fun duplicate(n: Notebook, title: String): Notebook {
        val id = newNotebookId()
        File(root, n.id).copyRecursively(File(root, id), overwrite = true)
        return n.copy(id = id, title = title).also(::save)
    }

    fun moveToFolder(n: Notebook, folder: String) = n.copy(folder = folder.trim()).also(::save)

    /** Any name the person wants; only its length is limited, to fit the file. */
    fun rename(n: Notebook, title: String): Notebook {
        val name = title.trim().take(200)
        return if (name.isEmpty()) n else n.copy(title = name).also(::save)
    }

    fun setTitle(n: Notebook, index: Int, title: String) =
        n.copy(pages = n.pages.mapIndexed { i, p -> if (i == index) p.copy(title = title.trim()) else p }).also(::save)

    /** The copy of a PDF page is a blank page with the same writing, because the PDF stays with its notebook. */
    fun copyPageTo(n: Notebook, index: Int, targetId: String): Notebook {
        val source = n.pages[index]
        val target = list().first { it.id == targetId }
        val id = (target.pages.maxOfOrNull { it.id } ?: 0) + 1
        val from = journalFile(n.id, source.id)
        if (from.exists()) {
            from.copyTo(journalFile(target.id, id), overwrite = true)
            Journal(from).load().strokes().filter { it.tool == Tool.IMAGE }.forEach { s ->
                val f = File(dir(n.id), s.text)
                val g = File(dir(target.id), s.text)
                if (f.exists() && !g.exists()) f.copyTo(g)
            }
        }
        val page = PageInfo(id, if (source.pdfPage >= 0) Paper.WHITE else source.paper, -1, source.aspect, source.title,
            if (source.pdfPage >= 0) 0 else source.tint, source.bg, source.fill, source.fillType, source.grid)
        if (source.bg.startsWith("img:")) {
            val f = File(dir(n.id), source.bg.drop(4))
            val g = File(dir(target.id), source.bg.drop(4))
            if (f.exists() && !g.exists()) f.copyTo(g)
        }
        return target.copy(pages = target.pages + page).also(::save)
    }

    fun setAspect(n: Notebook, index: Int, aspect: Float) =
        n.copy(pages = n.pages.mapIndexed { i, p -> if (i == index && p.pdfPage < 0) p.copy(aspect = aspect) else p }).also(::save)

    /** The colour of one page, or of every page that is not a PDF page. */
    fun setTint(n: Notebook, index: Int, tint: Int, all: Boolean = false) =
        n.copy(pages = n.pages.mapIndexed { i, p -> if ((all || i == index) && p.pdfPage < 0) p.copy(tint = tint) else p }).also(::save)

    /** Changes how one page, or every page that is not a PDF page, looks behind the writing. */
    fun setLook(n: Notebook, index: Int, all: Boolean, look: (PageInfo) -> PageInfo) =
        n.copy(pages = n.pages.mapIndexed { i, p -> if ((all || i == index) && p.pdfPage < 0) look(p) else p }).also(::save)

    fun setPaper(n: Notebook, index: Int, paper: Paper) =
        n.copy(pages = n.pages.mapIndexed { i, p -> if (i == index) p.copy(paper = paper) else p }).also(::save)

    /** A notebook always keeps at least one page. */
    fun deletePage(n: Notebook, index: Int): Notebook {
        if (n.pages.size <= 1 || index !in n.pages.indices) return n
        val result = n.copy(pages = n.pages.filterIndexed { i, _ -> i != index })
        save(result)
        journalFile(n.id, n.pages[index].id).delete()
        return result
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
    }

    /** Deleted notebooks wait here, whole, until restored or [purge]d. */
    private val bin get() = File(root.absoluteFile.parentFile, root.name + "-trash")

    fun trash(id: String, now: Long = System.currentTimeMillis()) {
        val from = File(root, id)
        if (!from.isDirectory) return
        File(from, "deleted").writeText(now.toString())
        bin.mkdirs()
        check(from.renameTo(File(bin, id))) { "Could not delete" }
    }

    /** Newest first: the notebook and when it was deleted. */
    fun trashed(): List<Pair<Notebook, Long>> = (bin.listFiles() ?: emptyArray())
        .mapNotNull { f -> runCatching { read(File(f, "meta"), f.name) to File(f, "deleted").readText().toLong() }.getOrNull() }
        .sortedByDescending { it.second }

    fun restoreTrashed(id: String) {
        val to = File(root, id)
        if (to.exists()) return
        root.mkdirs()
        if (File(bin, id).renameTo(to)) File(to, "deleted").delete()
    }

    fun erase(id: String) {
        File(bin, id).deleteRecursively()
    }

    /** Removes for good what was deleted more than [days] days ago. */
    fun purge(days: Int = 30, now: Long = System.currentTimeMillis()) =
        trashed().filter { now - it.second > days * 86_400_000L }.forEach { erase(it.first.id) }

    /** Puts a copy of one page in the bin, as a notebook of its own, before the page is removed. */
    fun trashPage(n: Notebook, index: Int, title: String) {
        val page = n.pages.getOrNull(index) ?: return
        val copy = Notebook(newNotebookId(), title.take(200), n.folder, listOf(page))
        dir(copy.id)
        // everything the page may point to: its writing, pictures and the file behind it
        dir(n.id).listFiles().orEmpty().filter { it.isFile }.forEach { f ->
            val otherPage = n.pages.any { it.id != page.id && journalFile(n.id, it.id).name == f.name }
            val unusedPdf = f.name == "source.pdf" && page.pdfPage < 0
            if (!otherPage && !unusedPdf && f.name != "meta" && !f.name.endsWith(".tmp")) f.copyTo(File(dir(copy.id), f.name), overwrite = true)
        }
        save(copy)
        trash(copy.id)
    }

    /** Written to a temporary file first, so a crash leaves the old index intact. */
    fun save(n: Notebook) {
        val tmp = File(dir(n.id), "meta.tmp")
        FileOutputStream(tmp).use { stream ->
            val out = DataOutputStream(stream)
            out.writeInt(4)
            out.writeUTF(n.title)
            out.writeUTF(n.folder)
            out.writeInt(n.pages.size)
            for (p in n.pages) {
                out.writeLong(p.id); out.writeByte(p.paper.ordinal); out.writeInt(p.pdfPage); out.writeFloat(p.aspect); out.writeUTF(p.title)
                out.writeByte(p.tint)
                out.writeUTF(p.bg); out.writeInt(p.fill); out.writeByte(p.fillType); out.writeBoolean(p.grid)
            }
            out.flush()
            stream.fd.sync()
        }
        Files.move(tmp.toPath(), File(dir(n.id), "meta").toPath(),
            StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun read(file: File, id: String): Notebook = DataInputStream(file.inputStream().buffered()).use { i ->
        val version = i.readInt()
        require(version in 1..4)
        val title = i.readUTF()
        val folder = i.readUTF()
        val pages = List(i.readInt()) {
            PageInfo(i.readLong(), Paper.entries[i.readByte().toInt()], i.readInt(), i.readFloat(),
                if (version >= 2) i.readUTF() else "").let { p -> if (version >= 3) p.copy(tint = i.readByte().toInt()) else p }
                .let { p -> if (version >= 4) p.copy(bg = i.readUTF(), fill = i.readInt(), fillType = i.readByte().toInt(), grid = i.readBoolean()) else p }
        }
        Notebook(id, title, folder, pages)
    }
}

/** Removes the writing from every page (pictures stay). Each page can undo it. Returns the pages changed. */
fun clearWriting(library: Library, notebook: Notebook): Int = notebook.pages.count { page ->
    val journal = Journal(library.journalFile(notebook.id, page.id))
    val writing = journal.load().strokes().filter { it.tool != Tool.IMAGE || it.isFill }
    if (writing.isNotEmpty()) journal.append(Op.Commit(Change(writing, emptyList())))
    writing.isNotEmpty()
}
