package com.qalam.app

import android.net.Uri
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
    confirmButton = { TextButton(onClick = { dismiss(); action() }) { Text("حذف") } },
    dismissButton = { TextButton(onClick = dismiss) { Text("إلغاء") } },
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
                val text = result.fold({ "تم التصدير" }, { "فشل التصدير: ${it.message}" })
                Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            }
        }
    }
    return { name -> launcher.launch(name) }
}

@Composable
fun App() {
    var splash by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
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
            // carry over the single page saved by version 0.1
            val old = File(context.filesDir, "page1.qlm")
            if (old.exists()) {
                val n = library.create("صفحتي الأولى", "", Paper.WHITE)
                old.renameTo(library.journalFile(n.id, 1))
            }
        }
    }
    var open by remember { mutableStateOf<Notebook?>(null) }
    var loading by remember { mutableStateOf<Notebook?>(null) }
    // everything the notebook needs is read first, so it opens with the page already there
    LaunchedEffect(loading) {
        val n = loading ?: return@LaunchedEffect
        val saved = context.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE)
            .getString("resume_${n.id}", null)?.substringBefore(',')?.toLongOrNull()
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { preloadNotebook(library, n, saved ?: n.pages.first().id) }.getOrNull()
        }
        if (loaded != null) applyPreload(loaded)
        open = n
        loading = null
    }
    // a PDF sent from another app opens straight away, from wherever the app happens to be
    val incoming = Incoming.pdf
    LaunchedEffect(incoming) {
        val uri = incoming ?: return@LaunchedEffect
        val app = context.applicationContext
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { openPdf(app, library, uri) }
        }
        result.onSuccess { open = null; Preload.ready.clear(); loading = it }
            .onFailure { Toast.makeText(app, "تعذر فتح الملف: ${it.message}", Toast.LENGTH_LONG).show() }
        Incoming.pdf = null
    }
    val current = open
    if (current == null) {
        LibraryScreen(library) { if (loading == null) loading = it }
        if (loading != null) Box(
            Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f)).clickable(enabled = true) {},
            Alignment.Center,
        ) { CircularProgressIndicator() }
    } else key(current.id) { Editor(library, current) { open = null; Preload.ready.clear() } }
}

/**
 * The notebook for a PDF handed over by another app. The same file opened again goes back to
 * its notebook, with the writing on it, instead of making another copy.
 */
private fun openPdf(context: android.content.Context, library: Library, uri: Uri): Notebook {
    val temp = File(context.cacheDir, "incoming.pdf")
    try {
        context.contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
        library.withPdf(temp)?.let { return it }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
        val id = library.newNotebookId()
        return runCatching {
            temp.copyTo(library.pdfFile(id), overwrite = true)
            val title = name?.replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "")?.ifBlank { null } ?: "ملف PDF"
            Notebook(id, title, "", Pdf.pages(library.pdfFile(id))).also(library::save)
        }.onFailure { library.delete(id) }.getOrThrow()
    } finally {
        temp.delete()
    }
}

