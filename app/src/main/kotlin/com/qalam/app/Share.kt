package com.qalam.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.qalam.app.core.Library
import com.qalam.app.core.Notebook
import java.io.File
import java.io.OutputStream

private fun safe(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\n]"), " ").trim().take(80).ifEmpty { "qalam" }

/**
 * Writes a copy aside and offers it to any app on the device (WhatsApp, mail, Drive, Bluetooth).
 * The other app may only read that copy.
 */
internal fun shareFile(context: Context, name: String, extension: String, mime: String, write: (OutputStream) -> Unit) {
    val app = context.applicationContext
    Toast.makeText(app, L("بجهّز الملف...", "Preparing the file..."), Toast.LENGTH_SHORT).show()
    io.execute {
        val result = runCatching {
            val folder = File(app.cacheDir, "share").apply { mkdirs() }
            // copies older than a day have been sent long ago
            folder.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
            val file = File(folder, safe(name) + "." + extension)
            file.outputStream().use(write)
            FileProvider.getUriForFile(app, app.packageName + ".share", file)
        }
        app.mainExecutor.execute {
            result.mapCatching { uri ->
                val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = ClipData.newRawUri("", uri)
                app.startActivity(Intent.createChooser(send, L("مشاركة", "Share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Toast.makeText(app, L("تعذرت المشاركة: ${it.message}", "Could not share: ${it.message}"), Toast.LENGTH_LONG).show() }
        }
    }
}

/** What of a notebook can be sent: the pages with their writing, the file it came from, and its sound. */
@Composable
internal fun ShareNotebook(library: Library, notebook: Notebook, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val pdf = library.pdfFile(notebook.id)
    val html = library.htmlFile(notebook.id)
    fun send(file: File, mime: String, name: String = notebook.title) =
        shareFile(context, name, file.extension, mime) { out -> file.inputStream().use { it.copyTo(out) } }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(L("مشاركة «${notebook.title}»", "Share «${notebook.title}»")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!library.isHtml(notebook.id)) TextButton({
                    close()
                    shareFile(context, notebook.title, "pdf", "application/pdf") { Pdf.export(library, notebook, it) }
                }) { Text(L("PDF بالكتابة", "PDF with the writing")) }
                if (pdf.isFile) TextButton({ close(); send(pdf, "application/pdf", notebook.title + L(" - الأصلي", " - original")) }) { Text(L("الملف الأصلي", "Original file")) }
                if (html.isFile) TextButton({ close(); send(html, "text/html") }) { Text(L("الملف التفاعلي", "Interactive file")) }
                library.audioFiles(notebook.id).forEach { sound ->
                    TextButton({ close(); send(sound, "audio/*", notebook.title + " - " + sound.nameWithoutExtension) }) { Text(L("صوت: ${sound.name}", "Sound: ${sound.name}")) }
                }
            }
        },
        confirmButton = { TextButton(close) { Text(L("إغلاق", "Close")) } },
    )
}
