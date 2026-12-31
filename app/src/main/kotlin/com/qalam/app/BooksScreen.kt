package com.qalam.app

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qalam.app.core.*
import java.io.File

internal fun kindName(k: NodeKind) = when (k) {
    NodeKind.SERIES -> L("سلسلة", "Series")
    NodeKind.BOOK -> L("كتاب", "Book")
    NodeKind.PART -> L("جزء", "Part")
    NodeKind.CHAPTER -> L("فصل", "Chapter")
    NodeKind.SCENE -> L("مشهد", "Scene")
    NodeKind.NOTE -> L("مقال / ملاحظة", "Article / note")
}

internal fun statusName(s: Status) = when (s) {
    Status.DRAFT -> L("مسودة", "Draft")
    Status.REVIEW -> L("مراجعة", "Review")
    Status.READY -> L("جاهز", "Ready")
    Status.PUBLISHED -> L("منشور", "Published")
}

/** What may be put inside each level. */
private fun under(k: NodeKind) = when (k) {
    NodeKind.SERIES -> listOf(NodeKind.BOOK)
    NodeKind.BOOK -> listOf(NodeKind.PART, NodeKind.CHAPTER)
    NodeKind.PART -> listOf(NodeKind.CHAPTER)
    NodeKind.CHAPTER -> listOf(NodeKind.SCENE)
    else -> emptyList()
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

@Composable
fun BooksScreen(close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val books = remember { Books(File(context.filesDir, "books")) }
    LaunchedEffect(Unit) { backupBooks(context) }
    var version by remember { mutableIntStateOf(0) }
    var workId by remember { mutableStateOf<String?>(null) }
    var writing by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf<NodeKind?>(null) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        io.execute {
            val result = runCatching { importBook(context, books, uri) }
            context.mainExecutor.execute {
                result.onSuccess { workId = it.id; version++ }.onFailure { toast(context, L("تعذر الاستيراد: ${it.message}", "Import failed: ${it.message}")) }
            }
        }
    }

    val received = Incoming.work
    LaunchedEffect(received) {
        if (received != null) { if (writing == null) workId = received; version++; Incoming.work = null }
    }

    val work = remember(workId, version, writing) { workId?.let { runCatching { books.read(it) }.getOrNull() } }
    val node = writing?.let { work?.node(it) }
    if (work != null && node != null) {
        key(node.id) { WritingScreen(books, work.id, node.id, { writing = it }) { writing = null; version++ } }
        return
    }
    BackHandler { if (workId != null) workId = null else close() }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ if (workId != null) workId = null else close() }) { Text(L("رجوع", "Back")) }
                Text(work?.root?.title ?: L("كتبي", "My books"), Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            if (work == null) {
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    listOf(NodeKind.SERIES, NodeKind.BOOK, NodeKind.NOTE).forEach { k ->
                        Button({ creating = k }) { Text("+ " + kindName(k)) }
                    }
                    OutlinedButton({ importer.launch(arrayOf("*/*")) }) { Text(L("استيراد", "Import")) }
                }
                val prefs = remember { context.getSharedPreferences("qalam", Context.MODE_PRIVATE) }
                var auto by remember { mutableStateOf(prefs.getBoolean("booksBackup", false)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(auto, { auto = it; prefs.edit().putBoolean("booksBackup", it).apply(); if (it) backupBooks(context, now = true) })
                    Text("  " + L("نسخة يومية من الكتب في التنزيلات/Qalam", "Daily copy of books in Downloads/Qalam"))
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp), placeholder = { Text(L("ابحث في كل الكتابة والوسوم", "Search all writing and tags")) }, singleLine = true)
                val all = remember(version) { books.list() }
                if (query.isBlank()) {
                    if (all.isEmpty()) Text(L("ابدأ بسلسلة أو كتاب أو مقال.", "Start with a series, a book or an article."), Modifier.padding(16.dp))
                    LazyColumn {
                        items(all, key = { it.id }) { w ->
                            val count = remember(version) { books.words(w) }
                            Column(Modifier.fillMaxWidth().clickable { workId = w.id }.padding(vertical = 14.dp)) {
                                Text(w.root.title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                Text("${kindName(w.root.kind)} · $count " + L("كلمة", "words"))
                            }
                            HorizontalDivider()
                        }
                    }
                } else {
                    val found = remember(query, version) {
                        all.flatMap { w ->
                            w.tree().map { it.first }.filter {
                                Words.matches("${it.title} ${it.tags} ${it.summary} ${books.text(w.id, it.id)}", query)
                            }.map { w to it }
                        }
                    }
                    LazyColumn {
                        items(found) { (w, n) ->
                            Column(Modifier.fillMaxWidth().clickable { workId = w.id; writing = n.id }.padding(vertical = 12.dp)) {
                                Text(n.title, fontWeight = FontWeight.Bold)
                                Text("${w.root.title} · ${kindName(n.kind)} · ${statusName(n.status)}")
                            }
                            HorizontalDivider()
                        }
                    }
                }
            } else WorkView(books, work, { version++ }, { writing = it }) { books.delete(work.id); workId = null; version++ }
        }
    }

    creating?.let { kind ->
        NameDialog(kindName(kind), "", { creating = null }) { name ->
            val made = books.create(kind, name)
            workId = made.id
            if (kind == NodeKind.NOTE) writing = made.id
            version++
        }
    }
}

