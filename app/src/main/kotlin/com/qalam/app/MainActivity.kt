package com.qalam.app

import androidx.compose.ui.layout.boundsInRoot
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.zIndex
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
    /** The whole screen belongs to the page: clock, battery and buttons come only with a swipe from the edge. */
    private fun hideSystemBars() {
        val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TextFonts.load(this)
        NibPrefs.load(this)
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
        hideSystemBars()
        Lang.english = getSharedPreferences("qalam", MODE_PRIVATE).getBoolean("english", false)
        // the white design arrived in 1.34: it is chosen once, and any later choice is kept
        getSharedPreferences("qalam", MODE_PRIVATE).let { p ->
            if (!p.getBoolean("white134", false)) p.edit().putBoolean("white134", true).putInt("look", 4)
                .putInt("lookColor4", 0).putBoolean("night", false).putBoolean("mono", false).apply()
        }
        Ui.night = getSharedPreferences("qalam", MODE_PRIVATE).getBoolean("night", false)
        Ui.mono = getSharedPreferences("qalam", MODE_PRIVATE).getBoolean("mono", false)
        Ui.awake = getSharedPreferences("qalam", MODE_PRIVATE).getBoolean("awake", false)
        getSharedPreferences("qalam", MODE_PRIVATE).let {
            // 1.14: every mark stays on the page; scratching out is now a choice the person turns on
            if (!it.getBoolean("allStrokes114", false)) it.edit().putBoolean("allStrokes114", true).putBoolean("scribble", false).apply()
            // 1.15: scratching out is back on, as asked
            if (!it.getBoolean("scribbleBack115", false)) it.edit().putBoolean("scribbleBack115", true).putBoolean("scribble", true).apply()
            if (!it.getBoolean("look95", false)) it.edit().putBoolean("look95", true).putInt("barSide", 3).remove("barOrder").remove("classic").apply()
            if (!it.getBoolean("look97", false)) it.edit().putBoolean("look97", true).remove("barOrder").apply()
            // version 0.98 cut the colours down to three; bring back the old row, with the added colours it still remembers
            if (it.getBoolean("colors3", false) && !it.getBoolean("colorsBack", false)) {
                val pens = it.all.keys.filter { k -> k == "colors" || (k.startsWith("colors_") && k != "colors_HIGHLIGHTER") }
                val since = pens.flatMap { k -> it.getString(k, "").orEmpty().split(',') }
                val recent = it.getString("recentColors", "").orEmpty().split(',')
                val favourites = it.getString("favPens", "").orEmpty().split(',').map { f -> f.split(':') }
                    .filter { p -> p.size == 3 && p[0] != "HIGHLIGHTER" }.map { p -> p[1] }
                val edit = it.edit().putBoolean("colorsBack", true)
                pens.forEach { k -> edit.remove(k) }
                edit.putString("colors", oldPenColors((since + favourites + recent).mapNotNull { c -> c.toIntOrNull() }).joinToString(","))
                edit.apply()
            }
        }
        Ui.classic = true
        requestedOrientation = Turn.wanted(this)
        // not again after the screen is rebuilt, or when reopened from the recent apps list
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) Incoming.take(intent)
        setContent {
            val awake = Ui.awake
            SideEffect {
                val flag = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                if (awake) window.addFlags(flag) else window.clearFlags(flag)
            }
            QalamTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    App()
                    UpdatePrompt()
                    CrashReport()
                }
            }
        }
    }

    // The lock screen is upright and would drag the app with it. So the way the app was last used
    // (wide or tall) is remembered, held while the screen is off, and kept after unlocking until the
    // device is really held that way again; only then does turning follow the device as usual. A device
    // lying flat on a table therefore stays as it was.
    private var seen = android.content.res.Configuration.ORIENTATION_UNDEFINED
    private var holding = false
    private var watcher: android.view.OrientationEventListener? = null
    private val screenState = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> holdOrientation()
                Intent.ACTION_USER_PRESENT -> watchForRelease()
            }
        }
    }

    private fun locked() = getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked ||
        !getSystemService(android.os.PowerManager::class.java).isInteractive

    private fun noteWay() {
        if (!holding && !locked()) seen = resources.configuration.orientation
    }

    private fun holdOrientation() {
        // recording already holds the screen still, and lets go by itself when it ends
        if (RecordService.state != RecordState.IDLE) return
        watcher?.disable()
        holding = true
        if (seen == android.content.res.Configuration.ORIENTATION_UNDEFINED) seen = resources.configuration.orientation
        runCatching {
            requestedOrientation = if (seen == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    private fun releaseOrientation() {
        watcher?.disable()
        if (!holding) return
        holding = false
        if (RecordService.state == RecordState.IDLE) runCatching { requestedOrientation = Turn.wanted(this) }
    }

    @Suppress("DEPRECATION")
    private fun watchForRelease() {
        if (!holding || locked()) return
        // some devices are wide by nature (tablets), so the sensor's zero is not always tall
        val turned = windowManager.defaultDisplay.rotation % 2 == 1
        val wideNow = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val naturallyWide = turned != wideNow
        watcher?.disable()
        watcher = object : android.view.OrientationEventListener(this) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                val near = (degrees + 45) / 90 % 4
                val off = kotlin.math.abs((degrees - near * 90 + 540) % 360 - 180)
                if (off > 30) return
                val wide = if (near % 2 == 0) naturallyWide else !naturallyWide
                if (wide == (seen == android.content.res.Configuration.ORIENTATION_LANDSCAPE)) releaseOrientation()
            }
        }.also { if (it.canDetectOrientation()) it.enable() else releaseOrientation() }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        noteWay()
    }

    override fun onPause() {
        super.onPause()
        watcher?.disable()
        if (!getSystemService(android.os.PowerManager::class.java).isInteractive) holdOrientation()
    }

    override fun onResume() {
        super.onResume()
        // some tablets fall back to 60 after the app has been away
        runCatching { useFastestRefreshRate() }
        if (holding) watchForRelease() else noteWay()
    }

    override fun onDestroy() {
        watcher?.disable()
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
        // a picture shared to قلم (from CamScanner, the gallery...) goes onto the open page
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            Pictures.pending = intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri ?: return
            return
        }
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
        if (stamp.intValue > 0) { shown = true; kotlinx.coroutines.delay(350); shown = false }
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
    Tool.RUQAA -> Icons.ruqaa
    Tool.THULUTH -> Icons.thuluth
    in calTools -> Icons.calligraphy
    else -> Icons.ink
}

/** Everything on the bar that can change places, in order; the exit button stays where it is. */
private val barDefault = listOf(
    "LASSO" to "التحديد", "FINGER" to "الإصبع", "PEN" to "القلم", "HIGHLIGHTER" to "هايلايتر",
    "ERASER" to "ممحاة", "PICTURE" to "تصوير", "WEB" to "موقع أو تطبيق", "FLOAT" to "الدائرة برا التطبيق", "SHAPE" to "الأشكال", "KEYBOARD" to "النص", "STYLE" to "تغيير شكل الكتابة", "COLORS" to "الألوان",
    "SHEET" to "ستارة الكتابة", "BG" to "خلفية الصفحة", "SNIP" to "القص", "NAME" to "اسم الملف", "TIDY" to "PDF مرتّب", "LASER" to "ليزر",
    "LOCK" to "قفل الزوم", "ROTATE" to "تدوير الشاشة", "AI" to "الذكاء الاصطناعي", "MORE" to "المزيد",
    "SETTINGS" to "الإعدادات", "MOVE" to "تحريك الشريط", "REDO" to "إعادة", "UNDO" to "تراجع",
)

/** These come first on the bar, and are what the shortest bar shows. */
private val main = listOf("LASSO", "FINGER", "PEN", "HIGHLIGHTER", "ERASER")