@Composable
private fun LibraryScreen(library: Library, onOpen: (Notebook) -> Unit) {
    val context = LocalContext.current.applicationContext
    var version by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }
    var paper by remember { mutableStateOf(Paper.WHITE) }
    var deleting by remember { mutableStateOf<Notebook?>(null) }
    val notebooks = remember(version, query) { library.search(query) }

    val importPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = title.ifBlank { "ملف PDF" }
        val group = folder
        io.execute {
            val id = library.newNotebookId()
            val result = runCatching {
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    library.pdfFile(id).outputStream().use { input.copyTo(it) }
                }
                val made = Notebook(id, name, group, Pdf.pages(library.pdfFile(id)))
                library.save(made)
                made
            }
            context.mainExecutor.execute {
                // the file opens at once, as soon as it is chosen
                result.onSuccess { version++; onOpen(it) }.onFailure {
                    library.delete(id)
                    Toast.makeText(context, "تعذر استيراد الملف: ${it.message}", Toast.LENGTH_LONG).show()
                }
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
                val text = result.fold({ "تمت استعادة $it دفتر" }, { "تعذرت الاستعادة: ${it.message}" })
                Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            }
        }
    }

    var creating by remember { mutableStateOf(false) }

    var group by remember { mutableStateOf<String?>(null) }
    val folders = remember(version) { library.list().map { it.folder }.filter { it.isNotBlank() }.distinct() }
    if (group != null && group !in folders) group = null
    val shown = notebooks.filter { group == null || it.folder == group }

    var menu by remember { mutableStateOf(false) }
    val sorted = remember(shown, version) { shown.sortedByDescending { library.modified(it) } }
    val dark = androidx.compose.foundation.isSystemInDarkTheme() || Ui.night
    val coral = Color(0xFFFF6B4A)
    val violet = Color(0xFF7B61FF)
    Surface(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        if (dark) listOf(Color(0xFF0B0C14), Color(0xFF15111F)) else listOf(Color(0xFFF8F7FF), Color(0xFFECEFFB)),
                    ),
                )
                drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(coral.copy(alpha = if (dark) 0.30f else 0.22f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.92f, 0f), radius = size.width * 0.75f))
                drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(violet.copy(alpha = if (dark) 0.30f else 0.18f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(0f, size.height * 0.4f), radius = size.width * 0.85f))
            },
        ) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
                Row(Modifier.padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "قلم",
                            style = androidx.compose.ui.text.TextStyle(
                                brush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(coral, violet)),
                                fontSize = 58.sp, fontWeight = FontWeight.Black,
                            ),
                        )
                        Text(
                            "${notebooks.size} دفتر · ${notebooks.sumOf { it.pages.size }} صفحة",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(onClick = { importPdf.launch(arrayOf("application/pdf")) }, Modifier.padding(end = 8.dp)) { Text("إضافة ملف") }
                    Box {
                        Box(
                            Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).clickable { menu = true },
                            Alignment.Center,
                        ) { Icon(Icons.more, "المزيد", Modifier.size(26.dp)) }
                        DropdownMenu(menu, { menu = false }) {
                            // the system file picker can save to Google Drive when it is installed
                            DropdownMenuItem({ Text("نسخة احتياطية") }, { menu = false; backup("qalam-backup-${java.time.LocalDate.now()}.zip") })
                            DropdownMenuItem({ Text("استعادة نسخة") }, { menu = false; restore.launch(arrayOf("application/zip", "application/octet-stream")) })
                        }
                    }
                }
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth().padding(top = 18.dp),
                    placeholder = { Text("ابحث في دفاترك") }, singleLine = true,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
                )
                Row(Modifier.padding(vertical = 14.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    FilterChip(group == null, { group = null }, { Text("كل الدفاتر") },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    folders.forEach { f ->
                        FilterChip(group == f, { group = f }, { Text(f) }, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    }
                }
                LazyVerticalGrid(
                    GridCells.Adaptive(170.dp), Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    if (query.isBlank() && group == null && sorted.isNotEmpty()) {
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            ContinueCard(library, sorted.first(), coral, violet) { onOpen(sorted.first()) }
                        }
                    }
                    item {
                        Column(
                            Modifier.fillMaxWidth().aspectRatio(0.75f)
                                .shadow(14.dp, androidx.compose.foundation.shape.RoundedCornerShape(24.dp), ambientColor = violet, spotColor = violet)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(coral, violet)))
                                .clickable { creating = true },
                            Arrangement.Center, Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.plus, null, Modifier.size(52.dp), tint = Color.White)
                            Text("دفتر جديد", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    items(sorted, key = { it.id }) { n -> NotebookCard(library, n, { onOpen(n) }, { deleting = n }) }
                }
            }
        }
    }
    if (creating) AlertDialog(
        onDismissRequest = { creating = false },
        title = { Text("دفتر جديد") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("اسم الدفتر") }, singleLine = true)
                OutlinedTextField(folder, { folder = it }, label = { Text("المجلد (الصف أو الفرع)") }, singleLine = true)
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    paperNames.forEach { (p, name) -> FilterChip(paper == p, { paper = p }, { Text(name) }) }
                }
                OutlinedButton(onClick = { creating = false; importPdf.launch(arrayOf("application/pdf")) }) {
                    Text("أو استيراد PDF")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                creating = false
                onOpen(library.create(title.ifBlank { "دفتر جديد" }, folder.trim(), paper))
            }) { Text("إنشاء") }
        },
        dismissButton = { TextButton(onClick = { creating = false }) { Text("إلغاء") } },
    )
    deleting?.let { n ->
        Confirm("حذف دفتر «${n.title}» نهائياً؟", { deleting = null }) {
            library.delete(n.id)
            version++
        }
    }
}

private val coverColors = listOf(0xFF3D4DB7, 0xFFE0603F, 0xFF00897B, 0xFF7E57C2, 0xFF546E7A, 0xFFC2185B)

@Composable
private fun SideItem(label: String, selected: Boolean, onClick: () -> Unit) = Text(
    label,
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
        .background(if (selected) Accent else Color.Transparent)
        .clickable(onClick = onClick).padding(12.dp),
    color = if (selected) Color.White else BarContent,
)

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

/** The big card at the top: the notebook worked on last. */
@Composable
private fun ContinueCard(library: Library, n: Notebook, coral: Color, violet: Color, open: () -> Unit) {
    val image by rememberCover(library, n, 300)
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(30.dp)
    Row(
        Modifier.fillMaxWidth().shadow(16.dp, shape, ambientColor = violet, spotColor = coral).clip(shape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(coral, violet)))
            .clickable(onClick = open).padding(18.dp),
        Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.width(96.dp).aspectRatio(0.75f).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(Color.White)) {
            image?.let {
                androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter)
            }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text("تابع من حيث وقفت", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
            Text(n.title, color = Color.White, fontWeight = FontWeight.Black, maxLines = 2, style = MaterialTheme.typography.headlineSmall)
            Text(
                android.text.format.DateUtils.getRelativeTimeSpanString(library.modified(n)).toString() + " · ${n.pages.size} صفحة",
                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** The cover is the notebook's first page, with the name it was saved under. */
@Composable
private fun NotebookCard(library: Library, n: Notebook, open: () -> Unit, delete: () -> Unit) {
    val image by rememberCover(library, n)
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    Column {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.75f).shadow(12.dp, shape).clip(shape)
                .background(Color.White).clickable(onClick = open),
        ) {
            image?.let {
                androidx.compose.foundation.Image(
                    it.asImageBitmap(), n.title, Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter,
                )
            }
            if (n.folder.isNotBlank()) {
                Text(
                    n.folder,
                    Modifier.align(Alignment.TopStart).padding(10.dp)
                        .background(Color.Black.copy(alpha = 0.6f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    color = Color.White, style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Text(
            n.title, Modifier.padding(top = 10.dp), maxLines = 2, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleSmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${n.pages.size} صفحة", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = delete) { Text("حذف") }
        }
    }
}
