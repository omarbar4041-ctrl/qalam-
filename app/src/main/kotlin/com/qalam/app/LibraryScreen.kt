package com.qalam.app

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.qalam.app.core.*
import java.io.File
import java.io.OutputStream

@Composable
fun Confirm(text: String, dismiss: () -> Unit, action: () -> Unit) = AlertDialog(
    onDismissRequest = dismiss,
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { dismiss(); action() }) { Text(L("حذف")) } },
    dismissButton = { TextButton(onClick = dismiss) { Text(L("إلغاء")) } },
)

/** Asks where to save, then writes on the IO thread (after any pending strokes). */
@Composable
fun rememberExporter(mime: String, write: (OutputStream) -> Unit): (String) -> Unit {
    val context = LocalContext.current.applicationContext
    val current by rememberUpdatedState(write)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val job = current
        io.execute {
            val result = runCatching { context.contentResolver.openOutputStream(uri)!!.use(job) }
            context.mainExecutor.execute {
                val text = result.fold({ L("تم التصدير") }, { L("فشل التصدير: ${it.message}", "Export failed: ${it.message}") })
                Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            }
        }
    }
    return { name -> launcher.launch(name) }
}

@Composable
fun App() {
    val context = LocalContext.current
    var splash by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(context.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE).getBoolean("splash", true))
    }
    Box(Modifier.fillMaxSize()) {
        AppBody()
        androidx.compose.animation.AnimatedVisibility(
            splash,
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(450)),
        ) { Splash { splash = false } }
    }
}

/** The opening picture: the logo fades in softly on white, stays a moment, and fades away (a tap skips it). */
@Composable
private fun Splash(done: () -> Unit) {
    val alpha = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        alpha.animateTo(1f, androidx.compose.animation.core.tween(550))
        kotlinx.coroutines.delay(900)
        done()
    }
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.White).clickable(
            indication = null,
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
        ) { done() },
        Alignment.Center,
    ) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(R.drawable.logo_omarino),
            contentDescription = "omarino",
            modifier = Modifier.size(230.dp).graphicsLayer { this.alpha = alpha.value },
        )
    }
}

@Composable
private fun AppBody() {
    val context = LocalContext.current
    val library = remember {
        Library(File(context.filesDir, "notebooks")).also { library ->
            if (context.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE).getBoolean("a4", false)) library.newPageAspect = 1.4142f
            if (context.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE).getBoolean("pdfInf", false)) library.newPdfPageAspect = 0f
            library.newTint = context.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE).getInt("newTint", 0)
            // carry over the single page saved by version 0.1
            val old = File(context.filesDir, "page1.qlm")
            if (old.exists()) {
                val n = library.create(L("صفحتي الأولى"), "", Paper.WHITE)
                old.renameTo(library.journalFile(n.id, 1))
            }
        }
    }
    var open by remember { mutableStateOf<Notebook?>(null) }
    // how the open notebook was on the way in, for leaving without keeping the changes
    var session by remember { mutableStateOf<EditSession?>(null) }
    var asking by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    fun close() {
        asking = false; leaving = false
        Moves.forget()
        open = null; session = null
        Preload.ready.clear()
    }
    /** Leaves at once when nothing changed, and asks otherwise. Runs after every write already waiting. */
    fun leave() {
        if (leaving) return
        leaving = true
        val visit = session
        io.execute {
            val changed = runCatching { visit?.changed() == true }.getOrDefault(true)
            context.mainExecutor.execute {
                if (changed) asking = true else { runCatching { visit?.keep() }; close() }
            }
        }
    }
    var loading by remember { mutableStateOf<Notebook?>(null) }
    // everything the notebook needs is read first, so it opens with the page already there
    LaunchedEffect(loading) {
        val n = loading ?: return@LaunchedEffect
        val saved = context.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE)
            .getString("resume_${n.id}", null)?.substringBefore(',')?.toLongOrNull()
        val loaded = if (library.isHtml(n.id)) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { preloadNotebook(library, n, saved ?: n.pages.first().id) }.getOrNull()
        }
        if (loaded != null) applyPreload(loaded)
        // taken on the writing thread, before the page can be touched
        session = onWriter {
            EditSession(library.dir(n.id), File(context.filesDir, "session")).apply { begin() }
        }.getOrNull()
        asking = false; leaving = false
        open = n
        loading = null
    }
    val link = Incoming.link
    var fetching by remember { mutableStateOf(false) }
    LaunchedEffect(link) {
        val address = link ?: return@LaunchedEffect
        val app = context.applicationContext
        fetching = true
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { Links.fetch(app, address) } }
        fetching = false
        result.onSuccess { Incoming.pdf = it }
            .onFailure { Toast.makeText(app, L("تعذر فتح الرابط: ${it.message}", "Could not open the link: ${it.message}"), Toast.LENGTH_LONG).show() }
        Incoming.link = null
    }
    if (fetching) androidx.compose.ui.window.Dialog({}) { CircularProgressIndicator() }
    // a PDF sent from another app opens straight away, from wherever the app happens to be
    val incoming = Incoming.pdf
    LaunchedEffect(incoming) {
        val uri = incoming ?: return@LaunchedEffect
        val app = context.applicationContext
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { openFile(app, library, uri) }
        }
        result.onSuccess { open = null; Moves.forget(); Preload.ready.clear(); loading = it }
            .onFailure { Toast.makeText(app, L("تعذر فتح الملف: ${it.message}", "Could not open the file: ${it.message}"), Toast.LENGTH_LONG).show() }
        Incoming.pdf = null
    }
    val current = open
    // a shared picture waits for a notebook to be opened
    val waiting = Pictures.pending
    LaunchedEffect(waiting) {
        if (waiting != null && open == null) Toast.makeText(context, L("افتح الدفتر المراد إضافة الصورة إليه", "Open the notebook for the picture"), Toast.LENGTH_LONG).show()
    }
    if (current == null) {
        LibraryScreen(library) { if (loading == null) loading = it }
        if (loading != null) Box(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f)).clickable(enabled = true) {},
            Alignment.Center,
        ) { CircularProgressIndicator() }
    } else key(current.id) {
        if (library.isHtml(current.id)) HtmlReader(library, current) { leave() }
        else Editor(library, current) { leave() }
    }
    if (asking) AlertDialog(
        // touching outside, or back, stays in the file
        onDismissRequest = { asking = false; leaving = false },
        title = { Text(L("حفظ التعديلات؟", "Save the changes?")) },
        text = { Text(L("ملفك الأصلي لا يتغير. «إلغاء» يعيد الملف إلى حالته عند فتحه.", "The original file on your device is not changed. “Discard” returns the file to how it was when you opened it.")) },
        confirmButton = { Button({ val visit = session; io.execute { visit?.keep() }; close() }) { Text(L("حفظ التعديلات", "Save changes")) } },
        dismissButton = {
            TextButton({
                asking = false
                val visit = session
                io.execute {
                    val result = runCatching { visit?.discard() }
                    Moves.giveBack()
                    context.mainExecutor.execute {
                        forgetPages()
                        result.onFailure { Toast.makeText(context, L("تعذر إلغاء التعديلات: ${it.message}", "Could not discard the changes: ${it.message}"), Toast.LENGTH_LONG).show() }
                        close()
                    }
                }
            }) { Text(L("إلغاء", "Discard")) }
        },
    )
}

