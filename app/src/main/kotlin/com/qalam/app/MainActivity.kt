package com.qalam.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import com.qalam.app.core.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        useFastestRefreshRate()
        setContent {
            QalamTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { App() }
            }
        }
    }
}

/** Asks for the screen's highest refresh rate (120 Hz where it exists) at the same resolution. */
@Suppress("DEPRECATION")
private fun ComponentActivity.useFastestRefreshRate() {
    val display = windowManager.defaultDisplay
    val now = display.mode
    val best = display.supportedModes
        .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
        .maxByOrNull { it.refreshRate } ?: return
    window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
}

val toolIcons = listOf(
    Triple(Tool.INK, Icons.ink, "حبر"), Triple(Tool.BALLPOINT, Icons.ballpoint, "جاف"),
    Triple(Tool.PENCIL, Icons.pencil, "رصاص"), Triple(Tool.CALLIGRAPHY, Icons.calligraphy, "خط عربي"),
    Triple(Tool.HIGHLIGHTER, Icons.highlighter, "هايلايتر"),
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
    var tool by remember { mutableStateOf(Tool.TEACHER) }
    var color by remember { mutableStateOf(Color(0xFF8B0F1A)) }
    var width by remember { mutableFloatStateOf(3f) }
    var smoothing by remember { mutableFloatStateOf(0.3f) }
    var erasing by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf(false) }
    var eraseFilter by remember { mutableStateOf(EraseFilter.ALL) }
    var eraseArea by remember { mutableStateOf(false) }
    var eraserSize by remember { mutableFloatStateOf(14f) }
    var eraseReturns by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var teacherInk by remember { mutableStateOf(true) }
    val appContext = LocalContext.current.applicationContext
    var finger by remember { mutableStateOf(false) }
    var lock by remember { mutableIntStateOf(0) }
    val paletteContext = LocalContext.current
    val myColors = rememberMyColors()
    var picking by remember { mutableStateOf(false) }
    var density by remember { mutableFloatStateOf(0.35f) }
    if (picking) ColorDialog(myColors, color, { picking = false }) {
        color = it
        erasing = false
    }
    // these settings are remembered between launches
    val prefs = remember { paletteSettings(paletteContext) }
    var scribble by remember { mutableStateOf(prefs.getBoolean("scribble", true)) }
    var hand by remember { mutableStateOf(prefs.getBoolean("hand", true)) }
    var handSize by remember { mutableFloatStateOf(prefs.getFloat("handSize", 36f)) }
    var scribbleLevel by remember { mutableIntStateOf(prefs.getInt("scribbleLevel", 1)) }
    var laserColor by remember { mutableIntStateOf(prefs.getInt("laserColor", 0xFFFF1744.toInt())) }
    var laserSize by remember { mutableFloatStateOf(prefs.getFloat("laserSize", 7f)) }
    var laserTrail by remember { mutableStateOf(prefs.getBoolean("laserTrail", true)) }
    var laserSeconds by remember { mutableFloatStateOf(prefs.getFloat("laserSeconds", 1.2f)) }
    var deletingColor by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(scribble, hand, handSize, scribbleLevel, laserColor, laserSize, laserTrail, laserSeconds) {
        prefs.edit().putBoolean("scribble", scribble).putBoolean("hand", hand).putFloat("handSize", handSize)
            .putInt("scribbleLevel", scribbleLevel).putInt("laserColor", laserColor).putFloat("laserSize", laserSize)
            .putBoolean("laserTrail", laserTrail).putFloat("laserSeconds", laserSeconds).apply()
    }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<InkView?>(null) }

    var special by remember { mutableStateOf(Special.NONE) }
    var shape by remember { mutableStateOf(Shape.AUTO) }
    var curtain by remember { mutableFloatStateOf(0f) }
    var hasSelection by remember { mutableStateOf(false) }
    var presenting by remember { mutableStateOf(false) }
    var arabic by remember { mutableStateOf(false) }
    var cameraOn by remember { mutableStateOf(false) }
    val toggleCamera = rememberCameraToggle(cameraOn) { cameraOn = it }
    // every pen remembers its own colour
    val toolColors = remember { mutableStateMapOf(Tool.HIGHLIGHTER to Color(0xFFFFD600), Tool.TEACHER to Color(0xFF8B0F1A)) }
    fun selectTool(t: Tool) {
        toolColors[tool] = color
        tool = t
        color = toolColors[t] ?: color
        erasing = false
        special = Special.NONE
    }
    var eraseMissReturns by remember { mutableStateOf(prefs.getBoolean("eraseMiss", false)) }
    var confirm by remember { mutableStateOf(false) }
    var showPages by remember { mutableStateOf(false) }
    var showFeatures by remember { mutableStateOf(false) }
    val pinned = remember { mutableStateListOf<String>().apply { addAll((prefs.getString("pinned", "bubble,flip") ?: "").split(',').filter { it.isNotBlank() }) } }
    LaunchedEffect(pinned.toList(), eraseMissReturns) {
        prefs.edit().putString("pinned", pinned.joinToString(",")).putBoolean("eraseMiss", eraseMissReturns).apply()
    }
    fun run(id: String) {
        fun shape(s: Shape) { special = Special.SHAPE; shape = s; erasing = false }
        fun special(s: Special) { special = toggle(special, s); erasing = false }
        when (id) {
            "pen_teacher" -> { teacherInk = true; selectTool(Tool.TEACHER) }
            "pen_ink" -> { teacherInk = false; selectTool(Tool.INK) }
            "pen_ball" -> selectTool(Tool.BALLPOINT)
            "pen_pencil" -> selectTool(Tool.PENCIL)
            "pen_cal" -> selectTool(Tool.CALLIGRAPHY)
            "pen_hl" -> selectTool(Tool.HIGHLIGHTER)
            "w_thin" -> width = 2f
            "w_med" -> width = 4f
            "w_thick" -> width = 8f
            "d_light" -> { density = 0.2f; selectTool(Tool.HIGHLIGHTER) }
            "d_strong" -> { density = 0.6f; selectTool(Tool.HIGHLIGHTER) }
            "eraser" -> { erasing = true; special = Special.NONE }
            "erase_part" -> { erasing = true; special = Special.NONE; eraseArea = false; partial = !partial }
            "erase_area" -> { erasing = true; special = Special.NONE; eraseArea = true }
            "erase_pen" -> { erasing = true; special = Special.NONE; eraseFilter = EraseFilter.PEN }
            "erase_hl" -> { erasing = true; special = Special.NONE; eraseFilter = EraseFilter.HIGHLIGHTER }
            "clear_page" -> clearing = true
            "lasso" -> special(Special.LASSO)
            "snip" -> special(Special.SNIP)
            "shape_auto" -> shape(Shape.AUTO)
            "shape_arrow" -> shape(Shape.ARROW)
            "shape_bracket" -> shape(Shape.BRACKET)
            "shape_link" -> shape(Shape.LINK)
            "shape_table" -> shape(Shape.TABLE)
            "shape_cover" -> shape(Shape.COVER)
            "laser" -> special(Special.LASER)
            "spot" -> special(Special.SPOTLIGHT)
            "temp" -> special(Special.TEMP_INK)
            "curtain" -> curtain = if (curtain > 0f) 0f else 0.75f
            "undo" -> view?.undo()
            "redo" -> view?.redo()
            "fit" -> view?.resetZoom()
            "zoom2" -> view?.zoomTo(2f)
            "lock" -> lock = (lock + 1) % 3
            "finger" -> finger = !finger
            "scribble" -> scribble = !scribble
            "hand" -> hand = !hand
            "pages" -> showPages = true
            "first" -> go(0)
            "last" -> go(notebook.pages.lastIndex)
            "new" -> { notebook = library.addPage(notebook, index, if (info.pdfPage < 0) info.paper else Paper.WHITE); go(index + 1) }
            "dup" -> { notebook = library.duplicatePage(notebook, index); go(index + 1) }
            "del" -> confirm = true
            "paper" -> if (info.pdfPage < 0) {
                notebook = library.setPaper(notebook, index, Paper.entries[(info.paper.ordinal + 1) % Paper.entries.size])
            }
            "tpl_parsing" -> view?.insertTemplate(Template.PARSING)
            "tpl_mind" -> view?.insertTemplate(Template.MIND_MAP)
            "tpl_verse" -> view?.insertTemplate(Template.VERSE)
            "tpl_simile" -> view?.insertTemplate(Template.SIMILE)
            "replay" -> view?.startReplay()
            "pdf" -> exportPdf("${notebook.title}.pdf")
            "png" -> exportPng("${notebook.title}-${index + 1}.png")
            "present" -> presenting = true
        }
    }
    fun active(id: String) = when (id) {
        "pen_teacher" -> !erasing && special == Special.NONE && tool == Tool.TEACHER
        "pen_ink" -> !erasing && special == Special.NONE && tool == Tool.INK
        "pen_ball" -> !erasing && special == Special.NONE && tool == Tool.BALLPOINT
        "pen_pencil" -> !erasing && special == Special.NONE && tool == Tool.PENCIL
        "pen_cal" -> !erasing && special == Special.NONE && tool == Tool.CALLIGRAPHY
        "pen_hl" -> !erasing && special == Special.NONE && tool == Tool.HIGHLIGHTER
        "eraser" -> erasing
        "lasso" -> special == Special.LASSO
        "snip" -> special == Special.SNIP
        "laser" -> special == Special.LASER
        "spot" -> special == Special.SPOTLIGHT
        "temp" -> special == Special.TEMP_INK
        "curtain" -> curtain > 0f
        "finger" -> finger
        "scribble" -> scribble
        "hand" -> hand
        "lock" -> lock != 0
        else -> false
    }
    Immersive(presenting)
    ExternalScreen { view }
    LaunchedEffect(notebook.id, index) { RecordService.chapter("${notebook.title} - صفحة ${index + 1}") }
    BackHandler(enabled = presenting) { presenting = false; special = Special.NONE; curtain = 0f; cameraOn = false }

    Surface {
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (!presenting) {
                var menu by remember { mutableStateOf(false) }
                var options by remember { mutableStateOf(false) }
                val drawing = !erasing && special == Special.NONE
                fun pen(t: Tool) {
                    // a second tap on the chosen tool opens its settings
                    if (drawing && tool == t) options = true else selectTool(t)
                }
                CompositionLocalProvider(LocalContentColor provides BarContent) {
                    Row(
                        Modifier.fillMaxWidth().background(BarColor).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToolIcon(Icons.back, "دفاتري", onClick = onBack)
                        Separator()
                        Box {
                            Row {
                                toolIcons.forEach { (t, icon, name) ->
                                    // the ink button has two looks
                                    val real = if (t == Tool.INK && teacherInk) Tool.TEACHER else t
                                    ToolIcon(icon, name, drawing && tool == real) { pen(real) }
                                }
                            }
                            DropdownMenu(options && !erasing, { options = false }) {
                                Column(Modifier.width(280.dp).padding(horizontal = 16.dp)) {
                                    if (tool == Tool.INK || tool == Tool.TEACHER) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Choice("حبر المنصات", teacherInk) { teacherInk = true; selectTool(Tool.TEACHER) }
                                            Choice("حبر سائل", !teacherInk) { teacherInk = false; selectTool(Tool.INK) }
                                        }
                                    }
                                    Text("السمك")
                                    Slider(width, { width = it }, valueRange = 1f..12f)
                                    Text("التنعيم")
                                    Slider(smoothing, { smoothing = it })
                                    if (tool == Tool.HIGHLIGHTER) {
                                        Text("كثافة الهايلايتر: ${(density * 100).toInt()}%")
                                        Slider(density, { density = it }, valueRange = 0.1f..0.85f)
                                    }
                                }
                            }
                        }
                        Box {
                            ToolIcon(Icons.eraser, "ممحاة", erasing) {
                                if (erasing) options = true else { erasing = true; special = Special.NONE }
                            }
                            DropdownMenu(options && erasing, { options = false }) {
                                Column(Modifier.width(300.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Choice("خط كامل", !eraseArea && !partial) { eraseArea = false; partial = false }
                                        Choice("جزء", !eraseArea && partial) { eraseArea = false; partial = true }
                                        Choice("بالتحويط", eraseArea) { eraseArea = true }
                                    }
                                    Text("يمسح")
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Choice("الكل", eraseFilter == EraseFilter.ALL) { eraseFilter = EraseFilter.ALL }
                                        Choice("القلم", eraseFilter == EraseFilter.PEN) { eraseFilter = EraseFilter.PEN }
                                        Choice("الهايلايتر", eraseFilter == EraseFilter.HIGHLIGHTER) { eraseFilter = EraseFilter.HIGHLIGHTER }
                                    }
                                    if (!eraseArea) {
                                        Text("حجم الممحاة")
                                        Slider(eraserSize, { eraserSize = it }, valueRange = 5f..60f)
                                    }
                                    Choice("ارجع للقلم بعد المسح", eraseReturns) { eraseReturns = !eraseReturns }
                                    Choice("مسحت مكان فاضي: ارجع لآخر قلم", eraseMissReturns) { eraseMissReturns = !eraseMissReturns }
                                    TextButton(onClick = { options = false; clearing = true }) { Text("امسح الصفحة كلها") }
                                }
                            }
                        }
                        ToolIcon(Icons.snip, "قص لصفحة جديدة", special == Special.SNIP) { special = toggle(special, Special.SNIP); erasing = false }
                        ToolIcon(Icons.lasso, "تحديد", special == Special.LASSO) { special = toggle(special, Special.LASSO); erasing = false }
                        ToolIcon(Icons.shapes, "أشكال", special == Special.SHAPE) { special = toggle(special, Special.SHAPE); erasing = false }
                        ToolIcon(Icons.laser, "ليزر", special == Special.LASER) { special = toggle(special, Special.LASER); erasing = false }
                        TextButton(onClick = { arabic = !arabic }) {
                            Text("ع", style = MaterialTheme.typography.headlineSmall, color = if (arabic) Accent else BarContent)
                        }
                        Separator()
                        myColors.list.forEachIndexed { i, value ->
                            val c = Color(value)
                            Swatch("لون ${i + 1}", c, color.toArgb() == value, { deletingColor = value }) { color = c }
                        }
                        ToolIcon(Icons.plus, "ألوان أكثر") { picking = true }
                        Separator()
                        TextButton(onClick = { lock = (lock + 1) % 3 }) {
                            Text(listOf("زوم حر", "تحريك فقط", "الصفحة مثبتة")[lock], color = if (lock == 0) BarContent else Accent)
                        }
                        ToolIcon(Icons.undo, "تراجع", enabled = canUndo) { view?.undo() }
                        ToolIcon(Icons.redo, "إعادة", enabled = canRedo) { view?.redo() }
                        Separator()
                        ToolIcon(Icons.previous, "السابقة", enabled = index > 0) { go(index - 1) }
                        Text("${index + 1}/${notebook.pages.size}", style = MaterialTheme.typography.labelLarge)
                        ToolIcon(Icons.next, "التالية", enabled = index < notebook.pages.lastIndex) { go(index + 1) }
                        ToolIcon(Icons.addPage, "صفحة جديدة") {
                            notebook = library.addPage(notebook, index, if (info.pdfPage < 0) info.paper else Paper.WHITE)
                            go(index + 1)
                        }
                        ToolIcon(Icons.present, "وضع الشرح") { presenting = true }
                        Box {
                            ToolIcon(Icons.more, "المزيد") { menu = true }
                            DropdownMenu(menu, { menu = false }) {
                                fun pick(action: () -> Unit): () -> Unit = { menu = false; action() }
                                DropdownMenuItem({ Text("ملء العرض") }, pick { view?.resetZoom() })
                                DropdownMenuItem({ Text(if (finger) "✓ الكتابة بالإصبع" else "الكتابة بالإصبع") }, pick { finger = !finger })
                                DropdownMenuItem({ Text(if (scribble) "✓ المسح بالشخبطة" else "المسح بالشخبطة") }, pick { scribble = !scribble })
                                DropdownMenuItem({ Text(if (hand) "✓ المسح بظهر اليد" else "المسح بظهر اليد") }, pick { hand = !hand })
                                DropdownMenuItem(
                                    { Text("حساسية الشخبطة: " + listOf("قليلة", "متوسطة", "عالية")[scribbleLevel]) },
                                    { scribbleLevel = (scribbleLevel + 1) % 3 },
                                    enabled = scribble,
                                )
                                DropdownMenuItem(
                                    { Text("حساسية اليد: " + when (handSize) { 26f -> "عالية جداً"; 36f -> "عالية"; 48f -> "متوسطة"; else -> "قليلة" }) },
                                    { handSize = when (handSize) { 26f -> 65f; 36f -> 26f; 48f -> 36f; else -> 48f } },
                                    enabled = hand,
                                )
                                DropdownMenuItem({ Text("ابتكاراتي (+50)") }, pick { showFeatures = true })
                                DropdownMenuItem({ Text("تصدير PDF") }, pick { exportPdf("${notebook.title}.pdf") })
                                DropdownMenuItem({ Text("تصدير الصفحة صورة") }, pick { exportPng("${notebook.title}-${index + 1}.png") })
                                DropdownMenuItem({ Text("حذف الصفحة") }, pick { confirm = true }, enabled = notebook.pages.size > 1)
                            }
                        }
                    }
                }
                deletingColor?.let { gone ->
                    Confirm("حذف هذا اللون من الشريط؟", { deletingColor = null }) { myColors.remove(gone) }
                }
                if (showPages) PagePicker(library, notebook, index, { go(it) }) { showPages = false }
                if (showFeatures) AlertDialog(
                    onDismissRequest = { showFeatures = false },
                    title = { Text("ابتكاراتي: علّم اللي عايزه") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            allFeatures.forEach { f ->
                                Row(Modifier.fillMaxWidth().clickable { if (f.id in pinned) pinned.remove(f.id) else pinned.add(f.id) },
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(f.id in pinned, { if (it) pinned.add(f.id) else pinned.remove(f.id) })
                                    Text(f.title)
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showFeatures = false }) { Text("تم") } },
                )
                if (clearing) Confirm("مسح كل الكتابة في هذه الصفحة؟ (التراجع يرجّعها)", { clearing = false }) { view?.clearPage() }
                if (confirm) Confirm("حذف هذه الصفحة نهائياً؟", { confirm = false }) {
                    val gone = index
                    go(if (gone == notebook.pages.lastIndex) gone - 1 else gone)
                    notebook = library.deletePage(notebook, gone)
                    index = index.coerceAtMost(notebook.pages.lastIndex)
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
            key(notebook.id, info.id, info.paper) {
            DisposableEffect(Unit) { hasSelection = false; curtain = 0f; onDispose {} }
            AndroidView(
                modifier = Modifier.fillMaxSize().clipToBounds(),
                factory = { viewContext ->
                    InkView(viewContext, library, notebook.id, info) { u, r -> canUndo = u; canRedo = r }.also { view = it }
                },
                update = {
                    it.tool = tool
                    // the highlighter's density is stored in each stroke's alpha
                    it.color = if (tool == Tool.HIGHLIGHTER && special == Special.NONE) {
                        color.copy(alpha = density).toArgb()
                    } else color.toArgb()
                    it.penWidth = width
                    it.smoothing = smoothing
                    it.erasing = erasing
                    it.partialErase = partial
                    it.eraseFilter = eraseFilter
                    it.eraseArea = eraseArea
                    it.eraserSize = eraserSize
                    it.onEraseMiss = { if (eraseMissReturns) { erasing = false; special = Special.NONE } }
                    it.onErased = { if (eraseReturns) erasing = false }
                    it.onSnip = { picture ->
                        val from = notebook
                        val at = index
                        special = Special.NONE
                        io.execute {
                            val result = runCatching { pasteOnNewPage(library, from, at, picture) }
                            appContext.mainExecutor.execute {
                                result.onSuccess { notebook = it; index = at + 1 }
                                android.widget.Toast.makeText(
                                    appContext,
                                    if (result.isSuccess) "تم النسخ في صفحة جديدة" else "تعذر النسخ",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                    it.fingerDraws = finger
                    it.lock = lock
                    it.scribbleErases = scribble
                    it.handErases = hand
                    it.handSize = handSize
                    it.scribbleLevel = scribbleLevel
                    it.laserColor = laserColor
                    it.laserSize = laserSize
                    it.laserTrail = laserTrail
                    it.laserSeconds = laserSeconds
                    it.onSelection = { value -> hasSelection = value }
                    it.special = special
                    it.shape = shape
                    it.curtain = curtain
                },
            )
            }
            Column(Modifier.align(Alignment.TopCenter).padding(top = 6.dp)) {
                if (pinned.any { id -> allFeatures.any { it.id == id && it.bar } }) Dock {
                    allFeatures.filter { it.bar && it.id in pinned }.forEach { f -> Choice(f.title, active(f.id)) { run(f.id) } }
                }
                // laser controls stay available while presenting
                if (special == Special.LASER) Dock {
                    Choice("خط", laserTrail) { laserTrail = true }
                    Choice("نقطة", !laserTrail) { laserTrail = false }
                    listOf(0xFFFF1744, 0xFF00E676, 0xFF2979FF, 0xFFD500F9, 0xFFFF9100).forEachIndexed { i, v ->
                        Swatch("ليزر ${i + 1}", Color(v), laserColor == v.toInt()) { laserColor = v.toInt() }
                    }
                    Text("الحجم")
                    Slider(laserSize, { laserSize = it }, valueRange = 3f..18f, modifier = Modifier.width(110.dp))
                    if (laserTrail) {
                        Text("يختفي بعد %.1f ث".format(laserSeconds))
                        Slider(laserSeconds, { laserSeconds = it }, valueRange = 0.3f..5f, modifier = Modifier.width(110.dp))
                    }
                }
                if (!presenting) {
                if (special == Special.SHAPE) Dock {
                    Choice("تلقائي", shape == Shape.AUTO) { shape = Shape.AUTO }
                    Choice("سهم", shape == Shape.ARROW) { shape = Shape.ARROW }
                    Choice("جدول 3×3", shape == Shape.TABLE) { shape = Shape.TABLE }
                    Choice("قوس", shape == Shape.BRACKET) { shape = Shape.BRACKET }
                    Choice("سهم ربط", shape == Shape.LINK) { shape = Shape.LINK }
                    Choice("إخفاء الإجابة", shape == Shape.COVER) { shape = Shape.COVER }
                }
                if (hasSelection) Dock {
                    TextButton(onClick = { view?.scaleSelection(1.25f) }) { Text("تكبير") }
                    TextButton(onClick = { view?.scaleSelection(0.8f) }) { Text("تصغير") }
                    TextButton(onClick = { view?.recolorSelection(color.toArgb()) }) { Text("تطبيق اللون") }
                    TextButton(onClick = { view?.duplicateSelection() }) { Text("نسخ") }
                    TextButton(onClick = { view?.deleteSelection() }) { Text("حذف المحدد") }
                }
                if (arabic) Dock { ArabicBar(library, notebook, color.toArgb(), hasSelection) { view } }
                }
            }
            }
        }
        if ("bubble" in pinned) Bubble(
            tool, color, myColors.list.map { Color(it) },
            toolIcons.map { Triple(if (it.first == Tool.INK && teacherInk) Tool.TEACHER else it.first, it.second, it.third) },
            { selectTool(it) }, { color = it },
        )
        if ("flip" in pinned) FlipStrip({ go(index + it) }, { showPages = true })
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

private fun paletteSettings(context: android.content.Context) =
    context.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE)

private fun toggle(current: Special, value: Special) = if (current == value) Special.NONE else value

/** A floating strip of options. */
@Composable
private fun Dock(content: @Composable RowScope.() -> Unit) = Surface(
    Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shadowElevation = 6.dp,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun ToolIcon(
    icon: ImageVector, name: String, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit,
) = Box(
    Modifier.size(48.dp).padding(4.dp).clip(MaterialTheme.shapes.medium)
        .background(if (selected) Accent else Color.Transparent)
        .clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
) {
    Icon(icon, name, Modifier.size(24.dp), tint = if (selected) BarColor else BarContent.copy(alpha = if (enabled) 1f else 0.35f))
}

@Composable
private fun Separator() = Box(Modifier.padding(horizontal = 6.dp).size(1.dp, 24.dp).background(BarContent.copy(alpha = 0.25f)))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Swatch(
    name: String, color: Color, selected: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) = Box(
    Modifier.size(40.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick)
        .semantics { contentDescription = name },
    contentAlignment = Alignment.Center,
) {
    val ring = if (selected) Accent else Color.Gray.copy(alpha = 0.6f)
    Box(
        Modifier.size(if (selected) 32.dp else 24.dp)
            .border(if (selected) 3.dp else 1.dp, ring, CircleShape)
            .padding(if (selected) 5.dp else 1.dp)
            .background(color, CircleShape)
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) = FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label) },
    shape = MaterialTheme.shapes.large,
    modifier = Modifier.heightIn(min = 48.dp),
)
