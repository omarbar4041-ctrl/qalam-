package com.qalam.app

import android.content.Context
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.qalam.app.core.*

/** Android's own text field: it handles Arabic, mixed direction, tashkeel and the cursor correctly. */
private class TypingField(context: Context) : EditText(context) {
    var cursorMoved: () -> Unit = {}
    var shortcut: (Int, Boolean) -> Boolean = { _, _ -> false }
    override fun onSelectionChanged(start: Int, end: Int) {
        super.onSelectionChanged(start, end)
        @Suppress("UNNECESSARY_SAFE_CALL")
        cursorMoved?.invoke()
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean =
        shortcut(keyCode, event.isShiftPressed) || super.onKeyShortcut(keyCode, event)
}

private class Current(color: Int) : BackgroundColorSpan(color)
private class Noted(color: Int) : BackgroundColorSpan(color)

private val commands get() = listOf(
    L("عنوان", "Heading") to "## ",
    L("قائمة", "List") to "- ",
    L("اقتباس", "Quote") to "> ",
    L("حوار", "Dialogue") to "— ",
    L("فاصل مشاهد", "Scene break") to "\n* * *\n",
    L("جدول", "Table") to "|   |   |\n|---|---|\n|   |   |\n",
    L("كود", "Code") to "```\n\n```\n",
    L("هامش", "Footnote") to "[^1]: ",
    L("تاريخ اليوم", "Today") to java.time.LocalDate.now().toString(),
    L("قالب شخصية", "Character sheet") to L("## الشخصية\nالاسم: \nالعمر: \nالشكل: \nهدفها: \n", "## Character\nName: \nAge: \nLooks: \nGoal: \n"),
    L("قالب مشهد", "Scene plan") to L("## المشهد\nالمكان: \nالوقت: \nمين موجود: \nاللي بيحصل: \n", "## Scene\nPlace: \nTime: \nWho: \nWhat happens: \n"),
)

@Composable
fun WritingScreen(books: Books, work: String, node: String, open: (String) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("qalam", Context.MODE_PRIVATE) }
    var size by remember { mutableIntStateOf(prefs.getInt("textSize", 20)) }
    var spacing by remember { mutableFloatStateOf(prefs.getFloat("textSpacing", 1.4f)) }
    var width by remember { mutableIntStateOf(prefs.getInt("textWidth", 720)) }
    var mark by remember { mutableStateOf(prefs.getBoolean("textMark", false)) }
    var focus by remember { mutableStateOf(false) }
    var words by remember { mutableIntStateOf(0) }
    var slash by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    val title = remember { books.read(work).node(node)?.title.orEmpty() }
    val initial = remember { books.text(work, node) }
    val page = remember { TypingField(context) }
    var dirty by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val undo = remember { ArrayDeque<Pair<String, Int>>() }
    val redo = remember { ArrayDeque<Pair<String, Int>>() }
    var stepping by remember { mutableStateOf(false) }

    // words added today, over everything written
    val day = java.time.LocalDate.now().toString()
    var today by remember { mutableIntStateOf(if (prefs.getString("writeDay", "") == day) prefs.getInt("writeCount", 0) else 0) }
    var daily by remember { mutableIntStateOf(prefs.getInt("writeGoal", 500)) }
    var counted by remember { mutableIntStateOf(Words.count(initial)) }

    fun save() {
        if (!dirty) return
        val text = page.text.toString()
        runCatching { books.write(work, node, text) }
            .onSuccess {
                dirty = false; failed = false
                val now = Words.count(text)
                today += now - counted
                counted = now
                prefs.edit().putString("writeDay", day).putInt("writeCount", today).apply()
            }
            .onFailure { failed = true }
    }

    var comments by remember { mutableStateOf(books.comments(work, node)) }
    var commenting by remember { mutableStateOf<Comment?>(null) }
    var commentList by remember { mutableStateOf(false) }
    fun keepComments(next: List<Comment>) {
        runCatching { books.setComments(work, node, next) }.onSuccess { comments = next }.onFailure { failed = true }
    }
    fun addComment() {
        val a = minOf(page.selectionStart, page.selectionEnd).coerceAtLeast(0)
        val b = maxOf(page.selectionStart, page.selectionEnd).coerceAtLeast(0)
        if (a == b) android.widget.Toast.makeText(context, L("حدد الكلام الأول", "Select some text first"), android.widget.Toast.LENGTH_SHORT).show()
        else commenting = Comment(a, page.text.substring(a, b).take(2000), "")
    }