/** Right after the main tools, one short pull away. */
private val history = listOf("UNDO", "REDO")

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
    var askPlace by remember { mutableStateOf("bar") }
    // the circle follows the bar, unless the person asks for each to keep its own tools
    var linked by remember { mutableStateOf(resumePrefs.getBoolean("linkHidden", true)) }
    val dotHidden = remember { mutableStateListOf<String>().apply { addAll((resumePrefs.getString("hiddenDot", "") ?: "").split(',').filter { it.isNotEmpty() }) } }
    LaunchedEffect(dotHidden.toList()) { resumePrefs.edit().putString("hiddenDot", dotHidden.joinToString(",")).apply() }
    fun circleHidden() = if (linked) hidden else dotHidden
    fun link(on: Boolean) {
        if (!on) { dotHidden.clear(); dotHidden.addAll(hidden) }
        linked = on
        resumePrefs.edit().putBoolean("linkHidden", on).apply()
    }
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
    var color by remember { mutableStateOf(Color(vivid(prefs.getInt("color", VIVID_RED), prefs.getString("tool", "") == Tool.HIGHLIGHTER.name))) }
    var width by remember { mutableFloatStateOf(prefs.getFloat("width", 2f).coerceIn(PEN_SIZES)) }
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
    var glide by remember { mutableStateOf(prefs.getBoolean("glide", false)) }
    LaunchedEffect(glide) { prefs.edit().putBoolean("glide", glide).apply() }
    var sense by remember { mutableStateOf(prefs.getBoolean("sense", true)) }
    LaunchedEffect(sense) { prefs.edit().putBoolean("sense", sense).apply() }
    var handSize by remember { mutableFloatStateOf(prefs.getFloat("handSize", 36f)) }
    var scribbleLevel by remember { mutableIntStateOf(prefs.getInt("scribbleLevel", 1)) }
    // shapes by resting the pen are on from 1.30; switching them off afterwards is remembered
    var shapeFix by remember {
        val kept = prefs.getInt("shapeFix", 0)
        val first = !prefs.getBoolean("shapeHold130", false)
        if (first) prefs.edit().putBoolean("shapeHold130", true).apply()
        mutableIntStateOf(if (first && kept == 0) 1 else kept)
    }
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
    val splitContext = LocalContext.current.applicationContext
    val split = remember(start.id) { SplitState(splitContext, start.id) }
    var picking2 by remember { mutableStateOf(false) }
    if (picking2) SplitPicker(library, start.id, { picking2 = false }) { split.show(it); picking2 = false }
    flipper[0] = { d -> view?.openAdjacent(d) == true }
    /** A new page goes right after this one (page 60 stays 60, the new one is 61) and opens at once. */
    fun addAndOpen(paper: Paper, tint: Int, like: PageInfo? = null) {
        notebook = library.addPage(notebook, index, paper, tint, like)
        // the view hears of the new page first, so it moves onto it instead of being built again
        view?.setPages(notebook.pages)
        go(index + 1)
    }

    var special by remember { mutableStateOf(Special.NONE) }
    var choosingApp by remember { mutableStateOf(false) }
    // a photo from the scanner or shared from CamScanner lands on the open page, marked for resizing
    val arrived = Pictures.pending
    val pictureContext = LocalContext.current.applicationContext
    LaunchedEffect(arrived, view) {
        val uri = arrived ?: return@LaunchedEffect
        val picture = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Pictures.read(pictureContext, uri) }
        if (picture == null) {
            android.widget.Toast.makeText(pictureContext, L("تعذر قراءة الصورة", "Could not read the picture"), android.widget.Toast.LENGTH_LONG).show()
            Pictures.pending = null
            return@LaunchedEffect
        }
        repeat(50) {
            val target = view
            if (target != null && target.insertPicture(picture)) {
                special = Special.LASSO; erasing = false
                Pictures.pending = null
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(100)
        }
    }
    /** Which button's strip is open, as "place:tool"; the bar and the circle each have their own. */
    var fly by remember { mutableStateOf<String?>(null) }
    var eraserMore by remember { mutableStateOf(false) }
    var allShapes by remember { mutableStateOf(false) }
    var shapeGroup by remember { mutableIntStateOf(0) }
    var tableOpen by remember { mutableStateOf(false) }
    var tableStyle by remember { mutableIntStateOf(prefs.getInt("tableStyle", 1)) }
    var styleColor by remember { mutableIntStateOf(prefs.getInt("styleColor", STYLE_COLORS[0])) }
    var styleWidth by remember { mutableFloatStateOf(prefs.getFloat("styleWidth", 4f)) }
    var styleOpen by remember { mutableStateOf(false) }
    LaunchedEffect(styleColor, styleWidth) { prefs.edit().putInt("styleColor", styleColor).putFloat("styleWidth", styleWidth).apply() }
    var typeAt by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var typed by remember { mutableIntStateOf(0) }
    var naming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var tipSlot by remember { mutableIntStateOf(0) }
    val keptKinds = penKinds.filter { "kind_" + it.first.name !in hidden }.ifEmpty { penKinds }
    var shape by remember { mutableStateOf(Shape.RECT) }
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
    // every pen also keeps its own thickness and (highlighter) density
    fun loadMap(key: String) = mutableStateMapOf<Tool, Float>().apply {
        runCatching {
            (prefs.getString(key, "") ?: "").split(',').filter { it.contains(':') }.forEach { e ->
                val (n, v) = e.split(':')
                put(Tool.valueOf(n), v.toFloat())
            }
        }
    }
    val toolWidths = remember { loadMap("toolWidths") }
    val toolDensity = remember { loadMap("toolDensity") }
    val toolStyles = remember { loadMap("toolStyles") }
    fun lineStyle() = toolStyles[tool]?.toInt() ?: 0
    var backgrounds by remember { mutableStateOf(false) }
    val download = rememberDownloader(library)
    // writing must be seen: black ink turns white on dark paper, and back
    val darkSheet = info.pdfPage < 0 && isDark(paperColorOf(info))
    LaunchedEffect(darkSheet) {
        val now = color.toArgb()
        if (darkSheet && isDark(now) && android.graphics.Color.alpha(now) == 255) color = Color.White
        else if (!darkSheet && now == android.graphics.Color.WHITE) color = Color(0xFF111111)
    }
    var navOn by remember { mutableStateOf(prefs.getBoolean("pageNav", true)) }
    var knobOn by remember { mutableStateOf(prefs.getBoolean("knob", true)) }
    // the bar as a straight strip along the whole edge, and the page keys inside it
    var barEdge by remember { mutableStateOf(prefs.getBoolean("barEdge", false)) }
    var navInBar by remember { mutableStateOf(prefs.getBoolean("navInBar", false)) }
    // which side the tools of a lying bar start from
    var toolsLtr by remember { mutableStateOf(prefs.getBoolean("toolsLtr", false)) }
    LaunchedEffect(barEdge, navInBar, toolsLtr) {
        prefs.edit().putBoolean("barEdge", barEdge).putBoolean("navInBar", navInBar).putBoolean("toolsLtr", toolsLtr).apply()
    }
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
    var tidying by remember { mutableStateOf(false) }
    // kept here, not in the window, which is gone by the time the place to save has been chosen
    val tidied = remember { arrayOf<List<Tidy.Block>>(emptyList()) }
    val exportTidy = rememberExporter("application/pdf") { Tidy.write(library, notebook, tidied[0], it) }
    var aiSettings by remember { mutableStateOf(false) }
    var wiping by remember { mutableStateOf(false) }
    // the colour each pen last wrote with, shown on its icon
    fun colorOf(t: Tool) = if (t == tool) color else toolColors[t] ?: color
    fun selectTool(t: Tool) {
        toolColors[tool] = color
        toolWidths[tool] = width
        toolDensity[tool] = density
        tool = t
        if (t != Tool.HIGHLIGHTER) penKind = t
        color = toolColors[t] ?: color
        width = (toolWidths[t] ?: if (t == Tool.HIGHLIGHTER) 4f else 2f).coerceIn(PEN_SIZES)
        density = toolDensity[t] ?: 0.35f
        erasing = false
        special = Special.NONE
    }
    // each gesture with the number of fingers chosen for it; one that is off is not in the map
    val gestures = remember {
        androidx.compose.runtime.mutableStateMapOf<Gesture, Int>().apply {
            Gesture.entries.forEach { g ->
                val chosen = prefs.getInt("gf_" + g.name, if (prefs.getBoolean("g_" + g.name, g.byDefault)) g.fingers else 0)
                if (chosen > 0) put(g, chosen)
            }
        }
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
    var pickTouched by remember { mutableStateOf(resumePrefs.getBoolean("pickTouched", true)) }
    var pickKind by remember { mutableStateOf(PickKind.ALL) }
    var a4 by remember { mutableStateOf(library.newPageAspect > 0f) }
    val zoomPct = remember { mutableIntStateOf(100) }
    val zoomStamp = remember { mutableIntStateOf(0) }
    /** Where the toolbar sits: 0 top, 1 bottom, 2 left, 3 right. */
    var barLength by remember { mutableFloatStateOf(resumePrefs.getFloat("barLength", 1f)) }
    var sizingBar by remember { mutableStateOf(false) }
    var barSide by remember { mutableIntStateOf(resumePrefs.getInt("barSide", 3)) }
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
    LaunchedEffect(tool, color, width, density, partial, eraseFilter, eraseArea, eraserSize, eraseReturns,
        penKind, finger, straight, lock, pointerOn, toolStyles.toMap(), toolColors.toMap(), toolWidths.toMap(), toolDensity.toMap()) {
        prefs.edit().putString("tool", tool.name).putInt("color", color.toArgb()).putFloat("width", width)
            .putFloat("density", density).putBoolean("partial", partial)
            .putString("eraseFilter", eraseFilter.name).putBoolean("eraseArea", eraseArea).putFloat("eraserSize", eraserSize)
            .putBoolean("eraseReturns", eraseReturns).putString("penKind", penKind.name)
            .putBoolean("straight", straight).putBoolean("finger", finger).putInt("lock", lock).putBoolean("pointer", pointerOn)
            .putString("toolWidths", toolWidths.entries.joinToString(",") { "${it.key.name}:${it.value}" })
            .putString("toolStyles", toolStyles.entries.joinToString(",") { "${it.key.name}:${it.value}" })
            .putString("toolDensity", toolDensity.entries.joinToString(",") { "${it.key.name}:${it.value}" })
            .putString("toolColors", toolColors.entries.joinToString(",") { "${it.key.name}:${it.value.toArgb()}" }).apply()
    }
    LaunchedEffect(bubbleOn, flipOn, flipLeft, flipRight, eraseMissReturns) {
        prefs.edit().putBoolean("bubble", bubbleOn).putBoolean("flip", flipOn).putBoolean("flipL", flipLeft).putBoolean("flipR", flipRight).putBoolean("eraseMiss", eraseMissReturns).apply()
    }
    Immersive(presenting)
    ExternalScreen(hold60) { view }
    LaunchedEffect(notebook.id, index) { RecordService.chapter(L("${notebook.title} - صفحة ${index + 1}", "${notebook.title} - page ${index + 1}")) }
    BackHandler(enabled = sheetOn && !presenting) { sheetOn = false; sheet = null }
    BackHandler(enabled = presenting) { presenting = false; special = Special.NONE; curtain = 0f; cameraOn = false }

    // the toolbar keeps clear of the camera; the page itself does not
    val cutoutSides = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    // the circle shows the bar's own buttons; they are written inside the page column below
    var dotItem: @Composable (String) -> Unit = {}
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
                // the bar is written once and floats on whichever side was chosen
                val speak = rememberSpeech { words ->
                    val pen = if (tool == Tool.HIGHLIGHTER) penKind else tool
                    view?.insertText(TextFonts.mark(pen, words), colorOf(pen).toArgb(), TextFonts.sizeFor(if (pen == tool) width else toolWidths[pen] ?: 2f))
                }
                @Composable
                fun item(id: String, place: String) {
                    val here = "$place:$id"
                    val off = if (place == "dot") circleHidden() else hidden
                    val standing = place == "dot" || barSide == 2 || barSide == 3
                    val upright = barSide == 2 || barSide == 3
                                when (id) {
                                    "PEN" -> if (id !in off) Box {
                                        val on = drawing && tool != Tool.HIGHLIGHTER
                                        ToolIcon(penIcon(penKind), L("القلم"), on, ink = colorOf(penKind),
                                            onLongClick = { askPlace = place; askHide = id to L("القلم") }) { pen(penKind) }
                                    }
                                    "HIGHLIGHTER" -> if (id !in off) Box {
                                        val on = drawing && tool == Tool.HIGHLIGHTER
                                        ToolIcon(Icons.highlighter, L("هايلايتر"), on, ink = colorOf(Tool.HIGHLIGHTER),
                                            onLongClick = { askPlace = place; askHide = id to L("هايلايتر") }) { pen(Tool.HIGHLIGHTER) }
                                    }
                                    "LASER" -> if (id !in off) Box {
                                                ToolIcon(Icons.laser, L("ليزر"), special == Special.LASER, onLongClick = { askPlace = place; askHide = "LASER" to L("ليزر") }) {
                                                    if (special == Special.LASER) laserOpts = true else { special = Special.LASER; erasing = false; laserOpts = false }
                                                }
                                                DropdownMenu(laserOpts && special == Special.LASER, { laserOpts = false }) { LaserSettings(laserTrail, { laserTrail = it }, laserColor, { laserColor = it }, laserSize, { laserSize = it }, laserSeconds, { laserSeconds = it }) }
                                            }
                                "ERASER" -> Box {
                                    if ("ERASER" !in off) ToolIcon(Icons.eraser, L("ممحاة"), erasing, onLongClick = { askPlace = place; askHide = "ERASER" to L("ممحاة") }) {
                                        if (erasing) fly = if (fly == here) null else here
                                        else { erasing = true; special = Special.NONE; fly = here }
                                    }
                                    if (fly == here && erasing) Flyout(standing) {
                                        FlyKey("eraser", if (partial) L("يمسح جزء") else L("يمسح الخط كله"), !eraseArea) {
                                            // a second press changes between rubbing a whole line and a part of it
                                            if (eraseArea) eraseArea = false else {
                                                partial = !partial
                                                android.widget.Toast.makeText(appContext, if (partial) L("يمسح جزء") else L("يمسح الخط كله"), android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                        FlyKey("eraseArea", L("امسح بالتحويط"), eraseArea) { eraseArea = true }
                                        FlyKey("scribble", L("المسح بالشخبطة"), scribble) {
                                            scribble = !scribble
                                            android.widget.Toast.makeText(appContext, if (scribble) L("المسح بالشخبطة شغال") else L("المسح بالشخبطة متوقف"), android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                        FlyKey("trash", L("امسح الصفحة")) { clearing = true }
                                        if (!eraseArea) FlySize(eraserSize, ERASER_SIZES, standing) { eraserSize = it }
                                        FlyKey("dots", L("خيارات الممحاة")) { eraserMore = true }
                                    }
                                }
                                "PICTURE" -> if (id !in off) Box {
                                    var open by remember { mutableStateOf(false) }
                                    ToolIcon(Icons.camera, L("تصوير", "Photo"), onLongClick = { askPlace = place; askHide = id to L("تصوير", "Photo") }) { open = true }
                                    PictureMenu(open) { open = false }
                                }
                                "WEB" -> if (id !in off) Box {
                                    var open by remember { mutableStateOf(false) }
                                    ToolIcon(Icons.web, L("موقع أو تطبيق", "Website or app"), onLongClick = { askPlace = place; askHide = id to L("موقع أو تطبيق", "Website or app") }) { open = true }
                                    DropdownMenu(open, { open = false }) {
                                        DropdownMenuItem({ Text(L("افتح موقع جوه قلم", "Open a website inside Qalam")) }, { open = false; WebWindows.add() })
                                        DropdownMenuItem({ Text(L("افتح تطبيق", "Open an app")) }, { open = false; choosingApp = true })
                                    }
                                }
                                "FLOAT" -> if (id !in off) ToolIcon(Icons.float, L("الدائرة برا التطبيق", "Circle outside the app"), onLongClick = { askPlace = place; askHide = id to L("الدائرة برا التطبيق", "Circle outside the app") }) {
                                    activity?.let { FloatService.open(it) }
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
                                }) { sizingBar = true }
                                "KEYBOARD" -> if (id !in off) Box {
                                    val on = special == Special.TYPE || special == Special.TO_TEXT
                                    fun box() { typeAt = null; typed = 0; special = Special.TYPE; erasing = false }
                                    ToolIcon(Icons.type, L("النص"), on, onLongClick = { askPlace = place; askHide = "KEYBOARD" to L("النص") }) {
                                        if (on) fly = if (fly == here) null else here else { box(); fly = here }
                                    }
                                    if (fly == here && on) Flyout(standing) {
                                        FlyKey("textbox", L("مربع نص"), special == Special.TYPE) { box() }
                                        FlyKey("toText", L("حوّل خط اليد لنص"), special == Special.TO_TEXT) {
                                            special = Special.TO_TEXT; erasing = false
                                            android.widget.Toast.makeText(appContext, L("حوّط على الكتابة بالقلم"), android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                        FlyKey("mic", L("اتكلم واكتب")) { special = Special.NONE; fly = null; speak() }
                                    }
                                }
                                "STYLE" -> if (id !in off) ToolIcon(Icons.style, L("تغيير شكل الكتابة"), special == Special.STYLE, ink = Color(styleColor),
                                    onLongClick = { askPlace = place; askHide = "STYLE" to L("زر A") }) {
                                    if (special == Special.STYLE) styleOpen = !styleOpen
                                    else { special = Special.STYLE; erasing = false; styleOpen = true }
                                }
                                "TIDY" -> if (id !in off) ToolIcon(Icons.tidy, L("PDF مرتّب"), onLongClick = { askPlace = place; askHide = "TIDY" to L("PDF مرتّب") }) { tidying = true }
                                "NAME" -> ToolIcon(Icons.folder, L("تسمية الملف"), onLongClick = { askPlace = place; askHide = "NAME" to L("اسم الملف") }) { newName = notebook.title; naming = true }
                                "FINGER" -> if (id !in off) ToolIcon(Icons.finger, L("الكتابة بالإصبع"), finger, onLongClick = { askPlace = place; askHide = "FINGER" to L("الكتابة بالإصبع") }) { finger = !finger }
                                "SNIP" -> if (id !in off) ToolIcon(Icons.snip, L("قص لصفحة جديدة"), special == Special.SNIP, onLongClick = { askPlace = place; askHide = "SNIP" to L("القص") }) { special = toggle(special, Special.SNIP); erasing = false }
                                "LASSO" -> if (id !in off) Box {
                                    ToolIcon(Icons.lasso, L("تحديد"), special == Special.LASSO, onLongClick = { askPlace = place; askHide = "LASSO" to L("التحديد") }) {
                                        if (special == Special.LASSO) lassoOpts = true else { special = Special.LASSO; erasing = false; lassoOpts = false }
                                    }
                                    DropdownMenu(lassoOpts && special == Special.LASSO, { lassoOpts = false }) {
                                        Column(Modifier.width(220.dp).padding(horizontal = 16.dp)) {
                                            Choice(L("تحديد حر"), !lassoBox) { lassoBox = false; resumePrefs.edit().putBoolean("lassoBox", false).apply() }
                                            Choice(L("تحديد مربع"), lassoBox) { lassoBox = true; resumePrefs.edit().putBoolean("lassoBox", true).apply() }
                                            Choice(L("شامل: أي حاجة يلمسها", "Take anything it touches"), pickTouched) { pickTouched = !pickTouched; resumePrefs.edit().putBoolean("pickTouched", pickTouched).apply() }
                                            Text(L("يحدد إيه", "What to take"), Modifier.padding(top = 6.dp))
                                            listOf(
                                                PickKind.ALL to L("كل حاجة", "Everything"), PickKind.PEN to L("القلم بس", "Pen only"),
                                                PickKind.HIGHLIGHT to L("الهايلايتر بس", "Highlighter only"), PickKind.PICTURE to L("الصور بس", "Pictures only"),
                                                PickKind.TEXT to L("النص بس", "Text only"),
                                            ).forEach { (kind, name) -> Choice(name, pickKind == kind) { pickKind = kind } }
                                        }
                                    }
                                }
                                "SHAPE" -> if (id !in off) Box {
                                    val on = special == Special.SHAPE
                                    ToolIcon(if (on && shape == Shape.AUTO) Icons.recognise else Icons.shapes, L("أشكال"), on, onLongClick = { askPlace = place; askHide = "SHAPE" to L("الأشكال") }) {
                                        if (on) fly = if (fly == here) null else here
                                        else { special = Special.SHAPE; erasing = false; fly = here }
                                        tableOpen = false
                                    }
                                    if (fly == here && on) Flyout(standing) {
                                        ShapeStrip(shapeGroup, shape, allShapes, { shape = it }, { group ->
                                            tableOpen = group == GROUP_TABLE && !(shapeGroup == GROUP_TABLE && tableOpen)
                                            shapeGroup = group
                                            shape = firstShape(group)
                                            if (group == GROUP_AUTO) android.widget.Toast.makeText(appContext, L("يرجى البدء بالرسم على اللوحة"), android.widget.Toast.LENGTH_SHORT).show()
                                        }) { allShapes = !allShapes }
                                    }
                                }
                                "COLORS" -> if (place == "dot") Box {
                                    var open by remember { mutableStateOf(false) }
                                    Swatch(L("الألوان"), color, true, { askPlace = place; askHide = "COLORS" to L("الألوان") }) { open = true }
                                    DropdownMenu(open, { open = false }) {
                                        Column(Modifier.padding(horizontal = 8.dp)) {
                                            myColors.listFor(tool).withIndex().toList().chunked(5).forEach { row ->
                                                Row {
                                                    row.forEach { (i, value) ->
                                                        Swatch(L("لون ${i + 1}", "Colour ${i + 1}"), Color(value), color.toArgb() == value, { open = false; deletingColor = value }) { color = Color(value); open = false }
                                                    }
                                                }
                                            }
                                            TextButton({ open = false; picking = true }) { Text(L("ألوان أكثر")) }
                                        }
                                    }
                                } else {
                                    // in the bar every colour is in view: press to use, hold to delete, "+" to add
                                    val shades: @Composable () -> Unit = {
                                        myColors.listFor(tool).forEachIndexed { i, value ->
                                            key(value) {
                                                Swatch(L("لون ${i + 1}", "Colour ${i + 1}"), Color(value), color.toArgb() == value, { deletingColor = value }) { color = Color(value); erasing = false }
                                            }
                                        }
                                        ToolIcon(Icons.plus, L("أضف لون")) { picking = true }
                                    }
                                    if (upright) Column(horizontalAlignment = Alignment.CenterHorizontally) { shades() }
                                    else Row(verticalAlignment = Alignment.CenterVertically) { shades() }
                                }
                                "LOCK" -> ToolIcon(listOf(Icons.lockOpen, Icons.lockPan, Icons.lockFull)[lock], L("قفل الزوم"), onLongClick = { askPlace = place; askHide = "LOCK" to L("قفل الزوم") }) {
                                    lock = (lock + 1) % 3
                                    android.widget.Toast.makeText(appContext, listOf(L("زوم حر"), L("تحريك فقط"), L("الصفحة مثبتة"))[lock], android.widget.Toast.LENGTH_SHORT).show()
                                }
                                "UNDO" -> if (id !in off) ToolIcon(Icons.undo, L("تراجع"), enabled = canUndo, onLongClick = { askPlace = place; askHide = id to L("التراجع") }) { view?.undo() }
                                "REDO" -> if (id !in off) ToolIcon(Icons.redo, L("إعادة"), enabled = canRedo, onLongClick = { askPlace = place; askHide = id to L("الإعادة") }) { view?.redo() }
                                "ROTATE" -> ToolIcon(Icons.rotate, L("تدوير الشاشة"), onLongClick = { askPlace = place; askHide = "ROTATE" to L("تدوير الشاشة") }) {
                                    activity?.let { Turn.flip(it) }
                                }
                                "AI" -> ToolIcon(Icons.ai, L("الذكاء الاصطناعي"), onLongClick = { askPlace = place; askHide = "AI" to L("الذكاء الاصطناعي") }) { showAi = true }
                                "BG" -> if (id !in off) ToolIcon(Icons.backdrop, L("خلفية الصفحة"), onLongClick = { askPlace = place; askHide = "BG" to L("خلفية الصفحة") }) { backgrounds = true }
                                "SHEET" -> if (id !in off) ToolIcon(Icons.sheet, L("ستارة الكتابة"), sheetOn, onLongClick = { askPlace = place; askHide = "SHEET" to L("ستارة الكتابة") }) { sheetOn = !sheetOn }
                                "SETTINGS" -> ToolIcon(Icons.settings, L("الإعدادات"), onLongClick = { askPlace = place; askHide = "SETTINGS" to L("الإعدادات") }) { showSettings = true }
                                "MORE" -> Box {
                                    ToolIcon(Icons.box, L("المزيد")) { menu = true }
                                    DropdownMenu(menu, { menu = false }) {
                                        fun pick(action: () -> Unit): () -> Unit = { menu = false; action() }
                                        DropdownMenuItem({ Text(L("تسمية الملف")) }, pick { newName = notebook.title; naming = true })
                                        DropdownMenuItem({ Text(L("حفظ PDF مرتّب")) }, pick { tidying = true })
                                        DropdownMenuItem({ Text(L("ملء العرض")) }, pick { view?.resetZoom() })
                                        DropdownMenuItem({ Text(L("إرجاع كل الأدوات")) }, pick { hidden.clear(); dotHidden.clear() }, enabled = hidden.isNotEmpty() || dotHidden.isNotEmpty())
                                        DropdownMenuItem(
                                            { Text(L("حساسية الشخبطة: ") + listOf(L("قليلة"), L("متوسطة"), L("عالية"))[scribbleLevel]) },
                                            { scribbleLevel = (scribbleLevel + 1) % 3 },
                                            enabled = scribble,
                                        )
                                        DropdownMenuItem(
                                            { Text(L("حساسية اليد: ") + when (handSize) { 26f -> L("عالية جداً"); 36f -> L("عالية"); 48f -> L("متوسطة"); else -> L("قليلة") }) },
                                            { handSize = when (handSize) { 26f -> 65f; 36f -> 26f; 48f -> 36f; else -> 48f } },
                                            enabled = hand,
                                        )
                                        DropdownMenuItem({ Text(L("حذف الصفحة")) }, pick { confirm = true }, enabled = notebook.pages.size > 1)
                                    }
                                }
                                }
                            }
                dotItem = { item(it, "dot") }
                val toolBar: @Composable (Boolean) -> Unit = { upright ->
                  CompositionLocalProvider(LocalContentColor provides BarContent) {
                    val edged = barEdge && barSide < 4
                    // along the whole edge: square corners, no gap, and the colour runs behind the camera too
                    val holder = if (!edged) Modifier.padding(8.dp).panel(RoundedCornerShape(16.dp), BarColor, 4).padding(horizontal = 3.dp, vertical = 3.dp)
                    else (if (upright) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
                        .panel(androidx.compose.ui.graphics.RectangleShape, BarColor, 4)
                        .windowInsetsPadding(cutoutSides).padding(3.dp)
                    Box(holder, Alignment.Center) {
                            // one row that is pulled as a whole: the main tools first, then undo and the rest
                            val first = barOrder.filter { it in main && it !in hidden }
                            val order = first + barOrder.filter { it in history && it !in hidden } +
                                barOrder.filter { it !in main && it !in history && (it !in hidden || it == "MORE") }
                            // only the order is turned round: each tool keeps its own layout, so its menus read as before
                            val usual = LocalLayoutDirection.current
                            val along = if (upright) usual else if (toolsLtr) LayoutDirection.Ltr else LayoutDirection.Rtl
                            val shownItems: @Composable () -> Unit = {
                                // a faint line sets the selection and finger tools apart from the rest
                                val split = order.firstOrNull { it != "LASSO" && it != "FINGER" }
                                order.forEach { id ->
                                    key(id) {
                                        if (id == "SHEET" || (id == split && id != order.first())) Rule(upright)
                                        CompositionLocalProvider(LocalLayoutDirection provides usual) { item(id, "bar") }
                                    }
                                }
                                if (navOn && navInBar) {
                                    Rule(upright)
                                    // previous on the left and next on the right, as on the page bar itself
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        val keys: @Composable () -> Unit = {
                                            ToolIcon(Icons.previous, L("السابقة"), enabled = index > 0) { go(index - 1) }
                                            Box(
                                                Modifier.padding(1.dp).height(33.dp).widthIn(min = 33.dp)
                                                    .clip(RoundedCornerShape(9.dp)).clickable { showPages = true },
                                                Alignment.Center,
                                            ) { Text("${index + 1}/${notebook.pages.size}", color = BarContent, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                                            ToolIcon(Icons.next, L("التالية"), enabled = index < notebook.pages.lastIndex) { go(index + 1) }
                                            ToolIcon(Icons.plus, L("صفحة جديدة")) {
                                                addAndOpen(if (info.pdfPage < 0) info.paper else Paper.WHITE, if (info.pdfPage < 0) info.tint else library.newTint, info.takeIf { it.pdfPage < 0 })
                                            }
                                        }
                                        if (upright) Column(horizontalAlignment = Alignment.CenterHorizontally) { keys() }
                                        else Row(verticalAlignment = Alignment.CenterVertically) { keys() }
                                    }
                                }
                            }
                            // from the main tools alone up to as many buttons as the screen holds
                            val setup = androidx.compose.ui.platform.LocalConfiguration.current
                            val shortest = first.size.coerceAtLeast(2) * 35f
                            val wide = if ("COLORS" in order) myColors.listFor(tool).size * 30f else 0f
                            val longest = minOf((order.size + 1) * 38f + wide, (if (upright) setup.screenHeightDp else setup.screenWidthDp).toFloat()).coerceAtLeast(shortest)
                            val room = if (edged) (if (upright) setup.screenHeightDp else setup.screenWidthDp).dp + 100.dp
                            else (shortest + (longest - shortest) * barLength).dp
                            // the way out stays put at the end of the bar; only the tools before it scroll
                            CompositionLocalProvider(LocalLayoutDirection provides along) {
                                if (upright) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Column(Modifier.weight(1f, fill = false).width(36.dp).heightIn(max = room).verticalScroll(barScrollState), horizontalAlignment = Alignment.CenterHorizontally) { shownItems() }
                                    Rule(true)
                                    ToolIcon(Icons.back, L("دفاتري"), onClick = leave)
                                }
                                else Row(verticalAlignment = Alignment.CenterVertically) {
                                    Row(Modifier.weight(1f, fill = false).widthIn(max = room).horizontalScroll(barScrollState), verticalAlignment = Alignment.CenterVertically) { shownItems() }
                                    Rule(false)
                                    ToolIcon(Icons.back, L("دفاتري"), onClick = leave)
                                }
                            }
                    }
                  }
                }
            if (!presenting) {
                askHide?.let { (id, label) ->
                    AlertDialog(
                        onDismissRequest = { askHide = null },
                        title = { Text(L("حذف «${L(label)}» ", "Remove «${L(label)}» ") + (if (linked) L("من الشريط والدائرة؟") else if (askPlace == "dot") L("من الدائرة؟") else L("من الشريط؟"))) },
                        text = { Text(if (id == "NAV") L("ترجع من الإعدادات.") else L("ترجع من «المزيد» ← «إرجاع كل الأدوات».")) },
                        confirmButton = { TextButton({ if (id == "NAV") navOn = false else (if (askPlace == "dot") circleHidden() else hidden).add(id); askHide = null }) { Text(L("حذف")) } },
                        dismissButton = { TextButton({ askHide = null }) { Text(L("إلغاء")) } },
                    )
                }
                if (sizingBar) AlertDialog(
                    onDismissRequest = { sizingBar = false },
                    title = { Text(L("طول الشريط")) },
                    text = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(L("الأيقونات بحجمها، والشريط يقصر ويطول والباقي يتسحب"))
                            Slider(barLength, { barLength = it },
                                onValueChangeFinished = { resumePrefs.edit().putFloat("barLength", barLength).apply() })
                        }
                    },
                    confirmButton = { TextButton({ sizingBar = false }) { Text(L("تم")) } },
                    dismissButton = { TextButton({ barLength = 1f; resumePrefs.edit().putFloat("barLength", 1f).apply() }) { Text(L("أطول شيء")) } },
                )
                deletingColor?.let { gone ->
                    Confirm(L("حذف هذا اللون؟"), { deletingColor = null }) { myColors.remove(tool, gone) }
                }
                if (naming) AlertDialog(
                    onDismissRequest = { naming = false },
                    title = { Text(L("تسمية الملف")) },
                    text = { OutlinedTextField(newName, { newName = it }, label = { Text(L("الاسم الجديد")) }, singleLine = true) },
                    confirmButton = { TextButton({ notebook = library.rename(notebook, newName); naming = false }) { Text(L("حفظ")) } },
                    dismissButton = { TextButton({ naming = false }) { Text(L("إلغاء")) } },
                )
                if (showIndex) IndexDialog(notebook, index, { go(it) }, { i, t -> notebook = library.setTitle(notebook, i, t) }) { showIndex = false }
                if (showCopy) CopyDialog(library, notebook, index) { showCopy = false }
                if (showRange) RangeDialog(notebook.pages.size, { showRange = false }) { f, t ->
                    rangeNb = notebook.copy(pages = notebook.pages.subList(f - 1, t))
                    exportRange("${notebook.title}-$f-$t.pdf")
                }
                if (showSettings) SettingsDialog({ showSettings = false }) { tab ->
                    fun close(action: () -> Unit): () -> Unit = { showSettings = false; action() }
                    when (tab) {
                    0 -> {
                    SwitchRow(L("الشاشة متتقفلش"), Ui.awake) { Ui.awake = it; prefs.edit().putBoolean("awake", it).apply() }
                    SwitchRow(L("60 هرتز أثناء مشاركة الشاشة"), hold60) {
                        hold60 = it
                        prefs.edit().putBoolean("hold60", it).apply()
                    }
                    ActionRow(L("تدوير تلقائي"), close { activity?.let { Turn.free(it) } })
                    SwitchRow(L("الوضع الليلي"), Ui.night) { Ui.night = it; prefs.edit().putBoolean("night", it).apply() }
                    SwitchRow(L("دائرة الأقلام والألوان"), bubbleOn) { bubbleOn = it }
                    val circleContext = LocalContext.current
                    CircleLook.load(circleContext)
                    SwitchRow(L("التصميم القديم للدائرة"), CircleLook.classic) { CircleLook.choose(circleContext, it) }
                    SwitchRow(L("دائرتان (أقلام وألوان)"), twoBubbles) {
                        twoBubbles = it
                        bubbleSlot = 0
                        prefs.edit().putBoolean("twoBubbles", it).apply()
                    }
                    SwitchRow(L("الأقلام بأيقونة واحدة في الدائرة"), bubbleOnePen) {
                        bubbleOnePen = it
                        resumePrefs.edit().putBoolean("bubbleOnePen", it).apply()
                    }
                    SwitchRow(L("شريط بطول الطرف بدون حواف دائرية"), barEdge) { barEdge = it }
                    SwitchRow(L("أدوات الشريط من الشمال لليمين"), toolsLtr) { toolsLtr = it }
                    SwitchRow(L("شريط الصفحات"), navOn) { navOn = it }
                    if (navOn) SwitchRow(L("أزرار الصفحات داخل الشريط الأساسي"), navInBar) { navInBar = it }
                    SwitchRow(L("مقبض السكرول"), knobOn) { knobOn = it }
                    SwitchRow(L("أشرطة التحريك الجانبية"), flipOn) { flipOn = it }
                    if (flipOn) {
                        SwitchRow(L("الشريط الأيسر"), flipLeft) { flipLeft = it }
                        SwitchRow(L("الشريط الأيمن"), flipRight) { flipRight = it }
                    }
                    SwitchRow(L("مؤشر القراءة"), pointerOn) { pointerOn = it }
                    ActionRow(L("إخفاء كل الأدوات (اسحب من أعلى للرجوع)"), close { quiet = true })
                    ActionRow(L("علامة «مهم»"), close { markMode = true })
                    ActionRow(L("ملاحظتين جنب بعض", "Two notes side by side"), close { picking2 = true })
                    ActionRow(L("ترتيب أدوات الشريط"), close { arranging = true })
                    ScreenRateSection()
                    }
                    1 -> {
                    SwitchRow(L("الكتابة بالإصبع"), finger) { finger = it }
                    ActionRow(L("القلم ذو السنّين"), close { tipsOpen = true })
                    Text(L("المسح بالشخبطة"), Modifier.padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                        Choice(L("إيقاف"), !scribble) { scribble = false }
                        listOf(L("قليلة"), L("متوسطة"), L("عالية")).forEachIndexed { i, name ->
                            Choice(name, scribble && scribbleLevel == i) { scribble = true; scribbleLevel = i }
                        }
                    }
                    Text(L("تصحيح الأشكال"), Modifier.padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                        listOf(L("إيقاف"), L("بالتثبيت"), L("تلقائي")).forEachIndexed { i, name ->
                            Choice(name, shapeFix == i) { shapeFix = i }
                        }
                    }
                    ActionRow(L("الإيماءات"), close { gesturesOpen = true })
                    SwitchRow(L("المسح بظهر اليد"), hand) { hand = it }
                    SwitchRow(L("مستشعر الصباعين"), sense) { sense = it }
                    SwitchRow(L("انزلاق بعد الزوم"), glide) { glide = it }
                    SwitchRow(L("مسح الفاضي يرجّع القلم"), eraseMissReturns) { eraseMissReturns = it }
                    }
                    2 -> {
                    ActionRow(L("تسمية الملف (${notebook.title})", "Rename file (${notebook.title})"), close { newName = notebook.title; naming = true })
                    SwitchRow(L("صفحات PDF الجديدة لانهائية"), pdfInf) { on ->
                        pdfInf = on
                        library.newPdfPageAspect = if (on) 0f else 1.4142f
                        prefs.edit().putBoolean("pdfInf", on).apply()
                    }
                    SwitchRow(L("صفحات الدفاتر الجديدة A4"), a4) { on ->
                        a4 = on
                        library.newPageAspect = if (on) 1.4142f else 0f
                        prefs.edit().putBoolean("a4", on).apply()
                    }
                    if (info.pdfPage < 0) {
                        SectionTitle(L("ورق هذه الصفحة"))
                        PaperPicker(info.paper, Sheets.of(info)) { p, c -> notebook = library.setLook(notebook, index, false) { Sheets.dress(it, p, c) } }
                        ActionRow(L("تطبيق هذا الورق على كل الصفحات"), close {
                            notebook = library.setLook(notebook, index, true) { it.copy(paper = info.paper, tint = info.tint, fill = info.fill, fillType = info.fillType, bg = info.bg, grid = info.grid) }
                        })
                    }
                    ActionRow(L("الفهرس"), close { showIndex = true })
                    ActionRow(L("ترتيب الصفحات"), close { showPages = true })
                    ActionRow(L("نسخ هذه الصفحة إلى دفتر آخر"), close { showCopy = true })
                    if (info.pdfPage < 0 && info.aspect > 0f) ActionRow(L("اجعل الصفحة لانهائية"), close {
                        notebook = library.setAspect(notebook, index, 0f)
                    })
                    SectionTitle(L("التصدير"))
                    ActionRow(L("تنزيل بصيغ أخرى"), close { download(notebook) })
                    ActionRow(L("PDF للدفتر كله"), close { exportPdf("${notebook.title}.pdf") })
                    ActionRow(L("PDF من صفحة لصفحة"), close { showRange = true })
                    ActionRow(L("الصفحة صورة"), close { exportPng("${notebook.title}-${index + 1}.png") })
                    ActionRow(L("الصفحة فيديو (بدون صوت)"), close {
                        android.widget.Toast.makeText(appContext, L("اختر مكان الحفظ. التجهيز بياخد دقيقة تقريباً"), android.widget.Toast.LENGTH_LONG).show()
                        exportVideo("${notebook.title}-${index + 1}.mp4")
                    })
                    }
                    else -> {
                    SwitchRow(L("الحذف والإضافة على الشريط والدائرة معاً"), linked) { link(it) }
                    SectionTitle(L("أدوات الشريط (اضغط للإخفاء)"))
                    ToolChips(listOf(
                        "PEN" to L("القلم"), "STYLE" to L("زر A"), "LASER" to L("ليزر"),
                        "HIGHLIGHTER" to L("هايلايتر"), "ERASER" to L("ممحاة"), "FINGER" to L("الكتابة بالإصبع"), "SNIP" to L("قص لصفحة جديدة"), "TIDY" to L("PDF مرتّب"), "KEYBOARD" to L("الكتابة بالكيبورد"), "NAME" to L("اسم الملف على الشريط"),
                        "LASSO" to L("تحديد"), "SHAPE" to L("أشكال"), "UNDO" to L("تراجع"), "REDO" to L("إعادة"),
                        "BG" to L("خلفية الصفحة"), "PICTURE" to L("تصوير", "Photo"), "WEB" to L("موقع أو تطبيق", "Website or app"), "FLOAT" to L("الدائرة برا التطبيق", "Circle outside"), "SHEET" to L("ستارة الكتابة"), "MOVE" to L("تحريك الشريط"), "COLORS" to L("الألوان"),
                        "LOCK" to L("قفل الزوم"), "ROTATE" to L("تدوير الشاشة"), "AI" to L("الذكاء الاصطناعي"), "SETTINGS" to L("زر الإعدادات"),), { it !in hidden }) { id -> if (id in hidden) hidden.remove(id) else hidden.add(id) }
                    if (!linked) {
                        SectionTitle(L("أدوات الدائرة (اضغط للإخفاء)"))
                        ToolChips(listOf(
                            "FINGER" to L("الكتابة بالإصبع"), "ERASER" to L("ممحاة"), "SHAPE" to L("أشكال"), "KEYBOARD" to L("الكتابة بالكيبورد"),
                            "STYLE" to L("زر A"), "HIGHLIGHTER" to L("هايلايتر"),
                        ), { it !in dotHidden }) { id -> if (id in dotHidden) dotHidden.remove(id) else dotHidden.add(id) }
                    }
                    SectionTitle(L("الذكاء الاصطناعي"))
                    ActionRow(L("إعدادات الذكاء الاصطناعي"), close { aiSettings = true })
                    SectionTitle(L("التحديثات"))
                    ActionRow(L("البحث عن تحديثات (نسختك ${versionName(appContext)})", "Check for updates (your version ${versionName(appContext)})"), close { checkForUpdate(appContext) })
                    }
                    }
                }
                if (clearing) Confirm(L("مسح كل الكتابة في هذه الصفحة؟ (التراجع يرجّعها)"), { clearing = false }) { view?.clearPage() }
                if (arranging) ArrangeDialog(barOrder) { arranging = false }
                if (tipsOpen) TipsDialog(tips) { tipsOpen = false }
                if (gesturesOpen) GesturesDialog(gestures, { g, count ->
                    val next = Gesture.choose(gestures.toMap(), g, count)
                    gestures.clear()
                    gestures.putAll(next)
                    val edit = prefs.edit()
                    Gesture.entries.forEach { edit.putInt("gf_" + it.name, next[it] ?: 0) }
                    edit.apply()
                }) { gesturesOpen = false }
                if (aiSettings) AiSettingsDialog(prefs) { aiSettings = false }
                if (tidying) TidyDialog(library, notebook, prefs, { tidying = false }) { blocks ->
                    tidied[0] = blocks
                    tidying = false
                    exportTidy(L("${notebook.title}-مرتب.pdf", "${notebook.title}-tidy.pdf"))
                }
                if (showAi) AiDialog(
                    prefs, canAll = notebook.pages.size > 1,
                    gather = { all ->
                        val pages = if (all) notebook.pages.take(8) else listOf(info)
                        "" to pages.mapNotNull { p -> onWriter { thumbnail(library, notebook.id, p, if (all) 900 else 1200) }.getOrNull() }
                    },
                    insert = { text -> view?.insertText(Ai.wrap(text, 38), color.toArgb(), 30f) },
                    close = { showAi = false },
                    extra = {
                        AiCommandBox(prefs, "night: true للوضع الليلي أو false للنهاري.") { o ->
                            if (o.has("night")) { Ui.night = o.getBoolean("night"); prefs.edit().putBoolean("night", Ui.night).apply() }
                        }
                    },
                )
                if (clearingAll) Confirm(L("مسح كل الكتابة في كل صفحات «${notebook.title}»؟ (التراجع في كل صفحة يرجّعها)", "Clear all writing on all pages of «${notebook.title}»? (Undo on each page brings it back)"), { clearingAll = false }) {
                    wiping = true
                    val target = notebook
                    // on the writing thread, so it runs after every stroke already waiting to be saved
                    io.execute {
                        val result = runCatching { clearWriting(library, target) }
                        appContext.mainExecutor.execute {
                            view?.reload()
                            wiping = false
                            android.widget.Toast.makeText(
                                appContext, if (result.isSuccess) L("تم مسح كتابة الملف") else L("تعذر مسح بعض الصفحات"),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
                if (wiping) AlertDialog(onDismissRequest = {}, confirmButton = {}, text = { CircularProgressIndicator() })
                if (confirm) Confirm(L("حذف هذه الصفحة؟ هتلاقيها في المحذوفات 30 يوم.", "Delete this page? It stays in the bin for 30 days."), { confirm = false }) {
                    val gone = index
                    go(if (gone == notebook.pages.lastIndex) gone - 1 else gone)
                    // if the copy cannot be made, the page stays
                    val kept = runCatching { library.trashPage(notebook, gone, notebook.title + L(" - صفحة ", " - page ") + (gone + 1)) }.isSuccess
                    if (kept) notebook = library.deletePage(notebook, gone)
                    index = index.coerceAtMost(notebook.pages.lastIndex)
                }
            }
            val showBar = !presenting && !quiet && !full
            // the page ends where the toolbar begins: the file, the writing sheet and the selection never go under it
            var pageAt by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
            var barRect by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
            val pagePad = with(androidx.compose.ui.platform.LocalDensity.current) {
                val depth = if (!showBar || barSide >= 4 || barRect.isEmpty || pageAt.isEmpty) 0f else when (barSide) {
                    0 -> barRect.bottom - pageAt.top
                    1 -> pageAt.bottom - barRect.top
                    2 -> barRect.right - pageAt.left
                    else -> pageAt.right - barRect.left
                }.coerceAtLeast(0f)
                val d = depth.toDp()
                Modifier.absolutePadding(
                    left = if (barSide == 2) d else 0.dp, top = if (barSide == 0) d else 0.dp,
                    right = if (barSide == 3) d else 0.dp, bottom = if (barSide == 1) d else 0.dp,
                )
            }
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                        Box(
                Modifier.fillMaxHeight().weight(1f).then(
                    if (presenting || Ui.classic) Modifier
                    else Modifier.windowInsetsPadding(cutoutSides).padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        .shadow(12.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)),
                ).onGloballyPositioned { pageAt = it.boundsInRoot() },
            ) {
                // what the pens do, the same on the page and on the writing sheet
                fun setUp(it: InkView) {
                it.tool = tool
                // the highlighter's density is stored in each stroke's alpha
                it.color = if (tool == Tool.HIGHLIGHTER && special == Special.NONE) {
                    color.copy(alpha = density).toArgb()
                } else if (tool == Tool.TEACHER && special == Special.NONE) {
                    color.copy(alpha = NibPrefs.opacity).toArgb()
                } else color.toArgb()
                it.penWidth = width
                it.lineStyle = lineStyle()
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
                it.pickTouched = pickTouched
                it.pickKind = pickKind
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
                }
                it.styleColor = styleColor
                it.styleWidth = styleWidth
                it.glide = glide
                it.sense = sense
                it.gestures = gestures.toMap()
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
                modifier = Modifier.fillMaxSize().then(pagePad).then(split.roomForMain()).clipToBounds(),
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
                                    if (result.isSuccess) L("تم النسخ في صفحة جديدة") else L("تعذر النسخ"),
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
                    // dragging the chosen writing over to the other note drops it there
                    it.canDragOut = split.open
                    it.onSelectionDone = { special = Special.NONE; erasing = false }
                    it.onDropOut = { x, y ->
                        val from = view
                        val to = split.view
                        from != null && to != null && to.contains(x, y) && send(from, to, false, false, x to y)
                    }
                    // a tap on an empty place closes whatever is open beside the bar
                    it.onTapAway = if (sheetOn && !presenting) ({ sheetOn = false; sheet = null })
                    else if (fly != null || styleOpen) ({ fly = null; styleOpen = false; tableOpen = false }) else null
                },
            )
            }
            if (sheetOn && !presenting) Box(Modifier.fillMaxSize().then(pagePad)) {
                WritingSheet(
                    library, notebook.id, sheetHeight, { sheetHeight = it },
                    { resumePrefs.edit().putFloat("sheetHeight", sheetHeight).apply() },
                    made = { sheet = it }, setUp = { setUp(it) }, close = { sheetOn = false; sheet = null },
                    undo = { sheet?.undo() }, redo = { sheet?.redo() }, clear = { sheet?.clearPage() },
                )
            }
            // the strips run along the whole edge of the page area, under the circle and clear of the toolbar
            if ((flipOn || full) && !quiet) Box(Modifier.fillMaxSize().then(pagePad)) {
                // right to left in the layout means start is the right side, so the sides are given by screen position
                PanStrips({ dy -> view?.panBy(0f, dy) }, { vy -> view?.fling(0f, vy * 1.6f) }, { view?.stopFling() },
                    // a side taken by the straight bar has no strip under it
                    left = (!flipOn || flipLeft) && !(barEdge && barSide == 2 && !full), right = (!flipOn || flipRight) && !(barEdge && barSide == 3 && !full))
            }
            if (split.open && !presenting) Box(Modifier.fillMaxSize().then(pagePad)) {
                SplitPane(library, split, setUp = { setUp(it) }, main = { view }, change = { picking2 = true })
            }
            if (options && !erasing && special == Special.NONE && tool != Tool.HIGHLIGHTER && !presenting && !quiet) {
                Box(Modifier.fillMaxSize().onTouchOutside { options = false })
                val panelAt = when (barSide) {
                    1 -> Alignment.BottomCenter
                    2 -> AbsoluteAlignment.CenterLeft
                    3 -> AbsoluteAlignment.CenterRight
                    else -> Alignment.TopCenter
                }
                BesideBar(barSide, cutoutSides) {
                Smaller(0.74f) {
                PenPanel(
                    Modifier.align(panelAt),
                    keptKinds, keptKinds.size < penKinds.size,
                    tool, color, width, lineStyle(), myColors.listFor(tool),
                    select = { selectTool(it) },
                    remove = { gone ->
                        if ("kind_" + gone.name !in hidden) hidden.add("kind_" + gone.name)
                        if (tool == gone) selectTool(keptKinds.first { it.first != gone }.first)
                    },
                    restore = { hidden.removeAll { it.startsWith("kind_") } },
                    setColor = { color = it }, setWidth = { width = it }, setStyle = { toolStyles[tool] = it.toFloat() },
                    addColor = { myColors.add(tool, it) }, forgetColor = { deletingColor = it }, moreColors = { picking = true; options = false }, close = { options = false },
                )
                }
                }
            }
            if (options && !erasing && special == Special.NONE && tool == Tool.HIGHLIGHTER && !presenting && !quiet) {
                Box(Modifier.fillMaxSize().onTouchOutside { options = false })
                val panelAt = when (barSide) {
                    1 -> Alignment.BottomCenter
                    2 -> AbsoluteAlignment.CenterLeft
                    3 -> AbsoluteAlignment.CenterRight
                    else -> Alignment.TopCenter
                }
                BesideBar(barSide, cutoutSides) {
                Smaller(0.74f) {
                    HighlighterPanel(
                        Modifier.align(panelAt),
                        color, width, density, straight, levelHighlight, myColors.listFor(tool),
                        setColor = { color = it }, setWidth = { width = it }, setDensity = { density = it },
                        setStraight = { straight = it },
                        setLevel = { levelHighlight = it; resumePrefs.edit().putBoolean("levelHighlight", it).apply() },
                        addColor = { myColors.add(tool, it) }, forgetColor = { deletingColor = it }, moreColors = { picking = true; options = false }, close = { options = false },
                    )
                }
                }
            }
            if (styleOpen && special == Special.STYLE && !presenting && !quiet) StylePanel(
                Modifier.align(when (barSide) {
                    1 -> Alignment.BottomCenter
                    2 -> AbsoluteAlignment.CenterLeft
                    3 -> AbsoluteAlignment.CenterRight
                    else -> Alignment.TopCenter
                }),
                myColors, styleColor, styleWidth, { styleColor = it }, { styleWidth = it }, { styleOpen = false },
            )
            if (tableOpen && fly != null && special == Special.SHAPE && shapeGroup == GROUP_TABLE && !presenting && !quiet) TablePicker(
                // beside the strip, on the side the bar stands
                Modifier.align(if (barSide == 2) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight),
                tableStyle, { tableStyle = it; prefs.edit().putInt("tableStyle", it).apply() },
            ) { columns, rows -> view?.insertTable(columns, rows, tableStyle) }
            if (knobOn && !presenting && !quiet && !sheetOn && !split.open) ScrollKnob(
                scrollAt, scrolled, left = barSide == 3,
                start = { view?.scrubStart() }, to = { view?.scrubTo(it) }, end = { view?.scrubEnd() },
                label = {
                    val page = view?.pageInView() ?: (index + 1)
                    L("صفحة $page من ${notebook.pages.size}", "Page $page of ${notebook.pages.size}")
                },
            )
            if (navOn && !(navInBar && barSide <= 4) && !presenting && !quiet && !full && !sheetOn && !showPages) PageNav(
                index, notebook.pages.size,
                add = { addAndOpen(if (info.pdfPage < 0) info.paper else Paper.WHITE, if (info.pdfPage < 0) info.tint else library.newTint, info.takeIf { it.pdfPage < 0 }) },
                previous = { go(index - 1) }, next = { go(index + 1) },
                pages = { showPages = true }, hide = { askHide = "NAV" to L("شريط الصفحات") },
            )
            if (barSide < 4 && showBar) Box(
                // a strip along the whole edge keeps clear of the camera by itself, inside its own colour
                Modifier.fillMaxSize().then(if (barEdge) Modifier else Modifier.windowInsetsPadding(cutoutSides)),
                when (barSide) {
                    1 -> Alignment.BottomCenter
                    2 -> AbsoluteAlignment.CenterLeft
                    3 -> AbsoluteAlignment.CenterRight
                    else -> Alignment.TopCenter
                },
            ) { Box(Modifier.onGloballyPositioned { barRect = it.boundsInRoot() }) { toolBar(barSide >= 2) } }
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
            if (!quiet) Column(Modifier.align(Alignment.TopCenter).then(pagePad).padding(top = 6.dp)) {
                // while presenting there is no toolbar, so the laser settings open here on a second tap
                if (presenting && laserOpts && special == Special.LASER) Dock {
                    LaserSettings(laserTrail, { laserTrail = it }, laserColor, { laserColor = it }, laserSize, { laserSize = it }, laserSeconds, { laserSeconds = it })
                    TextButton(onClick = { laserOpts = false }) { Text(L("تم")) }
                }
                if (!presenting) {
                if (hasSelection || hasRegion || special == Special.LASSO) Dock {
                    @Composable
                    fun act(name: String, run: (InkView) -> Unit) = TextButton(onClick = { view?.let(run) }) { Text(name) }
                    if (hasSelection) {
                        act(L("قص", "Cut")) { it.copySelection(true) }
                        act(L("نسخ", "Copy")) { it.copySelection(false) }
                    }
                    if (Clip.strokes.isNotEmpty()) act(L("لصق", "Paste")) { it.paste() }
                    if (hasSelection && split.open) {
                        act(L("انقل إلى الأخرى", "Move across")) { from -> split.view?.let { send(from, it, true, false) } }
                    }
                    if (hasSelection) {
                        act(L("تكرار", "Duplicate")) { it.duplicateSelection() }
                        act(L("حذف", "Delete")) { it.deleteSelection() }
                        act(L("قلب ⇋", "Flip ⇋")) { it.flipSelection(true) }
                        act(L("قلب ⇵", "Flip ⇵")) { it.flipSelection(false) }
                        // thickness follows the hand: it is applied where the slider is let go
                        var thick by remember { mutableFloatStateOf(1f) }
                        Text(L("التخانة", "Thickness"), style = MaterialTheme.typography.labelMedium)
                        Slider(
                            thick, { thick = it }, Modifier.width(150.dp), valueRange = 0.4f..2.5f,
                            onValueChangeFinished = { view?.thickenSelection(thick); thick = 1f },
                        )
                        act(L("تطبيق اللون", "Apply colour")) { it.recolorSelection(color.toArgb()) }
                        act(L("للأمام", "To front")) { it.reorderSelection(true) }
                        act(L("للخلف", "To back")) { it.reorderSelection(false) }
                        act(L("حوّل لنص", "To text")) { it.selectionToText() }
                        act(L("مشاركة كصورة", "Share as picture")) { it.shareSelection() }
                        act(L("إلغاء التحديد", "Deselect")) { it.deselect() }
                    }
                    // takes the marked area out of the page itself: writing, PDF print and pictures, leaving clean paper
                    if (hasRegion) act(L("✂ احذف المنطقة وامسح مكانها", "✂ Erase the area")) { it.cutRegion() }
                    act(L("تحديد الكل", "Select all")) { it.selectAll() }
                }
                if (arabic) Dock { ArabicBar(library, notebook, color.toArgb(), hasSelection) { view } }
                }
            }
            }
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
                    }
        barPull?.let { BarShadow(it, sideNear(it, rootSize.width.toFloat(), rootSize.height.toFloat(), edgePx)) }
        if (backgrounds && info.pdfPage < 0) BackgroundDialog(library, notebook.id, info, { look, all -> notebook = library.setLook(notebook, index, all, look) }) { backgrounds = false }
        if (info.pdfPage >= 0 && backgrounds) {
            backgrounds = false
            android.widget.Toast.makeText(appContext, L("صفحة PDF خلفيتها هي الملف نفسه"), android.widget.Toast.LENGTH_SHORT).show()
        }
        if (eraserMore) AlertDialog(
            onDismissRequest = { eraserMore = false },
            title = { Text(L("الممحاة")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
                    Text(L("يمسح"))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Choice(L("الكل"), eraseFilter == EraseFilter.ALL) { eraseFilter = EraseFilter.ALL }
                        Choice(L("القلم"), eraseFilter == EraseFilter.PEN) { eraseFilter = EraseFilter.PEN }
                        Choice(L("الهايلايتر"), eraseFilter == EraseFilter.HIGHLIGHTER) { eraseFilter = EraseFilter.HIGHLIGHTER }
                    }
                    Choice(L("ارجع للقلم بعد المسح"), eraseReturns) { eraseReturns = !eraseReturns }
                    Choice(L("مسحت مكان فاضي: ارجع لآخر قلم"), eraseMissReturns) { eraseMissReturns = !eraseMissReturns }
                    TextButton(onClick = { eraserMore = false; clearingAll = true }) { Text(L("امسح الكتابة في الملف كله")) }
                }
            },
            confirmButton = { TextButton({ eraserMore = false }) { Text(L("تم")) } },
        )
        if ((bubbleOn || full) && !quiet) {
            val dotExtras = listOf("FINGER", "ERASER", "SHAPE", "KEYBOARD", "STYLE").filter { it !in circleHidden() }
            val bubbleTools = ((if (bubbleOnePen) listOf(Triple(penKind, penIcon(penKind), L("القلم"))) else listOf(
                Triple(inkKind, Icons.ink, L("حبر")), Triple(Tool.BALLPOINT, Icons.ballpoint, L("جاف")),
                Triple(calKind, penIcon(calKind), L("خط عربي")),
            )).filter { "kind_" + it.first.name !in circleHidden() }) +
                listOfNotNull(Triple(Tool.HIGHLIGHTER, Icons.highlighter, L("هايلايتر")).takeIf { "HIGHLIGHTER" !in circleHidden() })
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
                    penColor = ::colorOf, onForget = { deletingColor = it.toArgb() }, extras = dotExtras, extra = dotItem, mode = 1, openSlot = bubbleSlot, onOpenSlot = { bubbleSlot = it },
                )
                Bubble(
                    tool, erasing, color, bubbleColors, bubbleTools,
                    width, { width = it },
                    Offset(prefs.getFloat("bcx", -1f), prefs.getFloat("bcy", -1f)),
                    { prefs.edit().putFloat("bcx", it.x).putFloat("bcy", it.y).apply() },
                    { selectTool(it) }, { erasing = true; special = Special.NONE }, { color = it; erasing = false }, { picking = true },
                    full, { full = !full },
                    penColor = ::colorOf, onForget = { deletingColor = it.toArgb() }, mode = 2, openSlot = bubbleSlot, onOpenSlot = { bubbleSlot = it }, home = Offset(0.94f, 0.76f),
                )
            } else Bubble(
                tool, erasing, color, bubbleColors, bubbleTools,
                width, { width = it },
                Offset(prefs.getFloat("bfx", -1f), prefs.getFloat("bfy", -1f)),
                { prefs.edit().putFloat("bfx", it.x).putFloat("bfy", it.y).apply() },
                { selectTool(it) }, { erasing = true; special = Special.NONE }, { color = it; erasing = false }, { picking = true },
                full, { full = !full },
                penColor = ::colorOf, onForget = { deletingColor = it.toArgb() }, extras = dotExtras, extra = dotItem, openSlot = bubbleSlot, onOpenSlot = { bubbleSlot = it },
            )
        }
        if (tips.switchButton && !presenting) {
            val use = tips.use(tipSlot)
            TipSwitch(if (use.tool == null) Color.LightGray else Color(use.color), if (use.tool == null) L("ممحاة") else L("بدّل")) {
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
        }, delete = { confirm = true }) { showPages = false }
        if (cameraOn) CameraWindow()
        if (!presenting) WebWindows.Show(selecting = special == Special.LASSO)
        if (choosingApp) AppsDialog { choosingApp = false }
        ZoomBadge(zoomPct, zoomStamp, Modifier.align(Alignment.Center))
        if (presenting) FloatingBar {
            RecordButtons()
            Choice(L("كاميرا"), cameraOn) { toggleCamera() }
            Choice(L("إخفاء الإجابة"), special == Special.SHAPE && shape == Shape.COVER) {
                special = if (special == Special.SHAPE) Special.NONE else Special.SHAPE
                shape = Shape.COVER; erasing = false
            }
            QuestionTimer()
            // three favourite pens, one tap each
            listOf(
                Triple(L("قلم أسود"), Tool.TEACHER, Color.Black),
                Triple(L("قلم أحمر"), Tool.TEACHER, Color(VIVID_RED)),
                Triple(L("هايلايتر"), Tool.HIGHLIGHTER, Color(0xFFFBC02D)),
            ).forEach { (name, t, c) ->
                Choice(name, !erasing && special == Special.NONE && tool == t && color == c) {
                    tool = t; color = c; erasing = false; special = Special.NONE
                }
            }
            Choice(L("ممحاة"), erasing) { erasing = true; special = Special.NONE }
            Choice(L("ليزر"), special == Special.LASER) {
                if (special == Special.LASER) laserOpts = !laserOpts else { special = Special.LASER; erasing = false; laserOpts = false }
            }
            Choice(L("بقعة ضوء"), special == Special.SPOTLIGHT) { special = toggle(special, Special.SPOTLIGHT); erasing = false }
            Choice(L("حبر مؤقت"), special == Special.TEMP_INK) { special = toggle(special, Special.TEMP_INK); erasing = false }
            Choice(L("ستارة"), curtain > 0f) { curtain = if (curtain > 0f) 0f else 0.75f }
            if (curtain > 0f) Slider(curtain, { curtain = it }, valueRange = 0.05f..1f, modifier = Modifier.width(160.dp))
            TextButton(onClick = { view?.undo() }, enabled = canUndo) { Text(L("تراجع")) }
            TextButton(onClick = { go(index - 1) }, enabled = index > 0) { Text(L("السابقة")) }
            TextButton(onClick = { go(index + 1) }, enabled = index < notebook.pages.lastIndex) { Text(L("التالية")) }
            TextButton(onClick = { presenting = false; special = Special.NONE; curtain = 0f; cameraOn = false }) { Text(L("خروج")) }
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
                .panel(RoundedCornerShape(22.dp), BarColor, 3),
            Alignment.Center,
        ) { GripDots(upright = !upright) }
    }
}

