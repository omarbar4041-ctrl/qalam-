package com.qalam.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qalam.app.core.*
import java.io.File

private val Notebook.isPdf get() = pages.any { it.pdfPage >= 0 }

private object Covers {
    private val cache = android.util.LruCache<String, android.graphics.Bitmap>(24)
    fun get(key: String): android.graphics.Bitmap? = cache.get(key)
    fun put(key: String, bitmap: android.graphics.Bitmap) { cache.put(key, bitmap) }
}

/** The notebook's first page, drawn once and kept for the next time. */
@Composable
private fun rememberCover(library: Library, n: Notebook): State<android.graphics.Bitmap?> {
    val first = n.pages.first()
    val key = "${n.id}/${first.id}/${library.journalFile(n.id, first.id).lastModified()}/${first.paper}/${first.tint}/${first.fill}/${n.pages.size}"
    return produceState(Covers.get(key), key) {
        value = Covers.get(key)
            ?: onWriter { thumbnail(library, n.id, first, 360) }.getOrNull()?.also { Covers.put(key, it) }
    }
}

/** Sends a notebook to another app: a PDF with the writing on it, or the interactive page itself. */
private fun share(context: Context, library: Library, n: Notebook) {
    val app = context.applicationContext
    Toast.makeText(app, L("جارٍ تجهيز الملف…", "Preparing the file…"), Toast.LENGTH_SHORT).show()
    io.execute {
        val result = runCatching {
            val web = library.isHtml(n.id)
            val type = if (web) "text/html" else "application/pdf"
            val name = n.title.replace(Regex("[\\\\/:*?\"<>|]"), " ") + if (web) ".html" else ".pdf"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, type)
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/Qalam/Shared")
            }
            val uri = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            app.contentResolver.openOutputStream(uri)!!.use { out ->
                if (web) library.htmlFile(n.id).inputStream().use { it.copyTo(out) } else Pdf.export(library, n, out)
            }
            uri to type
        }
        app.mainExecutor.execute {
            result.onSuccess { (uri, type) ->
                val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, L("مشاركة", "Share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Toast.makeText(app, L("تعذرت المشاركة", "Could not share"), Toast.LENGTH_LONG).show() }
        }
    }
}

/** What can be done with one file, behind its three dots. */
private class FileActions(
    val open: () -> Unit, val share: () -> Unit, val download: () -> Unit, val rename: () -> Unit,
    val move: () -> Unit, val copy: () -> Unit, val delete: () -> Unit,
)

@Composable
private fun FileMenu(actions: FileActions) = Box {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable { open = true },
        Alignment.Center,
    ) { Icon(Icons.dots, L("خيارات الملف", "File options"), Modifier.size(24.dp)) }
    DropdownMenu(open, { open = false }) {
        @Composable
        fun item(icon: ImageVector, name: String, run: () -> Unit) = DropdownMenuItem(
            { Text(name) }, { open = false; run() }, leadingIcon = { Icon(icon, null, Modifier.size(20.dp)) },
        )
        item(Icons.note, L("فتح", "Open"), actions.open)
        item(Icons.share, L("مشاركة", "Share"), actions.share)
        item(Icons.bringIn, L("تنزيل وتحويل", "Download and convert"), actions.download)
        item(Icons.ballpoint, L("إعادة تسمية", "Rename"), actions.rename)
        item(Icons.folder, L("نقل إلى مجلد", "Move to folder"), actions.move)
        item(Icons.copy, L("إنشاء نسخة", "Make a copy"), actions.copy)
        item(Icons.bin, L("حذف", "Delete"), actions.delete)
    }
}

private fun about(library: Library, n: Notebook): String {
    val pages = if (library.isHtml(n.id)) L("ملف تفاعلي", "Interactive")
    else L("${n.pages.size} صفحة", "${n.pages.size} pages")
    return pages + (if (n.folder.isNotBlank()) " · ${n.folder}" else "")
}

@Composable
private fun Cover(library: Library, n: Notebook, modifier: Modifier) {
    val image by rememberCover(library, n)
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp), Alignment.Center) {
        Box(Modifier.fillMaxHeight().aspectRatio(0.72f).clip(RoundedCornerShape(8.dp)).background(Color.White)) {
            if (library.isHtml(n.id)) Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("</>", color = Color(0xFF2E7D74), fontWeight = FontWeight.Black)
            } else image?.let {
                Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            }
        }
    }
}

