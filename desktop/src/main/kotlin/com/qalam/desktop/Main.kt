package com.qalam.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.qalam.app.core.*
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** The page is always 1000 units wide, exactly as in the Android app, so writing looks the same on both. */
const val PAGE_W = 1000f

/** Notebooks live in a folder of their own; it has the same layout as the Android library, so a copied folder opens on either. */
val library by lazy { Library(File(System.getProperty("user.home"), "Qalam").apply { mkdirs() }) }

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "قلم") {
        MaterialTheme {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { App() }
        }
    }
}

@Composable
fun App() {
    var open by remember { mutableStateOf<Notebook?>(null) }
    val current = open
    if (current == null) Shelf { open = it } else Editor(current, { open = it }) { open = null }
}

/** The list of notebooks. */
@Composable
fun Shelf(onOpen: (Notebook) -> Unit) {
    var books by remember { mutableStateOf(library.list()) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("دفاتري", style = MaterialTheme.typography.headlineMedium)
            Button(onClick = {
                val made = library.create("دفتر ${books.size + 1}", "", Paper.WHITE)
                books = library.list()
                onOpen(made)
            }) { Text("دفتر جديد") }
        }
        Text("المجلد: ${File(System.getProperty("user.home"), "Qalam").absolutePath}", style = MaterialTheme.typography.bodySmall)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(books, key = { it.id }) { book ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(book) }) {
                    Text("${book.title}  ·  ${book.pages.size} صفحة", Modifier.padding(16.dp))
                }
            }
        }
    }
}

private enum class Pen { INK, HIGHLIGHTER, ERASER, LASSO }

private val palette = listOf(
    Color.Black, Color(0xFFC62828), Color(0xFF1565C0), Color(0xFF2E7D32),
    Color(0xFFEF6C00), Color(0xFF6A1B9A), Color(0xFFFBC02D), Color(0xFF455A64),
)

/** One notebook: the toolbar and the page. */
@Composable
fun Editor(start: Notebook, changed: (Notebook) -> Unit, leave: () -> Unit) {
    var notebook by remember { mutableStateOf(start) }
    var index by remember { mutableIntStateOf(0) }
    val info = notebook.pages[index.coerceIn(0, notebook.pages.lastIndex)]
    val journal = remember(notebook.id, info.id) { Journal(library.journalFile(notebook.id, info.id)) }
    val page = remember(journal) { journal.load() }
    // bumped whenever the page changes, so the canvas draws again
    var version by remember(page) { mutableIntStateOf(0) }
    var pen by remember { mutableStateOf(Pen.INK) }
    var color by remember { mutableStateOf(palette[0]) }
    var width by remember { mutableFloatStateOf(3f) }
    var boxLasso by remember { mutableStateOf(false) }
    var zoom by remember(page) { mutableFloatStateOf(1f) }
    var offX by remember(page) { mutableFloatStateOf(0f) }
    var offY by remember(page) { mutableFloatStateOf(0f) }

    fun commit(change: Change) {
        if (change.isEmpty) return
        page.commit(change)
        runCatching { journal.append(Op.Commit(change)) }
        version++
    }

    Column(Modifier.fillMaxSize()) {
        Surface(tonalElevation = 3.dp) {
            Row(
                Modifier.fillMaxWidth().padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = leave) { Text("دفاتري") }
                FilterChip(pen == Pen.INK, { pen = Pen.INK }, { Text("قلم") })
                FilterChip(pen == Pen.HIGHLIGHTER, { pen = Pen.HIGHLIGHTER }, { Text("هايلايتر") })
                FilterChip(pen == Pen.ERASER, { pen = Pen.ERASER }, { Text("ممحاة") })
                FilterChip(pen == Pen.LASSO, { pen = Pen.LASSO }, { Text("تحديد") })
                if (pen == Pen.LASSO) FilterChip(boxLasso, { boxLasso = !boxLasso }, { Text(if (boxLasso) "مربع" else "حر") })
                palette.forEach { c ->
                    Box(
                        Modifier.size(if (c == color) 30.dp else 24.dp).background(c, CircleShape)
                            .border(if (c == color) 3.dp else 1.dp, Color.Gray, CircleShape)
                            .clickable { color = c; if (pen == Pen.ERASER) pen = Pen.INK },
                    )
                }
                Text("السمك")
                Slider(width, { width = it }, Modifier.width(140.dp), valueRange = 0.5f..8f)
                TextButton(onClick = { if (page.undo()) { runCatching { journal.append(Op.Undo) }; version++ } }, enabled = page.canUndo || version >= 0 && page.canUndo) { Text("تراجع") }
                TextButton(onClick = { if (page.redo()) { runCatching { journal.append(Op.Redo) }; version++ } }, enabled = page.canRedo) { Text("إعادة") }
                TextButton(onClick = { index = max(0, index - 1) }, enabled = index > 0) { Text("السابقة") }
                Text("${index + 1}/${notebook.pages.size}")
                TextButton(onClick = { index = min(notebook.pages.lastIndex, index + 1) }, enabled = index < notebook.pages.lastIndex) { Text("التالية") }
                TextButton(onClick = {
                    notebook = library.addPage(notebook, index, Paper.WHITE)
                    index += 1
                    changed(notebook)
                }) { Text("صفحة جديدة") }
                TextButton(onClick = { zoom = 1f; offX = 0f; offY = 0f }) { Text("ملء العرض") }
            }
        }
        InkSurface(
            page, info, library.dir(notebook.id), pen, color, width, boxLasso, version, zoom, offX, offY,
            onView = { z, x, y -> zoom = z; offX = x; offY = y },
            onCommit = ::commit,
        )
    }
}