/**
 * Room for a settings card next to the bar, never under it: the side the bar stands on is left free, and
 * the card lies over the circle and the page bar.
 */
@Composable
private fun BoxScope.BesideBar(side: Int, cutout: WindowInsets, content: @Composable BoxScope.() -> Unit) = Box(
    Modifier.matchParentSize().zIndex(1f).windowInsetsPadding(cutout).absolutePadding(
        left = if (side == 2) 60.dp else 0.dp, right = if (side == 3) 60.dp else 0.dp,
        top = if (side == 0) 58.dp else 0.dp, bottom = if (side == 1) 58.dp else 0.dp,
    ),
    content = content,
)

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
internal fun ToolIcon(
    icon: ImageVector, name: String, selected: Boolean = false, enabled: Boolean = true, ink: Color? = null,
    onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) = Box(
    Modifier.padding(1.dp).size(33.dp)
        .clip(RoundedCornerShape(9.dp))
        .background(if (!selected) Color.Transparent else if (Ui.mono) Color(0xFF111111) else Color(0xFF2E7D74))
        .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick),
    contentAlignment = Alignment.Center,
) {
    val grey = if (Ui.mono) Color(0xFF111111) else if (Ui.night) Color(0xFFD5D7E0) else Color(0xFF4A4D57)
    val art = BarArt.of(icon, ink, grey, selected)
    if (art != null) androidx.compose.foundation.Image(art, name, Modifier.size(21.dp))
    else InkIcon(icon, name, Modifier.size(19.dp), if (selected) Color.White else grey.copy(alpha = if (enabled) 1f else 0.3f), null)
}