/** Every file may be chosen; what cannot be opened says so. */
internal val fileTypes = arrayOf("*/*")
private val audioNames = listOf("mp3", "m4a", "aac", "wav", "ogg", "oga", "opus", "flac", "amr", "3gp", "weba")

private fun displayName(context: android.content.Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

/**
 * The notebook for a PDF or HTML file. With [reuse], the same file opened again goes back to
 * its notebook, with the writing on it, instead of making another copy.
 */
internal fun openFile(
    context: android.content.Context, library: Library, uri: Uri,
    title: String = "", folder: String = "", reuse: Boolean = true,
): Notebook {
    val temp = File.createTempFile("incoming", ".tmp", context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
        // a PDF says so in its first bytes; names and reported types are not always right
        val start = ByteArray(1024)
        val n = temp.inputStream().use { it.read(start) }.coerceAtLeast(0)
        var pdf = "%PDF" in String(start, 0, n, Charsets.ISO_8859_1)
        val name = displayName(context, uri)
        val type = context.contentResolver.getType(uri).orEmpty()
        val extension = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val html = type in listOf("text/html", "application/xhtml+xml") || extension in listOf("html", "htm", "xhtml")
        val office = Import.kindOf(extension, type)
        val sound = if (pdf || html || office != null) null else Media.audioExtension(start, n)
            ?: (extension.takeIf { it in audioNames } ?: (if (type.startsWith("audio/")) "m4a" else null))
        // pictures, text and office files are turned into pages of a PDF, then written on like any PDF
        if (!pdf && !html && sound == null) {
            require(office != null) { L("صيغة الملف غير مدعومة") }
            val made = File.createTempFile("made", ".pdf", context.cacheDir)
            try {
                Import.toPdf(office, temp, made)
                made.copyTo(temp, overwrite = true)
            } finally {
                made.delete()
            }
            pdf = true
        }
        val called = title.ifBlank {
            name?.replace(Regex("\\.(pdf|html|htm|xhtml|${(audioNames + Import.names).joinToString("|")})$", RegexOption.IGNORE_CASE), "")?.ifBlank { null } ?: L("ملف")
        }
        if (sound != null) {
            // a sound file becomes a notebook for writing while listening
            val notebook = library.create(called, folder, Paper.WHITE)
            return runCatching { library.addAudio(notebook.id, sound, temp.readBytes()); notebook }
                .onFailure { library.delete(notebook.id) }.getOrThrow()
        }
        if (reuse) (if (pdf) library.withPdf(temp) else library.withHtml(temp))?.let { found ->
            if (pdf && library.audioFiles(found.id).isEmpty()) {
                runCatching { Media.audioIn(library.pdfFile(found.id)).forEach { (e, b) -> library.addAudio(found.id, e, b) } }
            }
            return found
        }
        val id = library.newNotebookId()
        return runCatching {
            val own = if (pdf) library.pdfFile(id) else library.htmlFile(id)
            temp.copyTo(own, overwrite = true)
            val pages = if (pdf) Pdf.pages(own) else listOf(PageInfo(1, Paper.WHITE, aspect = 0f))
            Notebook(id, called, folder, pages).also(library::save).also {
                // sound attached inside the PDF is taken out so it can be played beside the pages
                if (pdf) runCatching { Media.audioIn(own).forEach { (e, b) -> library.addAudio(id, e, b) } }
            }
        }.onFailure { library.delete(id) }.getOrThrow()
    } finally {
        temp.delete()
    }
}
