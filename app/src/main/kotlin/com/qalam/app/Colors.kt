package com.qalam.app

import android.content.Context
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import com.qalam.app.core.Tool
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** The rich red of the platforms pen; it takes the place of the reds of earlier versions. */
const val VIVID_RED = 0xFFBC0A14.toInt()

/** The colours of earlier versions, each with the calmer, professional one that takes its place. */
private val newPenColors = mapOf(
    0xFF8B0F1A to 0xFFBC0A14, 0xFFD90D12 to 0xFFBC0A14, 0xFF000000 to 0xFF1A1A1A, 0xFF0066FF to 0xFF0A5BD3,
    0xFFFF1744 to 0xFFE53935, 0xFF00C853 to 0xFF1E8E3E, 0xFFFFD600 to 0xFFF5B400, 0xFFFF6D00 to 0xFFF57C00,
    0xFFAA00FF to 0xFF7B1FA2,
).entries.associate { it.key.toInt() to it.value.toInt() }

private val newHighlighterColors = mapOf(
    0xFFFFD600 to 0xFFFFE45C, 0xFF69F0AE to 0xFF8FE9C0, 0xFFFF80AB to 0xFFFF9EC4, 0xFFFFAB40 to 0xFFFFB866,
    0xFF40C4FF to 0xFF7FD3F7, 0xFFEA80FC to 0xFFD3A6F5, 0xFFB2FF59 to 0xFFB5EC74,
).entries.associate { it.key.toInt() to it.value.toInt() }

/** The full row of pen colours, followed by the person's own; highlighter shades are left out. */
fun oldPenColors(own: List<Int>) = (defaults + own.map { vivid(it) }.filter { it !in highlighterDefaults }).distinct()

fun vivid(color: Int, highlighter: Boolean = false) =
    (if (highlighter) newHighlighterColors else newPenColors)[color] ?: color

private val defaults = listOf(
    0xFFBC0A14, 0xFF1A1A1A, 0xFF0A5BD3, 0xFFE53935, 0xFF1E8E3E, 0xFFF5B400, 0xFFF57C00, 0xFF7B1FA2, 0xFFFFFFFF,
).map { it.toInt() }

private val highlighterDefaults = listOf(
    0xFFFFE45C, 0xFF8FE9C0, 0xFFFF9EC4, 0xFFFFB866, 0xFF7FD3F7, 0xFFD3A6F5, 0xFFB5EC74,
).map { it.toInt() }

/** Each kind of pen has its own colours; the three Arabic scripts share one set. Null is the shared set. */
private fun colorKey(tool: Tool?) = when (tool) {
    null -> ""
    Tool.CALLIGRAPHY, Tool.RUQAA, Tool.THULUTH -> "CALLIGRAPHY"
    Tool.PENCIL, Tool.INK -> Tool.TEACHER.name
    else -> tool.name
}

/** The name of a tool's colour set, for the colour panel. */
fun colorSetName(tool: Tool?) = when (colorKey(tool)) {
    "TEACHER" -> L("الحبر السائل")
    "BALLPOINT" -> L("الجاف")
    "CALLIGRAPHY" -> L("الخط العربي")
    "HIGHLIGHTER" -> L("الهايلايتر")
    "TEXT" -> L("النص")
    else -> ""
}

/** The colours shown in the toolbar and the circle: one set for every kind of pen, kept between launches. */
class MyColors(context: Context) {
    private val prefs = context.getSharedPreferences("qalam", Context.MODE_PRIVATE)
    private val sets = mutableStateMapOf<String, List<Int>>()
    private val read = HashMap<String, List<Int>>()

    private fun storeKey(key: String) = if (key.isEmpty()) "colors" else "colors_$key"
    private fun parse(text: String?, highlighter: Boolean = false) =
        text?.split(',')?.mapNotNull { it.toIntOrNull()?.let { c -> vivid(c, highlighter) } }?.distinct()?.takeIf { it.isNotEmpty() }
    private fun defaultsFor(key: String) = if (key == "HIGHLIGHTER") highlighterDefaults else defaults

    /** A pen that has no colours of its own yet starts from the set the person already made. */
    private fun saved(key: String): List<Int> =
        parse(prefs.getString(storeKey(key), null), key == "HIGHLIGHTER")
            ?: if (key == "HIGHLIGHTER") highlighterDefaults else parse(prefs.getString("colors", null)) ?: defaults

    fun listFor(tool: Tool?): List<Int> = colorKey(tool).let { k -> sets[k] ?: read.getOrPut(k) { saved(k) } }

