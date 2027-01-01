package com.qalam.app

import android.net.Uri
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.border
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.qalam.app.core.*
import java.io.File
import java.io.OutputStream

private val paperNames = mapOf(
    Paper.WHITE to "أبيض", Paper.LINED to "مسطر", Paper.GRID to "مربعات",
    Paper.CALLIGRAPHY to "خط عربي", Paper.BLACKBOARD to "سبورة سوداء", Paper.GREENBOARD to "سبورة خضراء",
)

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
        if (waiting != null && open == null) Toast.makeText(context, L("افتح الدفتر اللي عايز الصورة تتحط فيه", "Open the notebook for the picture"), Toast.LENGTH_LONG).show()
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
        text = { Text(L("الملف الأصلي على جهازك مش بيتغير. «إلغاء» بيرجّع الملف زي ما كان لما فتحته.", "The original file on your device is not changed. “Discard” returns the file to how it was when you opened it.")) },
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

/** Which files the app can take in. */
private val fileTypes = arrayOf("application/pdf", "text/html", "application/xhtml+xml", "audio/*")
private val audioNames = listOf("mp3", "m4a", "aac", "wav", "ogg", "oga", "opus", "flac", "amr", "3gp", "weba")

private fun displayName(context: android.content.Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

/**
 * The notebook for a PDF or HTML file. With [reuse], the same file opened again goes back to
 * its notebook, with the writing on it, instead of making another copy.
 */
private fun openFile(
    context: android.content.Context, library: Library, uri: Uri,
    title: String = "", folder: String = "", reuse: Boolean = true,
): Notebook {
    val temp = File.createTempFile("incoming", ".tmp", context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
        // a PDF says so in its first bytes; names and reported types are not always right
        val start = ByteArray(1024)
        val n = temp.inputStream().use { it.read(start) }.coerceAtLeast(0)
        val pdf = "%PDF" in String(start, 0, n, Charsets.ISO_8859_1)
        val name = displayName(context, uri)
        val type = context.contentResolver.getType(uri).orEmpty()
        val extension = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val sound = if (pdf) null else Media.audioExtension(start, n)
            ?: (extension.takeIf { it in audioNames } ?: (if (type.startsWith("audio/")) "m4a" else null))
        if (!pdf && sound == null) require(
            type in listOf("text/html", "application/xhtml+xml") || extension in listOf("html", "htm", "xhtml"),
        ) { L("الصيغة دي مش مدعومة") }
        val called = title.ifBlank {
            name?.replace(Regex("\\.(pdf|html|htm|xhtml|${audioNames.joinToString("|")})$", RegexOption.IGNORE_CASE), "")?.ifBlank { null } ?: L("ملف")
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

@Composable
private fun LibraryScreen(library: Library, onOpen: (Notebook) -> Unit) {
    val context = LocalContext.current.applicationContext
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        io.execute { runCatching { library.purge() } }
        autoBackup(context)
    }
    var query by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }
    val prefs = remember { context.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE) }
    var paper by remember { mutableStateOf(runCatching { Paper.valueOf(prefs.getString("newPaper", "WHITE")!!) }.getOrDefault(Paper.WHITE)) }
    var deleting by remember { mutableStateOf<Notebook?>(null) }
    var tint by remember { mutableIntStateOf(library.newTint) }
    var renaming by remember { mutableStateOf<Notebook?>(null) }
    var newName by remember { mutableStateOf("") }
    val notebooks = remember(version, query) { library.search(query) }

    val importPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = title
        val group = folder
        io.execute {
            val result = runCatching { openFile(context, library, uri, name, group, reuse = false) }
            context.mainExecutor.execute {
                // the file opens at once, as soon as it is chosen
                result.onSuccess { version++; onOpen(it) }
                    .onFailure { Toast.makeText(context, L("تعذر استيراد الملف: ${it.message}", "Could not import the file: ${it.message}"), Toast.LENGTH_LONG).show() }
            }
        }
    }

    val backup = rememberExporter("application/zip") { Backup.write(context.filesDir, it) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        io.execute {
            val result = runCatching {
                context.contentResolver.openInputStream(uri)!!.use {
                    Backup.restore(context.filesDir, it, File(context.cacheDir, "restore"))
                }
            }
            context.mainExecutor.execute {
                version++
                val text = result.fold({ L("تمت استعادة $it دفتر", "Restored $it notebooks") }, { L("تعذرت الاستعادة: ${it.message}", "Restore failed: ${it.message}") })
                Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            }
        }
    }

    var creating by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }

    // how the screen looks and what it lists; all of it is remembered
    var lookAt by remember { mutableIntStateOf(prefs.getInt("look", 0).coerceIn(looks.indices)) }
    val look = looks[lookAt]
    var colorAt by remember(lookAt) { mutableIntStateOf(prefs.getInt("lookColor$lookAt", 0).coerceIn(look.palettes.indices)) }
    var coverSize by remember { mutableIntStateOf(prefs.getInt("coverSize", 1)) }
    var asList by remember { mutableStateOf(prefs.getBoolean("asList", false)) }
    var sort by remember { mutableIntStateOf(prefs.getInt("sort", 0)) }
    var showContinue by remember { mutableStateOf(prefs.getBoolean("showContinue", true)) }
    var showDetails by remember { mutableStateOf(prefs.getBoolean("showDetails", true)) }
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val palette = look.palettes[colorAt].let { if (systemDark || Ui.night) it.atNight() else it }

    // 0 everything (where the app opens), 1 PDF files, 2 notes, 3 interactive pages
    val web = remember(version, notebooks) { notebooks.filter { library.isHtml(it.id) }.map { it.id }.toSet() }
    fun belongs(n: Notebook, tab: Int) = when (tab) {
        1 -> n.isPdf
        2 -> !n.isPdf && n.id !in web
        3 -> n.id in web
        else -> true
    }
    var kind by remember { mutableIntStateOf(0) }
    var group by remember { mutableStateOf<String?>(null) }
    val folders = remember(version) { library.list().map { it.folder }.filter { it.isNotBlank() }.distinct() }
    if (group != null && group !in folders) group = null
    val shown = notebooks.filter { (group == null || it.folder == group) && belongs(it, kind) }
    val sorted = remember(shown, version, sort) {
        when (sort) {
            1 -> shown.sortedBy { it.title }
            2 -> shown.sortedByDescending { it.pages.size }
            else -> shown.sortedByDescending { library.modified(it) }
        }
    }

    MaterialTheme(colorScheme = schemeOf(palette)) {
        Surface(Modifier.fillMaxSize(), color = palette.top, contentColor = palette.ink) {
            Box(Modifier.fillMaxSize().drawBehind { backdrop(look.style, palette) }) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
                    Row(Modifier.padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                L("قلم"),
                                style = androidx.compose.ui.text.TextStyle(
                                    brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                        if (look.style == Style.GLASS) listOf(Color.White, Color.White) else listOf(palette.a, palette.b),
                                    ),
                                    fontSize = 58.sp, fontWeight = FontWeight.Black, fontFamily = look.font,
                                ),
                            )
                            Text(
                                L("${notebooks.size} دفتر · ${notebooks.sumOf { it.pages.size }} صفحة", "${notebooks.size} notebooks · ${notebooks.sumOf { it.pages.size }} pages"),
                                color = palette.ink.copy(alpha = 0.75f), fontFamily = look.font,
                            )
                        }
                        FilledTonalButton(onClick = { importPdf.launch(fileTypes) }, Modifier.padding(end = 8.dp)) { Text(L("إضافة ملف")) }
                        Box(
                            Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(palette.ink.copy(alpha = 0.10f)).clickable { settings = true },
                            Alignment.Center,
                        ) { Icon(Icons.settings, L("الإعدادات"), Modifier.size(26.dp)) }
                    }
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth().padding(top = 18.dp),
                        placeholder = { Text(L("ابحث في دفاترك")) }, singleLine = true,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(look.corner.coerceAtMost(30).dp),
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp)) {
                        listOf(L("الكل"), "PDF", L("الملاحظات"), L("تفاعلي")).forEachIndexed { i, name ->
                            val on = kind == i
                            val count = notebooks.count { belongs(it, i) }
                            Text(
                                "$name ($count)",
                                Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(look.corner.coerceAtMost(24).dp))
                                    .background(if (on) palette.a else palette.ink.copy(alpha = 0.10f))
                                    .clickable { kind = i }.padding(vertical = 12.dp),
                                color = if (on) on(palette.a) else palette.ink, fontWeight = FontWeight.Bold,
                                fontFamily = look.font, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                    Row(Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        if (folders.isNotEmpty()) {
                            FilterChip(group == null, { group = null }, { Text(L("كل المجلدات")) })
                            folders.forEach { f -> FilterChip(group == f, { group = f }, { Text(f) }) }
                        }
                    }
                    val cell = listOf(130, 170, 240)[coverSize.coerceIn(0, 2)]
                    LazyVerticalGrid(
                        if (asList) GridCells.Fixed(1) else GridCells.Adaptive(cell.dp), Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        if (showContinue && query.isBlank() && group == null && sorted.isNotEmpty()) {
                            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                val last = sorted.maxBy { library.modified(it) }
                                ContinueCard(library, last, look, palette) { onOpen(last) }
                            }
                        }
                        // a new notebook is not a PDF, so the PDF tab offers adding a file instead
                        item {
                            NewCard(look, palette, asList, if (kind == 1) L("إضافة ملف PDF") else if (kind == 3) L("إضافة ملف HTML") else L("دفتر جديد")) {
                                if (kind == 1 || kind == 3) importPdf.launch(fileTypes) else creating = true
                            }
                        }
                        items(sorted, key = { it.id }) { n ->
                            NotebookCard(library, n, look, palette, asList, showDetails, { onOpen(n) }, { deleting = n }, { renaming = n; newName = n.title })
                        }
                    }
                }
            }
        }
        if (settings) LibrarySettings(
            library, prefs, lookAt, { lookAt = it; prefs.edit().putInt("look", it).apply() },
            colorAt, { colorAt = it; prefs.edit().putInt("lookColor$lookAt", it).apply() },
            coverSize, { coverSize = it; prefs.edit().putInt("coverSize", it).apply() },
            asList, { asList = it; prefs.edit().putBoolean("asList", it).apply() },
            sort, { sort = it; prefs.edit().putInt("sort", it).apply() },
            showContinue, { showContinue = it; prefs.edit().putBoolean("showContinue", it).apply() },
            showDetails, { showDetails = it; prefs.edit().putBoolean("showDetails", it).apply() },
            paper, { paper = it; prefs.edit().putString("newPaper", it.name).apply() },
            { backup("qalam-backup-${java.time.LocalDate.now()}.zip") },
            { restore.launch(arrayOf("application/zip", "application/octet-stream")) },
            { version++ },
        ) { settings = false }
        if (creating) AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text(L("دفتر جديد")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text(L("اسم الدفتر")) }, singleLine = true)
                    OutlinedTextField(folder, { folder = it }, label = { Text(L("المجلد (الصف أو الفرع)")) }, singleLine = true)
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        paperNames.forEach { (p, name) -> FilterChip(paper == p, { paper = p }, { Text(L(name)) }) }
                    }
                    Text(L("لون الورق"))
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        Tints.names.forEachIndexed { i, name ->
                            FilterChip(tint == i, { tint = i; library.newTint = i; prefs.edit().putInt("newTint", i).apply() }, { Text(L(name)) })
                        }
                    }
                    OutlinedButton(onClick = { creating = false; importPdf.launch(fileTypes) }) {
                        Text(L("أو استيراد PDF / HTML"))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    creating = false
                    onOpen(library.create(title.ifBlank { L("دفتر جديد") }, folder.trim(), paper))
                }) { Text(L("إنشاء")) }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text(L("إلغاء")) } },
        )
        renaming?.let { n ->
            AlertDialog(
                onDismissRequest = { renaming = null },
                title = { Text(L("تسمية الملف")) },
                text = { OutlinedTextField(newName, { newName = it }, label = { Text(L("الاسم الجديد")) }, singleLine = true) },
                confirmButton = {
                    TextButton(onClick = {
                        val target = n
                        renaming = null
                        io.execute { runCatching { library.rename(target, newName) }; context.mainExecutor.execute { version++ } }
                    }) { Text(L("حفظ")) }
                },
                dismissButton = { TextButton(onClick = { renaming = null }) { Text(L("إلغاء")) } },
            )
        }
        deleting?.let { n ->
            Confirm(L("حذف دفتر «${n.title}»؟ هتلاقيه في المحذوفات 30 يوم.", "Delete notebook «${n.title}»? It stays in the bin for 30 days."), { deleting = null }) {
                runCatching { library.trash(n.id) }
                version++
            }
        }
    }
}

