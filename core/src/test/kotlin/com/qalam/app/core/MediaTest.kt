package com.qalam.app.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaTest {
    private val mp3 = "ID3".toByteArray() + ByteArray(40) { it.toByte() }

    @Test fun recognisesCommonSoundFiles() {
        assertEquals("mp3", Media.audioExtension(mp3))
        assertEquals("wav", Media.audioExtension("RIFF1234WAVEfmt ".toByteArray()))
        assertEquals("m4a", Media.audioExtension(byteArrayOf(0, 0, 0, 24) + "ftypM4A ".toByteArray()))
        assertEquals("ogg", Media.audioExtension("OggS....".toByteArray()))
        assertNull(Media.audioExtension("<html>".toByteArray()))
        assertNull(Media.audioExtension("%PDF-1.7".toByteArray()))
    }

    private fun deflate(data: ByteArray): ByteArray {
        val d = Deflater()
        d.setInput(data); d.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (!d.finished()) out.write(buffer, 0, d.deflate(buffer))
        return out.toByteArray()
    }

    private fun pdfWith(vararg streams: Pair<String, ByteArray>): File {
        val out = ByteArrayOutputStream()
        out.write("%PDF-1.7\n".toByteArray())
        streams.forEachIndexed { i, (dict, body) ->
            out.write("${i + 1} 0 obj\n<< /Type /EmbeddedFile $dict /Length ${body.size} >>\nstream\n".toByteArray())
            out.write(body)
            out.write("\nendstream\nendobj\n".toByteArray())
        }
        out.write("%%EOF".toByteArray())
        return File.createTempFile("att", ".pdf").apply { writeBytes(out.toByteArray()); deleteOnExit() }
    }

    @Test fun findsPlainAndCompressedSoundInAPdf() {
        val pdf = pdfWith("" to mp3, "/Filter /FlateDecode" to deflate("RIFF1234WAVEfmt ".toByteArray()))
        val found = Media.audioIn(pdf)
        assertEquals(listOf("mp3", "wav"), found.map { it.first })
        assertEquals(mp3.toList(), found[0].second.toList())
    }

    @Test fun ignoresOtherAttachments() {
        val pdf = pdfWith("/Filter /FlateDecode" to deflate("just a text file".toByteArray()))
        assertEquals(0, Media.audioIn(pdf).size)
    }
}