    /** The shared set, used where there are no separate pens. */
    val list get() = listFor(null)

    private fun store(key: String, value: List<Int>) {
        sets[key] = value
        prefs.edit().putString(storeKey(key), value.joinToString(",")).apply()
    }

    fun reset(tool: Tool?) = colorKey(tool).let { store(it, defaultsFor(it)) }
    fun add(tool: Tool?, color: Int) { val cur = listFor(tool); if (color !in cur) store(colorKey(tool), cur + color) }
    fun remove(tool: Tool?, color: Int) { val cur = listFor(tool); if (cur.size > 1) store(colorKey(tool), cur - color) }
}

@Composable
fun rememberMyColors(): MyColors {
    val context = LocalContext.current
    return remember { MyColors(context) }
}

@Composable
private fun Dot(color: Color, size: Int, selected: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(size.dp).clickable(onClick = onClick).padding(3.dp)
        .border(if (selected) 3.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
        .padding(if (selected) 4.dp else 1.dp)
        .background(color, CircleShape)
)

private val rainbow = (0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }

/** A strip or square that reports where the finger is, from 0 to 1 in each direction, while it drags. */
private fun Modifier.drag2d(set: (Float, Float) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        fun report(p: Offset) = set((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
        // taken from the first touch, so the dialog does not scroll instead of picking
        val down = awaitFirstDown()
        down.consume()
        report(down.position)
        drag(down.id) { it.consume(); report(it.position) }
    }
}

private fun DrawScope.cursor(at: Offset) {
    drawCircle(Color.Black, 12.dp.toPx(), at, style = Stroke(4.dp.toPx()))
    drawCircle(Color.White, 12.dp.toPx(), at, style = Stroke(2.dp.toPx()))
}

/** Every hue from side to side, light at the top to dark at the bottom; greys have their own strip. */
@Composable
private fun ColorSquare(picked: Color, height: Dp, select: (Color) -> Unit) {
    val current by rememberUpdatedState(select)
    val hsl = FloatArray(3).also { androidx.core.graphics.ColorUtils.colorToHSL(picked.toArgb(), it) }
    val grey = hsl[1] < 0.04f
    Canvas(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(12.dp))
            .drag2d { x, y -> current(Color.hsl(x * 359.9f, 1f, 1f - y)) },
    ) {
        drawRect(Brush.horizontalGradient(rainbow))
        drawRect(Brush.verticalGradient(0f to Color.White, 0.5f to Color.White.copy(alpha = 0f), 1f to Color.White.copy(alpha = 0f)))
        drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0f), 0.5f to Color.Black.copy(alpha = 0f), 1f to Color.Black))
        if (!grey) cursor(Offset(hsl[0] / 360f * size.width, (1f - hsl[2]) * size.height))
    }
    Canvas(
        Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(10.dp))
            .drag2d { x, _ -> current(Color(1f - x, 1f - x, 1f - x)) },
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Black)))
        if (grey) cursor(Offset((1f - hsl[2]) * size.width, size.height / 2))
    }
}

/**
 * Drag on the square, then adjust the red, green and blue amounts; keep the colour or remove it.
 * The panel moves when dragged by any empty part of it, and a touch outside it closes it.
 */
