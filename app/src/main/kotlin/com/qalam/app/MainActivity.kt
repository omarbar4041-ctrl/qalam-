package com.qalam.app

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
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
        TextFonts.load(this)
        getSharedPreferences("qalam", MODE_PRIVATE).edit().remove("penBody").remove("penTip").remove("penReach").remove("penPressure").remove("penDown").apply()
        CrashLog.install(this)
        runCatching { useFastestRefreshRate() }
        val screenEvents = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(screenState, screenEvents, android.content.Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenState, screenEvents)
        // the page reaches the very edge of the screen, also under the camera, on every side
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (android.os.Build.VERSION.SDK_INT >= 30) android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        Ui.night = getSharedPreferences("qalam", MODE_PRIVATE).getBoolean("night", false)
        Ui.classic = getSharedPreferences("qalam", MODE_PRIVATE).getBoolean("classic", true)
        requestedOrientation = Turn.wanted(this)
        // not again after the screen is rebuilt, or when reopened from the recent apps list
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) Incoming.take(intent)
        setContent {
            QalamTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    App()
                    UpdatePrompt()
                    CrashReport()
                }
            }
        }
    }

    // While the screen is off, the way it is turned (wide or tall) is held, because the lock screen is
    // upright and would otherwise drag the app with it. Unlocking brings the app back the same way, and
    // the screen is let free to turn again a moment later.
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var holding = false
    private val release = Runnable { releaseOrientation() }
    private val screenState = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> holdOrientation()
                Intent.ACTION_USER_PRESENT -> if (holding) handler.postDelayed(release, 1200)
            }
        }
    }

    private fun holdOrientation() {
        // recording already holds the screen still, and lets go by itself when it ends
        if (RecordService.state != RecordState.IDLE) return
        handler.removeCallbacks(release)
        holding = true
        runCatching { requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED }
    }

    private fun releaseOrientation() {
        if (!holding) return
        holding = false
        if (RecordService.state == RecordState.IDLE) {
            runCatching { requestedOrientation = Turn.wanted(this) }
        }
    }

    override fun onPause() {
        super.onPause()
        if (!getSystemService(android.os.PowerManager::class.java).isInteractive) holdOrientation()
    }

    override fun onResume() {
        super.onResume()
        // some tablets fall back to 60 after the app has been away
        runCatching { useFastestRefreshRate() }
        // coming back with no lock screen in the way: nothing more to wait for
        if (holding && !getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) {
            handler.postDelayed(release, 1200)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(release)
        runCatching { unregisterReceiver(screenState) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Incoming.take(intent)
    }
}

/** A PDF another app asked قلم to open, waiting to be imported. */
object Incoming {
    var pdf by mutableStateOf<Uri?>(null)

    @Suppress("DEPRECATION")
    fun take(intent: Intent) {
        pdf = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            else -> null
        } ?: return
    }
}

/** Asks for the screen's highest refresh rate (144 or 120 Hz where it exists) at the same resolution. */
@Suppress("DEPRECATION")
private fun ComponentActivity.useFastestRefreshRate() {
    val display = windowManager.defaultDisplay
    val now = display.mode
    val best = display.supportedModes
        .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
        .maxByOrNull { it.refreshRate } ?: return
    window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId; preferredRefreshRate = best.refreshRate }
    // Android 15 and later: do not let the system lower the rate to save power while the app is open
    if (android.os.Build.VERSION.SDK_INT >= 35) {
        window.isFrameRatePowerSavingsBalanced = false
        // the window itself asks for the top rate, which is what the phone's per-app list goes by
        window.decorView.requestedFrameRate = best.refreshRate
    }
}

/** The zoom percentage, shown for a moment. It reads the changing values itself, so only it is rebuilt. */
@Composable
private fun ZoomBadge(percent: androidx.compose.runtime.IntState, stamp: androidx.compose.runtime.IntState, modifier: Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(stamp.intValue) {
        if (stamp.intValue > 0) { shown = true; kotlinx.coroutines.delay(1200); shown = false }
    }
    if (shown) Box(modifier) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color.Black.copy(alpha = 0.65f)) {
            Text("${percent.intValue}%", Modifier.padding(horizontal = 18.dp, vertical = 8.dp), color = Color.White, style = MaterialTheme.typography.titleLarge)
        }
    }
}

val calTools = listOf(Tool.CALLIGRAPHY, Tool.RUQAA, Tool.THULUTH)

/** The pens that share one icon; the kind is chosen in its settings. */
internal val penKinds = listOf(
    Tool.TEACHER to "حبر سائل", Tool.BALLPOINT to "جاف",
    Tool.CALLIGRAPHY to "نسخ", Tool.RUQAA to "رقعة", Tool.THULUTH to "ثلث",
)

internal fun penIcon(t: Tool) = when (t) {
    Tool.BALLPOINT -> Icons.ballpoint
    in calTools -> Icons.calligraphy
    else -> Icons.ink
}