private val Notebook.isPdf get() = pages.any { it.pdfPage >= 0 }

private object Covers {
    private val cache = android.util.LruCache<String, android.graphics.Bitmap>(24)
    fun get(key: String): android.graphics.Bitmap? = cache.get(key)
    fun put(key: String, bitmap: android.graphics.Bitmap) { cache.put(key, bitmap) }
}

/** The notebook's first page, drawn once and kept for the next time. */
@Composable
private fun rememberCover(library: Library, n: Notebook, width: Int = 360): androidx.compose.runtime.State<android.graphics.Bitmap?> {
    val first = n.pages.first()
    val key = "${n.id}/${first.id}/${library.journalFile(n.id, first.id).lastModified()}/${first.paper}/${n.pages.size}/$width"
    return produceState(Covers.get(key), key) {
        value = Covers.get(key)
            ?: onWriter { thumbnail(library, n.id, first, width) }.getOrNull()?.also { Covers.put(key, it) }
    }
}

private fun shapeOf(look: Look, most: Int = 40) =
    androidx.compose.foundation.shape.RoundedCornerShape(look.corner.coerceAtMost(most).dp)

/** A cover with the trimming of the chosen design around it. */
@Composable
private fun CoverBox(image: android.graphics.Bitmap?, look: Look, p: Palette, modifier: Modifier, web: Boolean = false) {
    val shape = shapeOf(look)
    val glow = if (look.style == Style.NEON || look.style == Style.AURORA) p.a else Color.Black
    Box(
        modifier.aspectRatio(0.75f)
            .drawBehind {
                // the wooden plank the book stands on
                if (look.style == Style.SHELF) {
                    val out = 9.dp.toPx()
                    drawRect(p.a, androidx.compose.ui.geometry.Offset(-out, size.height), androidx.compose.ui.geometry.Size(size.width + out * 2, 7.dp.toPx()))
                    drawRect(Color.Black.copy(alpha = 0.25f), androidx.compose.ui.geometry.Offset(-out, size.height + 7.dp.toPx()),
                        androidx.compose.ui.geometry.Size(size.width + out * 2, 4.dp.toPx()))
                }
            }
            .shadow(if (look.style == Style.MINIMAL) 0.dp else 12.dp, shape, ambientColor = glow, spotColor = glow)
            .clip(shape).background(Color.White)
            .drawWithContent { drawContent(); coverTrim(look.style, p, look.corner.coerceAtMost(40).dp.toPx()) },
    ) {
        if (web) Box(Modifier.fillMaxSize().background(Color(0xFF1C1A3A)), Alignment.Center) {
            Text("</>", color = Color(0xFF2EE6C5), fontWeight = FontWeight.Black)
        } else image?.let {
            androidx.compose.foundation.Image(
                it.asImageBitmap(), null, Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter,
            )
        }
    }
}