/** The short grey line between the groups of the bar, lying or standing with it. */
@Composable
private fun Rule(upright: Boolean) = Box(
    Modifier.padding(if (upright) PaddingValues(vertical = 4.dp) else PaddingValues(horizontal = 4.dp))
        .size(if (upright) 20.dp else 2.dp, if (upright) 2.dp else 20.dp)
        .background(BarContent.copy(alpha = 0.16f), RoundedCornerShape(1.dp)),
)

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
    modifier = Modifier.heightIn(min = 36.dp),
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
            Choice(L("خط"), trail) { setTrail(true) }
            Choice(L("نقطة"), !trail) { setTrail(false) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0xFFFF1744, 0xFF00E676, 0xFF2979FF, 0xFFD500F9, 0xFFFF9100).forEachIndexed { i, v ->
                Swatch(L("ليزر ${i + 1}", "Laser ${i + 1}"), Color(v), color == v.toInt()) { setColor(v.toInt()) }
            }
        }
        Text(L("الحجم"))
        Slider(size, setSize, valueRange = 3f..18f)
        if (trail) {
            Text(L("يختفي بعد %.1f ث").format(seconds))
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
        title = { Text(L("تبديل أماكن الأدوات")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Text(L("اضغط على أداة، ثم على الأداة التي تريد أن تأخذ مكانها."))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    order.forEachIndexed { i, id ->
                        Choice("${i + 1}. ${L(barDefault.first { it.first == id }.second)}", first == id) {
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
        confirmButton = { TextButton(close) { Text(L("تم")) } },
        dismissButton = {
            TextButton({ order.clear(); order.addAll(barDefault.map { it.first }); first = null }) { Text(L("الترتيب الأصلي")) }
        },
    )
}

/** Opens the phone's own speech window and hands back what was said. */
@Composable
private fun rememberSpeech(said: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val now by rememberUpdatedState(said)
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { now(it) }
    }
    return {
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
        runCatching { ask.launch(intent) }.onFailure {
            android.widget.Toast.makeText(context, L("الجهاز مافيهوش خدمة تحويل الصوت لكتابة"), android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
