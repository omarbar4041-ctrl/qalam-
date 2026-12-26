package com.qalam.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.qalam.app.core.*
import kotlin.math.roundToInt
import kotlin.math.sin

/** A small card: a title, four short tabs and plain rows. */
@Composable
fun SettingsDialog(close: () -> Unit, content: @Composable ColumnScope.(Int) -> Unit) = androidx.compose.ui.window.Dialog(close) {
    var tab by remember { mutableIntStateOf(0) }
    Surface(Modifier.widthIn(max = 280.dp), shape = RoundedCornerShape(16.dp), color = BarColor, contentColor = BarContent, shadowElevation = 6.dp) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(L("الإعدادات"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text("✕", Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = close).padding(8.dp))
            }
            Row(Modifier.fillMaxWidth().background(BarContent.copy(alpha = 0.06f), RoundedCornerShape(9.dp)).padding(2.dp)) {
                listOf(L("الشاشة"), L("الكتابة"), L("الصفحات"), L("الأدوات")).forEachIndexed { i, name ->
                    Text(
                        name,
                        Modifier.weight(1f).clip(RoundedCornerShape(7.dp))
                            .background(if (tab == i) Color(0xFF3B7CF6) else Color.Transparent)
                            .clickable { tab = i }.padding(vertical = 5.dp),
                        color = if (tab == i) Color.White else BarContent,
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                    )
                }
            }
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodySmall) {
                key(tab) { Column(Modifier.weight(1f, fill = false).padding(top = 4.dp).heightIn(max = 300.dp).verticalScroll(rememberScrollState())) { content(tab) } }
            }
        }
    }
}

/** The tools of the bar as small switches side by side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolChips(all: List<Pair<String, String>>, on: (String) -> Boolean, flip: (String) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        all.forEach { (id, name) ->
            Text(
                name,
                Modifier.clip(RoundedCornerShape(14.dp))
                    .background(if (on(id)) Color(0xFF3B7CF6).copy(alpha = 0.18f) else BarContent.copy(alpha = 0.06f))
                    .clickable { flip(id) }.padding(horizontal = 10.dp, vertical = 6.dp),
                color = BarContent.copy(alpha = if (on(id)) 1f else 0.45f),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }

@Composable
fun SectionTitle(text: String) = Text(
    text, Modifier.padding(top = 6.dp, bottom = 2.dp), color = Color(0xFF3B7CF6),
    style = MaterialTheme.typography.labelLarge,
)

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 32.dp).clickable { onChange(!checked) }.padding(vertical = 1.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodySmall)
    Box(Modifier.size(34.dp, 22.dp), Alignment.Center) { Switch(checked, onChange, Modifier.requiredSize(52.dp, 32.dp).scale(0.62f)) }
}

@Composable
fun ActionRow(label: String, onClick: () -> Unit) = Text(
    label,
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 7.dp),
    style = MaterialTheme.typography.bodySmall,
)

/** What the screen is really running at, and the way to the phone's own screen settings. */
@Composable
fun ScreenRateSection() {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    var now by remember { mutableIntStateOf(0) }
    var most by remember { mutableIntStateOf(0) }
    // read again every second, so a change made in the phone's settings shows here
    LaunchedEffect(Unit) {
        while (true) {
            view.display?.let { d ->
                now = d.refreshRate.roundToInt()
                most = d.supportedModes.maxOf { it.refreshRate }.roundToInt()
            }
            kotlinx.coroutines.delay(1000)
        }
    }
    SectionTitle(L("الشاشة"))
    Text(L("المعدل دلوقتي: $now هرتز — أقصى ما يعرضه الجهاز للتطبيق: $most هرتز", "Current rate: $now Hz — the most the device gives the app: $most Hz"), Modifier.padding(vertical = 6.dp))
    ActionRow(L("فتح إعدادات شاشة الهاتف")) {
        runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)) }
    }
}

/** A translucent bar for following the line being read; drag it with a finger. */
@Composable
fun BoxScope.ReadingPointer() {
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(300f) }
    Box(
        Modifier.align(Alignment.TopCenter).absoluteOffset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(300.dp, 46.dp)
            .background(Accent.copy(alpha = 0.28f), RoundedCornerShape(23.dp))
            .border(2.dp, Accent.copy(alpha = 0.8f), RoundedCornerShape(23.dp))
            .pointerInput(Unit) { detectDragGestures { c, d -> c.consume(); x += d.x; y += d.y } },
    )
}