/** The page: draws it, and turns the mouse or pen into strokes, the wheel into scrolling and Ctrl+wheel into zoom. */
@Composable
private fun InkSurface(
    page: Page, info: PageInfo, folder: File, pen: Pen, color: Color, width: Float, boxLasso: Boolean, version: Int,
    zoom: Float, offX: Float, offY: Float,
    onView: (Float, Float, Float) -> Unit, onCommit: (Change) -> Unit,
) {
    var live by remember { mutableStateOf<List<Point>>(emptyList()) }
    var session by remember { mutableStateOf<EraseSession?>(null) }
    var tick by remember { mutableIntStateOf(0) } // redraw while a stroke or an erase is going on
    // the marked area (an outline) and the writing inside it
    var region by remember(page) { mutableStateOf<List<Point>?>(null) }
    var selected by remember(page) { mutableStateOf<List<Stroke>>(emptyList()) }
    val measurer = rememberTextMeasurer()
    val pictures = remember(folder) { HashMap<String, ImageBitmap?>() }
    val boxNow by rememberUpdatedState(boxLasso)
    LaunchedEffect(pen) { if (pen != Pen.LASSO) { region = null; selected = emptyList() } }
    val penNow by rememberUpdatedState(pen)
    val colorNow by rememberUpdatedState(color)
    val widthNow by rememberUpdatedState(width)
    val zoomNow by rememberUpdatedState(zoom)
    val xNow by rememberUpdatedState(offX)
    val yNow by rememberUpdatedState(offY)

    Box(Modifier.fillMaxSize()) {
    Canvas(
        Modifier.fillMaxSize().background(Color(0xFFB0B7C3)).pointerInput(page) {
            val fit = { size.width / PAGE_W }
            fun toPage(p: Offset) = Point((p.x - xNow) / (fit() * zoomNow), (p.y - yNow) / (fit() * zoomNow))
            awaitPointerEventScope {
                var drawing = false
                while (true) {
                    val event = awaitPointerEvent()
                    val c = event.changes.first()
                    when (event.type) {
                        PointerEventType.Scroll -> {
                            val d = c.scrollDelta
                            if (event.keyboardModifiers.isCtrlPressed) {
                                // zoom about the pointer
                                val k = if (d.y < 0) 1.12f else 1f / 1.12f
                                val z = (zoomNow * k).coerceIn(0.2f, 20f)
                                val f = z / zoomNow
                                onView(z, c.position.x - (c.position.x - xNow) * f, c.position.y - (c.position.y - yNow) * f)
                            } else onView(zoomNow, xNow - d.x * 40f, yNow - d.y * 40f)
                            c.consume()
                        }
                        PointerEventType.Press -> {
                            drawing = true
                            val p = toPage(c.position)
                            if (penNow == Pen.LASSO) {
                                region = null; selected = emptyList()
                                live = listOf(p)
                            } else if (penNow == Pen.ERASER) {
                                session = EraseSession(page, partial = false, highlighterOnly = false)
                                session?.erase(p.x, p.y, 12f / (fit() * zoomNow))
                            } else live = listOf(p.stylus(c.type, c.pressure))
                            tick++
                            c.consume()
                        }
                        PointerEventType.Move -> if (drawing && c.pressed) {
                            val p = toPage(c.position)
                            val s = session
                            if (s != null) s.erase(p.x, p.y, 12f / (fit() * zoomNow))
                            else live = live + p.stylus(c.type, c.pressure)
                            tick++
                            c.consume()
                        }
                        PointerEventType.Release -> if (drawing) {
                            drawing = false
                            val s = session
                            if (penNow == Pen.LASSO) {
                                val traced = live
                                live = emptyList()
                                val outline = if (boxNow && traced.size >= 2) {
                                    val a = traced.first(); val b = traced.last()
                                    listOf(Point(min(a.x, b.x), min(a.y, b.y)), Point(max(a.x, b.x), min(a.y, b.y)),
                                        Point(max(a.x, b.x), max(a.y, b.y)), Point(min(a.x, b.x), max(a.y, b.y)))
                                } else traced
                                val wide = outline.size >= 3 && outline.maxOf { it.x } - outline.minOf { it.x } > 12f &&
                                    outline.maxOf { it.y } - outline.minOf { it.y } > 12f
                                if (wide) {
                                    region = Selection.simplify(outline)
                                    selected = Selection.lasso(page.strokes(), outline)
                                }
                            }
                            else if (s != null) { onCommit(s.result()); session = null }
                            else if (live.isNotEmpty()) {
                                val id = page.newId()
                                val tool = if (penNow == Pen.HIGHLIGHTER) Tool.HIGHLIGHTER else Tool.INK
                                val argb = if (tool == Tool.HIGHLIGHTER) colorNow.copy(alpha = 90f / 255f).toArgb() else colorNow.toArgb()
                                onCommit(Change(emptyList(), listOf(Stroke(id, id, tool, argb, widthNow, live))))
                                live = emptyList()
                            }
                            tick++
                            c.consume()
                        }
                        else -> {}
                    }
                }
            }
        },
    ) {
        @Suppress("UNUSED_VARIABLE") val redraw = version + tick
        val scale = size.width / PAGE_W * zoom
        withTransform({ translate(offX, offY); scale(scale, scale, Offset.Zero) }) {
            paper(info, size.height / scale, -offY / scale)
            val strokes = session?.visible() ?: page.strokes()
            // pictures and cut-out patches lie on the paper, under the writing
            strokes.forEach { if (it.tool == Tool.IMAGE || it.tool == Tool.PATCH) drawStroke(it, measurer, pictures, folder) }
            strokes.forEach { if (it.tool != Tool.IMAGE && it.tool != Tool.PATCH) drawStroke(it, measurer, pictures, folder) }
            if (live.isNotEmpty()) {
                if (penNow == Pen.LASSO) drawOutline(if (boxNow && live.size >= 2) listOf(live.first(), live.last()) else live, boxNow, scale)
                else drawInk(live, colorNow, widthNow, penNow == Pen.HIGHLIGHTER)
            }
            region?.let { drawOutline(it, false, scale, closed = true, red = true) }
            Selection.bounds(selected)?.let {
                drawRect(Color(0xFF1565C0), Offset(it.left, it.top), Size(it.right - it.left, it.bottom - it.top), style = DrawStroke(1.5f / scale))
            }
        }
    }
    // what can be done with the marked area
    if (region != null) Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.TopCenter) {
        Surface(shape = MaterialTheme.shapes.large, shadowElevation = 6.dp, tonalElevation = 3.dp) {
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selected.isNotEmpty()) TextButton(onClick = {
                    onCommit(Change(selected, emptyList())); selected = emptyList(); region = null
                }) { Text("حذف المحدد") }
                TextButton(onClick = {
                    val area = region ?: return@TextButton
                    val cut = Selection.cut(page, page.strokes(), area)
                    val box = Box(area.minOf { it.x }, area.minOf { it.y }, area.maxOf { it.x }, area.maxOf { it.y })
                    // plain paper has nothing to cover; under a picture the place is filled with the colour of the paper
                    val patch = if (page.strokes().any { it.tool == Tool.IMAGE && it.reach.intersects(box) }) {
                        val id = page.newId()
                        Stroke(id, id, Tool.PATCH, sheetColor(info).toArgb(), 1f, area)
                    } else null
                    onCommit(Change(cut.removed, cut.added + listOfNotNull(patch)))
                    selected = emptyList(); region = null
                }) { Text("✂ احذف المنطقة وامسح مكانها") }
                TextButton(onClick = { selected = emptyList(); region = null }) { Text("إلغاء التحديد") }
            }
        }
    }
    }
}