    fun highlight() {
        val text = page.text ?: return
        text.getSpans(0, text.length, Noted::class.java).forEach(text::removeSpan)
        if (comments.isNotEmpty()) {
            val whole = text.toString()
            comments.forEach { c ->
                val from = c.find(whole)
                if (from >= 0) text.setSpan(Noted(0x553399FF), from, from + c.quote.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        text.getSpans(0, text.length, Current::class.java).forEach(text::removeSpan)
        if (!mark) return
        val at = page.selectionStart.coerceIn(0, text.length)
        val from = text.lastIndexOf('\n', at - 1) + 1
        val to = text.indexOf('\n', at).let { if (it < 0) text.length else it }
        if (to > from) text.setSpan(Current(0x33FFB300), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    fun put(text: String) {
        val a = page.selectionStart.coerceAtLeast(0)
        val b = page.selectionEnd.coerceAtLeast(0)
        page.text.replace(minOf(a, b), maxOf(a, b), text)
        page.requestFocus()
    }

    fun step(from: ArrayDeque<Pair<String, Int>>, to: ArrayDeque<Pair<String, Int>>) {
        val (text, cursor) = from.removeLastOrNull() ?: return
        to.addLast(page.text.toString() to page.selectionStart)
        stepping = true
        page.setText(text)
        page.setSelection(cursor.coerceIn(0, page.length()))
        stepping = false
    }

    val speech = remember { arrayOfNulls<TextToSpeech>(1) }
    fun speak() {
        if (speaking) { speech[0]?.stop(); speaking = false; return }
        val a = page.selectionStart
        val b = page.selectionEnd
        val text = if (a != b) page.text.substring(minOf(a, b), maxOf(a, b)) else page.text.substring(a.coerceAtLeast(0))
        fun say(engine: TextToSpeech) {
            engine.language = java.util.Locale(if (text.any { it in '\u0600'..'\u06FF' }) "ar" else "en")
            text.chunked(3000).forEachIndexed { i, part -> engine.speak(part, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "p$i") }
            speaking = true
        }
        speech[0]?.let { say(it); return }
        speech[0] = TextToSpeech(context.applicationContext) { status -> if (status == TextToSpeech.SUCCESS) speech[0]?.let(::say) }
    }

    fun leave() { save(); if (!failed) close() else android.widget.Toast.makeText(context, L("تعذر الحفظ، فضّي مساحة وجرّب تاني", "Could not save; free some space and try again"), android.widget.Toast.LENGTH_LONG).show() }
    BackHandler { if (focus) focus = false else leave() }

    // saved a moment after typing stops, at least every few seconds while typing, and when the app is left
    var typed by remember { mutableIntStateOf(0) }
    LaunchedEffect(typed) { kotlinx.coroutines.delay(400); save(); words = Words.count(page.text.toString()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(3000); save() } }
    val activity = context as androidx.activity.ComponentActivity
    DisposableEffect(Unit) {
        val watcher = androidx.lifecycle.LifecycleEventObserver { _, event -> if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) save() }
        activity.lifecycle.addObserver(watcher)
        onDispose { activity.lifecycle.removeObserver(watcher); save(); speech[0]?.shutdown() }
    }

    val background = MaterialTheme.colorScheme.surface
    val ink = MaterialTheme.colorScheme.onSurface
    Surface(Modifier.fillMaxSize(), color = background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!focus) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                TextButton(::leave) { Text(L("رجوع", "Back")) }
                TextButton({ step(undo, redo) }) { Text(L("تراجع", "Undo")) }
                TextButton({ step(redo, undo) }) { Text(L("إعادة", "Redo")) }
                TextButton({ slash = true }) { Text(L("/ أوامر", "/ Insert")) }
                TextButton({ addComment() }) { Text(L("علّق على المحدد", "Comment")) }
                TextButton({ commentList = true }) { Text(L("التعليقات", "Comments") + " (${comments.size})") }
                TextButton({ save(); linking = true }) { Text(L("الروابط", "Links")) }
                TextButton({ save(); history = true }) { Text(L("النسخ السابقة", "History")) }
                TextButton(::speak) { Text(if (speaking) L("إيقاف القراءة", "Stop reading") else L("اقرأ لي", "Read aloud")) }
                TextButton({ focus = true }) { Text(L("تركيز", "Focus")) }
                TextButton({ settings = true }) { Text(L("الشكل", "Look")) }
            }
            AndroidView(
                factory = {
                    page.apply {
                        setText(initial)
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        gravity = Gravity.TOP or Gravity.START
                        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                        setHorizontallyScrolling(false)
                        setPadding(32, 24, 32, 240)
                        hint = L("اكتب هنا… واكتب / في أول السطر للأوامر", "Write here… type / at the start of a line for commands")
                        addTextChangedListener(object : TextWatcher {
                            private var before = "" to 0
                            private var last = 0L
                            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                                // one undo step for each burst of typing
                                val now = System.currentTimeMillis()
                                if (!stepping && (now - last > 800 || count > 20)) {
                                    before = s.toString() to selectionStart
                                    undo.addLast(before)
                                    if (undo.size > 60) undo.removeFirst()
                                    redo.clear()
                                }
                                last = now
                            }

                            override fun onTextChanged(s: CharSequence, start: Int, previous: Int, count: Int) {
                                if (!stepping && previous == 0 && count == 1 && s[start] == '/' && (start == 0 || s[start - 1] == '\n')) slash = true
                            }

                            override fun afterTextChanged(s: Editable) { dirty = true; typed++ }
                        })
                        cursorMoved = { highlight() }
                        shortcut = { key, shift ->
                            when {
                                key == KeyEvent.KEYCODE_S -> { save(); true }
                                key == KeyEvent.KEYCODE_Z -> { if (shift) step(redo, undo) else step(undo, redo); true }
                                key == KeyEvent.KEYCODE_SLASH -> { slash = true; true }
                                key == KeyEvent.KEYCODE_D && shift -> { focus = !focus; true }
                                else -> false
                            }
                        }
                        words = Words.count(initial)
                    }
                },
                update = {
                    it.textSize = size.toFloat()
                    it.setLineSpacing(0f, spacing)
                    it.setTextColor(ink.toArgb())
                    it.setHintTextColor(ink.copy(alpha = 0.4f).toArgb())
                    comments
                    highlight()
                },
                modifier = Modifier.weight(1f).widthIn(max = width.dp).fillMaxWidth(),
            )
            if (failed) Text(L("لم يتم الحفظ!", "Not saved!"), color = Color.Red)
            if (!focus) Text("$title · $words " + L("كلمة", "words") + " · " + L("النهارده", "today") + " $today/$daily", Modifier.padding(4.dp))
            else TextButton({ focus = false }) { Text(L("خروج من التركيز", "Leave focus")) }
        }
    }

