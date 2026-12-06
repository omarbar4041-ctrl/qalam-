package com.qalam.app

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
    val context = LocalContext.current
    val library = remember {
        Library(File(context.filesDir, "notebooks")).also { library ->
            // carry over the single page saved by version 0.1
            val old = File(context.filesDir, "page1.qlm")
            if (old.exists()) {
                val n = library.create("صفحتي الأولى", "", Paper.WHITE)
                old.renameTo(library.journalFile(n.id, 1))
            }
        }
    }
    var open by remember { mutableStateOf<Notebook?>(null) }
    val current = open
    if (current == null) LibraryScreen(library) { open = it }
    else Editor(library, current) { open = null }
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
                library.save(Notebook(id, name, group, Pdf.pages(library.pdfFile(id))))
            }
            context.mainExecutor.execute {
                result.onSuccess { version++ }.onFailure {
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

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp), Arrangement.spacedBy(14.dp)) {
            Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(
                    "قلم",
                    style = androidx.compose.ui.text.TextStyle(
                        brush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFFFF6B4A), Color(0xFF7B61FF))),
                        fontSize = 42.sp, fontWeight = FontWeight.Bold,
                    ),
                )
                OutlinedTextField(
                    query, { query = it }, Modifier.weight(1f), placeholder = { Text("ابحث في دفاترك") },
                    singleLine = true, shape = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
                )
                // the system file picker can save to Google Drive when it is installed
                FilledTonalButton(onClick = { backup("qalam-backup-${java.time.LocalDate.now()}.zip") }) { Text("نسخة احتياطية") }
                FilledTonalButton(onClick = { restore.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text("استعادة") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                FilterChip(group == null, { group = null }, { Text("كل الدفاتر") },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                folders.forEach { f ->
                    FilterChip(group == f, { group = f }, { Text(f) }, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                }
            }
            LazyVerticalGrid(
                GridCells.Adaptive(160.dp), Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item {
                    Column(
                        Modifier.fillMaxWidth().aspectRatio(0.75f)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer).clickable { creating = true },
                        Arrangement.Center, Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.plus, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("دفتر جديد", color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                items(shown, key = { it.id }) { n -> NotebookCard(library, n, { onOpen(n) }, { deleting = n }) }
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

/** The cover is the notebook's first page, with the name it was saved under. */
@Composable
private fun NotebookCard(library: Library, n: Notebook, open: () -> Unit, delete: () -> Unit) {
    val first = n.pages.first()
    val key = "${n.id}/${first.id}/${library.journalFile(n.id, first.id).lastModified()}/${first.paper}/${n.pages.size}"
    val image by produceState(Covers.get(key), key) {
        value = Covers.get(key)
            ?: onWriter { thumbnail(library, n.id, first, 360) }.getOrNull()?.also { Covers.put(key, it) }
    }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    Column {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.75f).shadow(10.dp, shape).clip(shape)
                .background(Color.White).clickable(onClick = open),
        ) {
            image?.let {
                androidx.compose.foundation.Image(
                    it.asImageBitmap(), n.title, Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter,
                )
            }
        }
        Text(
            n.title, Modifier.padding(top = 10.dp), maxLines = 2, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleSmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (n.folder.isBlank()) "" else n.folder + " · ") + "${n.pages.size} صفحة",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = delete) { Text("حذف") }
        }
    }
}