/** The colour the sheet is painted with. */
private fun sheetColor(info: PageInfo) = when {
    info.paper == Paper.BLACKBOARD -> Color(0xFF1F2937)
    info.paper == Paper.GREENBOARD -> Color(0xFF1B4D3E)
    info.tint in 1 until tints.size -> tints[info.tint]
    else -> Color.White
}

/** A dashed outline: the lasso being drawn, or the marked area. */
private fun DrawScope.drawOutline(points: List<Point>, box: Boolean, scale: Float, closed: Boolean = false, red: Boolean = false) {
    if (points.size < 2) return
    val color = if (red) Color(0xFFC62828) else Color.Gray
    val dash = PathEffect.dashPathEffect(floatArrayOf(10f / scale, 6f / scale))
    if (box) {
        val a = points.first(); val b = points.last()
        drawRect(color, Offset(min(a.x, b.x), min(a.y, b.y)), Size(kotlin.math.abs(b.x - a.x), kotlin.math.abs(b.y - a.y)),
            style = DrawStroke(1.5f / scale, pathEffect = dash))
        return
    }
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        if (closed) close()
    }
    drawPath(path, color, style = DrawStroke(1.5f / scale, pathEffect = dash))
}

private fun Point.stylus(type: PointerType, pressure: Float) =
    copy(pressure = if (type == PointerType.Stylus) pressure.coerceIn(0.1f, 1f) else 0.5f)