@Composable
private fun FileCard(library: Library, n: Notebook, asList: Boolean, actions: FileActions) {
    val shape = RoundedCornerShape(18.dp)
    val card = Modifier.fillMaxWidth().clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
        .clickable(onClick = actions.open)
    val date = android.text.format.DateUtils.getRelativeTimeSpanString(library.modified(n)).toString()
    val quiet = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    @Composable
    fun words(modifier: Modifier) = Column(modifier) {
        Text(n.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text("$date · ${about(library, n)}", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = quiet)
    }
    if (asList) Row(card.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(library, n, Modifier.size(64.dp, 80.dp).clip(RoundedCornerShape(10.dp)))
        words(Modifier.weight(1f).padding(horizontal = 14.dp))
        FileMenu(actions)
    } else Column(card) {
        Cover(library, n, Modifier.fillMaxWidth().height(190.dp))
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            words(Modifier.weight(1f))
            FileMenu(actions)
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, modifier: Modifier, press: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape).clickable(onClick = press).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2E7D74).copy(alpha = 0.13f)), Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = Color(0xFF2E7D74))
        }
        Spacer(Modifier.width(12.dp))
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Round(icon: ImageVector, name: String, press: () -> Unit) =
    Box(Modifier.size(46.dp).clip(CircleShape).clickable(onClick = press), Alignment.Center) {
        Icon(icon, name, Modifier.size(25.dp), tint = Color(0xFF2E7D74))
    }