/** The big card at the top: the notebook worked on last. */
@Composable
private fun ContinueCard(library: Library, n: Notebook, look: Look, p: Palette, open: () -> Unit) {
    val image by rememberCover(library, n, 300)
    val shape = shapeOf(look, 30)
    val text = on(p.a)
    Row(
        Modifier.fillMaxWidth().shadow(14.dp, shape, ambientColor = p.b, spotColor = p.a).clip(shape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(p.a, p.b)))
            .clickable(onClick = open).padding(18.dp),
        Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
    ) {
        CoverBox(image, look, p, Modifier.width(96.dp), library.isHtml(n.id))
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(L("تابع من حيث وقفت"), color = text.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
            Text(n.title, color = text, fontWeight = FontWeight.Black, fontFamily = look.font, maxLines = 2, style = MaterialTheme.typography.headlineSmall)
            Text(
                android.text.format.DateUtils.getRelativeTimeSpanString(library.modified(n)).toString() + L(" · ${n.pages.size} صفحة", " · ${n.pages.size} pages"),
                color = text.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun NewCard(look: Look, p: Palette, asList: Boolean, label: String, onClick: () -> Unit) {
    val shape = shapeOf(look)
    Column(
        Modifier.fillMaxWidth().then(if (asList) Modifier.height(72.dp) else Modifier.aspectRatio(0.75f))
            .shadow(10.dp, shape, ambientColor = p.b, spotColor = p.b).clip(shape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(p.a, p.b)))
            .clickable(onClick = onClick),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        if (!asList) Icon(Icons.plus, null, Modifier.size(52.dp), tint = on(p.a))
        Text(label, color = on(p.a), fontWeight = FontWeight.Bold, fontFamily = look.font, style = MaterialTheme.typography.titleMedium)
    }
}

/** The cover is the notebook's first page, with the name it was saved under. */
@Composable
private fun NotebookCard(
    library: Library, n: Notebook, look: Look, p: Palette, asList: Boolean, details: Boolean,
    open: () -> Unit, delete: () -> Unit, rename: () -> Unit,
) {
    val image by rememberCover(library, n)
    val web = library.isHtml(n.id)
    val sound = library.audioFiles(n.id).isNotEmpty()
    val info = (if (web) L("ملف تفاعلي") else L("${n.pages.size} صفحة", "${n.pages.size} pages")) + (if (sound) L(" · صوت") else "") + (if (n.isPdf) " · PDF" else "") + (if (n.folder.isNotBlank()) " · ${n.folder}" else "")
    val name: @Composable () -> Unit = {
        Text(n.title, maxLines = 2, fontWeight = FontWeight.Bold, fontFamily = look.font, style = MaterialTheme.typography.titleSmall)
    }
    val small: @Composable (Modifier) -> Unit = {
        Text(info, it, style = MaterialTheme.typography.bodySmall, color = p.ink.copy(alpha = 0.7f), maxLines = 1)
    }
    if (asList) Row(
        Modifier.fillMaxWidth().clip(shapeOf(look, 24)).background(p.ink.copy(alpha = 0.08f)).clickable(onClick = open).padding(12.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        CoverBox(image, look, p, Modifier.width(56.dp), web)
        Column(Modifier.weight(1f)) {
            name()
            if (details) small(Modifier)
        }
        TextButton(onClick = rename) { Text(L("تسمية")) }
        TextButton(onClick = delete) { Text(L("حذف")) }
    } else Column {
        CoverBox(image, look, p, Modifier.fillMaxWidth().clickable(onClick = open), web)
        Box(Modifier.padding(top = 14.dp)) { name() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (details) small(Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            TextButton(onClick = rename) { Text(L("تسمية")) }
            TextButton(onClick = delete) { Text(L("حذف")) }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LibrarySettings(
    library: Library, prefs: android.content.SharedPreferences,
    lookAt: Int, setLook: (Int) -> Unit, colorAt: Int, setColor: (Int) -> Unit,
    coverSize: Int, setCoverSize: (Int) -> Unit, asList: Boolean, setList: (Boolean) -> Unit,
    sort: Int, setSort: (Int) -> Unit, showContinue: Boolean, setContinue: (Boolean) -> Unit,
    showDetails: Boolean, setDetails: (Boolean) -> Unit, paper: Paper, setPaper: (Paper) -> Unit,
    backup: () -> Unit, restore: () -> Unit, changed: () -> Unit, close: () -> Unit,
) {
    var a4 by remember { mutableStateOf(library.newPageAspect > 0f) }
    var pdfEndless by remember { mutableStateOf(library.newPdfPageAspect == 0f) }
    var splash by remember { mutableStateOf(prefs.getBoolean("splash", true)) }
    var bin by remember { mutableStateOf(false) }
    var finger by remember { mutableStateOf(prefs.getBoolean("finger", false)) }
    var aiSettings by remember { mutableStateOf(false) }
    if (aiSettings) AiSettingsDialog(prefs) { aiSettings = false }
    fun keep(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    fun keepInt(key: String, value: Int) = prefs.edit().putInt(key, value).apply()
    @Composable
    fun Pick(names: List<String>, at: Int, set: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEachIndexed { i, name -> FilterChip(at == i, { set(i) }, { Text(L(name)) }) }
    }
    SettingsDialog(close) {
        SectionTitle("اللغة · Language")
        Pick(listOf("عربي", "English"), if (Lang.english) 1 else 0) { Lang.english = it == 1; keep("english", it == 1) }
        SectionTitle(L("التصميم"))
        looks.indices.chunked(2).forEach { pair ->
            Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                pair.forEach { i ->
                    val l = looks[i]
                    val c = l.palettes[if (i == lookAt) colorAt else prefs.getInt("lookColor$i", 0).coerceIn(l.palettes.indices)]
                    val shape = shapeOf(l, 20)
                    // each tile is a small picture of the design itself
                    Box(
                        Modifier.weight(1f).height(74.dp).clip(shape).drawBehind { backdrop(l.style, c) }
                            .border(if (i == lookAt) 4.dp else 1.dp, if (i == lookAt) c.a else Color.Gray.copy(alpha = 0.4f), shape)
                            .clickable { setLook(i) },
                        Alignment.Center,
                    ) {
                        Text(
                            (if (i == lookAt) "✓ " else "") + L(l.name),
                            Modifier.background(c.a, shape).padding(horizontal = 10.dp, vertical = 4.dp),
                            color = on(c.a), fontWeight = FontWeight.Bold, fontFamily = l.font,
                        )
                    }
                }
            }
        }
        SectionTitle(L("ألوان «${looks[lookAt].name}»", "«${L(looks[lookAt].name)}» colours"))
        looks[lookAt].palettes.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth().clickable { setColor(i) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(i == colorAt, { setColor(i) })
                Text(L(c.name), Modifier.weight(1f))
                listOf(c.top, c.a, c.b).forEach {
                    Box(Modifier.padding(horizontal = 3.dp).size(26.dp).background(it, androidx.compose.foundation.shape.CircleShape)
                        .border(1.dp, Color.Gray, androidx.compose.foundation.shape.CircleShape))
                }
            }
        }
        SwitchRow(L("الوضع الليلي"), Ui.night) { Ui.night = it; keep("night", it) }
        SwitchRow(L("الشاشة متتقفلش"), Ui.awake) { Ui.awake = it; keep("awake", it) }
        SectionTitle(L("طريقة العرض"))
        Pick(listOf(L("شبكة"), L("قائمة")), if (asList) 1 else 0) { setList(it == 1) }
        if (!asList) {
            Text(L("حجم الغلاف"), Modifier.padding(top = 8.dp))
            Pick(listOf(L("صغير"), L("متوسط"), L("كبير")), coverSize, setCoverSize)
        }
        Text(L("الترتيب"), Modifier.padding(top = 8.dp))
        Pick(listOf(L("الأحدث"), L("الاسم"), L("عدد الصفحات")), sort, setSort)
        SwitchRow(L("بطاقة «تابع من حيث وقفت»"), showContinue, setContinue)
        SwitchRow(L("إظهار عدد الصفحات والمجلد"), showDetails, setDetails)
        SectionTitle(L("دفاتر وصفحات جديدة"))
        Text(L("ورق الدفتر الجديد"))
        Pick(paperNames.values.map { L(it) }, paperNames.keys.indexOf(paper)) { setPaper(paperNames.keys.elementAt(it)) }
        Text(L("لون الورق الجديد (ملمس ورق وليس لوناً سادة)"), Modifier.padding(top = 8.dp))
        var tintAt by remember { mutableIntStateOf(library.newTint) }
        Pick(Tints.names.map { L(it) }, tintAt) { tintAt = it; library.newTint = it; keepInt("newTint", it) }
        SwitchRow(L("صفحات الدفاتر العادية A4 (وإلا لانهائية)"), a4) {
            a4 = it
            library.newPageAspect = if (it) 1.4142f else 0f
            keep("a4", it)
        }
        SwitchRow(L("صفحات جديدة في ملفات PDF لانهائية (وإلا A4)"), pdfEndless) {
            pdfEndless = it
            library.newPdfPageAspect = if (it) 0f else 1.4142f
            keep("pdfInf", it)
        }
        SectionTitle(L("عام"))
        SwitchRow(L("الكتابة بالإصبع"), finger) { finger = it; keep("finger", it) }
        SwitchRow(L("شعار البداية عند فتح التطبيق"), splash) { splash = it; keep("splash", it) }
        SwitchRow(L("شريط الكتابة بالتصميم الجديد (كبسولات عايمة)"), !Ui.classic) { Ui.classic = !it; keep("classic", !it) }
        SectionTitle(L("الذكاء الاصطناعي"))
        ActionRow(L("إعدادات الذكاء الاصطناعي (المفتاح والخيارات)")) { aiSettings = true }
        AiCommandBox(
            prefs,
            "look: رقم التصميم الكامل:\n" + looks.mapIndexed { i, l -> "  $i = ${l.name} (ألوانه: " + l.palettes.mapIndexed { j, c -> "$j = ${c.name}" }.joinToString("، ") + ")" }.joinToString("\n") +
                "\ncolor: رقم مجموعة الألوان للتصميم (الجديد إن غيّرته معه).\nnight: true/false الوضع الليلي.\n" +
                "list: true قائمة، false شبكة.\ncoverSize: 0 صغير، 1 متوسط، 2 كبير.\nsort: 0 الأحدث، 1 الاسم، 2 عدد الصفحات.\n" +
                "showContinue: بطاقة «تابع من حيث وقفت».\nshowDetails: عدد الصفحات والمجلد.\nnewBar: true لشريط الكتابة العايم، false للكلاسيكي.",
        ) { o ->
            val newLook = o.optInt("look", lookAt).takeIf { it in looks.indices } ?: lookAt
            if (newLook != lookAt) setLook(newLook)
            o.optInt("color", -1).takeIf { it in looks[newLook].palettes.indices }?.let(setColor)
            if (o.has("night")) { Ui.night = o.getBoolean("night"); keep("night", Ui.night) }
            if (o.has("list")) setList(o.getBoolean("list"))
            o.optInt("coverSize", -1).takeIf { it in 0..2 }?.let(setCoverSize)
            o.optInt("sort", -1).takeIf { it in 0..2 }?.let(setSort)
            if (o.has("showContinue")) setContinue(o.getBoolean("showContinue"))
            if (o.has("showDetails")) setDetails(o.getBoolean("showDetails"))
            if (o.has("newBar")) { Ui.classic = !o.getBoolean("newBar"); keep("classic", Ui.classic) }
        }
        ScreenRateSection()
        SectionTitle(L("التحديثات"))
        val context = LocalContext.current.applicationContext
        ActionRow(L("البحث عن تحديثات (نسختك ${versionName(context)})", "Check for updates (your version ${versionName(context)})")) { close(); checkForUpdate(context) }
        SectionTitle(L("النسخ الاحتياطي"))
        // the system file picker can save to Google Drive when it is installed
        ActionRow(L("عمل نسخة احتياطية")) { close(); backup() }
        ActionRow(L("استعادة نسخة")) { close(); restore() }
        var auto by remember { mutableStateOf(prefs.getBoolean("autoBackup", false)) }
        SwitchRow(L("نسخة تلقائية كل يوم في التنزيلات/Qalam", "Daily automatic copy in Downloads/Qalam"), auto) {
            auto = it; keep("autoBackup", it); if (it) autoBackup(context, now = true)
        }
        ActionRow(L("المحذوفات", "Bin")) { bin = true }
        if (bin) Bin(library, changed) { bin = false }
    }
}