/** Touch anywhere and a glowing ring pulses there for a moment. */
@Composable
fun BoxScope.MarkOverlay(exit: () -> Unit) {
    val marks = remember { mutableStateListOf<Pair<Offset, Long>>() }
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { now = it / 1_000_000 }
            marks.removeAll { now - it.second > 2500 }
        }
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { marks.add(it to now) } }) {
        Canvas(Modifier.fillMaxSize()) {
            marks.forEach { (at, t) ->
                val age = ((now - t) / 2500f).coerceIn(0f, 1f)
                val radius = 26.dp.toPx() + 9.dp.toPx() * sin(age * 18f)
                drawCircle(Accent.copy(alpha = 0.22f * (1 - age)), radius * 1.6f, at)
                drawCircle(Accent.copy(alpha = 1 - age), radius, at, style = DrawStroke(width = 5.dp.toPx()))
            }
        }
        FilledTonalButton(onClick = exit, Modifier.align(Alignment.TopCenter).padding(top = 14.dp)) {
            Text(L("وضع علامة مهم: المس أي مكان · اضغط هنا للخروج"))
        }
    }
}

@Composable
fun IndexDialog(notebook: Notebook, current: Int, go: (Int) -> Unit, rename: (Int, String) -> Unit, close: () -> Unit) {
    var renaming by remember { mutableStateOf<Int?>(null) }
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        shape = RoundedCornerShape(28.dp),
        title = { Text(L("فهرس الدفتر")) },
        text = {
            LazyColumn {
                itemsIndexed(notebook.pages, key = { _, p -> p.id }) { i, p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${i + 1}.  " + p.title.ifBlank { L("صفحة ${i + 1}", "Page ${i + 1}") },
                            Modifier.weight(1f).clickable { go(i); close() }.padding(vertical = 10.dp),
                            color = if (i == current) Accent else MaterialTheme.colorScheme.onSurface,
                        )
                        TextButton(onClick = { renaming = i; text = p.title }) { Text(L("تسمية")) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(L("إغلاق")) } },
    )
    renaming?.let { i ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(L("عنوان الصفحة ${i + 1}", "Title of page ${i + 1}")) },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { rename(i, text); renaming = null }) { Text(L("حفظ")) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(L("إلغاء")) } },
        )
    }
}

@Composable
fun CopyDialog(library: Library, notebook: Notebook, index: Int, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val all = remember { library.list().filterNot { library.isHtml(it.id) } }
    AlertDialog(
        onDismissRequest = close,
        shape = RoundedCornerShape(28.dp),
        title = { Text(L("انسخ الصفحة ${index + 1} إلى دفتر", "Copy page ${index + 1} to a notebook")) },
        text = {
            LazyColumn {
                itemsIndexed(all, key = { _, n -> n.id }) { _, n ->
                    Text(
                        n.title + if (n.id == notebook.id) L("  (هذا الدفتر)") else "",
                        Modifier.fillMaxWidth().clickable {
                            close()
                            io.execute {
                                val result = runCatching { library.copyPageTo(notebook, index, n.id) }
                                context.mainExecutor.execute {
                                    android.widget.Toast.makeText(
                                        context, if (result.isSuccess) L("تم النسخ إلى «${n.title}»", "Copied to «${n.title}»") else L("تعذر النسخ"),
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(L("إلغاء")) } },
    )
}

@Composable
fun RangeDialog(pages: Int, close: () -> Unit, ok: (Int, Int) -> Unit) {
    var from by remember { mutableStateOf("1") }
    var to by remember { mutableStateOf(pages.toString()) }
    val a = from.toIntOrNull()
    val b = to.toIntOrNull()
    val valid = a != null && b != null && a in 1..b && b <= pages
    AlertDialog(
        onDismissRequest = close,
        shape = RoundedCornerShape(28.dp),
        title = { Text(L("تصدير PDF من صفحة لصفحة")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(from, { from = it }, label = { Text(L("من صفحة")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(to, { to = it }, label = { Text(L("إلى صفحة (الأخيرة $pages)", "To page (last is $pages)")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { close(); ok(a!!, b!!) }) { Text(L("تصدير")) } },
        dismissButton = { TextButton(onClick = close) { Text(L("إلغاء")) } },
    )
}

/** Every finger gesture with how to do it and the number of fingers that does it. */
@Composable
fun GesturesDialog(on: Map<Gesture, Int>, set: (Gesture, Int) -> Unit, close: () -> Unit) = androidx.compose.material3.AlertDialog(
    onDismissRequest = close,
    title = { Text(L("الإيماءات")) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(L("اختار لكل حاجة بكام صباع"), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall)
            Gesture.entries.forEach { g ->
                Text(L(g.title), style = MaterialTheme.typography.titleSmall)
                Text(L(g.help), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.padding(top = 4.dp, bottom = 12.dp), Arrangement.spacedBy(6.dp)) {
                    (listOf(0) + g.choices).forEach { count ->
                        val chosen = (on[g] ?: 0) == count
                        Text(
                            if (count == 0) L("إيقاف") else "$count",
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .background(if (chosen) Color(0xFF3B7CF6) else BarContent.copy(alpha = 0.08f))
                                .clickable { set(g, count) }.padding(horizontal = 14.dp, vertical = 7.dp),
                            color = if (chosen) Color.White else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    },
    confirmButton = { androidx.compose.material3.TextButton(close) { Text(L("تم")) } },
)
