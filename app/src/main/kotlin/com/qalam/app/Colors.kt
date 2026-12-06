package com.qalam.app

import android.content.Context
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

// twelve clean hues: full, deep, bright and soft, then neutrals
private val palette: List<List<Color>> =
    listOf(1f to 1f, 1f to 0.8f, 0.7f to 1f, 0.35f to 1f).map { (saturation, value) ->
        (0 until 12).map { Color.hsv(it * 30f, saturation, value) }
    } + listOf(
        listOf(0xFF000000, 0xFF212121, 0xFF424242, 0xFF757575, 0xFFBDBDBD, 0xFFEEEEEE, 0xFFFFFFFF,
            0xFF795548, 0xFF0D47A1, 0xFF1B5E20, 0xFFB71C1C, 0xFF4A148C).map { Color(it) }
    )

@Composable
private fun Dot(color: Color, size: Int, selected: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(size.dp).clickable(onClick = onClick).padding(3.dp)
        .border(if (selected) 3.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
        .padding(if (selected) 4.dp else 1.dp)
        .background(color, CircleShape)
)

/** Pick from the palette or mix a colour, then keep it in the toolbar or remove it. */
@Composable
fun ColorDialog(colors: MyColors, current: Color, close: () -> Unit, choose: (Color) -> Unit) {
    var picked by remember { mutableStateOf(current) }
    val start = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(current.toArgb(), it) }
    }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    fun mix() { picked = Color.hsv(hue.coerceIn(0f, 360f), saturation, value) }
    fun select(c: Color) {
        picked = c
        val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toArgb(), it) }
        hue = hsv[0]; saturation = hsv[1]; value = hsv[2]
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("الألوان") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                palette.forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { c ->
                            Box(Modifier.weight(1f).aspectRatio(1f).padding(1.dp)
                                .border(if (picked.toArgb() == c.toArgb()) 3.dp else 0.5.dp,
                                    MaterialTheme.colorScheme.onSurface, CircleShape)
                                .padding(3.dp).background(c, CircleShape).clickable { select(c) })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(picked, 56, false) {}
                    Text("اخلط لونك", Modifier.padding(start = 8.dp))
                }
                Text("RGB")
                var hex by remember(picked) { mutableStateOf("%06X".format(picked.toArgb() and 0xFFFFFF)) }
                OutlinedTextField(
                    hex,
                    { typed ->
                        hex = typed.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                        if (hex.length == 6) select(Color(0xFF000000.toInt() or hex.toInt(16)))
                    },
                    label = { Text("كود اللون #") }, singleLine = true,
                )
                listOf("أحمر R" to picked.red, "أخضر G" to picked.green, "أزرق B" to picked.blue)
                    .forEachIndexed { channel, (name, amount) ->
                        Text("$name: ${(amount * 255).toInt()}")
                        Slider(amount, { v ->
                            select(when (channel) {
                                0 -> picked.copy(red = v)
                                1 -> picked.copy(green = v)
                                else -> picked.copy(blue = v)
                            })
                        })
                    }
                Text("اللون")
                Slider(hue, { hue = it; mix() }, valueRange = 0f..360f)
                Text("التشبع")
                Slider(saturation, { saturation = it; mix() })
                Text("الإضاءة")
                Slider(value, { value = it; mix() })
                TextButton(onClick = { colors.reset() }) { Text("رجّع الألوان الزاهية الأساسية") }
                Text("ألواني (المس لوناً لاختياره)")
                colors.list.chunked(6).forEach { row ->
                    Row { row.forEach { c -> Dot(Color(c), 44, picked.toArgb() == c) { select(Color(c)) } } }
                }
                if (picked.toArgb() in colors.list) {
                    TextButton(onClick = { colors.remove(picked.toArgb()) }, enabled = colors.list.size > 1) {
                        Text("حذف هذا اللون من ألواني")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { colors.add(picked.toArgb()); choose(picked); close() }) { Text("استخدم واحفظ") }
        },
        dismissButton = { TextButton(onClick = close) { Text("إلغاء") } },
    )
}