/** Everything on the bar that can change places; the exit button stays where it is. */
private val barDefault = listOf(
    "MOVE" to "تحريك الشريط", "PEN" to "القلم", "KEYBOARD" to "الكيبورد", "LASER" to "ليزر", "HIGHLIGHTER" to "هايلايتر", "ERASER" to "ممحاة", "FINGER" to "الإصبع",
    "SNIP" to "القص", "LASSO" to "التحديد", "SHAPE" to "الأشكال", "COLORS" to "الألوان", "LOCK" to "قفل الزوم",
    "UNDO" to "تراجع", "REDO" to "إعادة", "BG" to "خلفية الصفحة",
    "SHEET" to "ستارة الكتابة", "NAME" to "اسم الملف", "ROTATE" to "تدوير الشاشة", "AI" to "الذكاء الاصطناعي", "SETTINGS" to "الإعدادات", "MORE" to "المزيد",
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun Editor(library: Library, start: Notebook, onBack: () -> Unit) {
    var notebook by remember { mutableStateOf(start) }
    val resumePrefs = paletteSettings(LocalContext.current)
    // reopen where the reader stopped: the page, the zoom and the spot
    val saved = remember {
        runCatching { resumePrefs.getString("resume_${start.id}", null)!!.split(',') }.getOrNull()
            ?.takeIf { it.size == 4 }?.let { p -> runCatching { arrayOf(p[0].toLong(), p[1].toFloat(), p[2].toFloat(), p[3].toFloat()) }.getOrNull() }
    }
    val pending = remember { arrayOf(saved) }
    var index by remember { mutableIntStateOf(saved?.let { s -> start.pages.indexOfFirst { it.id == s[0] }.coerceAtLeast(0) } ?: 0) }
    val info = notebook.pages[index]
    // the view is built anew only for a page it did not move to by itself
    val nav = remember { object { var shown = info.id; var built = 0 } }
    if (nav.shown != info.id) { nav.shown = info.id; nav.built++ }
    // tools taken off the bar with a long press; "إرجاع كل الأدوات" in the menu brings them back
    val hidden = remember { mutableStateListOf<String>().apply { addAll((resumePrefs.getString("hiddenTools", "") ?: "").split(',').filter { it.isNotEmpty() }) } }
    var askHide by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(hidden.toList()) { resumePrefs.edit().putString("hiddenTools", hidden.joinToString(",")).apply() }
    val leave = { onBack() }
    BackHandler(onBack = leave)
    val prefs = paletteSettings(LocalContext.current)
    val exportPdf = rememberExporter("application/pdf") { Pdf.export(library, notebook, it) }
    val exportPng = rememberExporter("image/png") { Pdf.exportImage(library, notebook.id, notebook.pages[index], it) }

    val flipper = remember { arrayOf<(Int) -> Boolean>({ false }) }
    fun go(to: Int) {
        val t = to.coerceIn(0, notebook.pages.lastIndex)
        if (kotlin.math.abs(t - index) == 1 && flipper[0](t - index)) return
        index = t
    }
    var tool by remember { mutableStateOf(runCatching { Tool.valueOf(prefs.getString("tool", "TEACHER")!!) }.getOrDefault(Tool.TEACHER).let { if (it == Tool.PENCIL || it == Tool.INK) Tool.TEACHER else it }) }
    var full by remember { mutableStateOf(false) }
    val activity = LocalContext.current as? android.app.Activity
    DisposableEffect(full) {
        val w = activity?.window
        if (w != null) {
            val c = androidx.core.view.WindowCompat.getInsetsController(w, w.decorView)
            c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (full) c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (w != null) androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }
    var color by remember { mutableStateOf(Color(vivid(prefs.getInt("color", VIVID_RED), prefs.getString("tool", "") == Tool.HIGHLIGHTER.name))) }
    var width by remember { mutableFloatStateOf(prefs.getFloat("width", 2f).coerceIn(PEN_SIZES)) }
    var smoothing by remember { mutableFloatStateOf(prefs.getFloat("smoothing", 0.3f)) }
    var erasing by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf(prefs.getBoolean("partial", false)) }
    var eraseFilter by remember { mutableStateOf(runCatching { EraseFilter.valueOf(prefs.getString("eraseFilter", "ALL")!!) }.getOrDefault(EraseFilter.ALL)) }
    var eraseArea by remember { mutableStateOf(prefs.getBoolean("eraseArea", false)) }
    var eraserSize by remember { mutableFloatStateOf(prefs.getFloat("eraserSize", 14f)) }
    var eraseReturns by remember { mutableStateOf(prefs.getBoolean("eraseReturns", false)) }
    var clearing by remember { mutableStateOf(false) }
    val appContext = LocalContext.current.applicationContext
    var finger by remember { mutableStateOf(prefs.getBoolean("finger", false)) }
    var lock by remember { mutableIntStateOf(prefs.getInt("lock", 0)) }
    val paletteContext = LocalContext.current
    val myColors = rememberMyColors()
    var picking by remember { mutableStateOf(false) }
    var straight by remember { mutableStateOf(prefs.getBoolean("straight", false)) }
    var density by remember { mutableFloatStateOf(prefs.getFloat("density", 0.35f)) }
    if (picking) ColorDialog(myColors, color, tool, { picking = false }) {
        color = it
        erasing = false
    }
    // these settings are remembered between launches
    var scribble by remember { mutableStateOf(prefs.getBoolean("scribble", true)) }
    var hand by remember { mutableStateOf(prefs.getBoolean("hand", true)) }
    val tipsContext = LocalContext.current
    val tips = remember { TipSettings(tipsContext) }
    var tipsOpen by remember { mutableStateOf(false) }
    var sensitive by remember { mutableStateOf(prefs.getBoolean("sensitive", false)) }
    LaunchedEffect(sensitive) { prefs.edit().putBoolean("sensitive", sensitive).apply() }
    var glide by remember { mutableStateOf(prefs.getBoolean("glide", false)) }
    LaunchedEffect(glide) { prefs.edit().putBoolean("glide", glide).apply() }
    var sense by remember { mutableStateOf(prefs.getBoolean("sense", true)) }
    LaunchedEffect(sense) { prefs.edit().putBoolean("sense", sense).apply() }
    var handSize by remember { mutableFloatStateOf(prefs.getFloat("handSize", 36f)) }
    var scribbleLevel by remember { mutableIntStateOf(prefs.getInt("scribbleLevel", 1)) }
    var shapeFix by remember { mutableIntStateOf(prefs.getInt("shapeFix", 0)) }
    var laserColor by remember { mutableIntStateOf(prefs.getInt("laserColor", 0xFFFF1744.toInt())) }
    var laserSize by remember { mutableFloatStateOf(prefs.getFloat("laserSize", 7f)) }
    var laserTrail by remember { mutableStateOf(prefs.getBoolean("laserTrail", true)) }
    var laserSeconds by remember { mutableFloatStateOf(prefs.getFloat("laserSeconds", 1.2f)) }
    var deletingColor by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(shapeFix, scribble, hand, handSize, scribbleLevel, laserColor, laserSize, laserTrail, laserSeconds) {
        prefs.edit().putBoolean("scribble", scribble).putBoolean("hand", hand).putFloat("handSize", handSize)
            .putInt("shapeFix", shapeFix).putInt("scribbleLevel", scribbleLevel).putInt("laserColor", laserColor).putFloat("laserSize", laserSize)
            .putBoolean("laserTrail", laserTrail).putFloat("laserSeconds", laserSeconds).apply()
    }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<InkView?>(null) }
    flipper[0] = { d -> view?.openAdjacent(d) == true }
    /** A new page goes right after this one (page 60 stays 60, the new one is 61) and opens at once. */
    fun addAndOpen(paper: Paper, tint: Int, like: PageInfo? = null) {
        notebook = library.addPage(notebook, index, paper, tint, like)
        // the view hears of the new page first, so it moves onto it instead of being built again
        view?.setPages(notebook.pages)
        go(index + 1)
    }

    var special by remember { mutableStateOf(Special.NONE) }
    var typeAt by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var typed by remember { mutableIntStateOf(0) }
    var naming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var tipSlot by remember { mutableIntStateOf(0) }
    val keptKinds = penKinds.filter { "kind_" + it.first.name !in hidden }.ifEmpty { penKinds }
    var shape by remember { mutableStateOf(Shape.AUTO) }
    var curtain by remember { mutableFloatStateOf(0f) }
    var hasSelection by remember { mutableStateOf(false) }
    var hasRegion by remember { mutableStateOf(false) }
    var presenting by remember { mutableStateOf(false) }
    // laser and selection settings open on a second tap, like the pens, instead of sitting over the page
    var laserOpts by remember { mutableStateOf(false) }
    var lassoOpts by remember { mutableStateOf(false) }
    var arabic by remember { mutableStateOf(false) }
    var cameraOn by remember { mutableStateOf(false) }
    val toggleCamera = rememberCameraToggle(cameraOn) { cameraOn = it }
    // every pen remembers its own colour
    val toolColors = remember {
        mutableStateMapOf(Tool.HIGHLIGHTER to Color(0xFFFFE45C), Tool.TEACHER to Color(VIVID_RED)).apply {
            runCatching {
                (prefs.getString("toolColors", "") ?: "").split(',').filter { it.contains(':') }.forEach { e ->
                    val (n, v) = e.split(':')
                    put(Tool.valueOf(n), Color(vivid(v.toInt(), n == Tool.HIGHLIGHTER.name)))
                }
            }
        }
    }
    // every pen also keeps its own thickness, smoothing and (highlighter) density
    fun loadMap(key: String) = mutableStateMapOf<Tool, Float>().apply {
        runCatching {
            (prefs.getString(key, "") ?: "").split(',').filter { it.contains(':') }.forEach { e ->
                val (n, v) = e.split(':')
                put(Tool.valueOf(n), v.toFloat())
            }
        }
    }
    val toolWidths = remember { loadMap("toolWidths") }
    val toolSmooth = remember { loadMap("toolSmooth") }
    val toolDensity = remember { loadMap("toolDensity") }
    val toolStyles = remember { loadMap("toolStyles") }
    fun lineStyle() = toolStyles[tool]?.toInt() ?: 0
    var backgrounds by remember { mutableStateOf(false) }
    var navOn by remember { mutableStateOf(prefs.getBoolean("pageNav", true)) }
    var knobOn by remember { mutableStateOf(prefs.getBoolean("knob", true)) }
    LaunchedEffect(navOn, knobOn) { prefs.edit().putBoolean("pageNav", navOn).putBoolean("knob", knobOn).apply() }
    // read only by the knob, so a moving page rebuilds nothing else
    val scrollAt = remember { mutableStateOf<Float?>(null) }
    val scrolled = remember { mutableIntStateOf(0) }
    // the toolbar while it is pulled by its dots, and where it was left when away from every side
    var barPull by remember { mutableStateOf<Offset?>(null) }
    var barAt by remember { mutableStateOf(Offset(prefs.getFloat("barX", 0.5f), prefs.getFloat("barY", 0.3f))) }
    var rootAt by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var penKind by remember {
        mutableStateOf((runCatching { Tool.valueOf(prefs.getString("penKind", null)!!) }.getOrNull()
            ?: tool.takeIf { it != Tool.HIGHLIGHTER } ?: Tool.TEACHER).let { if (it == Tool.INK) Tool.TEACHER else it })
    }
    // the circle can show the pens as one button or separately; each family remembers its last kind
    var bubbleOnePen by remember { mutableStateOf(resumePrefs.getBoolean("bubbleOnePen", true)) }
    fun remembered(key: String, start: Tool) =
        runCatching { Tool.valueOf(resumePrefs.getString(key, null)!!) }.getOrNull() ?: start
    var inkKind by remember { mutableStateOf(Tool.TEACHER) }
    var calKind by remember { mutableStateOf(remembered("calKind", penKind.takeIf { it in calTools } ?: Tool.CALLIGRAPHY)) }
    LaunchedEffect(penKind) {
        if (penKind == Tool.TEACHER) inkKind = penKind
        if (penKind in calTools) calKind = penKind
        resumePrefs.edit().putString("inkKind", inkKind.name).putString("calKind", calKind.name).apply()
    }
    // the order of the bar as the user arranged it; anything added by an update joins at its usual place
    val barOrder = remember {
        mutableStateListOf<String>().apply {
            val ids = barDefault.map { it.first }
            addAll((resumePrefs.getString("barOrder", "") ?: "").split(',').filter { it in ids }.distinct())
            ids.forEachIndexed { i, id -> if (id !in this) add(i.coerceAtMost(size), id) }
        }
    }
    LaunchedEffect(barOrder.toList()) { resumePrefs.edit().putString("barOrder", barOrder.joinToString(",")).apply() }
    var arranging by remember { mutableStateOf(false) }
    var levelHighlight by remember { mutableStateOf(resumePrefs.getBoolean("levelHighlight", false)) }
    var clearingAll by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    var aiSettings by remember { mutableStateOf(false) }
    var wiping by remember { mutableStateOf(false) }
    // the colour each pen last wrote with, shown on its icon
    fun colorOf(t: Tool) = if (t == tool) color else toolColors[t] ?: color
    fun selectTool(t: Tool) {
        toolColors[tool] = color
        toolWidths[tool] = width
        toolSmooth[tool] = smoothing
        toolDensity[tool] = density
        tool = t
        if (t != Tool.HIGHLIGHTER) penKind = t
        color = toolColors[t] ?: color
        width = (toolWidths[t] ?: if (t == Tool.HIGHLIGHTER) 4f else 2f).coerceIn(PEN_SIZES)
        smoothing = toolSmooth[t] ?: 0.3f
        density = toolDensity[t] ?: 0.35f
        erasing = false
        special = Special.NONE
    }
    val gestures = remember {
        androidx.compose.runtime.mutableStateListOf<Gesture>().apply { addAll(Gesture.entries.filter { prefs.getBoolean("g_" + it.name, it.byDefault) }) }
    }
    var gesturesOpen by remember { mutableStateOf(false) }
    var eraseMissReturns by remember { mutableStateOf(prefs.getBoolean("eraseMiss", false)) }
    var confirm by remember { mutableStateOf(false) }
    var showPages by remember { mutableStateOf(false) }
    var bubbleOn by remember { mutableStateOf(prefs.getBoolean("bubble", true)) }
    // two circles: one for the pens and their thickness, one for the colours
    var hold60 by remember { mutableStateOf(prefs.getBoolean("hold60", false)) }
    var twoBubbles by remember { mutableStateOf(prefs.getBoolean("twoBubbles", false)) }
    var bubbleSlot by remember { mutableIntStateOf(0) }
    var flipOn by remember { mutableStateOf(prefs.getBoolean("flip", true)) }
    var flipLeft by remember { mutableStateOf(prefs.getBoolean("flipL", true)) }
    var flipRight by remember { mutableStateOf(prefs.getBoolean("flipR", true)) }
    var quiet by remember { mutableStateOf(false) }
    var pdfInf by remember { mutableStateOf(library.newPdfPageAspect == 0f) }
    var lassoBox by remember { mutableStateOf(resumePrefs.getBoolean("lassoBox", false)) }
    var a4 by remember { mutableStateOf(library.newPageAspect > 0f) }
    val zoomPct = remember { mutableIntStateOf(100) }
    val zoomStamp = remember { mutableIntStateOf(0) }
    /** Where the toolbar sits: 0 top, 1 bottom, 2 left, 3 right. */
    var barSide by remember { mutableIntStateOf(resumePrefs.getInt("barSide", 0)) }
    fun moveBar(side: Int) { barSide = side; resumePrefs.edit().putInt("barSide", side).apply() }
    var sheetOn by remember { mutableStateOf(false) }
    var sheetHeight by remember { mutableFloatStateOf(resumePrefs.getFloat("sheetHeight", 0.5f)) }
    var sheet by remember { mutableStateOf<InkView?>(null) }
    var barScroll by remember { mutableStateOf(resumePrefs.getBoolean("barScroll", false)) }
    val barScrollState = rememberScrollState()
    var folded by remember { mutableStateOf(false) }
    var pointerOn by remember { mutableStateOf(prefs.getBoolean("pointer", false)) }
    var markMode by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showIndex by remember { mutableStateOf(false) }
    var showCopy by remember { mutableStateOf(false) }
    var showRange by remember { mutableStateOf(false) }
    var rangeNb by remember { mutableStateOf(notebook) }
    val exportRange = rememberExporter("application/pdf") { Pdf.export(library, rangeNb, it) }
    val exportVideo = rememberExporter("video/mp4") { Video.export(library, notebook.id, notebook.pages[index], it) }
    // everything the user sets is kept until the user changes it
    LaunchedEffect(tool, color, width, smoothing, density, partial, eraseFilter, eraseArea, eraserSize, eraseReturns,
        penKind, finger, straight, lock, pointerOn, toolStyles.toMap(), toolColors.toMap(), toolWidths.toMap(), toolSmooth.toMap(), toolDensity.toMap()) {
        prefs.edit().putString("tool", tool.name).putInt("color", color.toArgb()).putFloat("width", width)
            .putFloat("smoothing", smoothing).putFloat("density", density).putBoolean("partial", partial)
            .putString("eraseFilter", eraseFilter.name).putBoolean("eraseArea", eraseArea).putFloat("eraserSize", eraserSize)
            .putBoolean("eraseReturns", eraseReturns).putString("penKind", penKind.name)
            .putBoolean("straight", straight).putBoolean("finger", finger).putInt("lock", lock).putBoolean("pointer", pointerOn)
            .putString("toolWidths", toolWidths.entries.joinToString(",") { "${it.key.name}:${it.value}" })
            .putString("toolSmooth", toolSmooth.entries.joinToString(",") { "${it.key.name}:${it.value}" })
            .putString("toolStyles", toolStyles.entries.joinToString(",") { "${it.key.name}:${it.value}" })
            .putString("toolDensity", toolDensity.entries.joinToString(",") { "${it.key.name}:${it.value}" })
            .putString("toolColors", toolColors.entries.joinToString(",") { "${it.key.name}:${it.value.toArgb()}" }).apply()
    }
    LaunchedEffect(bubbleOn, flipOn, flipLeft, flipRight, eraseMissReturns) {
        prefs.edit().putBoolean("bubble", bubbleOn).putBoolean("flip", flipOn).putBoolean("flipL", flipLeft).putBoolean("flipR", flipRight).putBoolean("eraseMiss", eraseMissReturns).apply()
    }
    Immersive(presenting)
    ExternalScreen(hold60) { view }
    LaunchedEffect(notebook.id, index) { RecordService.chapter("${notebook.title} - صفحة ${index + 1}") }
    BackHandler(enabled = sheetOn && !presenting) { sheetOn = false; sheet = null }
    BackHandler(enabled = presenting) { presenting = false; special = Special.NONE; curtain = 0f; cameraOn = false }

    // the toolbar keeps clear of the camera; the page itself does not
    val cutoutSides = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
    Surface {
        val edgePx = with(androidx.compose.ui.platform.LocalDensity.current) { 80.dp.toPx() }
        Box(
            Modifier.fillMaxSize().onGloballyPositioned { rootAt = it.positionInWindow(); rootSize = it.size }.then(
                if (Ui.classic) Modifier else Modifier.background(
                    Brush.verticalGradient(
                        if (Ui.night) listOf(Color(0xFF191B28), Color(0xFF0D0E15)) else listOf(Color(0xFFF8F9FE), Color(0xFFE4E8F5)),
                    ),
                ),
            ),
        ) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))) {
                var menu by remember { mutableStateOf(false) }
                var options by remember { mutableStateOf(false) }
                val drawing = !erasing && special == Special.NONE
                fun pen(t: Tool) {
                    // a second tap on the chosen tool opens its settings
                    if (drawing && tool == t) options = true else selectTool(t)
                }
                // the bar is written once and placed on whichever side was chosen
                val toolBar: @Composable (Boolean) -> Unit = { upright ->
                  CompositionLocalProvider(LocalContentColor provides BarContent) {
                    val loose = barSide == 4
                    Box(
                        if (loose) Modifier.padding(6.dp).raised(RoundedCornerShape(26.dp), BarColor, 10).padding(3.dp)
                        else (if (upright) Modifier.fillMaxHeight() else Modifier.fillMaxWidth()).then(
                            if (Ui.classic) Modifier.background(BarColor).border(0.7.dp, BarContent.copy(alpha = 0.14f)).windowInsetsPadding(cutoutSides)
                                .padding(horizontal = if (upright) 3.dp else 2.dp, vertical = 3.dp)
                            else Modifier.windowInsetsPadding(cutoutSides).padding(horizontal = if (upright) 4.dp else 10.dp, vertical = 4.dp),
                        ),
                    ) {
                        Pill(if (loose) Modifier else if (upright) Modifier.fillMaxHeight() else Modifier.fillMaxWidth()) {
                            val item: @Composable (String) -> Unit = { id ->
                                when (id) {
                                    "PEN" -> if (id !in hidden) Box {
                                        val on = drawing && tool != Tool.HIGHLIGHTER
                                        ToolIcon(penIcon(penKind), "القلم", on, ink = colorOf(penKind),
                                            onLongClick = { askHide = id to "القلم" }) { pen(penKind) }
                                    }
                                    "HIGHLIGHTER" -> if (id !in hidden) Box {
                                        val on = drawing && tool == Tool.HIGHLIGHTER
                                        ToolIcon(Icons.highlighter, "هايلايتر", on, ink = colorOf(Tool.HIGHLIGHTER),
                                            onLongClick = { askHide = id to "هايلايتر" }) { pen(Tool.HIGHLIGHTER) }
                                        DropdownMenu(options && !erasing && tool == Tool.HIGHLIGHTER, { options = false }) {
                                            Column(Modifier.width(300.dp).padding(horizontal = 16.dp)) {
                                                Text("السمك")
                                                SizeSlider(width, { width = it }, PEN_SIZES)
                                                Text("التنعيم")
                                                Slider(smoothing, { smoothing = it })
                                                Text("كثافة الهايلايتر: ${(density * 100).toInt()}%")
                                                Slider(density, { density = it }, valueRange = 0.1f..0.85f)
                                                Choice("خط مستقيم", straight) { straight = !straight }
                                                Choice("عدّل الميل البسيط على السطر", levelHighlight) {
                                                    levelHighlight = !levelHighlight
                                                    resumePrefs.edit().putBoolean("levelHighlight", levelHighlight).apply()
                                                }
                                            }
                                        }
                                    }
                                    "LASER" -> if (id !in hidden) Box {
                                                ToolIcon(Icons.laser, "ليزر", special == Special.LASER, onLongClick = { askHide = "LASER" to "ليزر" }) {
                                                    if (special == Special.LASER) laserOpts = true else { special = Special.LASER; erasing = false; laserOpts = false }
                                                }
                                                DropdownMenu(laserOpts && special == Special.LASER, { laserOpts = false }) { LaserSettings(laserTrail, { laserTrail = it }, laserColor, { laserColor = it }, laserSize, { laserSize = it }, laserSeconds, { laserSeconds = it }) }
                                            }
                                "ERASER" -> Box {
                                    if ("ERASER" !in hidden) ToolIcon(Icons.eraser, "ممحاة", erasing, onLongClick = { askHide = "ERASER" to "ممحاة" }) {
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
                                                SizeSlider(eraserSize, { eraserSize = it }, ERASER_SIZES)
                                            }
                                            Choice("ارجع للقلم بعد المسح", eraseReturns) { eraseReturns = !eraseReturns }
                                            Choice("مسحت مكان فاضي: ارجع لآخر قلم", eraseMissReturns) { eraseMissReturns = !eraseMissReturns }
                                            TextButton(onClick = { options = false; clearing = true }) { Text("امسح الصفحة كلها") }
                                            TextButton(onClick = { options = false; clearingAll = true }) { Text("امسح الكتابة في الملف كله") }
                                        }
                                    }
                                }
                                "MOVE" -> BarHandle(upright, { p -> barPull = p?.let { it - rootAt } }, { p ->
                                    val at = p - rootAt
                                    val w = rootSize.width.toFloat().coerceAtLeast(1f)
                                    val h = rootSize.height.toFloat().coerceAtLeast(1f)
                                    val side = sideNear(at, w, h, edgePx)
                                    if (side == 4) {
                                        barAt = Offset((at.x / w).coerceIn(0f, 1f), (at.y / h).coerceIn(0f, 1f))
                                        prefs.edit().putFloat("barX", barAt.x).putFloat("barY", barAt.y).apply()
                                    }
                                    moveBar(side)
                                }) { askHide = "MOVE" to "تحريك الشريط" }
                                "KEYBOARD" -> BarText("⌨", if (special == Special.TYPE) Accent else BarContent,
                                    onLong = { askHide = "KEYBOARD" to "الكيبورد" }, big = true) {
                                    if (special == Special.TYPE) special = Special.NONE else { typeAt = null; typed = 0; special = Special.TYPE; erasing = false }
                                }
                                "NAME" -> BarText("✎ " + notebook.title, BarContent, Modifier.widthIn(max = if (upright) 46.dp else 150.dp),
                                    onLong = { askHide = "NAME" to "اسم الملف" }) { newName = notebook.title; naming = true }
                                "FINGER" -> if (id !in hidden) ToolIcon(Icons.finger, "الكتابة بالإصبع", finger, onLongClick = { askHide = "FINGER" to "الكتابة بالإصبع" }) { finger = !finger }
                                "SNIP" -> if (id !in hidden) ToolIcon(Icons.snip, "قص لصفحة جديدة", special == Special.SNIP, onLongClick = { askHide = "SNIP" to "القص" }) { special = toggle(special, Special.SNIP); erasing = false }
                                "LASSO" -> if (id !in hidden) Box {
                                    ToolIcon(Icons.lasso, "تحديد", special == Special.LASSO, onLongClick = { askHide = "LASSO" to "التحديد" }) {
                                        if (special == Special.LASSO) lassoOpts = true else { special = Special.LASSO; erasing = false; lassoOpts = false }
                                    }
                                    DropdownMenu(lassoOpts && special == Special.LASSO, { lassoOpts = false }) {
                                        Column(Modifier.width(220.dp).padding(horizontal = 16.dp)) {
                                            Choice("تحديد حر", !lassoBox) { lassoBox = false; resumePrefs.edit().putBoolean("lassoBox", false).apply() }
                                            Choice("تحديد مربع", lassoBox) { lassoBox = true; resumePrefs.edit().putBoolean("lassoBox", true).apply() }
                                        }
                                    }
                                }
                                "SHAPE" -> if (id !in hidden) ToolIcon(Icons.shapes, "أشكال", special == Special.SHAPE, onLongClick = { askHide = "SHAPE" to "الأشكال" }) { special = toggle(special, Special.SHAPE); erasing = false }
                                "COLORS" -> Group(upright) {
                                    Separator()
                                    myColors.listFor(tool).forEachIndexed { i, value ->
                                        val c = Color(value)
                                        Swatch("لون ${i + 1}", c, color.toArgb() == value, { deletingColor = value }) { color = c }
                                    }
                                    ToolIcon(Icons.plus, "ألوان أكثر", onLongClick = { askHide = "COLORS" to "الألوان" }) { picking = true }
                                    Separator()
                                }
                                "LOCK" -> BarText(listOf("زوم حر", "تحريك فقط", "مثبتة")[lock], if (lock == 0) BarContent else Accent,
                                    onLong = { askHide = "LOCK" to "قفل الزوم" }) { lock = (lock + 1) % 3 }
                                "UNDO" -> if (id !in hidden) ToolIcon(Icons.undo, "تراجع", enabled = canUndo, onLongClick = { askHide = id to "التراجع" }) { view?.undo() }
                                "REDO" -> if (id !in hidden) ToolIcon(Icons.redo, "إعادة", enabled = canRedo, onLongClick = { askHide = id to "الإعادة" }) { view?.redo() }
                                "ROTATE" -> ToolIcon(Icons.rotate, "تدوير الشاشة", onLongClick = { askHide = "ROTATE" to "تدوير الشاشة" }) {
                                    activity?.let { Turn.flip(it) }
                                }
                                "AI" -> BarText("✦ ذكاء", BarContent, onLong = { askHide = "AI" to "الذكاء الاصطناعي" }) { showAi = true }
                                "BG" -> if (id !in hidden) ToolIcon(Icons.backdrop, "خلفية الصفحة", onLongClick = { askHide = "BG" to "خلفية الصفحة" }) { backgrounds = true }
                                "SHEET" -> if (id !in hidden) ToolIcon(Icons.sheet, "ستارة الكتابة", sheetOn, onLongClick = { askHide = "SHEET" to "ستارة الكتابة" }) { sheetOn = !sheetOn }
                                "SETTINGS" -> ToolIcon(Icons.settings, "الإعدادات", onLongClick = { askHide = "SETTINGS" to "الإعدادات" }) { showSettings = true }
                                "MORE" -> Box {
                                    ToolIcon(Icons.more, "المزيد") { menu = true }
                                    DropdownMenu(menu, { menu = false }) {
                                        fun pick(action: () -> Unit): () -> Unit = { menu = false; action() }
                                        DropdownMenuItem({ Text("تسمية الملف") }, pick { newName = notebook.title; naming = true })
                                        DropdownMenuItem({ Text("ملء العرض") }, pick { view?.resetZoom() })
                                        DropdownMenuItem({ Text("إرجاع كل الأدوات") }, pick { hidden.clear() }, enabled = hidden.isNotEmpty())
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
                                        DropdownMenuItem({ Text("حذف الصفحة") }, pick { confirm = true }, enabled = notebook.pages.size > 1)
                                    }
                                }
                                }
                            }
                            // only the exit button stays put; everything else, the handle too, moves along the bar
                            val fixed: @Composable () -> Unit = {
                                ToolIcon(Icons.back, "دفاتري", onClick = leave)
                            }
                            if (upright) Column(Modifier.width(48.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                fixed()
                                Column(Modifier.weight(1f).verticalScroll(barScrollState), horizontalAlignment = Alignment.CenterHorizontally) {
                                    barOrder.forEach { if (it !in hidden || it == "MORE") key(it) { item(it) } }
                                }
                            } else Row(Modifier.padding(horizontal = if (Ui.classic) 6.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.padding(start = 4.dp)) { Row { fixed() } }
                                Separator()
                                if (barScroll || loose) Row(Modifier.weight(1f, fill = !loose).horizontalScroll(barScrollState).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) { barOrder.forEach { if (it !in hidden || it == "MORE") key(it) { item(it) } } }
                                else FlowRow(Modifier.weight(1f).padding(end = 4.dp)) { barOrder.forEach { if (it !in hidden || it == "MORE") key(it) { item(it) } } }
                            }
                        }
                    }
                  }
                }
            if (!presenting) {
                askHide?.let { (id, label) ->
                    AlertDialog(
                        onDismissRequest = { askHide = null },
                        title = { Text("حذف «$label» من الشريط؟") },
                        text = { Text(if (id == "NAV") "ترجع من الإعدادات." else "ترجع من قائمة «المزيد» ← «إرجاع كل الأدوات».") },
                        confirmButton = { TextButton({ if (id == "NAV") navOn = false else hidden.add(id); askHide = null }) { Text("حذف") } },
                        dismissButton = { TextButton({ askHide = null }) { Text("إلغاء") } },
                    )
                }
                deletingColor?.let { gone ->
                    Confirm("حذف هذا اللون من الشريط؟", { deletingColor = null }) { myColors.remove(tool, gone) }
                }
                if (naming) AlertDialog(
                    onDismissRequest = { naming = false },
                    title = { Text("تسمية الملف") },
                    text = { OutlinedTextField(newName, { newName = it }, label = { Text("الاسم الجديد") }, singleLine = true) },
                    confirmButton = { TextButton({ notebook = library.rename(notebook, newName); naming = false }) { Text("حفظ") } },
                    dismissButton = { TextButton({ naming = false }) { Text("إلغاء") } },
                )
                if (showIndex) IndexDialog(notebook, index, { go(it) }, { i, t -> notebook = library.setTitle(notebook, i, t) }) { showIndex = false }
                if (showCopy) CopyDialog(library, notebook, index) { showCopy = false }
                if (showRange) RangeDialog(notebook.pages.size, { showRange = false }) { f, t ->
                    rangeNb = notebook.copy(pages = notebook.pages.subList(f - 1, t))
                    exportRange("${notebook.title}-$f-$t.pdf")
                }
                if (showSettings) SettingsDialog({ showSettings = false }) {
                    fun close(action: () -> Unit): () -> Unit = { showSettings = false; action() }
                    ActionRow("تسمية الملف (${notebook.title})", close { newName = notebook.title; naming = true })
                    SectionTitle("الشاشة")
                    SwitchRow("التصميم الجديد (كبسولات عايمة)", !Ui.classic) { Ui.classic = !it; prefs.edit().putBoolean("classic", !it).apply() }
                    SwitchRow("الشريط العلوي في سطر واحد يتحرك بالسحب", barScroll) { barScroll = it; prefs.edit().putBoolean("barScroll", it).apply() }
                    SwitchRow("صفحات جديدة في ملفات PDF لانهائية (وإلا A4)", pdfInf) { on ->
                        pdfInf = on
                        library.newPdfPageAspect = if (on) 0f else 1.4142f
                        prefs.edit().putBoolean("pdfInf", on).apply()
                    }
                    SwitchRow("صفحات جديدة في الدفاتر العادية بحجم A4 (وإلا لانهائية)", a4) { on ->
                        a4 = on
                        library.newPageAspect = if (on) 1.4142f else 0f
                        prefs.edit().putBoolean("a4", on).apply()
                    }
                    SwitchRow("ثبّت الشاشة على 60 هرتز للمشاركة (لو Smart View أو المشاركة بتعلق)", hold60) {
                        hold60 = it
                        prefs.edit().putBoolean("hold60", it).apply()
                    }
                    ActionRow("رجّع تدوير الشاشة التلقائي", close { activity?.let { Turn.free(it) } })
                    SwitchRow("الوضع الليلي", Ui.night) { Ui.night = it; prefs.edit().putBoolean("night", it).apply() }
                    SwitchRow("دائرة الأقلام والألوان", bubbleOn) { bubbleOn = it }
                    SwitchRow("دائرتان: واحدة للأقلام والسُمك وواحدة للألوان (تتفاعلان مع بعض)", twoBubbles) {
                        twoBubbles = it
                        bubbleSlot = 0
                        prefs.edit().putBoolean("twoBubbles", it).apply()
                    }
                    SwitchRow("الأقلام في أيقونة واحدة داخل الدائرة", bubbleOnePen) {
                        bubbleOnePen = it
                        resumePrefs.edit().putBoolean("bubbleOnePen", it).apply()
                    }
                    SwitchRow("شريط الصفحات (إضافة، السابقة، التالية)", navOn) { navOn = it }
                    SwitchRow("مقبض السكرول على اليمين", knobOn) { knobOn = it }
                    SwitchRow("أشرطة تحريك الصفحة على الجانبين", flipOn) { flipOn = it }
                    if (flipOn) {
                        SwitchRow("الشريط الأيسر", flipLeft) { flipLeft = it }
                        SwitchRow("الشريط الأيمن", flipRight) { flipRight = it }
                    }
                    SwitchRow("مؤشر القراءة (شريط ملوّن تحرّكه)", pointerOn) { pointerOn = it }
                    ActionRow("وضع الصمت: إخفاء كل الأدوات (اسحب من الحافة العليا لإظهارها)", close { quiet = true })
                    ActionRow("وضع علامة «مهم» تلمع بلمسة", close { markMode = true })
                    ActionRow("تبديل أماكن الأدوات في الشريط", close { arranging = true })
                    SectionTitle("أدوات الشريط (أطفئ ما لا تحتاجه، وفعّله وقتما شئت)")
                    listOf(
                        "PEN" to "القلم", "LASER" to "ليزر",
                        "HIGHLIGHTER" to "هايلايتر", "ERASER" to "ممحاة", "FINGER" to "الكتابة بالإصبع", "SNIP" to "قص لصفحة جديدة", "KEYBOARD" to "الكتابة بالكيبورد", "NAME" to "اسم الملف على الشريط",
                        "LASSO" to "تحديد", "SHAPE" to "أشكال", "UNDO" to "تراجع", "REDO" to "إعادة",
                        "BG" to "خلفية الصفحة", "SHEET" to "ستارة الكتابة", "MOVE" to "تحريك الشريط", "COLORS" to "الألوان",
                        "LOCK" to "قفل الزوم", "ROTATE" to "تدوير الشاشة", "AI" to "الذكاء الاصطناعي", "SETTINGS" to "زر الإعدادات",
                    ).forEach { (id, name) ->
                        SwitchRow(name, id !in hidden) { on -> if (on) hidden.remove(id) else if (id !in hidden) hidden.add(id) }
                    }
                    SectionTitle("الكتابة والمسح")
                    SwitchRow("الكتابة بالإصبع", finger) { finger = it }
                    ActionRow("القلم ذو السنّين: عرّف السنّ الرفيع والغليظ", close { tipsOpen = true })
                    Text("المسح بالشخبطة (لا يعمل مع الهايلايتر)", Modifier.padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                        Choice("إيقاف", !scribble) { scribble = false }
                        listOf("قليلة", "متوسطة", "عالية").forEachIndexed { i, name ->
                            Choice(name, scribble && scribbleLevel == i) { scribble = true; scribbleLevel = i }
                        }
                    }
                    Text("تصحيح الأشكال (مثلث، مستطيل، دائرة، خط مستقيم)", Modifier.padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                        listOf("إيقاف", "بتثبيت القلم في آخر الرسم", "تلقائي للأشكال الكبيرة").forEachIndexed { i, name ->
                            Choice(name, shapeFix == i) { shapeFix = i }
                        }
                    }
                    ActionRow("الإيماءات: شرح كل إيماءة وتشغيلها أو إيقافها", close { gesturesOpen = true })
                    SwitchRow("المسح بظهر اليد", hand) { hand = it }
                    SwitchRow("مستشعر الصباعين: السكرول من غير زوم، وافتح أو اقفل صوابعك للزوم", sense) { sense = it }
                    SwitchRow("الانزلاق بعد الزوم كمان (التمرير العادي ينزلق دايماً)", glide) { glide = it }
                    SwitchRow("حساسية الكتابة العالية جداً (أي لمسة خفيفة أو صغيرة تُكتب)", sensitive) { sensitive = it }
                    SwitchRow("مسحت مكان فاضي: ارجع لآخر قلم", eraseMissReturns) { eraseMissReturns = it }
                    SectionTitle("الصفحات")
                    if (info.pdfPage < 0) ActionRow("خلفية الصفحة: جاهزة، أو من الجهاز، أو لون", close { backgrounds = true })
                    if (info.pdfPage < 0 && info.paper != Paper.BLACKBOARD && info.paper != Paper.GREENBOARD) {
                        Text("لون ورق هذه الصفحة", Modifier.padding(top = 4.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                            Tints.names.forEachIndexed { i, name ->
                                Choice(name, info.tint == i && info.fill == 0 && info.bg.isEmpty()) { notebook = library.setLook(notebook, index, false) { it.copy(tint = i, fill = 0, bg = "") } }
                            }
                        }
                        ActionRow("تطبيق هذا اللون على كل صفحات الدفتر", close { notebook = library.setLook(notebook, index, true) { it.copy(tint = info.tint, fill = 0, bg = "") } })
                    }
                    ActionRow("فهرس الدفتر وعناوين الصفحات", close { showIndex = true })
                    ActionRow("ترتيب الصفحات (تقديم وتأخير)", close { showPages = true })
                    ActionRow("نسخ هذه الصفحة إلى دفتر آخر", close { showCopy = true })
                    if (info.pdfPage < 0 && info.aspect > 0f) ActionRow("تحويل هذه الصفحة إلى لانهائية (بدل حجم A4)", close {
                        notebook = library.setAspect(notebook, index, 0f)
                    })
                    ActionRow("صفحة سبورة جديدة", close {
                        addAndOpen(Paper.BLACKBOARD, 0)
                    })
                    SectionTitle("الذكاء الاصطناعي")
                    ActionRow("إعدادات الذكاء الاصطناعي (المفتاح والخيارات)", close { aiSettings = true })
                    ScreenRateSection()
                    SectionTitle("التحديثات")
                    ActionRow("البحث عن تحديثات (نسختك ${versionName(appContext)})", close { checkForUpdate(appContext) })
                    SectionTitle("التصدير")
                    ActionRow("PDF للدفتر كله", close { exportPdf("${notebook.title}.pdf") })
                    ActionRow("PDF من صفحة لصفحة", close { showRange = true })
                    ActionRow("الصفحة صورة", close { exportPng("${notebook.title}-${index + 1}.png") })
                    ActionRow("الصفحة فيديو (إعادة الكتابة، بدون صوت)", close {
                        android.widget.Toast.makeText(appContext, "اختر مكان الحفظ. التجهيز بياخد دقيقة تقريباً", android.widget.Toast.LENGTH_LONG).show()
                        exportVideo("${notebook.title}-${index + 1}.mp4")
                    })
                }
                if (clearing) Confirm("مسح كل الكتابة في هذه الصفحة؟ (التراجع يرجّعها)", { clearing = false }) { view?.clearPage() }
                if (arranging) ArrangeDialog(barOrder) { arranging = false }
                if (tipsOpen) TipsDialog(tips) { tipsOpen = false }
                if (gesturesOpen) GesturesDialog(gestures, { g, on ->
                    if (!on) gestures.remove(g) else if (g !in gestures) gestures.add(g)
                    prefs.edit().putBoolean("g_" + g.name, on).apply()
                }) { gesturesOpen = false }
                if (aiSettings) AiSettingsDialog(prefs) { aiSettings = false }
                if (showAi) AiDialog(
                    prefs, canAll = notebook.pages.size > 1,
                    gather = { all ->
                        val pages = if (all) notebook.pages.take(8) else listOf(info)
                        "" to pages.mapNotNull { p -> onWriter { thumbnail(library, notebook.id, p, if (all) 900 else 1200) }.getOrNull() }
                    },
                    insert = { text -> view?.insertText(Ai.wrap(text, 38), color.toArgb(), 30f) },
                    close = { showAi = false },
                    extra = {
                        AiCommandBox(prefs, "night: true للوضع الليلي أو false للنهاري.\nnewBar: true لشريط الكتابة العايم (كبسولات)، false للشريط الكلاسيكي.") { o ->
                            if (o.has("night")) { Ui.night = o.getBoolean("night"); prefs.edit().putBoolean("night", Ui.night).apply() }
                            if (o.has("newBar")) { Ui.classic = !o.getBoolean("newBar"); prefs.edit().putBoolean("classic", Ui.classic).apply() }
                        }
                    },
                )
                if (clearingAll) Confirm("مسح كل الكتابة في كل صفحات «${notebook.title}»؟ (التراجع في كل صفحة يرجّعها)", { clearingAll = false }) {
                    wiping = true
                    val target = notebook
                    // on the writing thread, so it runs after every stroke already waiting to be saved
                    io.execute {
                        val result = runCatching { clearWriting(library, target) }
                        appContext.mainExecutor.execute {
                            view?.reload()
                            wiping = false
                            android.widget.Toast.makeText(
                                appContext, if (result.isSuccess) "تم مسح كتابة الملف" else "تعذر مسح بعض الصفحات",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
                if (wiping) AlertDialog(onDismissRequest = {}, confirmButton = {}, text = { CircularProgressIndicator() })
                if (confirm) Confirm("حذف هذه الصفحة نهائياً؟", { confirm = false }) {
                    val gone = index
                    go(if (gone == notebook.pages.lastIndex) gone - 1 else gone)
                    notebook = library.deletePage(notebook, gone)
                    index = index.coerceAtMost(notebook.pages.lastIndex)
                }
            }
            val showBar = !presenting && !quiet && !full
            // a row starts on the right in a right-to-left screen
            val barFirst = (barSide == 3) == (LocalLayoutDirection.current == LayoutDirection.Rtl)
            if (showBar && barSide == 0) toolBar(false)
            Row(Modifier.fillMaxWidth().weight(1f)) {
            if (showBar && barSide >= 2 && barFirst) toolBar(true)
            Box(
                Modifier.fillMaxHeight().weight(1f).then(
                    if (presenting || Ui.classic) Modifier
                    else Modifier.windowInsetsPadding(cutoutSides).padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        .shadow(12.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)),
                ),
            ) {
                // what the pens do, the same on the page and on the writing sheet
                fun setUp(it: InkView) {
                it.tool = tool
                // the highlighter's density is stored in each stroke's alpha
                it.color = if (tool == Tool.HIGHLIGHTER && special == Special.NONE) {
                    color.copy(alpha = density).toArgb()
                } else color.toArgb()
                it.penWidth = width
                it.lineStyle = lineStyle()
                it.smoothing = smoothing
                it.erasing = erasing
                it.partialErase = partial
                it.eraseFilter = eraseFilter
                it.eraseArea = eraseArea
                it.eraserSize = eraserSize
                it.onEraseMiss = { if (eraseMissReturns) { erasing = false; special = Special.NONE } }
                it.onErased = { if (eraseReturns) erasing = false }
                it.fingerDraws = finger
                it.straightHighlighter = straight
                it.levelHighlighter = levelHighlight
                it.scribbleErases = scribble
                it.shapeFix = shapeFix
                it.lassoBox = lassoBox
                it.handErases = hand
                it.tipsOn = tips.on
                it.tipThin = tips.thin
                it.tipThick = tips.thick
                it.tipMeasure = tips.measure
                val surface = it
                it.onTip = { which ->
                    val use = tips.use(which)
                    val t = use.tool
                    if (t == null) {
                        erasing = true
                        special = Special.NONE
                    } else {
                        selectTool(t)
                        color = Color(use.color)
                    }
                    // the stroke starts now, before the screen is composed again
                    surface.special = special
                    surface.erasing = erasing
                    surface.tool = tool
                    surface.color = if (tool == Tool.HIGHLIGHTER) color.copy(alpha = density).toArgb() else color.toArgb()
                    surface.penWidth = width
                    surface.lineStyle = lineStyle()
                    surface.smoothing = smoothing
                }
                it.sensitive = sensitive
                it.glide = glide
                it.sense = sense
                it.gestures = gestures.toSet()
                it.handSize = handSize
                it.scribbleLevel = scribbleLevel
                it.laserColor = laserColor
                it.laserSize = laserSize
                it.laserTrail = laserTrail
                it.laserSeconds = laserSeconds
                it.special = special
                it.shape = shape
                }
            key(notebook.id, nav.built) {
            DisposableEffect(Unit) { hasSelection = false; hasRegion = false; curtain = 0f; onDispose {} }
            AndroidView(
                modifier = Modifier.fillMaxSize().clipToBounds(),
                factory = { viewContext ->
                    InkView(viewContext, library, notebook.id, info) { u, r -> canUndo = u; canRedo = r }.also {
                        view = it
                        pending[0]?.let { s -> if (s[0] == info.id) it.restoreView(s[1] as Float, s[2] as Float, s[3] as Float) }
                        pending[0] = null
                    }
                },
                update = {
                    setUp(it)
                    it.onZoom = { z -> zoomPct.intValue = (z * 100).toInt(); zoomStamp.intValue++ }
                    it.onTypeAt = { x, y -> typeAt = x to y; typed++ }
                    it.onGesture = { g, forward ->
                        when (g) {
                            Gesture.TURN -> go(if (forward) index + 1 else index - 1)
                            // down hides the bars, up brings them back
                            Gesture.BAR -> { full = forward; if (!forward) quiet = false }
                            Gesture.ERASER -> { erasing = !erasing; special = Special.NONE; view?.erasing = erasing; view?.special = special }
                            Gesture.FIT -> view?.resetZoom()
                            else -> {}
                        }
                    }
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
                    it.setPages(notebook.pages)
                    it.onView = { pageId, z, cx, cy ->
                        resumePrefs.edit().putString("resume_${notebook.id}", "$pageId,$z,$cx,$cy").apply()
                    }
                    it.onSwap = { dir ->
                        val to = index + dir
                        if (to in 0..notebook.pages.lastIndex) { nav.shown = notebook.pages[to].id; index = to }
                    }
                    it.lock = lock
                    val surface = it
                    it.onScroll = { scrollAt.value = surface.scrollPosition(); scrolled.intValue++ }
                    it.onJump = { id ->
                        val to = notebook.pages.indexOfFirst { p -> p.id == id }
                        if (to >= 0) { nav.shown = id; index = to }
                    }
                    it.onSelection = { value -> hasSelection = value }
                    it.onRegion = { value -> hasRegion = value }
                    it.curtain = curtain
                    it.onTapAway = if (sheetOn && !presenting) ({ sheetOn = false; sheet = null }) else null
                },
            )
            }
            if (sheetOn && !presenting) WritingSheet(
                library, notebook.id, sheetHeight, { sheetHeight = it },
                { resumePrefs.edit().putFloat("sheetHeight", sheetHeight).apply() },
                made = { sheet = it }, setUp = { setUp(it) }, close = { sheetOn = false; sheet = null },
                undo = { sheet?.undo() }, redo = { sheet?.redo() }, clear = { sheet?.clearPage() },
            )
            // the strips run along the whole edge of the page area, under the circle and clear of the toolbar
            if ((flipOn || full) && !quiet) Box(Modifier.fillMaxSize()) {
                // right to left in the layout means start is the right side, so the sides are given by screen position
                PanStrips({ dy -> view?.panBy(0f, dy) }, { vy -> view?.fling(0f, vy * 1.6f) }, { view?.stopFling() },
                    left = !flipOn || flipLeft, right = !flipOn || flipRight)
            }
            if (options && !erasing && special == Special.NONE && tool != Tool.HIGHLIGHTER && !presenting && !quiet) {
                Box(Modifier.fillMaxSize().onTouchOutside { options = false })
                PenPanel(
                    Modifier.align(when (barSide) {
                        1 -> Alignment.BottomCenter
                        2 -> AbsoluteAlignment.CenterLeft
                        3 -> AbsoluteAlignment.CenterRight
                        else -> Alignment.TopCenter
                    }),
                    keptKinds, keptKinds.size < penKinds.size,
                    tool, color, width, smoothing, lineStyle(), myColors.listFor(tool),
                    select = { selectTool(it) },
                    remove = { gone ->
                        if ("kind_" + gone.name !in hidden) hidden.add("kind_" + gone.name)
                        if (tool == gone) selectTool(keptKinds.first { it.first != gone }.first)
                    },
                    restore = { hidden.removeAll { it.startsWith("kind_") } },
                    setColor = { color = it }, setWidth = { width = it }, setSmoothing = { smoothing = it }, setStyle = { toolStyles[tool] = it.toFloat() },
                    forgetColor = { deletingColor = it }, moreColors = { picking = true }, close = { options = false },
                )
            }
            if (knobOn && !presenting && !quiet && !sheetOn) ScrollKnob(
                scrollAt, scrolled,
                start = { view?.scrubStart() }, to = { view?.scrubTo(it) }, end = { view?.scrubEnd() },
            )
            if (navOn && !presenting && !quiet && !full && !sheetOn && !showPages) PageNav(
                index, notebook.pages.size,
                add = { addAndOpen(if (info.pdfPage < 0) info.paper else Paper.WHITE, if (info.pdfPage < 0) info.tint else library.newTint, info.takeIf { it.pdfPage < 0 }) },
                previous = { go(index - 1) }, next = { go(index + 1) },
                pages = { showPages = true }, hide = { askHide = "NAV" to "شريط الصفحات" },
            )
            if (barSide == 4 && !presenting && !quiet && !full) BoxWithConstraints(Modifier.fillMaxSize()) {
                val w = constraints.maxWidth
                val h = constraints.maxHeight
                Box(Modifier.layout { measurable, limits ->
                    val bar = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                    layout(w, h) {
                        // kept where it was left, and always whole on the screen
                        val x = (barAt.x * w - bar.width / 2f).toInt().coerceIn(0, (w - bar.width).coerceAtLeast(0))
                        val y = (barAt.y * h - bar.height / 2f).toInt().coerceIn(0, (h - bar.height).coerceAtLeast(0))
                        bar.place(x, y)
                    }
                }) { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { toolBar(false) } }
            }
            if (Ui.night) Box(Modifier.fillMaxSize().background(Color(0x55000000)))
            if (!quiet) Column(Modifier.align(Alignment.TopCenter).padding(top = 6.dp)) {
                // while presenting there is no toolbar, so the laser settings open here on a second tap
                if (presenting && laserOpts && special == Special.LASER) Dock {
                    LaserSettings(laserTrail, { laserTrail = it }, laserColor, { laserColor = it }, laserSize, { laserSize = it }, laserSeconds, { laserSeconds = it })
                    TextButton(onClick = { laserOpts = false }) { Text("تم") }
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
                if (hasSelection || hasRegion) Dock {
                    if (hasSelection) {
                        Text("اسحب الدائرة في ركن المحدد لتكبيره أو تصغيره", Modifier.padding(horizontal = 8.dp))
                        TextButton(onClick = { view?.recolorSelection(color.toArgb()) }) { Text("تطبيق اللون") }
                        TextButton(onClick = { view?.duplicateSelection() }) { Text("نسخ") }
                        TextButton(onClick = { view?.deleteSelection() }) { Text("حذف المحدد") }
                    }
                    // takes the marked area out of the page itself: writing, PDF print and pictures, leaving clean paper
                    if (hasRegion) TextButton(onClick = { view?.cutRegion() }) { Text("✂ احذف المنطقة وامسح مكانها") }
                }
                if (arabic) Dock { ArabicBar(library, notebook, color.toArgb(), hasSelection) { view } }
                }
            }
            }
            if (showBar && barSide >= 2 && !barFirst) toolBar(true)
            }
            if (special == Special.TYPE && !presenting) {
                // the words take the font, size and colour of the pen chosen just before
                val pen = if (tool == Tool.HIGHLIGHTER) penKind else tool
                TypeBar(pen, colorOf(pen), typed, add = { words ->
                    val size = TextFonts.sizeFor(if (pen == tool) width else toolWidths[pen] ?: 2f)
                    view?.insertText(TextFonts.mark(pen, words), colorOf(pen).toArgb(), size, at = typeAt)
                    // the next line goes right under this one
                    typeAt = typeAt?.let { it.first to it.second + size * 1.4f * (words.count { c -> c == '\n' } + 1) }
                }, close = { special = Special.NONE })
            }
            if (showBar && barSide == 1) toolBar(false)
        }
        barPull?.let { BarShadow(it, sideNear(it, rootSize.width.toFloat(), rootSize.height.toFloat(), edgePx)) }
        if (backgrounds && info.pdfPage < 0) BackgroundDialog(library, notebook.id, info, { look, all -> notebook = library.setLook(notebook, index, all, look) }) { backgrounds = false }
        if (info.pdfPage >= 0 && backgrounds) {
            backgrounds = false
            android.widget.Toast.makeText(appContext, "صفحة PDF خلفيتها هي الملف نفسه", android.widget.Toast.LENGTH_SHORT).show()
        }
        if ((bubbleOn || full) && !quiet) {
            val bubbleTools = ((if (bubbleOnePen) listOf(Triple(penKind, penIcon(penKind), "القلم")) else listOf(
                Triple(inkKind, Icons.ink, "حبر"), Triple(Tool.BALLPOINT, Icons.ballpoint, "جاف"),
                Triple(calKind, Icons.calligraphy, "خط عربي"),
            )).filter { "kind_" + it.first.name !in hidden }) + Triple(Tool.HIGHLIGHTER, Icons.highlighter, "هايلايتر")
            val bubbleColors = myColors.listFor(tool).map { Color(it) }
            if (twoBubbles) {
                // pens and thickness in one circle, colours in the other; each shows what the other chose
                Bubble(
                    tool, erasing, color, bubbleColors, bubbleTools,
                    width, { width = it },
                    Offset(prefs.getFloat("bfx", -1f), prefs.getFloat("bfy", -1f)),
                    { prefs.edit().putFloat("bfx", it.x).putFloat("bfy", it.y).apply() },
                    { selectTool(it) }, { erasing = true; special = Special.NONE }, { color = it; erasing = false }, { picking = true },
                    full, { full = !full },
                    penColor = ::colorOf, mode = 1, openSlot = bubbleSlot, onOpenSlot = { bubbleSlot = it },
                )
                Bubble(
                    tool, erasing, color, bubbleColors, bubbleTools,
                    width, { width = it },
                    Offset(prefs.getFloat("bcx", -1f), prefs.getFloat("bcy", -1f)),
                    { prefs.edit().putFloat("bcx", it.x).putFloat("bcy", it.y).apply() },
                    { selectTool(it) }, { erasing = true; special = Special.NONE }, { color = it; erasing = false }, { picking = true },
                    full, { full = !full },
                    penColor = ::colorOf, mode = 2, openSlot = bubbleSlot, onOpenSlot = { bubbleSlot = it }, home = Offset(0.94f, 0.76f),
                )
            } else Bubble(
                tool, erasing, color, bubbleColors, bubbleTools,
                width, { width = it },
                Offset(prefs.getFloat("bfx", -1f), prefs.getFloat("bfy", -1f)),
                { prefs.edit().putFloat("bfx", it.x).putFloat("bfy", it.y).apply() },
                { selectTool(it) }, { erasing = true; special = Special.NONE }, { color = it; erasing = false }, { picking = true },
                full, { full = !full },
                penColor = ::colorOf, openSlot = bubbleSlot, onOpenSlot = { bubbleSlot = it },
            )
        }
        if (tips.switchButton && !presenting) {
            val use = tips.use(tipSlot)
            TipSwitch(if (use.tool == null) Color.LightGray else Color(use.color), if (use.tool == null) "ممحاة" else "بدّل") {
                tipSlot = 1 - tipSlot
                val next = tips.use(tipSlot)
                val t = next.tool
                if (t == null) { erasing = true; special = Special.NONE } else { selectTool(t); color = Color(next.color) }
            }
        }
        // with the bar put away a very small button stays: move it anywhere, press it to bring the bar back
        if ((full || quiet) && !presenting) TinyButton { full = false; quiet = false }
        if (pointerOn) ReadingPointer()
        if (markMode) MarkOverlay { markMode = false }
        if (quiet) Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(30.dp).pointerInput(Unit) {
                var sum = 0f
                detectVerticalDragGestures(onDragStart = { sum = 0f }) { c, d ->
                    c.consume()
                    sum += d
                    if (sum > 40f) { quiet = false; sum = -1e9f }
                }
            },
            Alignment.TopCenter,
        ) { Box(Modifier.padding(top = 6.dp).size(44.dp, 5.dp).background(Color.Gray.copy(alpha = 0.5f), RoundedCornerShape(3.dp))) }
        val sounds = remember(notebook.id) { library.audioFiles(notebook.id) }
        if (!quiet) AudioPlayer(sounds)
        if (showPages && !quiet) Box(Modifier.fillMaxSize().onTouchOutside { showPages = false })
        if (showPages && !quiet) PagesBar(library, notebook, index, { go(it) }, { to ->
            notebook = library.movePage(notebook, index, to)
            index = to
        }) { showPages = false }
        if (cameraOn) CameraWindow()
        ZoomBadge(zoomPct, zoomStamp, Modifier.align(Alignment.Center))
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
                Triple("قلم أسود", Tool.TEACHER, Color.Black),
                Triple("قلم أحمر", Tool.TEACHER, Color(VIVID_RED)),
                Triple("هايلايتر", Tool.HIGHLIGHTER, Color(0xFFFBC02D)),
            ).forEach { (name, t, c) ->
                Choice(name, !erasing && special == Special.NONE && tool == t && color == c) {
                    tool = t; color = c; erasing = false; special = Special.NONE
                }
            }
            Choice("ممحاة", erasing) { erasing = true; special = Special.NONE }
            Choice("ليزر", special == Special.LASER) {
                if (special == Special.LASER) laserOpts = !laserOpts else { special = Special.LASER; erasing = false; laserOpts = false }
            }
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

/** Shown while the toolbar is pulled: a small stand-in under the finger, and the side it would take. */
@Composable
private fun BarShadow(at: Offset, side: Int) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(Modifier.fillMaxSize()) {
        if (side < 4) Box(
            Modifier.align(when (side) {
                0 -> Alignment.TopCenter
                1 -> Alignment.BottomCenter
                2 -> Alignment.CenterStart
                else -> Alignment.CenterEnd
            }).then(if (side < 2) Modifier.fillMaxWidth().height(54.dp) else Modifier.fillMaxHeight().width(54.dp))
                .background(Accent.copy(alpha = 0.22f)),
        )
        val upright = side == 2 || side == 3
        Box(
            Modifier.offset {
                androidx.compose.ui.unit.IntOffset(
                    (at.x - (if (upright) 22.dp else 80.dp).toPx()).toInt(),
                    (at.y - (if (upright) 80.dp else 22.dp).toPx()).toInt(),
                )
            }.size(if (upright) 44.dp else 160.dp, if (upright) 160.dp else 44.dp)
                .raised(RoundedCornerShape(22.dp), BarColor, 10),
            Alignment.Center,
        ) { GripDots(upright = !upright) }
    }
}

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
private fun Pill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (Ui.classic) Box(modifier) { content() } else Surface(
        modifier,
        shape = RoundedCornerShape(30.dp), color = BarColor.copy(alpha = 0.95f), contentColor = BarContent,
        shadowElevation = 12.dp, border = BorderStroke(1.dp, BarContent.copy(alpha = 0.08f)), content = content,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ToolIcon(
    icon: ImageVector, name: String, selected: Boolean = false, enabled: Boolean = true, ink: Color? = null,
    onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) = Box(
    Modifier.size(38.dp).padding(2.dp)
        .raised(RoundedCornerShape(12.dp), if (selected) lerp(BarColor, Accent, 0.28f) else BarColor, if (selected) 1 else if (enabled) 3 else 0)
        .clip(RoundedCornerShape(12.dp))
        .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick),
    contentAlignment = Alignment.Center,
) {
    Solid(icon, name, Modifier.size(22.dp), if (selected) Accent else BarContent.copy(alpha = if (enabled) 1f else 0.3f), ink)
}