@Composable
internal fun NameDialog(title: String, start: String, dismiss: () -> Unit, done: (String) -> Unit) {
    var name by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, label = { Text(L("الاسم")) }, singleLine = true) },
        confirmButton = { Button({ dismiss(); done(name.trim().ifEmpty { title }) }) { Text(L("تمام")) } },
        dismissButton = { TextButton(dismiss) { Text(L("إلغاء")) } },
    )
}

@Composable
private fun Info(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = AlertDialog(
    onDismissRequest = dismiss,
    title = { Text(title) },
    text = { Column(Modifier.verticalScroll(rememberScrollState()), content = content) },
    confirmButton = { TextButton(dismiss) { Text(L("إغلاق", "Close")) } },
)

/** The levels of one work, with its counts, order, exports and checks. */
@Composable
private fun ColumnScope.WorkView(books: Books, work: Work, changed: () -> Unit, write: (String) -> Unit, delete: () -> Unit) {
    var adding by remember { mutableStateOf<Pair<String, NodeKind>?>(null) }
    var editing by remember { mutableStateOf<Node?>(null) }
    var panel by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf(false) }
    val counts = remember(work) { work.tree().associate { it.first.id to Words.count(books.text(work.id, it.first.id)) } }
    fun total(id: String) = work.tree(id).sumOf { counts[it.first.id] ?: 0 }
    val name = work.root.title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "qalam" }
    fun sections() = BookFiles.sections(books, work)
    val md = rememberExporter("text/markdown") { it.write(BookFiles.markdown(sections()).toByteArray()) }
    val txt = rememberExporter("text/plain") { it.write(BookFiles.plain(sections()).toByteArray()) }
    val json = rememberExporter("application/json") { it.write(BookFiles.json(books, work).toByteArray()) }
    val docx = rememberExporter("application/vnd.openxmlformats-officedocument.wordprocessingml.document") { BookFiles.docx(sections(), it) }
    val epub = rememberExporter("application/epub+zip") { BookFiles.epub(work.root.title, sections(), work.id, it, books.cover(work.id)?.readBytes()) }
    val cover = books.cover(work.id)
    val pdf = rememberExporter("application/pdf") { bookPdf(work.root.title, sections(), it, cover) }
    val context = LocalContext.current.applicationContext
    var sharing by remember { mutableStateOf<Node?>(null) }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        io.execute {
            val result = runCatching { saveCover(context, books, work.id, uri) }
            context.mainExecutor.execute { result.onSuccess { changed() }.onFailure { toast(context, L("تعذر وضع الغلاف", "Could not set the cover")) } }
        }
    }

    val goal = work.root.goal
    val words = total(work.root.id)
    Text("${kindName(work.root.kind)} · $words " + L("كلمة", "words") + if (goal > 0) " " + L("من", "of") + " $goal" else "")
    if (goal > 0) LinearProgressIndicator({ (words / goal.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(vertical = 4.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        under(work.root.kind).forEach { k -> Button({ adding = work.root.id to k }) { Text("+ " + kindName(k)) } }
        OutlinedButton({ panel = "export" }) { Text(L("تصدير")) }
        OutlinedButton({ sharing = work.root }) { Text(L("مشاركة", "Share")) }
        OutlinedButton({ pickCover.launch(arrayOf("image/*")) }) { Text(if (cover == null) L("غلاف", "Cover") else L("تغيير الغلاف", "Change cover")) }
        OutlinedButton({ panel = "timeline" }) { Text(L("الخط الزمني", "Timeline")) }
        OutlinedButton({ panel = "radar" }) { Text(L("رادار الاتساق", "Consistency radar")) }
        OutlinedButton({ panel = "rhythm" }) { Text(L("خريطة الإيقاع", "Rhythm map")) }
        OutlinedButton({ editing = work.root }) { Text(L("بيانات", "Details")) }
        TextButton({ removing = true }) { Text(L("حذف")) }
    }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    var dragged by remember { mutableStateOf<String?>(null) }
    var pull by remember { mutableFloatStateOf(0f) }
    fun drop(node: Node) {
        val rows = list.layoutInfo.visibleItemsInfo
        val start = rows.firstOrNull { it.key == node.id }?.offset
        if (start != null) {
            val siblings = work.children(node.parent).map { it.id }.toSet()
            val target = rows.filter { it.key in siblings }.minByOrNull { kotlin.math.abs(it.offset - (start + pull)) }?.key as? String
            if (target != null && target != node.id) { books.moveTo(work, node.id, target); changed() }
        }
        dragged = null
        pull = 0f
    }
    LazyColumn(Modifier.weight(1f), state = list) {
        items(work.tree(), key = { it.first.id }) { (n, depth) ->
            val container = n.kind == NodeKind.SERIES
            Row(
                Modifier.fillMaxWidth().graphicsLayer { if (dragged == n.id) { translationY = pull; alpha = 0.6f } }
                    .clickable(enabled = !container) { write(n.id) }.padding(start = (depth * 14).dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    val number = if (depth > 0) "${kindName(n.kind)} ${work.number(n)}: " else ""
                    Text(number + n.title, fontWeight = if (depth < 2) FontWeight.Bold else FontWeight.Normal)
                    Text("${statusName(n.status)} · ${total(n.id)}" + (if (n.goal > 0) "/${n.goal}" else "") + " " + L("كلمة", "words") + (if (n.tags.isNotBlank()) " · #${n.tags}" else ""), fontSize = 12.sp)
                }
                if (depth > 0) {
                    Text(
                        "≡",
                        Modifier.pointerInput(n.id, work) {
                            detectDragGestures(
                                onDragStart = { dragged = n.id; pull = 0f },
                                onDragEnd = { drop(n) },
                                onDragCancel = { dragged = null; pull = 0f },
                            ) { change, amount -> change.consume(); pull += amount.y }
                        }.padding(horizontal = 16.dp, vertical = 8.dp),
                        fontSize = 24.sp,
                    )
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        TextButton({ menu = true }) { Text("⋮", fontSize = 22.sp) }
                        DropdownMenu(menu, { menu = false }) {
                            under(n.kind).forEach { k -> DropdownMenuItem({ Text("+ " + kindName(k)) }, { menu = false; adding = n.id to k }) }
                            DropdownMenuItem({ Text(L("مشاركة", "Share")) }, { menu = false; sharing = n })
                            DropdownMenuItem({ Text(L("لأعلى", "Move up")) }, { menu = false; books.move(work, n.id, -1); changed() })
                            DropdownMenuItem({ Text(L("لأسفل", "Move down")) }, { menu = false; books.move(work, n.id, 1); changed() })
                            DropdownMenuItem({ Text(L("بيانات", "Details")) }, { menu = false; editing = n })
                            DropdownMenuItem({ Text(L("إلى المحذوفات", "Move to bin")) }, { menu = false; books.change(work, n.id) { it.copy(trashed = true) }; changed() })
                        }
                    }
                }
            }
            HorizontalDivider()
        }
        val bin = work.nodes.filter { it.trashed }
        if (bin.isNotEmpty()) {
            item { Text(L("المحذوفات", "Bin"), Modifier.padding(top = 18.dp), fontWeight = FontWeight.Bold) }
            items(bin, key = { it.id }) { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.title, Modifier.weight(1f))
                    TextButton({ books.change(work, n.id) { it.copy(trashed = false) }; changed() }) { Text(L("استرجاع", "Restore")) }
                }
            }
        }
    }

    adding?.let { (parent, kind) ->
        NameDialog(kindName(kind), "", { adding = null }) { books.add(work, parent, kind, it); changed() }
    }
    editing?.let { n ->
        var title by remember(n.id) { mutableStateOf(n.title) }
        var status by remember(n.id) { mutableStateOf(n.status) }
        var tags by remember(n.id) { mutableStateOf(n.tags) }
        var summary by remember(n.id) { mutableStateOf(n.summary) }
        var target by remember(n.id) { mutableStateOf(if (n.goal > 0) n.goal.toString() else "") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(L("بيانات", "Details")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text(L("الاسم")) }, singleLine = true)
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                        Status.entries.forEach { s -> FilterChip(status == s, { status = s }, { Text(statusName(s)) }) }
                    }
                    OutlinedTextField(tags, { tags = it }, label = { Text(L("الوسوم", "Tags")) })
                    OutlinedTextField(summary, { summary = it }, label = { Text(L("الملخص", "Summary")) })
                    OutlinedTextField(target, { target = it.filter(Char::isDigit).take(8) }, label = { Text(L("هدف الكلمات", "Word goal")) }, singleLine = true)
                }
            },
            confirmButton = {
                Button({
                    books.change(work, n.id) { it.copy(title = title.trim().ifEmpty { n.title }, status = status, tags = tags.trim(), summary = summary, goal = target.toIntOrNull() ?: 0) }
                    editing = null
                    changed()
                }) { Text(L("حفظ")) }
            },
            dismissButton = { TextButton({ editing = null }) { Text(L("إلغاء")) } },
        )
    }
    if (panel == "export") Info(L("تصدير"), { panel = "" }) {
        listOf<Pair<String, () -> Unit>>(
            "PDF" to { pdf("$name.pdf") }, "Word (DOCX)" to { docx("$name.docx") }, "EPUB" to { epub("$name.epub") },
            "Markdown" to { md("$name.md") }, "TXT" to { txt("$name.txt") }, "JSON" to { json("$name.json") },
        ).forEach { (label, go) -> TextButton({ panel = ""; go() }) { Text(label) } }
    }
    sharing?.let { n ->
        val whole = n.id == work.root.id
        val title = if (whole) work.root.title else n.title
        fun parts() = BookFiles.sections(books, work, n.id)
        Info(L("مشاركة «$title»", "Share «$title»"), { sharing = null }) {
            @Composable
            fun send(label: String, extension: String, mime: String, write: (java.io.OutputStream) -> Unit) {
                TextButton({ sharing = null; shareFile(context, title, extension, mime, write) }) { Text(label) }
            }
            send("PDF", "pdf", "application/pdf") { bookPdf(title, parts(), it, if (whole) cover else null) }
            send("Word (DOCX)", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document") { BookFiles.docx(parts(), it) }
            send("EPUB", "epub", "application/epub+zip") { BookFiles.epub(title, parts(), n.id, it, if (whole) cover?.readBytes() else null) }
            send("TXT", "txt", "text/plain") { it.write(BookFiles.plain(parts()).toByteArray()) }
            send("Markdown", "md", "text/markdown") { it.write(BookFiles.markdown(parts()).toByteArray()) }
        }
    }
    if (panel == "timeline") Timeline(books, work) { panel = "" }
    if (panel == "radar") Info(L("رادار الاتساق", "Consistency radar"), { panel = "" }) {
        val found = remember { Words.radar(work.tree().map { it.first.title to books.text(work.id, it.first.id) }).take(100) }
        Text(L("كلمات مكتوبة بأكتر من شكل. راجعها بنفسك، مفيش حاجة بتتغير لوحدها.", "Words written in more than one way. Nothing is changed for you."))
        if (found.isEmpty()) Text(L("مفيش اختلافات.", "No differences."), Modifier.padding(top = 12.dp))
        found.forEach { s ->
            Column(Modifier.padding(top = 12.dp)) {
                s.forms.forEach { (form, n) -> Text("$form ($n) — ${s.places[form].orEmpty().take(4).joinToString("، ")}") }
            }
        }
    }
    if (panel == "rhythm") Info(L("خريطة الإيقاع", "Rhythm map"), { panel = "" }) {
        val rows = remember { work.tree().map { it.first.title to Words.rhythm(books.text(work.id, it.first.id)) }.filter { it.second.sentences.isNotEmpty() } }
        if (rows.isEmpty()) Text(L("لسه مفيش نص.", "No text yet."))
        val longest = rows.maxOfOrNull { it.second.average }?.coerceAtLeast(1) ?: 1
        rows.forEach { (title, r) ->
            Column(Modifier.padding(top = 12.dp)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(L("${r.sentences.size} جملة · متوسط ${r.average} كلمة · حوار ${r.dialogue}%", "${r.sentences.size} sentences · ${r.average} words on average · ${r.dialogue}% dialogue"), fontSize = 13.sp)
                Box(Modifier.fillMaxWidth(r.average / longest.toFloat()).height(8.dp).background(MaterialTheme.colorScheme.primary))
            }
        }
    }
    if (removing) Confirm(L("حذف «${work.root.title}» بكل اللي فيه وكل نسخه نهائياً؟", "Delete «${work.root.title}» with all its text and versions, for good?"), { removing = false }, delete)
}