/** The first screen: a few quick things to do, then the files. */
@Composable
fun LibraryScreen(library: Library, onOpen: (Notebook) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        io.execute { runCatching { library.purge() } }
        autoBackup(app)
    }
    val prefs = remember { app.getSharedPreferences("qalam", Context.MODE_PRIVATE) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }
    var paper by remember { mutableStateOf(runCatching { Paper.valueOf(prefs.getString("newPaper", "WHITE")!!) }.getOrDefault(Paper.WHITE)) }
    var sheet by remember { mutableIntStateOf(prefs.getInt("newSheet", library.newTint)) }
    var creating by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var bin by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Notebook?>(null) }
    var moving by remember { mutableStateOf<Notebook?>(null) }
    var deleting by remember { mutableStateOf<Notebook?>(null) }
    var typed by remember { mutableStateOf("") }
    var asList by remember { mutableStateOf(prefs.getBoolean("asList", false)) }
    var sort by remember { mutableIntStateOf(prefs.getInt("sort", 0)) }
    val download = rememberDownloader(library)
    val notebooks = remember(version, query) { library.search(query) }

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        io.execute {
            val result = runCatching { openFile(app, library, uri, reuse = false) }
            app.mainExecutor.execute {
                // the file opens at once, as soon as it is chosen
                result.onSuccess { version++; onOpen(it) }
                    .onFailure { Toast.makeText(app, L("تعذر استيراد الملف: ${it.message}", "Could not import the file: ${it.message}"), Toast.LENGTH_LONG).show() }
            }
        }
    }
    val backup = rememberExporter("application/zip") { Backup.write(app.filesDir, it) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        io.execute {
            val result = runCatching {
                app.contentResolver.openInputStream(uri)!!.use { Backup.restore(app.filesDir, it, File(app.cacheDir, "restore")) }
            }
            app.mainExecutor.execute {
                version++
                val text = result.fold({ L("تمت استعادة $it دفتر", "Restored $it notebooks") }, { L("تعذرت الاستعادة: ${it.message}", "Restore failed: ${it.message}") })
                Toast.makeText(app, text, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun make(name: String, group: String, ruling: Paper, colour: Int) {
        val made = library.create(name, group, ruling)
        val fill = Sheets.fillOf(colour)
        onOpen(library.setLook(made, 0, true) { it.copy(fill = fill, tint = Sheets.tintOf(colour)) })
    }

    // 0 everything, 1 notes, 2 PDF files, 3 interactive pages
    val web = remember(version, notebooks) { notebooks.filter { library.isHtml(it.id) }.map { it.id }.toSet() }
    fun belongs(n: Notebook, tab: Int) = when (tab) {
        1 -> !n.isPdf && n.id !in web
        2 -> n.isPdf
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
    val green = Color(0xFF2E7D74)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            LazyVerticalGrid(
                if (asList) GridCells.Fixed(1) else GridCells.Adaptive(170.dp),
                Modifier.fillMaxSize().padding(horizontal = 18.dp),
                contentPadding = PaddingValues(bottom = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(L("ملاحظاتي", "My notes"), Modifier.weight(1f), fontSize = 32.sp, fontWeight = FontWeight.Black)
                            Round(Icons.search, L("بحث", "Search")) { searching = !searching; if (!searching) query = "" }
                            Round(Icons.settings, L("الإعدادات")) { settings = true }
                        }
                        if (searching) OutlinedTextField(
                            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                            placeholder = { Text(L("ابحث في دفاترك")) }, shape = RoundedCornerShape(16.dp),
                        ) else {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Tool(Icons.note, L("ملاحظة سريعة", "Quick note"), Modifier.weight(1f)) {
                                    make(L("ملاحظة سريعة", "Quick note"), "", paper, sheet)
                                }
                                Tool(Icons.bringIn, L("استيراد ملف", "Import"), Modifier.weight(1f)) { importFile.launch(fileTypes) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Tool(Icons.redo, L("متابعة العمل", "Continue"), Modifier.weight(1f)) {
                                    library.list().maxByOrNull { library.modified(it) }?.let(onOpen) ?: run { creating = true }
                                }
                                Tool(Icons.bin, L("المحذوفات", "Bin"), Modifier.weight(1f)) { bin = true }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                                listOf(L("الكل"), L("الملاحظات"), "PDF", L("تفاعلي")).forEachIndexed { i, name ->
                                    val on = kind == i
                                    Text(
                                        name,
                                        Modifier.clip(RoundedCornerShape(20.dp)).background(if (on) green.copy(alpha = 0.14f) else Color.Transparent)
                                            .clickable { kind = i }.padding(horizontal = 18.dp, vertical = 10.dp),
                                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (on) 1f else 0.55f), fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Box {
                                var open by remember { mutableStateOf(false) }
                                TextButton({ open = true }) { Text(L("ترتيب", "Sort")) }
                                DropdownMenu(open, { open = false }) {
                                    listOf(L("الأحدث"), L("الاسم"), L("عدد الصفحات")).forEachIndexed { i, name ->
                                        DropdownMenuItem(
                                            { Text((if (sort == i) "✓ " else "") + name) },
                                            { sort = i; prefs.edit().putInt("sort", i).apply(); open = false },
                                        )
                                    }
                                }
                            }
                            Round(if (asList) Icons.tiles else Icons.rows, L("طريقة العرض")) {
                                asList = !asList
                                prefs.edit().putBoolean("asList", asList).apply()
                            }
                        }
                        if (folders.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                            FilterChip(group == null, { group = null }, { Text(L("كل المجلدات")) })
                            folders.forEach { f -> FilterChip(group == f, { group = f }, { Text(f) }) }
                        }
                    }
                }
                items(sorted, key = { it.id }) { n ->
                    FileCard(library, n, asList, FileActions(
                        open = { onOpen(n) },
                        share = { share(context, library, n) },
                        download = { download(n) },
                        rename = { typed = n.title; renaming = n },
                        move = { typed = n.folder; moving = n },
                        copy = {
                            io.execute {
                                runCatching { library.duplicate(n, n.title + L(" (نسخة)", " (copy)")) }
                                app.mainExecutor.execute { version++ }
                            }
                        },
                        delete = { deleting = n },
                    ))
                }
                if (sorted.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        L("لا توجد ملفات هنا", "No files here"), Modifier.padding(32.dp),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                    )
                }
            }
            // the two things done most, always under the thumb
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
                    .shadow(12.dp, CircleShape).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).padding(horizontal = 10.dp),
            ) {
                listOf(
                    Triple(Icons.plus, L("دفتر جديد")) { title = ""; creating = true },
                    Triple(Icons.bringIn, L("استيراد", "Import")) { importFile.launch(fileTypes) },
                ).forEach { (icon, name, press) ->
                    Column(
                        Modifier.clip(CircleShape).clickable(onClick = press).padding(horizontal = 26.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(icon, null, Modifier.size(24.dp))
                        Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (settings) LibrarySettings(
        library, prefs,
        { backup("qalam-backup-${java.time.LocalDate.now()}.zip") },
        { restore.launch(arrayOf("application/zip", "application/octet-stream")) },
        { bin = true },
    ) { settings = false }
    if (bin) Bin(library, { version++ }) { bin = false }
    if (creating) AlertDialog(
        onDismissRequest = { creating = false },
        title = { Text(L("دفتر جديد")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text(L("اسم الدفتر")) }, singleLine = true)
                OutlinedTextField(folder, { folder = it }, label = { Text(L("المجلد (اختياري)", "Folder (optional)")) }, singleLine = true)
                Text(L("نوع الورق", "Paper"), fontWeight = FontWeight.Bold)
                PaperPicker(paper, sheet) { p, c ->
                    paper = p; sheet = c
                    library.newTint = Sheets.tintOf(c)
                    prefs.edit().putString("newPaper", p.name).putInt("newSheet", c).putInt("newTint", library.newTint).apply()
                }
            }
        },
        confirmButton = {
            Button({ creating = false; make(title.ifBlank { L("دفتر جديد") }, folder.trim(), paper, sheet) }) { Text(L("إنشاء")) }
        },
        dismissButton = { TextButton({ creating = false }) { Text(L("إلغاء")) } },
    )
    @Composable
    fun ask(head: String, label: String, done: () -> Unit, save: () -> Unit) = AlertDialog(
        onDismissRequest = done,
        title = { Text(head) },
        text = { OutlinedTextField(typed, { typed = it }, label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton({ save(); done() }) { Text(L("حفظ")) } },
        dismissButton = { TextButton(done) { Text(L("إلغاء")) } },
    )
    renaming?.let { n ->
        ask(L("إعادة تسمية", "Rename"), L("الاسم الجديد"), { renaming = null }) {
            val name = typed
            io.execute { runCatching { library.rename(n, name) }; app.mainExecutor.execute { version++ } }
        }
    }
    moving?.let { n ->
        ask(L("نقل إلى مجلد", "Move to folder"), L("اسم المجلد (فارغ: بدون مجلد)", "Folder name (empty for none)"), { moving = null }) {
            val name = typed
            io.execute { runCatching { library.moveToFolder(n, name) }; app.mainExecutor.execute { version++ } }
        }
    }
    deleting?.let { n ->
        Confirm(L("حذف دفتر «${n.title}»؟ يبقى في المحذوفات 30 يوماً.", "Delete notebook «${n.title}»? It stays in the bin for 30 days."), { deleting = null }) {
            runCatching { library.trash(n.id) }
            version++
        }
    }
}

/** The app's own settings, in the words any app uses. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibrarySettings(
    library: Library, prefs: android.content.SharedPreferences,
    backup: () -> Unit, restore: () -> Unit, bin: () -> Unit, close: () -> Unit,
) {
    var a4 by remember { mutableStateOf(library.newPageAspect > 0f) }
    var pdfEndless by remember { mutableStateOf(library.newPdfPageAspect == 0f) }
    var splash by remember { mutableStateOf(prefs.getBoolean("splash", true)) }
    var finger by remember { mutableStateOf(prefs.getBoolean("finger", false)) }
    var auto by remember { mutableStateOf(prefs.getBoolean("autoBackup", false)) }
    var ai by remember { mutableStateOf(false) }
    if (ai) AiSettingsDialog(prefs) { ai = false }
    fun keep(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    val context = LocalContext.current.applicationContext
    SettingsDrawer(close) {
        PartTitle(L("عام"))
        Text(L("اللغة", "Language"), Modifier.padding(top = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("العربية", "English").forEachIndexed { i, name ->
                FilterChip((if (Lang.english) 1 else 0) == i, { Lang.english = i == 1; keep("english", i == 1) }, { Text(name) })
            }
        }
        SwitchRow(L("الوضع الليلي"), Ui.night) { Ui.night = it; keep("night", it) }
        SwitchRow(L("إبقاء الشاشة مضاءة"), Ui.awake) { Ui.awake = it; keep("awake", it) }
        SwitchRow(L("إظهار الشعار عند فتح التطبيق", "Show the logo at start"), splash) { splash = it; keep("splash", it) }
        PartTitle(L("الكتابة"))
        SwitchRow(L("الكتابة بالإصبع"), finger) { finger = it; keep("finger", it) }
        SwitchRow(L("صفحات الدفاتر بمقاس A4", "A4 pages in notebooks"), a4) {
            a4 = it
            library.newPageAspect = if (it) 1.4142f else 0f
            keep("a4", it)
        }
        SwitchRow(L("صفحات بلا حدود في ملفات PDF", "Endless pages in PDF files"), pdfEndless) {
            pdfEndless = it
            library.newPdfPageAspect = if (it) 0f else 1.4142f
            keep("pdfInf", it)
        }
        PartTitle(L("النسخ الاحتياطي"))
        // the system file picker can save to Google Drive when it is installed
        ActionRow(L("حفظ نسخة احتياطية", "Save a backup")) { close(); backup() }
        ActionRow(L("استعادة نسخة احتياطية", "Restore a backup")) { close(); restore() }
        SwitchRow(L("نسخ احتياطي يومي تلقائي", "Daily automatic backup"), auto) {
            auto = it; keep("autoBackup", it); if (it) autoBackup(context, now = true)
        }
        ActionRow(L("المحذوفات", "Bin")) { close(); bin() }
        PartTitle(L("الذكاء الاصطناعي"))
        ActionRow(L("إعداد المساعد الذكي", "Set up the assistant")) { ai = true }
        PartTitle(L("عن التطبيق", "About"))
        Text(L("الإصدار ${versionName(context)}", "Version ${versionName(context)}"), Modifier.padding(vertical = 6.dp))
        ActionRow(L("البحث عن تحديث", "Check for updates")) { close(); checkForUpdate(context) }
    }
}
