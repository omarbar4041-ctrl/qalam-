package com.qalam.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.qalam.app.core.*

private enum class WebMode { BROWSE, PEN, HIGHLIGHT, ERASE }

/**
 * An interactive HTML page with writing over it. The pen writes and a finger still scrolls and
 * presses the page's buttons. Writing is kept in page coordinates: across from the middle of the
 * page and down from its top, so it stays with the text while scrolling.
 */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
private class InkWeb(context: Context, private val journal: Journal, private val changed: () -> Unit) : WebView(context) {
    val page = journal.load()
    var mode = WebMode.PEN
    var color = android.graphics.Color.RED
    var penWidth = 2f
    var fingerDraws = false
    var penTool = Tool.TEACHER
    private val renderer = Renderer()

    fun panBy(dy: Float) { scrollBy(0, -dy.toInt()) }
    fun fling(vy: Float) { if (vy != 0f) flingScroll(0, -vy.toInt()) }
    fun stopFling() { flingScroll(0, 0) }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val live = ArrayList<Point>()
    private var liveTool = Tool.BALLPOINT
    private var erasing: EraseSession? = null
    private var penId = -1
    /** True from the first pen touch until every pointer has lifted, so the page sees none of it. */
    private var mine = false

    init {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        // sound and video in the page play when it is touched, like in a browser
        webChromeClient = android.webkit.WebChromeClient()
        // the file is someone else's code: it gets no way into the device's files
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (request.hasGesture() && url.host != "qalam.local" && url.scheme in listOf("http", "https")) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
                }
                return true
            }
        }
    }

    private fun draw(canvas: Canvas, tool: Tool, color: Int, width: Float, points: List<Point>) {
        if (points.isEmpty()) return
        if (tool != Tool.HIGHLIGHTER) { renderer.stroke(canvas, tool, color, width, points); return }
        val marker = tool == Tool.HIGHLIGHTER
        paint.color = color
        // see-through rather than darkening, so it also shows on dark pages
        if (marker) paint.alpha = 100
        paint.strokeWidth = if (marker) width * 5 else width
        val path = android.graphics.Path()
        path.moveTo(points[0].x, points[0].y)
        if (points.size == 1) path.lineTo(points[0].x + 0.1f, points[0].y)
        for (i in 1 until points.size) path.lineTo(points[i].x, points[i].y)
        canvas.drawPath(path, paint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        canvas.translate(width / 2f, 0f)
        canvas.scale(density, density)
        (erasing?.visible() ?: page.strokes()).forEach { draw(canvas, it.tool, it.color, it.width, it.points) }
        draw(canvas, liveTool, color, penWidth, live)
        canvas.restore()
    }

    private fun point(x: Float, y: Float) = Point((x + scrollX - width / 2f) / density, (y + scrollY) / density)

    private fun add(x: Float, y: Float) {
        val p = point(x, y)
        val session = erasing
        if (session != null) session.erase(p.x, p.y, 14f) else live.add(p)
    }

    private val placeAt = IntArray(2)

    /** Nothing is written around the floating circle. */
    private fun underCircle(x: Float, y: Float): Boolean {
        getLocationInWindow(placeAt)
        return Guard.zones.covers(x + placeAt[0], y + placeAt[1])
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val i = event.actionIndex
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) && penId == -1 && mode != WebMode.BROWSE) {
            val type = event.getToolType(i)
            val pen = type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER
            val writes = mode != WebMode.ERASE && type != MotionEvent.TOOL_TYPE_ERASER
            if ((pen || (fingerDraws && action == MotionEvent.ACTION_DOWN)) && !(writes && underCircle(event.getX(i), event.getY(i)))) {
                // a resting palm may already be scrolling the page: take that away first
                if (action == MotionEvent.ACTION_POINTER_DOWN && !mine) {
                    val cancel = MotionEvent.obtain(event).apply { this.action = MotionEvent.ACTION_CANCEL }
                    super.onTouchEvent(cancel)
                    cancel.recycle()
                }
                mine = true
                penId = event.getPointerId(i)
                parent?.requestDisallowInterceptTouchEvent(true)
                live.clear()
                liveTool = if (mode == WebMode.HIGHLIGHT) Tool.HIGHLIGHTER else penTool
                val button = event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0
                erasing = if (mode == WebMode.ERASE || type == MotionEvent.TOOL_TYPE_ERASER || button) {
                    EraseSession(page, false, false)
                } else null
                add(event.getX(i), event.getY(i))
                invalidate()
                return true
            }
        }
        if (!mine) return super.onTouchEvent(event)
        val at = event.findPointerIndex(penId)
        if (at >= 0 && action == MotionEvent.ACTION_MOVE) {
            Guard.wrote()
            var reached = false
            for (h in 0 until event.historySize) {
                reached = erasing == null && underCircle(event.getHistoricalX(at, h), event.getHistoricalY(at, h))
                if (reached) break
                add(event.getHistoricalX(at, h), event.getHistoricalY(at, h))
            }
            // the line ends at the edge of the circle's place
            if (reached || erasing == null && underCircle(event.getX(at), event.getY(at))) finish(cancelled = false)
            else add(event.getX(at), event.getY(at))
            invalidate()
        }
        val lifted = (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) && event.getPointerId(i) == penId
        if (lifted || action == MotionEvent.ACTION_CANCEL) finish(cancelled = action == MotionEvent.ACTION_CANCEL)
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mine = false
        return true
    }

    private fun finish(cancelled: Boolean) {
        val session = erasing
        if (!cancelled) {
            if (session != null) commit(session.result())
            else if (live.isNotEmpty()) {
                val id = page.newId()
                commit(Change(emptyList(), listOf(Stroke(id, id, liveTool, color, penWidth, live.toList()))))
            }
        }
        penId = -1
        erasing = null
        live.clear()
        invalidate()
    }

    private fun save(op: Op) {
        io.execute { runCatching { journal.append(op) } }
        changed()
        invalidate()
    }

    private fun commit(change: Change) {
        if (change.isEmpty) return
        page.commit(change)
        save(Op.Commit(change))
    }

    fun undo() { if (penId == -1 && page.undo()) save(Op.Undo) }
    fun redo() { if (penId == -1 && page.redo()) save(Op.Redo) }
    fun clearInk() { if (penId == -1) commit(Change(page.strokes(), emptyList())) }
}

