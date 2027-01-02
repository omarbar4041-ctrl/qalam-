package com.qalam.app

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/**
 * A file shared as a link (the "share" button of Google Drive or of a browser) is fetched here.
 * Only files that anyone with the link can open can be fetched; a private one has to be sent as a copy.
 */
object Links {
    fun first(text: String?): String? = Regex("https?://\\S+").find(text.orEmpty())?.value

    /** The address that gives the file itself, for the pages Google shows around a file. */
    fun direct(link: String): String {
        Regex("drive\\.google\\.com/(?:file/d/|open\\?id=|uc\\?(?:[^#]*&)?id=)([\\w-]+)").find(link)?.let {
            return "https://drive.usercontent.google.com/download?id=${it.groupValues[1]}&export=download&confirm=t"
        }
        Regex("docs\\.google\\.com/(document|spreadsheets|presentation)/d/([\\w-]+)").find(link)?.let {
            val (kind, id) = it.destructured
            return "https://docs.google.com/$kind/d/$id/export" + if (kind == "presentation") "/pdf" else "?format=pdf"
        }
        return link
    }

    private val endings = mapOf(
        "application/pdf" to "pdf", "text/html" to "html", "text/plain" to "txt", "image/jpeg" to "jpg", "image/png" to "png",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
    )

    /** Downloads into the cache under the file's own name. Fails when the link gives a web page instead. */
    fun fetch(context: Context, link: String): Uri {
        val address = direct(link)
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
        }
        try {
            check(connection.responseCode == 200) { L("الملف خاص. استخدم «إرسال نسخة» من Drive.") }
            val type = connection.contentType.orEmpty().substringBefore(';').trim().lowercase()
            // a Google page in place of the file means it asks for a sign-in
            check(!(type == "text/html" && "google.com" in address)) { L("الملف خاص. استخدم «إرسال نسخة» من Drive.") }
            val header = connection.getHeaderField("Content-Disposition").orEmpty()
            val named = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)
                ?.let { URLDecoder.decode(it, "UTF-8") }
                ?: Regex("filename=\"([^\"]+)\"").find(header)?.groupValues?.get(1)
                ?: Uri.parse(link).lastPathSegment
            var name = (named ?: L("ملف")).replace(Regex("[\\\\/:*?\"<>|]"), " ").takeLast(120)
            endings[type]?.let { if (!name.lowercase().endsWith(".$it")) name = "$name.$it" }
            val folder = File(context.cacheDir, "shared").apply { mkdirs() }
            folder.listFiles()?.forEach { it.delete() }
            val file = File(folder, name)
            connection.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        check(total < 300_000_000L) { L("الملف كبير جداً") }
                        out.write(buffer, 0, n)
                    }
                }
            }
            return Uri.fromFile(file)
        } finally {
            connection.disconnect()
        }
    }
}
