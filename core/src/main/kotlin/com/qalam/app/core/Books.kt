package com.qalam.app.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class NodeKind { SERIES, BOOK, PART, CHAPTER, SCENE, NOTE }

enum class Status { DRAFT, REVIEW, READY, PUBLISHED }

/** One level of a work. The order of siblings is their order in [Work.nodes]. */
data class Node(
    val id: String, val parent: String, val kind: NodeKind, val title: String,
    val status: Status = Status.DRAFT, val tags: String = "", val summary: String = "",
    val goal: Int = 0, val trashed: Boolean = false,
)

/** A remark on a stretch of the text. It remembers the words themselves, so it follows them as the text moves. */
data class Comment(val at: Int, val quote: String, val note: String) {
    /** Where the words are now (the occurrence nearest the old place), or -1 when they were changed. */
    fun find(text: String): Int {
        if (quote.isEmpty()) return -1
        val before = text.lastIndexOf(quote, at)
        val after = text.indexOf(quote, at)
        return when {
            before < 0 -> after
            after < 0 -> before
            else -> if (at - before <= after - at) before else after
        }
    }
}

/** Something that happens in the story. [time] is written any way the writer likes; the order is theirs. */
data class Event(val time: String, val what: String, val node: String = "")

/** A series, a book standing alone, or a single note: everything under one root. */
data class Work(val id: String, val nodes: List<Node>) {
    val root get() = nodes.first { it.parent.isEmpty() }
    fun node(id: String) = nodes.firstOrNull { it.id == id }
    fun children(id: String) = nodes.filter { it.parent == id && !it.trashed }

    /** The node and everything under it, in reading order. */
    fun tree(id: String = root.id, depth: Int = 0): List<Pair<Node, Int>> {
        val n = node(id) ?: return emptyList()
        return listOf(n to depth) + children(id).flatMap { tree(it.id, depth + 1) }
    }

    /** Position among siblings of the same kind, counted from 1. Chapters are counted through the whole book. */
    fun number(n: Node): Int {
        if (n.kind != NodeKind.CHAPTER) return children(n.parent).filter { it.kind == n.kind }.indexOfFirst { it.id == n.id } + 1
        var top = n
        while (top.kind != NodeKind.BOOK) top = node(top.parent) ?: break
        return tree(top.id).map { it.first }.filter { it.kind == NodeKind.CHAPTER }.indexOfFirst { it.id == n.id } + 1
    }
}

/**
 * One directory per work: "index", one text file per node, and a history folder.
 * Every write goes to a temporary file first, so a crash leaves the old file whole.
 */
class Books(private val dir: File) {
    fun newId() = java.util.UUID.randomUUID().toString().replace("-", "").take(16)

    private fun home(work: String) = File(dir, work).apply { mkdirs() }
    private fun textFile(work: String, node: String) = File(home(work), "$node.txt")
    private fun historyDir(work: String, node: String) = File(home(work), "history/$node")

    fun list(): List<Work> = (dir.listFiles() ?: emptyArray())
        .mapNotNull { runCatching { read(it.name) }.getOrNull() }
        .sortedByDescending { modified(it.id) }

    fun modified(work: String): Long = home(work).listFiles()?.maxOfOrNull { it.lastModified() } ?: 0L

    fun create(kind: NodeKind, title: String): Work {
        val id = newId()
        return Work(id, listOf(Node(id, "", kind, title))).also(::save)
    }

    fun add(work: Work, parent: String, kind: NodeKind, title: String): Pair<Work, Node> {
        val node = Node(newId(), parent, kind, title)
        return Work(work.id, work.nodes + node).also(::save) to node
    }

    fun change(work: Work, node: String, edit: (Node) -> Node): Work =
        Work(work.id, work.nodes.map { if (it.id == node) edit(it) else it }).also(::save)

    /** Moves a node one place up or down among its visible siblings. */
    fun move(work: Work, node: String, by: Int): Work {
        val n = work.node(node) ?: return work
        val siblings = work.children(n.parent)
        val other = siblings.getOrNull(siblings.indexOfFirst { it.id == node } + by) ?: return work
        val nodes = work.nodes.toMutableList()
        val a = nodes.indexOfFirst { it.id == node }
        val b = nodes.indexOfFirst { it.id == other.id }
        nodes[a] = other
        nodes[b] = n
        return Work(work.id, nodes).also(::save)
    }

    /** Puts a node where a sibling of the same parent is now. */
    fun moveTo(work: Work, node: String, target: String): Work {
        val n = work.node(node) ?: return work
        val to = work.children(n.parent).indexOfFirst { it.id == target }
        val from = work.children(n.parent).indexOfFirst { it.id == node }
        if (to < 0 || from < 0) return work
        var result = work
        repeat(kotlin.math.abs(to - from)) { result = move(result, node, if (to > from) 1 else -1) }
        return result
    }

