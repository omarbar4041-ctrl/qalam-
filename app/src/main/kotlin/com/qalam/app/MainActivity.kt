package com.qalam.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import com.qalam.app.core.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { App() }
            }
        }
    }
}

private val toolNames = listOf(
    Tool.INK to "حبر", Tool.BALLPOINT to "جاف", Tool.PENCIL to "رصاص",
    Tool.CALLIGRAPHY to "خط عربي", Tool.HIGHLIGHTER to "هايلايتر",
)
private val colors = listOf(
    "أسود" to Color.Black, "أزرق" to Color(0xFF1565C0), "أحمر" to Color(0xFFC62828),
    "أخضر" to Color(0xFF2E7D32), "أصفر" to Color(0xFFFBC02D), "أبيض" to Color.White,
)

@Composable
fun Editor(library: Library, start: Notebook, onBack: () -> Unit) {
    var notebook by remember { mutableStateOf(start) }
    var index by remember { mutableIntStateOf(0) }
    val info = notebook.pages[index]
    BackHandler(onBack = onBack)
    val exportPdf = rememberExporter("application/pdf") { Pdf.export(library, notebook, it) }
    val exportPng = rememberExporter("image/png") { Pdf.exportImage(library, notebook.id, notebook.pages[index], it) }

    fun go(to: Int) {
        index = to.coerceIn(0, notebook.pages.lastIndex)
    }
    var tool by remember { mutableStateOf(Tool.INK) }
    var color by remember { mutableStateOf(Color.Black) }
    var width by remember { mutableFloatStateOf(3f) }
    var smoothing by remember { mutableFloatStateOf(0.3f) }
    var erasing by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf(false) }
    var highlighterOnly by remember { mutableStateOf(false) }
    var finger by remember { mutableStateOf(false) }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<InkView?>(null) }

    var special by remember { mutableStateOf(Special.NONE) }
    var shape by remember { mutableStateOf(Shape.AUTO) }
    var curtain by remember { mutableFloatStateOf(0f) }
    var hasSelection by remember { mutableStateOf(false) }
    var presenting by remember { mutableStateOf(false) }
    var cameraOn by remember { mutableStateOf(false) }
    val toggleCamera = rememberCameraToggle(cameraOn) { cameraOn = it }
    Immersive(presenting)
    ExternalScreen { view }
    LaunchedEffect(notebook.id, index) { RecordService.chapter("${notebook.title} - صفحة ${index + 1}") }
    BackHandler(enabled = presenting) { presenting = false; special = Special.NONE; curtain = 0f; cameraOn = false }

    Surface {
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (!presenting) {
            ToolRow {
                Button(onClick = { presenting = true }) { Text("وضع الشرح") }
                Choice("تحديد", special == Special.LASSO) { special = toggle(special, Special.LASSO); erasing = false }
                Choice("أشكال", special == Special.SHAPE) { special = toggle(special, Special.SHAPE); erasing = false }
                if (special == Special.SHAPE) {
                    Choice("تلقائي", shape == Shape.AUTO) { shape = Shape.AUTO }
                    Choice("سهم", shape == Shape.ARROW) { shape = Shape.ARROW }
                    Choice("جدول 3×3", shape == Shape.TABLE) { shape = Shape.TABLE }
                    Choice("قوس", shape == Shape.BRACKET) { shape = Shape.BRACKET }
                    Choice("سهم ربط", shape == Shape.LINK) { shape = Shape.LINK }
                    Choice("إخفاء الإجابة", shape == Shape.COVER) { shape = Shape.COVER }
                }
                if (hasSelection) {
                    TextButton(onClick = { view?.scaleSelection(1.25f) }) { Text("تكبير") }
                    TextButton(onClick = { view?.scaleSelection(0.8f) }) { Text("تصغير") }
                    TextButton(onClick = { view?.recolorSelection(color.toArgb()) }) { Text("تطبيق اللون") }
                    TextButton(onClick = { view?.duplicateSelection() }) { Text("نسخ") }
                    TextButton(onClick = { view?.deleteSelection() }) { Text("حذف المحدد") }
                }
            }
            ToolRow {
                TextButton(onClick = onBack) { Text("المكتبة") }
                TextButton(onClick = { go(index - 1) }, enabled = index > 0) { Text("السابقة") }
                Text("${index + 1} / ${notebook.pages.size}")
                TextButton(onClick = { go(index + 1) }, enabled = index < notebook.pages.lastIndex) { Text("التالية") }
                TextButton(onClick = {
                    notebook = library.addPage(notebook, index, if (info.pdfPage < 0) info.paper else Paper.WHITE)
                    go(index + 1)
                }) { Text("صفحة جديدة") }
                var confirm by remember { mutableStateOf(false) }
                TextButton(onClick = { confirm = true }, enabled = notebook.pages.size > 1) { Text("حذف الصفحة") }
                if (confirm) Confirm("حذف هذه الصفحة نهائياً؟", { confirm = false }) {
                    val gone = index
                    go(if (gone == notebook.pages.lastIndex) gone - 1 else gone)
                    notebook = library.deletePage(notebook, gone)
                    index = index.coerceAtMost(notebook.pages.lastIndex)
                }
                TextButton(onClick = { exportPdf("${notebook.title}.pdf") }) { Text("تصدير PDF") }
                TextButton(onClick = { exportPng("${notebook.title}-${index + 1}.png") }) { Text("تصدير صورة") }
            }
            ArabicBar(library, notebook, color.toArgb(), hasSelection) { view }
            ToolRow {
                TextButton(onClick = { view?.undo() }, enabled = canUndo) { Text("تراجع") }
                TextButton(onClick = { view?.redo() }, enabled = canRedo) { Text("إعادة") }
                toolNames.forEach { (t, name) ->
                    Choice(name, !erasing && special == Special.NONE && tool == t) { tool = t; erasing = false; special = Special.NONE }
                }
                Choice("ممحاة", erasing) { erasing = true; special = Special.NONE }
                TextButton(onClick = { view?.resetZoom() }) { Text("ملء العرض") }
            }
            ToolRow {
                if (erasing) {
                    Choice("جزء من الخط", partial) { partial = !partial }
                    Choice("هايلايتر فقط", highlighterOnly) { highlighterOnly = !highlighterOnly }
                } else {
                    colors.forEach { (name, c) -> Choice("● $name", color == c, c) { color = c } }
                    Text("السمك")
                    Slider(width, { width = it }, valueRange = 1f..12f, modifier = Modifier.width(140.dp))
                    Text("التنعيم")
                    Slider(smoothing, { smoothing = it }, modifier = Modifier.width(140.dp))
                }
                Choice("الكتابة بالإصبع", finger) { finger = !finger }
            }
            }
            key(notebook.id, info.id) {
            DisposableEffect(Unit) { hasSelection = false; curtain = 0f; onDispose {} }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
                factory = { viewContext ->
                    InkView(viewContext, library, notebook.id, info) { u, r -> canUndo = u; canRedo = r }.also { view = it }
                },
                update = {
                    it.tool = tool
                    it.color = color.toArgb()
                    it.penWidth = width
                    it.smoothing = smoothing
                    it.erasing = erasing
                    it.partialErase = partial
                    it.highlighterOnly = highlighterOnly
                    it.fingerDraws = finger
                    it.onSelection = { value -> hasSelection = value }
                    it.special = special
                    it.shape = shape
                    it.curtain = curtain
                },
            )
            }
        }
        if (cameraOn) CameraWindow()
        if (presenting) FloatingBar {
            RecordButtons()
            Choice("كاميرا", cameraOn) { toggleCamera() }
            Choice("إخفاء الإجابة", special == Special.SHAPE && shape == Shape.COVER) {
                special = if (special == Special.SHAPE) Special.NONE else Special.SHAPE
                shape = Shape.COVER; erasing = false
            }
            QuestionTimer()
            // three favourite pens, one tap each
            listOf(
                Triple("قلم أسود", Tool.INK, Color.Black),
                Triple("قلم أحمر", Tool.INK, Color(0xFFC62828)),
                Triple("هايلايتر", Tool.HIGHLIGHTER, Color(0xFFFBC02D)),
            ).forEach { (name, t, c) ->
                Choice(name, !erasing && special == Special.NONE && tool == t && color == c) {
                    tool = t; color = c; erasing = false; special = Special.NONE
                }
            }
            Choice("ممحاة", erasing) { erasing = true; special = Special.NONE }
            Choice("ليزر", special == Special.LASER) { special = toggle(special, Special.LASER); erasing = false }
            Choice("بقعة ضوء", special == Special.SPOTLIGHT) { special = toggle(special, Special.SPOTLIGHT); erasing = false }
            Choice("حبر مؤقت", special == Special.TEMP_INK) { special = toggle(special, Special.TEMP_INK); erasing = false }
            Choice("ستارة", curtain > 0f) { curtain = if (curtain > 0f) 0f else 0.75f }
            if (curtain > 0f) Slider(curtain, { curtain = it }, valueRange = 0.05f..1f, modifier = Modifier.width(160.dp))
            TextButton(onClick = { view?.undo() }, enabled = canUndo) { Text("تراجع") }
            TextButton(onClick = { go(index - 1) }, enabled = index > 0) { Text("السابقة") }
            TextButton(onClick = { go(index + 1) }, enabled = index < notebook.pages.lastIndex) { Text("التالية") }
            TextButton(onClick = { presenting = false; special = Special.NONE; curtain = 0f; cameraOn = false }) { Text("خروج") }
        }
        }
    }
}

private fun toggle(current: Special, value: Special) = if (current == value) Special.NONE else value

@Composable
private fun ToolRow(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)

@Composable
private fun Choice(label: String, selected: Boolean, color: Color? = null, onClick: () -> Unit) = FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label, color = color?.takeIf { it != Color.Black && it != Color.White } ?: Color.Unspecified) },
    modifier = Modifier.heightIn(min = 48.dp),
)