/** A word on the bar, with the same long press as the icons. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BarText(text: String, color: Color, modifier: Modifier = Modifier, onLong: () -> Unit, big: Boolean = false, onClick: () -> Unit) = Box(
    modifier.padding(2.dp).height(34.dp).raised(RoundedCornerShape(12.dp), BarColor, 3).clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = onClick, onLongClick = onLong).padding(horizontal = 8.dp),
    contentAlignment = Alignment.Center,
) {
    Text(text, color = color, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge)
}

@Composable
private fun Separator() = Box(Modifier.padding(horizontal = 6.dp).size(9.dp, 34.dp), Alignment.Center) {
    Box(Modifier.size(1.dp, 22.dp).background(BarContent.copy(alpha = 0.16f)))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Swatch(
    name: String, color: Color, selected: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) = Box(
    Modifier.size(30.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick)
        .semantics { contentDescription = name },
    contentAlignment = Alignment.Center,
) {
    val ring = if (selected) Accent else Color.Gray.copy(alpha = 0.6f)
    Box(
        Modifier.size(if (selected) 26.dp else 20.dp)
            .border(if (selected) 3.dp else 1.dp, ring, CircleShape)
            .padding(if (selected) 4.dp else 1.dp)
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

/** The laser's options, shown inside a menu or a dock. */
@Composable
private fun LaserSettings(
    trail: Boolean, setTrail: (Boolean) -> Unit,
    color: Int, setColor: (Int) -> Unit,
    size: Float, setSize: (Float) -> Unit,
    seconds: Float, setSeconds: (Float) -> Unit,
) {
    Column(Modifier.width(280.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("خط", trail) { setTrail(true) }
            Choice("نقطة", !trail) { setTrail(false) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0xFFFF1744, 0xFF00E676, 0xFF2979FF, 0xFFD500F9, 0xFFFF9100).forEachIndexed { i, v ->
                Swatch("ليزر ${i + 1}", Color(v), color == v.toInt()) { setColor(v.toInt()) }
            }
        }
        Text("الحجم")
        Slider(size, setSize, valueRange = 3f..18f)
        if (trail) {
            Text("يختفي بعد %.1f ث".format(seconds))
            Slider(seconds, setSeconds, valueRange = 0.3f..5f)
        }
    }
}

/** Tap one tool, then another, and they change places. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ArrangeDialog(order: androidx.compose.runtime.snapshots.SnapshotStateList<String>, close: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("تبديل أماكن الأدوات") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Text("اضغط على أداة، ثم على الأداة التي تريد أن تأخذ مكانها.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    order.forEachIndexed { i, id ->
                        Choice("${i + 1}. ${barDefault.first { it.first == id }.second}", first == id) {
                            val other = first
                            if (other == null) first = id
                            else {
                                val j = order.indexOf(other)
                                order[i] = other
                                order[j] = id
                                first = null
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("تم") } },
        dismissButton = {
            TextButton({ order.clear(); order.addAll(barDefault.map { it.first }); first = null }) { Text("الترتيب الأصلي") }
        },
    )
}