private val webColors = listOf(0xFFFF1744, 0xFFFFD600, 0xFF00E676, 0xFF2979FF, 0xFFFFFFFF, 0xFF111111).map { Color(it) }

@Composable
fun HtmlReader(library: Library, notebook: Notebook, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val prefs = LocalContext.current.getSharedPreferences("qalam", Context.MODE_PRIVATE)
    var mode by remember { mutableStateOf(WebMode.PEN) }
    var color by remember { mutableStateOf(webColors[0]) }
    var width by remember { mutableFloatStateOf(2f) }
    var penKind by remember { mutableStateOf(Tool.TEACHER) }
    val myColors = rememberMyColors()
    val colorTool = if (mode == WebMode.HIGHLIGHT) Tool.HIGHLIGHTER else penKind
    var picking by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    val bubbleOn = prefs.getBoolean("bubble", true)
    val flipOn = prefs.getBoolean("flip", true)
    val flipLeft = !flipOn || prefs.getBoolean("flipL", true)
    val flipRight = !flipOn || prefs.getBoolean("flipR", true)
    var finger by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var ai by remember { mutableStateOf(false) }
    var history by remember { mutableIntStateOf(0) }
    var web by remember { mutableStateOf<InkWeb?>(null) }
    DisposableEffect(Unit) { onDispose { web?.destroy() } }

    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.fillMaxSize()) {
            if (!full) Row(Modifier.fillMaxWidth().background(BarColor).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CompositionLocalProvider(LocalContentColor provides BarContent) {
                    TextButton(onClick = onBack) { Text(L("دفاتري"), color = BarContent) }
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        @Composable
                        fun Choice(label: String, on: Boolean, click: () -> Unit) = Text(
                            label,
                            Modifier.background(if (on) Accent else Color.Transparent, MaterialTheme.shapes.large)
                                .clickable(onClick = click).padding(horizontal = 12.dp, vertical = 8.dp),
                            color = if (on) BarColor else BarContent,
                        )
                        Choice(L("تصفح"), mode == WebMode.BROWSE) { mode = WebMode.BROWSE }
                        Choice(L("قلم"), mode == WebMode.PEN) { mode = WebMode.PEN }
                        Choice(L("هايلايتر"), mode == WebMode.HIGHLIGHT) { mode = WebMode.HIGHLIGHT }
                        Choice(L("ممحاة"), mode == WebMode.ERASE) { mode = WebMode.ERASE }
                        Choice(L(penKinds.firstOrNull { it.first == penKind }?.second ?: "قلم"), false) {
                            val i = penKinds.indexOfFirst { it.first == penKind }
                            penKind = penKinds[(i + 1) % penKinds.size].first
                            mode = WebMode.PEN
                        }
                        myColors.listFor(colorTool).forEach { value ->
                            val c = Color(value)
                            Box(Modifier.size(30.dp).clickable { color = c; if (mode == WebMode.ERASE || mode == WebMode.BROWSE) mode = WebMode.PEN }.padding(if (color == c) 2.dp else 5.dp)
                                .background(c, CircleShape).border(if (color == c) 3.dp else 1.dp, if (color == c) Accent else Color.Gray, CircleShape))
                        }
                        Choice(L("+ لون"), false) { picking = true }
                        Choice(when { width <= 0.5f -> L("سمك رفيع جدًا"); width <= 1.5f -> L("سمك رفيع"); width <= 3.5f -> L("سمك متوسط"); width <= 8f -> L("سمك عريض"); else -> L("سمك عريض جدًا") }, false) {
                            width = when { width <= 0.5f -> 1.5f; width <= 1.5f -> 3f; width <= 3.5f -> 8f; width <= 8f -> 20f; else -> 0.4f }
                        }
                        key(history) {
                            Choice(L("تراجع"), false) { web?.undo() }
                            Choice(L("إعادة"), false) { web?.redo() }
                        }
                        Choice(L("امسح الكتابة"), false) { asking = true }
                        Choice(L("الكتابة بالإصبع"), finger) { finger = !finger }
                        Choice(L("✦ ذكاء"), false) { ai = true }
                        Choice(L("ملء الشاشة"), false) { full = true }
                    }
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
                factory = { context ->
                    InkWeb(context, Journal(library.journalFile(notebook.id, notebook.pages.first().id))) { history++ }.also {
                        web = it
                        val html = runCatching { library.htmlFile(notebook.id).readText() }.getOrDefault(L("تعذر قراءة الملف"))
                        it.loadDataWithBaseURL("https://qalam.local/", html, "text/html", "utf-8", null)
                    }
                },
                update = {
                    it.mode = mode
                    it.color = color.toArgb()
                    it.penWidth = width
                    it.fingerDraws = finger
                    it.penTool = penKind
                },
            )
        }
            // the side strips lie under the circle, so the circle can be dragged over them
            if (flipOn || full) PanStrips({ dy -> web?.panBy(dy) }, { vy -> web?.fling(vy * 1.6f) }, { web?.stopFling() }, left = flipLeft, right = flipRight)
            if (bubbleOn || full) Bubble(
                if (mode == WebMode.HIGHLIGHT) Tool.HIGHLIGHTER else penKind, mode == WebMode.ERASE, color,
                myColors.listFor(colorTool).map { Color(it) },
                listOf(Triple(penKind, penIcon(penKind), L("القلم")), Triple(Tool.HIGHLIGHTER, Icons.highlighter, L("هايلايتر"))),
                width.coerceIn(PEN_SIZES), { width = it },
                Offset(prefs.getFloat("bfx", -1f), prefs.getFloat("bfy", -1f)),
                { prefs.edit().putFloat("bfx", it.x).putFloat("bfy", it.y).apply() },
                { mode = if (it == Tool.HIGHLIGHTER) WebMode.HIGHLIGHT else WebMode.PEN; if (it != Tool.HIGHLIGHTER) penKind = it },
                { mode = WebMode.ERASE },
                { color = it; if (mode == WebMode.ERASE || mode == WebMode.BROWSE) mode = WebMode.PEN },
                { picking = true },
                full, { full = !full },
                penColor = { color },
            )
        }
    }
    if (picking) ColorDialog(myColors, color, colorTool, { picking = false }) { color = it; myColors.add(colorTool, it.toArgb()); picking = false }
    if (ai) AiDialog(
        prefs, canAll = false,
        gather = {
            val html = runCatching { library.htmlFile(notebook.id).readText() }.getOrDefault("")
            val text = html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ").replace(Regex("<[^>]+>"), " ")
                .replace(Regex("&nbsp;"), " ").replace(Regex("\\s+"), " ").trim().take(40_000)
            text to emptyList()
        },
        insert = null, close = { ai = false },
    )
    if (asking) Confirm(L("مسح كل الكتابة فوق هذا الملف؟ (التراجع يرجّعها)"), { asking = false }) { web?.clearInk() }
}
