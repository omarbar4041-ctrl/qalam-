package com.qalam.app.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater

/** Recognises sound files by their first bytes, and finds the ones tucked inside a PDF. */
object Media {
    /** The usual extension of the sound file that starts with [b], or null when it is not one. */
    fun audioExtension(b: ByteArray, n: Int = b.size): String? {
        fun at(i: Int, text: String) = n >= i + text.length && text.indices.all { b[i + it].toInt() == text[it].code }
        return when {
            at(0, "ID3") -> "mp3"
            at(0, "RIFF") && at(8, "WAVE") -> "wav"
            at(0, "OggS") -> "ogg"
            at(0, "fLaC") -> "flac"
            at(0, "#!AMR") -> "amr"
            at(4, "ftyp") -> "m4a"
            n >= 2 && b[0] == 0xFF.toByte() && (b[1].toInt() and 0xF6) == 0xF0 -> "aac"
            n >= 2 && b[0] == 0xFF.toByte() && (b[1].toInt() and 0xE0) == 0xE0 -> "mp3"
            else -> null
        }
    }

    private fun find(data: ByteArray, text: String, from: Int, to: Int = data.size): Int {
        val p = text.toByteArray(Charsets.ISO_8859_1)
        var i = from
        while (i <= to - p.size) {
            var k = 0
            while (k < p.size && data[i + k] == p[k]) k++
            if (k == p.size) return i
            i++
        }
        return -1
    }

    private fun inflate(input: ByteArray): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        } catch (e: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    /**
     * Sound files embedded in [pdf] as attachments: the extension and the bytes of each.
     * Very large files are skipped, because they are read into memory.
     */
    fun audioIn(pdf: File, limit: Long = 40L * 1024 * 1024): List<Pair<String, ByteArray>> {
        if (pdf.length() > limit) return emptyList()
        val data = pdf.readBytes()
        val found = ArrayList<Pair<String, ByteArray>>()
        var at = 0
        while (true) {
            val mark = find(data, "/EmbeddedFile", at)
            if (mark < 0) break
            at = mark + 1
            // the dictionary is the one that holds the mark; its data follows the word "stream"
            val start = (find(data, "stream", mark)).takeIf { it >= 0 } ?: continue
            val dictionary = String(data, mark, start - mark, Charsets.ISO_8859_1)
            if (dictionary.contains("endobj")) continue
            var from = start + 6
            if (from < data.size && data[from] == '\r'.code.toByte()) from++
            if (from < data.size && data[from] == '\n'.code.toByte()) from++
            var end = find(data, "endstream", from).takeIf { it >= 0 } ?: continue
            while (end > from && (data[end - 1] == '\n'.code.toByte() || data[end - 1] == '\r'.code.toByte())) end--
            val raw = data.copyOfRange(from, end)
            val body = if (dictionary.contains("FlateDecode")) inflate(raw) ?: continue else raw
            val extension = audioExtension(body) ?: continue
            found.add(extension to body)
            at = end
        }
        return found
    }
}