/** The sheet: plain, ruled or squared, and endless pages fill whatever is on screen. */
private fun DrawScope.paper(info: PageInfo, viewHeight: Float, viewTop: Float) {
    val h = if (info.aspect > 0f) PAGE_W * info.aspect else viewTop + viewHeight
    val top = if (info.aspect > 0f) 0f else viewTop
    val dark = info.paper == Paper.BLACKBOARD || info.paper == Paper.GREENBOARD
    val sheet = sheetColor(info)
    drawRect(sheet, Offset(if (info.aspect > 0f) 0f else -100000f, top), Size(if (info.aspect > 0f) PAGE_W else 200000f, h - top))
    if (dark) return
    val line = Color(0xFFBECDE1)
    val gap = when (info.paper) { Paper.LINED -> 50f; Paper.CALLIGRAPHY -> 80f; Paper.GRID -> 40f; else -> return }
    var y = Math.floor((top / gap).toDouble()).toFloat() * gap
    if (info.aspect > 0f) y = gap * 2
    while (y <= h) {
        drawLine(line, Offset(if (info.aspect > 0f) 0f else -100000f, y), Offset(if (info.aspect > 0f) PAGE_W else 100000f, y), 1f)
        y += gap
    }
    if (info.paper == Paper.GRID && info.aspect > 0f) {
        var x = 40f
        while (x < PAGE_W) { drawLine(line, Offset(x, 0f), Offset(x, h), 1f); x += 40f }
    }
}