    commenting?.let { c ->
        var note by remember(c) { mutableStateOf(c.note) }
        AlertDialog(
            onDismissRequest = { commenting = null },
            title = { Text(L("تعليق", "Comment")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("«${c.quote.take(150)}»")
                    OutlinedTextField(note, { note = it }, label = { Text(L("التعليق", "Note")) })
                }
            },
            confirmButton = {
                Button({
                    if (note.isNotBlank()) keepComments(if (c in comments) comments.map { if (it == c) c.copy(note = note.trim()) else it } else comments + c.copy(note = note.trim()))
                    commenting = null
                }) { Text(L("حفظ", "Save")) }
            },
            dismissButton = { TextButton({ commenting = null }) { Text(L("إلغاء")) } },
        )
    }
    if (commentList) AlertDialog(
        onDismissRequest = { commentList = false },
        title = { Text(L("التعليقات", "Comments")) },
        text = {
            if (comments.isEmpty()) Text(L("حدد كلام واضغط «علّق على المحدد».", "Select text and press Comment."))
            LazyColumn {
                items(comments) { c ->
                    val at = c.find(page.text.toString())
                    Column(Modifier.fillMaxWidth().clickable(enabled = at >= 0) {
                        commentList = false
                        page.requestFocus()
                        page.setSelection(at, at + c.quote.length)
                    }.padding(vertical = 8.dp)) {
                        Text("«${c.quote.take(80)}»" + if (at < 0) " " + L("(الكلام اتغير)", "(text changed)") else "")
                        Text(c.note)
                        Row {
                            TextButton({ commentList = false; commenting = c }) { Text(L("تعديل", "Edit")) }
                            TextButton({ keepComments(comments - c) }) { Text(L("تم، امسحه", "Resolve")) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ commentList = false }) { Text(L("إغلاق", "Close")) } },
    )
    if (linking) Links(books, work, node, page.text.toString(), { linking = false }, { title -> linking = false; put("[[$title]]") }) { target ->
        linking = false
        save()
        if (!failed) open(target)
    }
    if (slash) {
        fun typedSlash() {
            val at = page.selectionStart
            if (at > 0 && page.text[at - 1] == '/') page.text.delete(at - 1, at)
        }
        AlertDialog(
            onDismissRequest = { slash = false },
            title = { Text(L("أوامر", "Commands")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    commands.forEach { (name, text) -> TextButton({ slash = false; typedSlash(); put(text) }) { Text(name) } }
                }
            },
            confirmButton = { TextButton({ slash = false }) { Text(L("إغلاق", "Close")) } },
        )
    }
    if (settings) AlertDialog(
        onDismissRequest = { settings = false },
        title = { Text(L("الشكل", "Look")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(L("حجم الخط", "Text size") + " $size")
                Slider(size.toFloat(), { size = it.toInt(); prefs.edit().putInt("textSize", size).apply() }, valueRange = 14f..40f)
                Text(L("تباعد السطور", "Line spacing"))
                Slider(spacing, { spacing = it; prefs.edit().putFloat("textSpacing", it).apply() }, valueRange = 1f..2.4f)
                Text(L("عرض العمود", "Column width"))
                Slider(width.toFloat(), { width = it.toInt(); prefs.edit().putInt("textWidth", width).apply() }, valueRange = 360f..1600f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(mark, { mark = it; prefs.edit().putBoolean("textMark", it).apply() })
                    Text("  " + L("تظليل الفقرة الحالية", "Highlight current paragraph"))
                }
                Text(L("الهدف اليومي", "Daily goal") + " $daily")
                Slider(daily.toFloat(), { daily = (it.toInt() / 100) * 100; prefs.edit().putInt("writeGoal", daily).apply() }, valueRange = 100f..5000f)
            }
        },
        confirmButton = { TextButton({ settings = false }) { Text(L("تمام")) } },
    )
    if (history) History(books, work, node, { page.text.toString() }, { history = false }) { old ->
        history = false
        // the text being replaced is kept first, so going back can itself be undone
        books.keep(work, node, page.text.toString())
        page.setText(old)
        save()
    }
}

/** Earlier versions of the text, each compared with what is there now. */
@Composable
private fun History(books: Books, work: String, node: String, current: () -> String, close: () -> Unit, restore: (String) -> Unit) {
    val versions = remember { books.versions(work, node) }
    var chosen by remember { mutableStateOf<String?>(null) }
    val format = remember { java.text.SimpleDateFormat("yyyy-MM-dd  HH:mm", java.util.Locale.US) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(L("النسخ السابقة", "History")) },
        text = {
            val old = chosen
            if (old == null) {
                if (versions.isEmpty()) Text(L("لسه مفيش نسخ سابقة. بتتعمل لوحدها وانت بتكتب.", "No earlier versions yet. They are made as you write."))
                LazyColumn {
                    items(versions) { (at, file) ->
                        Text(format.format(java.util.Date(at)), Modifier.fillMaxWidth().clickable { chosen = file.readText() }.padding(vertical = 14.dp))
                    }
                }
            } else {
                val lines = remember(old) { Words.diff(old, current()) }
                Column {
                    Text(L("الأحمر: كان في النسخة دي. الأخضر: موجود دلوقتي.", "Red: was in this version. Green: is there now."))
                    LazyColumn {
                        items(lines) { (edit, line) ->
                            val tint = when (edit) { Words.Edit.ADDED -> Color(0x3300AA44); Words.Edit.REMOVED -> Color(0x33E53935); else -> Color.Transparent }
                            Surface(color = tint, modifier = Modifier.fillMaxWidth()) { Text(line.ifEmpty { " " }) }
                        }
                    }
                }
            }
        },
        confirmButton = { chosen?.let { old -> Button({ restore(old) }) { Text(L("ارجع للنسخة دي", "Restore this")) } } },
        dismissButton = { TextButton({ if (chosen != null) chosen = null else close() }) { Text(L("رجوع", "Back")) } },
    )
}

/** Where this text points, what points back to it, and a way to add a new link. */
@Composable
private fun Links(books: Books, work: String, node: String, text: String, close: () -> Unit, add: (String) -> Unit, open: (String) -> Unit) {
    val all = remember { books.read(work).tree().map { it.first }.filter { it.kind != NodeKind.SERIES } }
    val own = remember { all.firstOrNull { it.id == node }?.title.orEmpty() }
    val out = remember { Words.links(text).map { title -> title to all.firstOrNull { Words.key(it.title) == Words.key(title) } } }
    val back = remember { all.filter { n -> n.id != node && Words.links(books.text(work, n.id)).any { Words.key(it) == Words.key(own) } } }
    var adding by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (adding) L("رابط لـ", "Link to") else L("الروابط", "Links")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (adding) all.filter { it.id != node }.forEach { n -> TextButton({ add(n.title) }) { Text(n.title) } }
                else {
                    Text(L("بيشاور على:", "Points to:"))
                    if (out.isEmpty()) Text("—")
                    out.forEach { (title, target) ->
                        TextButton({ target?.let { open(it.id) } }, enabled = target != null) { Text(if (target == null) "$title " + L("(مش موجود)", "(not found)") else title) }
                    }
                    Text(L("اللي بيشاور عليه:", "Pointed to by:"))
                    if (back.isEmpty()) Text("—")
                    back.forEach { n -> TextButton({ open(n.id) }) { Text(n.title) } }
                }
            }
        },
        confirmButton = { if (!adding) Button({ adding = true }) { Text(L("رابط جديد", "New link")) } },
        dismissButton = { TextButton(close) { Text(L("إغلاق", "Close")) } },
    )
}
