package com.qalam.app

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

    Surface {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text("دفاتري", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, Modifier.weight(1f), label = { Text("اسم الدفتر") }, singleLine = true)
                OutlinedTextField(folder, { folder = it }, Modifier.weight(1f), label = { Text("المجلد (الصف أو الفرع)") }, singleLine = true)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                paperNames.forEach { (p, name) -> FilterChip(paper == p, { paper = p }, { Text(name) }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    onOpen(library.create(title.ifBlank { "دفتر جديد" }, folder.trim(), paper))
                }) { Text("دفتر جديد") }
                OutlinedButton(onClick = { importPdf.launch(arrayOf("application/pdf")) }) { Text("استيراد PDF") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // the system file picker can save to Google Drive when it is installed
                TextButton(onClick = { backup("qalam-backup-${java.time.LocalDate.now()}.zip") }) { Text("نسخة احتياطية") }
                TextButton(onClick = { restore.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text("استعادة نسخة") }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("بحث") }, singleLine = true)
            LazyColumn(Modifier.weight(1f)) {
                items(notebooks, key = { it.id }) { n ->
                    ListItem(
                        headlineContent = { Text(n.title) },
                        supportingContent = { Text("${n.folder.ifBlank { "بدون مجلد" }} · الصفحات: ${n.pages.size}") },
                        trailingContent = { TextButton(onClick = { deleting = n }) { Text("حذف") } },
                        modifier = Modifier.clickable { onOpen(n) },
                    )
                }
            }
        }
    }
    deleting?.let { n ->
        Confirm("حذف دفتر «${n.title}» نهائياً؟", { deleting = null }) {
            library.delete(n.id)
            version++
        }
    }
}