/** The chosen picture, made small enough for a book, saved beside the work as its cover. */
private fun saveCover(context: Context, books: Books, work: String, uri: Uri) {
    val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
    val picture = android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > 1600) decoder.setTargetSize(info.size.width * 1600 / longest, info.size.height * 1600 / longest)
    }
    val bytes = java.io.ByteArrayOutputStream()
    picture.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, bytes)
    books.setCover(work, bytes.toByteArray())
}

/** Makes a new book from a file; the kind is told by its name, or else by the type the sender gives. */
internal fun importBook(context: Context, books: Books, uri: Uri): Work {
    var name = ""
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) name = it.getString(0).orEmpty() }
    val known = listOf("md", "markdown", "txt", "docx", "epub", "json")
    val type = context.contentResolver.getType(uri).orEmpty()
    val extension = name.substringAfterLast('.', "").lowercase().takeIf { it in known } ?: when {
        type.endsWith("wordprocessingml.document") -> "docx"
        type == "application/epub+zip" -> "epub"
        type.startsWith("text/") -> "txt"
        else -> error(L("المتاح: MD و TXT و DOCX و EPUB و JSON", "Supported: MD, TXT, DOCX, EPUB and JSON"))
    }
    val text = context.contentResolver.openInputStream(uri)!!.use {
        when (extension) {
            "docx" -> BookFiles.readDocx(it)
            "epub" -> BookFiles.readEpub(it)
            else -> it.reader().readText()
        }
    }
    return if (extension == "json") BookFiles.importJson(books, text)
    else BookFiles.import(books, name.substringBeforeLast('.').ifBlank { L("كتاب", "Book") }, text)
}
