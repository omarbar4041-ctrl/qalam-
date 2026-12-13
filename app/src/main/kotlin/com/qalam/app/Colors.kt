package com.qalam.app

import android.content.Context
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val defaults = listOf(
    0xFF8B0F1A, 0xFF000000, 0xFF0066FF, 0xFFFF1744, 0xFF00C853, 0xFFFFD600, 0xFFFF6D00, 0xFFAA00FF, 0xFFFFFFFF,
).map { it.toInt() }

/** The colours shown in the toolbar, kept between launches. */
class MyColors(context: Context) {
    private val prefs = context.getSharedPreferences("qalam", Context.MODE_PRIVATE)
    var list by mutableStateOf(
        prefs.getString("colors", null)?.split(',')?.mapNotNull { it.toIntOrNull() } ?: defaults
    )
        private set

    private fun store(value: List<Int>) {
        list = value
        prefs.edit().putString("colors", value.joinToString(",")).apply()
    }

    fun reset() = store(defaults)
    fun add(color: Int) { if (color !in list) store(list + color) }
    fun remove(color: Int) { if (list.size > 1) store(list - color) }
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
private fun ColorSquare(picked: Color, select: (Color) -> Unit) {
    val current by rememberUpdatedState(select)
    val hsl = FloatArray(3).also { androidx.core.graphics.ColorUtils.colorToHSL(picked.toArgb(), it) }
    val grey = hsl[1] < 0.04f
    Canvas(
        Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(12.dp))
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

/** Drag on the square, then adjust the red, green and blue amounts; keep the colour or remove it. */
@Composable
fun ColorDialog(colors: MyColors, current: Color, close: () -> Unit, choose: (Color) -> Unit) {
    var picked by remember { mutableStateOf(current) }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("الألوان") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                // colour tools read from left to right everywhere
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ColorSquare(picked) { picked = it }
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
                Text("ألواني (المس لوناً لاختياره)")
                colors.list.chunked(6).forEach { row ->
                    Row { row.forEach { c -> Dot(Color(c), 44, picked.toArgb() == c) { picked = Color(c) } } }
                }
                if (picked.toArgb() in colors.list) {
                    TextButton(onClick = { colors.remove(picked.toArgb()) }, enabled = colors.list.size > 1) {
                        Text("حذف هذا اللون من ألواني")
                    }
                }
                TextButton(onClick = { colors.reset() }) { Text("رجّع الألوان الزاهية الأساسية") }
            }
        },
        confirmButton = {
            Button(onClick = { colors.add(picked.toArgb()); choose(picked); close() }) { Text("استخدم واحفظ") }
        },
        dismissButton = { TextButton(onClick = close) { Text("إلغاء") } },
    )
}