@Composable
fun ColorDialog(colors: MyColors, current: Color, tool: Tool?, close: () -> Unit, choose: (Color) -> Unit) {
    val setName = colorSetName(tool)
    val mine = colors.listFor(tool)
    var picked by remember { mutableStateOf(current) }
    var dropping by remember { mutableStateOf(false) }
    if (dropping) {
        // the colour taken from the screen is saved and chosen straight away
        EyeDropper({ found -> colors.add(tool, found); choose(Color(found)); close() }) { dropping = false }
        return
    }
    val setup = LocalConfiguration.current
    val wide = setup.screenWidthDp > setup.screenHeightDp

    val square: @Composable () -> Unit = {
        // colour tools read from left to right everywhere
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorSquare(picked, if (wide) 150.dp else 230.dp) { picked = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).background(picked, RoundedCornerShape(12.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)))
                    var hex by remember(picked) { mutableStateOf("%06X".format(picked.toArgb() and 0xFFFFFF)) }
                    OutlinedTextField(
                        hex,
                        { typed ->
                            hex = typed.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                            if (hex.length == 6) picked = Color(0xFF000000.toInt() or hex.toInt(16))
                        },
                        Modifier.padding(start = 12.dp).weight(1f),
                        label = { Text("#") }, singleLine = true,
                    )
                }
            }
        }
    }
    val amounts: @Composable () -> Unit = {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(verticalArrangement = Arrangement.spacedBy(if (wide) 2.dp else 8.dp)) {
                listOf("R" to Color(0xFFE53935), "G" to Color(0xFF43A047), "B" to Color(0xFF1E88E5))
                    .forEachIndexed { channel, (name, tint) ->
                        val amount = when (channel) { 0 -> picked.red; 1 -> picked.green; else -> picked.blue }
                        val number = (amount * 255).roundToInt()
                        fun set(v: Float) {
                            picked = when (channel) {
                                0 -> picked.copy(red = v)
                                1 -> picked.copy(green = v)
                                else -> picked.copy(blue = v)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.width(18.dp), color = tint, fontWeight = FontWeight.Bold)
                            Slider(amount, { set(it) }, Modifier.weight(1f).padding(horizontal = 6.dp),
                                colors = SliderDefaults.colors(thumbColor = tint, activeTrackColor = tint))
                            var text by remember(number) { mutableStateOf(number.toString()) }
                            OutlinedTextField(
                                text,
                                { typed ->
                                    text = typed.mapNotNull { it.digitToIntOrNull() }.joinToString("").take(3)
                                    text.toIntOrNull()?.let { set(it.coerceAtMost(255) / 255f) }
                                },
                                Modifier.width(76.dp), singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }
            }
        }
    }
    val saved: @Composable () -> Unit = {
        Text(if (setName.isEmpty()) L("ألواني (المس لوناً لاختياره)") else L("ألوان $setName (المس لوناً لاختياره)", "$setName colours (tap one to choose it)"))
        mine.chunked(6).forEach { row ->
            Row { row.forEach { c -> Dot(Color(c), 44, picked.toArgb() == c) { picked = Color(c) } } }
        }
        if (picked.toArgb() in mine) {
            TextButton(onClick = { colors.remove(tool, picked.toArgb()) }, enabled = mine.size > 1) {
                Text(L("حذف هذا اللون من ألواني"))
            }
        }
        TextButton(onClick = { colors.reset(tool) }) { Text(L("استعادة الألوان الأساسية")) }
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var at by remember { mutableStateOf(Offset.Zero) }
        var screen by remember { mutableStateOf(IntSize.Zero) }
        var panel by remember { mutableStateOf(IntSize.Zero) }
        // it may be pushed to any side but never off the screen
        fun held(p: Offset): Offset {
            val x = ((screen.width - panel.width) / 2f).coerceAtLeast(0f)
            val y = ((screen.height - panel.height) / 2f).coerceAtLeast(0f)
            return Offset(p.x.coerceIn(-x, x), p.y.coerceIn(-y, y))
        }
        Box(Modifier.fillMaxSize().onSizeChanged { screen = it }, Alignment.Center) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } })
            Surface(
                Modifier.absoluteOffset { held(at).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
                    .padding(8.dp).widthIn(max = if (wide) 640.dp else 360.dp).onSizeChanged { panel = it }
                    // sliders, the square and buttons take their own touches first; the rest moves the panel
                    .pointerInput(Unit) { detectDragGestures { change, by -> change.consume(); at = held(at + by) } },
                shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 12.dp,
            ) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.align(Alignment.CenterHorizontally).size(44.dp, 5.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(3.dp)))
                    Text(if (setName.isEmpty()) L("الألوان") else L("ألوان $setName", "$setName colours"), style = MaterialTheme.typography.titleLarge)
                    Button(onClick = { dropping = true }, Modifier.fillMaxWidth()) { Text(L("💧 التقاط لون من الشاشة", "💧 Pick a colour from the screen")) }
                    if (wide) Row(Modifier.weight(1f, fill = false), Arrangement.spacedBy(20.dp)) {
                        Scrolling(Modifier.weight(1f)) { square() }
                        Scrolling(Modifier.weight(1f)) { amounts(); saved() }
                    } else Scrolling(Modifier.weight(1f, fill = false)) { square(); amounts(); saved() }
                    Row(Modifier.align(Alignment.End), Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = close) { Text(L("إلغاء")) }
                        Button(onClick = { colors.add(tool, picked.toArgb()); choose(picked); close() }) { Text(L("استخدم واحفظ")) }
                    }
                }
            }
        }
    }
}

/** A column that scrolls only when it does not fit, so that otherwise dragging it moves the panel. */
@Composable
private fun Scrolling(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberScrollState()
    Column(
        modifier.verticalScroll(state, enabled = state.maxValue in 1 until Int.MAX_VALUE),
        Arrangement.spacedBy(8.dp), content = content,
    )
}
