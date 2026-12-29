package com.qalam.app

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.qalam.app.core.*

/**
 * Everything the circle outside the app knows, read from the same settings the app keeps, so it opens
 * with the pens, colours, thicknesses, eraser and hidden tools the person has inside.
 */
class FloatState(context: Context) {
    val prefs = context.getSharedPreferences("qalam", Context.MODE_PRIVATE)
    val colors = MyColors(context)

    private fun <T> map(key: String, read: (String) -> T): HashMap<Tool, T> = HashMap<Tool, T>().apply {
        (prefs.getString(key, "") ?: "").split(',').forEach { e ->
            runCatching { val (n, v) = e.split(':'); put(Tool.valueOf(n), read(v)) }
        }
    }

    private val toolColors = map("toolColors") { it.toInt() }
    private val toolWidths = map("toolWidths") { it.toFloat() }
    private val toolSmooth = map("toolSmooth") { it.toFloat() }
    private val toolDensity = map("toolDensity") { it.toFloat() }
    private val toolStyles = map("toolStyles") { it.toFloat() }

    var tool by mutableStateOf(runCatching { Tool.valueOf(prefs.getString("tool", "TEACHER")!!) }.getOrDefault(Tool.TEACHER)
        .let { if (it == Tool.PENCIL || it == Tool.INK) Tool.TEACHER else it })
    var color by mutableStateOf(Color(prefs.getInt("color", VIVID_RED)))
    var width by mutableFloatStateOf(prefs.getFloat("width", 2f).coerceIn(PEN_SIZES))
    var erasing by mutableStateOf(false)
    var partial by mutableStateOf(prefs.getBoolean("partial", false))
    var eraseArea by mutableStateOf(prefs.getBoolean("eraseArea", false))
    var eraserSize by mutableFloatStateOf(prefs.getFloat("eraserSize", 14f))
    var scribble by mutableStateOf(prefs.getBoolean("scribble", true))
    var shaping by mutableStateOf(false)
    var shape by mutableStateOf(Shape.RECT)
    var shapeGroup by mutableIntStateOf(0)
    var allShapes by mutableStateOf(false)
    var restyling by mutableStateOf(false)
    var styleColor by mutableIntStateOf(prefs.getInt("styleColor", STYLE_COLORS[0]))
    var styleWidth by mutableFloatStateOf(prefs.getFloat("styleWidth", 4f))
    var finger by mutableStateOf(false)
    var penKind by mutableStateOf(runCatching { Tool.valueOf(prefs.getString("penKind", "TEACHER")!!) }.getOrDefault(Tool.TEACHER))

    /** The strip open under the circle: "eraser", "shape", "style", "type", "colors", or none. */
    var panel by mutableStateOf("")

    fun colorOf(t: Tool) = if (t == tool) color else toolColors[t]?.let { Color(it) } ?: color

    fun select(t: Tool) {
        toolColors[tool] = color.toArgb()
        toolWidths[tool] = width
        tool = t
        if (t != Tool.HIGHLIGHTER) penKind = t
        color = toolColors[t]?.let { Color(it) } ?: color
        width = (toolWidths[t] ?: if (t == Tool.HIGHLIGHTER) 4f else 2f).coerceIn(PEN_SIZES)
        erasing = false; shaping = false; restyling = false; panel = ""
    }

    /** The buttons the person removed from the circle inside the app are removed here too. */
    val hidden: Set<String> = (prefs.getString(if (prefs.getBoolean("linkHidden", true)) "hiddenTools" else "hiddenDot", "") ?: "")
        .split(',').toSet()

    fun tools(): List<Triple<Tool, androidx.compose.ui.graphics.vector.ImageVector, String>> {
        val ink = Tool.TEACHER
        val cal = runCatching { Tool.valueOf(prefs.getString("calKind", "CALLIGRAPHY")!!) }.getOrDefault(Tool.CALLIGRAPHY)
        val pens = if (prefs.getBoolean("bubbleOnePen", true)) listOf(Triple(penKind, penIcon(penKind), L("القلم")))
        else listOf(Triple(ink, Icons.ink, L("حبر")), Triple(Tool.BALLPOINT, Icons.ballpoint, L("جاف")), Triple(cal, penIcon(cal), L("خط عربي")))
        return pens.filter { "kind_" + it.first.name !in hidden } +
            listOfNotNull(Triple(Tool.HIGHLIGHTER, Icons.highlighter, L("هايلايتر")).takeIf { "HIGHLIGHTER" !in hidden })
    }