    fun comments(work: String, node: String): List<Comment> {
        val file = File(home(work), "$node.notes")
        if (!file.isFile) return emptyList()
        return DataInputStream(file.inputStream().buffered()).use { i -> List(i.readInt()) { Comment(i.readInt(), i.readUTF(), i.readUTF()) } }
    }

    fun setComments(work: String, node: String, comments: List<Comment>) {
        val bytes = java.io.ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(comments.size)
            for (c in comments) { out.writeInt(c.at); out.writeUTF(c.quote.take(2000)); out.writeUTF(c.note.take(5000)) }
        }
        atomic(File(home(work), "$node.notes"), bytes.toByteArray())
    }

    fun events(work: String): List<Event> {
        val file = File(home(work), "timeline")
        if (!file.isFile) return emptyList()
        return DataInputStream(file.inputStream().buffered()).use { i -> List(i.readInt()) { Event(i.readUTF(), i.readUTF(), i.readUTF()) } }
    }

    fun setEvents(work: String, events: List<Event>) {
        val bytes = java.io.ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(events.size)
            for (e in events) { out.writeUTF(e.time.take(200)); out.writeUTF(e.what.take(5000)); out.writeUTF(e.node) }
        }
        atomic(File(home(work), "timeline"), bytes.toByteArray())
    }

    fun cover(work: String): File? = File(home(work), "cover.jpg").takeIf { it.isFile }
    fun setCover(work: String, jpeg: ByteArray) = atomic(File(home(work), "cover.jpg"), jpeg)

    fun text(work: String, node: String): String = textFile(work, node).let { if (it.isFile) it.readText() else "" }

    /**
     * Saves the text. The text it replaces is kept as a version when the last version is older than
     * [every] milliseconds, or when a large part of it is about to disappear.
     */
    @Synchronized
    fun write(work: String, node: String, text: String, now: Long = System.currentTimeMillis(), every: Long = 5 * 60_000L) {
        val old = text(work, node)
        if (old == text) return
        val last = versions(work, node).firstOrNull()?.first ?: 0L
        if (old.isNotEmpty() && (now - last >= every || old.length - text.length > 200)) keep(work, node, old, now)
        atomic(textFile(work, node), text)
    }

    /** Keeps [text] as a version of the node, never over an existing one. */
    fun keep(work: String, node: String, text: String, now: Long = System.currentTimeMillis()) {
        val folder = historyDir(work, node).apply { mkdirs() }
        var at = now
        while (File(folder, "$at.txt").exists()) at++
        atomic(File(folder, "$at.txt"), text)
    }

    /** Newest first: time and file. */
    fun versions(work: String, node: String): List<Pair<Long, File>> =
        (historyDir(work, node).listFiles() ?: emptyArray())
            .mapNotNull { f -> f.name.removeSuffix(".txt").toLongOrNull()?.takeIf { f.name.endsWith(".txt") }?.let { it to f } }
            .sortedByDescending { it.first }

    fun delete(work: String) {
        File(dir, work).deleteRecursively()
    }

    fun words(work: Work, node: String = work.root.id): Int =
        work.tree(node).sumOf { Words.count(text(work.id, it.first.id)) }

    @Synchronized
    fun save(work: Work) {
        val bytes = java.io.ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(1)
            out.writeInt(work.nodes.size)
            for (n in work.nodes) {
                out.writeUTF(n.id); out.writeUTF(n.parent); out.writeByte(n.kind.ordinal)
                out.writeUTF(n.title.take(500)); out.writeByte(n.status.ordinal); out.writeUTF(n.tags.take(1000))
                out.writeUTF(n.summary.take(5000)); out.writeInt(n.goal); out.writeBoolean(n.trashed)
            }
        }
        atomic(File(home(work.id), "index"), bytes.toByteArray())
    }

    fun read(id: String): Work = DataInputStream(File(File(dir, id), "index").inputStream().buffered()).use { i ->
        require(i.readInt() == 1)
        Work(id, List(i.readInt()) {
            Node(i.readUTF(), i.readUTF(), NodeKind.entries[i.readByte().toInt()], i.readUTF(),
                Status.entries[i.readByte().toInt()], i.readUTF(), i.readUTF(), i.readInt(), i.readBoolean())
        })
    }

    private fun atomic(file: File, text: String) = atomic(file, text.toByteArray())

    private fun atomic(file: File, bytes: ByteArray) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
