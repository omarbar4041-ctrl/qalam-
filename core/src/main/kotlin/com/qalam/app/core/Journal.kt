package com.qalam.app.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.CRC32

sealed interface Op {
    data class Commit(val change: Change) : Op
    data object Undo : Op
    data object Redo : Op
}

/**
 * Append-only page file. Record = [length][crc32][payload].
 * A half-written record (crash, empty battery) is detected and cut off on the next load.
 */
class Journal(private val file: File) {

    /** One lock for all journals: a read never sees the half-written end of a record being appended. */
    fun load(): Page = synchronized(lock) { loadLocked() }

    private fun loadLocked(): Page {
        val page = Page()
        if (!file.exists()) return page
        val bytes = file.readBytes()
        var offset = 0
        while (bytes.size - offset >= 8) {
            val header = ByteBuffer.wrap(bytes, offset, 8)
            val length = header.int
            val crc = header.int
            if (length <= 0 || length > bytes.size - offset - 8) break
            if (crcOf(bytes, offset + 8, length) != crc) break
            when (val op = decode(bytes.copyOfRange(offset + 8, offset + 8 + length))) {
                is Op.Commit -> page.commit(op.change)
                Op.Undo -> page.undo()
                Op.Redo -> page.redo()
            }
            offset += 8 + length
        }
        if (offset < bytes.size) {
            // keep a copy of the damaged file before trimming it
            file.copyTo(File(file.path + ".damaged"), overwrite = true)
            RandomAccessFile(file, "rw").use { it.setLength(offset.toLong()) }
        }
        page.compacted()?.let { runCatching { rewrite(it, page) } }
        return page
    }

    /** Replaces a long history with a short one. The old file stays unless the new one reads back the same. */
    private fun rewrite(changes: List<Change>, expected: Page) {
        val temp = File(file.path + ".tmp")
        try {
            FileOutputStream(temp).use { out ->
                val buffered = out.buffered()
                changes.forEach { buffered.write(record(Op.Commit(it))) }
                buffered.flush()
                out.fd.sync()
            }
            if (Journal(temp).loadLocked().strokes() == expected.strokes()) temp.renameTo(file)
        } finally {
            temp.delete()
        }
    }

    /** Blocking; call from a single background thread. */
    fun append(op: Op) = synchronized(lock) { appendLocked(op) }

    private fun appendLocked(op: Op) {
        val bytes = record(op)
        FileOutputStream(file, true).use {
            it.write(bytes)
            it.fd.sync()
        }
    }

    private fun record(op: Op): ByteArray {
        val payload = encode(op)
        return ByteBuffer.allocate(8 + payload.size)
            .putInt(payload.size).putInt(crcOf(payload, 0, payload.size)).put(payload).array()
    }

    private companion object { val lock = Any() }

    private fun crcOf(b: ByteArray, from: Int, length: Int) =
        CRC32().apply { update(b, from, length) }.value.toInt()

    private fun encode(op: Op): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            when (op) {
                is Op.Commit -> {
                    out.writeByte(1)
                    write(out, op.change.removed)
                    write(out, op.change.added)
                }
                Op.Undo -> out.writeByte(2)
                Op.Redo -> out.writeByte(3)
            }
        }
        return bytes.toByteArray()
    }

    private fun decode(payload: ByteArray): Op {
        val input = DataInputStream(ByteArrayInputStream(payload))
        return when (val type = input.readByte().toInt()) {
            1 -> Op.Commit(Change(read(input), read(input)))
            2 -> Op.Undo
            3 -> Op.Redo
            else -> error("Unknown record type $type")
        }
    }

    private fun write(out: DataOutputStream, strokes: List<Stroke>) {
        out.writeInt(strokes.size)
        for (s in strokes) {
            out.writeLong(s.id)
            out.writeLong(s.order)
            // the line type rides in the upper bits, so files written before it read as solid
            out.writeByte(s.tool.ordinal + s.style * 32)
            out.writeInt(s.color)
            out.writeFloat(s.width)
            out.writeInt(s.points.size)
            for (p in s.points) {
                out.writeFloat(p.x); out.writeFloat(p.y); out.writeFloat(p.pressure); out.writeFloat(p.tilt)
            }
            if (s.hasText) out.writeUTF(s.text)
        }
    }

    private fun read(input: DataInputStream): List<Stroke> = List(input.readInt()) {
        val id = input.readLong()
        val order = input.readLong()
        val code = input.readByte().toInt() and 0xFF
        val tool = Tool.entries[code % 32]
        val color = input.readInt()
        val width = input.readFloat()
        val points = List(input.readInt()) {
            Point(input.readFloat(), input.readFloat(), input.readFloat(), input.readFloat())
        }
        Stroke(id, order, tool, color, width, points, if (tool == Tool.TEXT || tool == Tool.IMAGE) input.readUTF() else "", code / 32)
    }
}