    fun apply(pen: FloatPen) {
        pen.tool = tool
        val density = toolDensity[tool] ?: prefs.getFloat("density", 0.35f)
        pen.color = if (tool == Tool.HIGHLIGHTER) color.copy(alpha = density).toArgb() else color.toArgb()
        pen.width = width
        pen.smoothing = toolSmooth[tool] ?: 0.3f
        pen.style = toolStyles[tool]?.toInt() ?: LINE_SOLID
        pen.erasing = erasing
        pen.partial = partial
        pen.eraseArea = eraseArea
        pen.filter = runCatching { EraseFilter.valueOf(prefs.getString("eraseFilter", "ALL")!!) }.getOrDefault(EraseFilter.ALL)
        pen.eraserSize = eraserSize
        pen.scribble = scribble
        pen.scribbleLevel = prefs.getInt("scribbleLevel", 1)
        pen.shaping = shaping
        pen.shape = shape
        pen.restyling = restyling
        pen.styleColor = styleColor
        pen.styleWidth = styleWidth
    }
}

/** The colours offered when one is added outside the app. */
private val moreColors = listOf(
    0xFF1A1A1A, 0xFFBC0A14, 0xFFE53935, 0xFFF57C00, 0xFFF5B400, 0xFF1E8E3E, 0xFF00897B,
    0xFF0A5BD3, 0xFF3949AB, 0xFF7B1FA2, 0xFFD81B60, 0xFF6D4C41, 0xFF757575, 0xFFFFFFFF,
).map { it.toInt() }

/**
 * The open circle outside the app: the very same [Bubble] as on a page, with the same pens, colours
 * and buttons, and the strips of the buttons drawn under it.
 */