private val tints = listOf(
    Color.White, Color(0xFFFCF5E0), Color(0xFFF0E2C0), Color(0xFFDFF1E4),
    Color(0xFFDEEDFA), Color(0xFFFBE4E9), Color(0xFFE8E3F8), Color(0xFFE5E6EA),
)

private fun DrawScope.drawStroke(s: Stroke, measurer: androidx.compose.ui.text.TextMeasurer, pictures: HashMap<String, ImageBitmap?>, folder: File) {
    when (s.tool) {
        Tool.HIGHLIGHTER -> drawInk(s.points, Color(s.color), s.width, true)
        Tool.COVER -> drawRoundRect(
            Color(120, 130, 150), Offset(s.bounds.left, s.bounds.top),
            Size(s.bounds.right - s.bounds.left, s.bounds.bottom - s.bounds.top), CornerRadius(8f),
        )
        // a part cut out of the page, filled with the colour of the paper
        Tool.PATCH -> if (s.points.size >= 3) {
            val path = Path().apply {
                moveTo(s.points[0].x, s.points[0].y)
                for (i in 1 until s.points.size) lineTo(s.points[i].x, s.points[i].y)
                close()
            }
            val fill = Color(s.color or 0xFF000000.toInt())
            drawPath(path, fill, style = Fill)
            drawPath(path, fill, style = DrawStroke(2f))
        }
        Tool.TEXT -> {
            // the size is in page units, and the page is scaled afterwards, so the screen's own density is taken out
            val layout = measurer.measure(s.text, TextStyle(fontSize = (s.width / density).sp, color = Color(s.color)))
            val b = s.bounds
            drawText(layout, topLeft = Offset((b.left + b.right) / 2 - layout.size.width / 2f, (b.top + b.bottom) / 2 - layout.size.height / 2f))
        }
        Tool.IMAGE -> {
            val picture = pictures.getOrPut(s.text) { runCatching { File(folder, s.text).inputStream().use(::loadImageBitmap) }.getOrNull() }
            val b = s.bounds
            if (picture != null) drawImage(
                picture, dstOffset = IntOffset(b.left.toInt(), b.top.toInt()),
                dstSize = IntSize((b.right - b.left).toInt().coerceAtLeast(1), (b.bottom - b.top).toInt().coerceAtLeast(1)),
            )
        }
        else -> drawInk(s.points, Color(s.color), s.width, false)
    }
}

/** A line of ink: smooth, round ended, and a little thicker where the pen pressed harder. */
private fun DrawScope.drawInk(points: List<Point>, color: Color, width: Float, marker: Boolean) {
    if (points.isEmpty()) return
    val w = if (marker) width * 5f else width * (0.6f + 0.8f * points.map { it.pressure }.average().toFloat())
    val ink = if (marker) color.copy(alpha = if (color.alpha >= 0.99f) 90f / 255f else color.alpha) else color
    if (points.size == 1) { drawCircle(ink, w / 2, Offset(points[0].x, points[0].y)); return }
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size - 1) {
            val a = points[i]; val b = points[i + 1]
            quadraticBezierTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2)
        }
        lineTo(points.last().x, points.last().y)
    }
    drawPath(path, ink, style = DrawStroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = if (marker) BlendMode.Darken else BlendMode.SrcOver)
}