@Composable
fun FloatCircle(
    state: FloatState, mode: Int, start: Offset, moved: (Offset) -> Unit,
    setFinger: (Boolean) -> Unit, undo: () -> Unit, redo: () -> Unit, clear: () -> Unit,
    type: (String) -> Unit, keyboard: (Boolean) -> Unit, close: () -> Unit, quit: () -> Unit,
) = QalamTheme {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        LaunchedEffect(state.panel) { keyboard(state.panel == "type") }
        var forget by remember { mutableStateOf<Color?>(null) }
        // the circle asks to close before it says why (more colours, say), so the answer waits a moment
        var closing by remember { mutableIntStateOf(0) }
        var stay by remember { mutableStateOf(false) }
        LaunchedEffect(closing) {
            if (closing > 0) { if (!stay && forget == null) close(); stay = false }
        }
        fun toggle(name: String) { state.panel = if (state.panel == name) "" else name }
        val extras = listOf("ERASER", "SHAPE", "KEYBOARD", "STYLE").filter { it !in state.hidden } + listOf("UNDO", "REDO", "CLOSE")

        @Composable
        fun key(id: String) {
            when (id) {
                "ERASER" -> ToolIcon(Icons.eraser, L("ممحاة"), state.erasing) {
                    state.erasing = true; state.shaping = false; state.restyling = false; toggle("eraser")
                }
                "SHAPE" -> ToolIcon(Icons.shapes, L("أشكال"), state.shaping) {
                    state.shaping = true; state.erasing = false; state.restyling = false; toggle("shape")
                }
                "KEYBOARD" -> ToolIcon(Icons.type, L("النص"), state.panel == "type") { toggle("type") }
                "STYLE" -> ToolIcon(Icons.style, L("تغيير شكل الكتابة"), state.restyling, ink = Color(state.styleColor)) {
                    state.restyling = true; state.erasing = false; state.shaping = false; toggle("style")
                }
                "UNDO" -> ToolIcon(Icons.undo, L("تراجع"), onClick = undo)
                "REDO" -> ToolIcon(Icons.redo, L("إعادة"), onClick = redo)
                else -> Text("✕", Modifier.clickable(onClick = quit).padding(6.dp), color = BarContent)
            }
        }

        Box(Modifier.fillMaxSize()) {
            val bubbleColors = state.colors.listFor(state.tool).map { Color(it) }
            Bubble(
                state.tool, state.erasing, state.color, bubbleColors, state.tools(),
                state.width, { state.width = it }, start, moved,
                { state.select(it) }, { state.erasing = true },
                { state.color = it; state.erasing = false }, { state.panel = "colors"; stay = true },
                false, {},
                mode = mode, openSlot = if (mode == 0) 3 else mode, onOpenSlot = { if (it == 0) closing++ },
                penColor = state::colorOf, onForget = { forget = it },
                extras = if (mode == 2) emptyList() else extras, extra = { key(it) }, screen = false,
            )
            val gone = forget
            if (state.panel != "" || gone != null) Box(
                Modifier.align(Alignment.BottomCenter).padding(12.dp)
                    .shadow(8.dp, RoundedCornerShape(16.dp)).background(BarColor, RoundedCornerShape(16.dp))
                    // touches on the strip stay on it
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
                    .padding(8.dp),
            ) {
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    if (gone != null) {
                        Text(L("حذف هذا اللون؟"), color = BarContent)
                        TextButton({ state.colors.remove(state.tool, gone.toArgb()); forget = null }) { Text(L("حذف")) }
                        // touching the empty screen again closes the circle
                        TextButton({ forget = null }) { Text(L("إلغاء")) }
                    } else when (state.panel) {
                        "eraser" -> {
                            FlyKey("eraser", if (state.partial) L("يمسح جزء") else L("يمسح الخط كله"), !state.eraseArea) {
                                if (state.eraseArea) state.eraseArea = false else {
                                    state.partial = !state.partial
                                    state.prefs.edit().putBoolean("partial", state.partial).apply()
                                }
                            }
                            FlyKey("eraseArea", L("امسح بالتحويط"), state.eraseArea) { state.eraseArea = true }
                            FlyKey("scribble", L("المسح بالشخبطة"), state.scribble) {
                                state.scribble = !state.scribble
                                state.prefs.edit().putBoolean("scribble", state.scribble).apply()
                            }
                            FlyKey("trash", L("امسح الصفحة")) { clear() }
                            if (!state.eraseArea) FlySize(state.eraserSize, ERASER_SIZES, false) { state.eraserSize = it }
                        }
                        "shape" -> ShapeStrip(state.shapeGroup, state.shape, state.allShapes, { state.shape = it }, { group ->
                            state.shapeGroup = group
                            state.shape = firstShape(group)
                        }) { state.allShapes = !state.allShapes }
                        "style" -> {
                            STYLE_COLORS.forEach { c -> Dot(c, c == state.styleColor) { state.styleColor = c } }
                            SizeSlider(state.styleWidth, { state.styleWidth = it }, PEN_SIZES, Modifier.width(150.dp), Color(state.styleColor))
                        }
                        "colors" -> moreColors.forEach { c ->
                            Dot(c, false) {
                                state.colors.add(state.tool, c)
                                state.color = Color(c)
                                state.erasing = false
                                state.panel = ""
                                close()
                            }
                        }
                        "type" -> {
                            var words by remember { mutableStateOf("") }
                            Box(Modifier.width(220.dp).background(Color.White, RoundedCornerShape(8.dp)).padding(8.dp)) {
                                if (words.isEmpty()) Text(L("اكتب هنا", "Type here"), color = Color.Gray)
                                BasicTextField(words, { words = it }, Modifier.fillMaxWidth(), cursorBrush = SolidColor(Color.Black))
                            }
                            TextButton({ type(words); state.panel = ""; close() }) { Text(L("ضيف", "Add")) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Dot(color: Int, chosen: Boolean, press: () -> Unit) = Box(
    Modifier.padding(3.dp).size(30.dp).background(Color(color), CircleShape)
        .border(if (chosen) 3.dp else 1.dp, if (chosen) Accent else Color.Gray, CircleShape)
        .clickable(onClick = press),
)

/** The button beside the circle: lit while the finger writes, plain while it uses the phone. */
@Composable
fun FingerDot(state: FloatState) = QalamTheme {
    Box(
        Modifier.size(32.dp).background(if (state.finger) Accent else Color.White.copy(alpha = 0.94f), CircleShape)
            .border(1.dp, Color.Black.copy(alpha = 0.14f), CircleShape),
        Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            Icons.finger, L("الكتابة بالإصبع"), Modifier.size(19.dp),
            tint = if (state.finger) Color.White else Color(0xFF3D4460),
        )
    }
}

/** The closed circle: it looks as it does on a page, in whichever of the two designs was chosen. */
@Composable
fun FloatDot(state: FloatState, mode: Int) = QalamTheme {
    val classic = CircleLook.classic
    if (classic) Box(
        Modifier.size(34.dp).padding(3.dp).shadow(2.dp, CircleShape).background(state.color.copy(alpha = 1f), CircleShape)
            .border(1.7.dp, Color.White, CircleShape),
    ) else Box(
        Modifier.size(32.dp).background(Color.White.copy(alpha = 0.55f), CircleShape)
            .border(1.dp, Color.Black.copy(alpha = 0.12f), CircleShape).padding(3.dp)
            .background(Color.White, CircleShape),
        Alignment.Center,
    ) {
        if (state.erasing && mode != 2) androidx.compose.material3.Icon(Icons.eraser, null, Modifier.size(16.dp), tint = Color(0xFF3D4460))
        else PenGlyph(state.tool, state.color, state.width, Modifier.size(21.dp))
    }
}
