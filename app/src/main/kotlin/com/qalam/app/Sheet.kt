package com.qalam.app

import androidx.compose.material3.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.qalam.app.core.Library
import com.qalam.app.core.PageInfo
import com.qalam.app.core.Paper
import kotlin.math.abs
import kotlin.math.roundToInt

/** The page number the writing sheet is saved under; no real page has it. */
private const val SHEET_PAGE = -7L

/**
 * A white ruled sheet pulled up over the open file: the full width, and as tall as it is dragged.
 * Every pen works on it, and what is written stays with the file until it is wiped.
 */
@Composable
fun WritingSheet(
    library: Library, notebook: String, height: Float, resize: (Float) -> Unit, resized: () -> Unit,
    made: (InkView) -> Unit, setUp: (InkView) -> Unit, close: () -> Unit,
    undo: () -> Unit, redo: () -> Unit, clear: () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize(), Alignment.BottomCenter) {
    val full = constraints.maxHeight.toFloat()
    val current by rememberUpdatedState(height)
    val change by rememberUpdatedState(resize)
    val done by rememberUpdatedState(resized)
    Column(Modifier.fillMaxWidth().fillMaxHeight(height).shadow(16.dp).background(Color.White)) {
        // drag this strip up or down to make the sheet taller or shorter
        Row(
            Modifier.fillMaxWidth().height(34.dp).background(Color(0xFFEDEFF5)).pointerInput(full) {
                detectVerticalDragGestures(onDragEnd = { done() }) { c, d ->
                    c.consume()
                    change((current - d / full).coerceIn(0.15f, 1f))
                }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable
            fun Word(text: String, click: () -> Unit) =
                Text(text, Modifier.clickable(onClick = click).padding(horizontal = 12.dp, vertical = 6.dp), color = Color(0xFF232744))
            Word("✕ اقفل", close)
            Box(Modifier.weight(1f), Alignment.Center) {
                Box(Modifier.size(60.dp, 6.dp).background(Color(0xFF9AA0B5), RoundedCornerShape(3.dp)))
            }
            Word("تراجع", undo)
            Word("إعادة", redo)
            Word("امسح الورقة", clear)
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
            factory = { context ->
                InkView(context, library, notebook, PageInfo(SHEET_PAGE, Paper.LINED, aspect = 0f)) { _, _ -> }.also(made)
            },
            update = setUp,
        )
    }
}

/** A grip that stays on the toolbar: pull it towards a side of the screen to move the bar there. */
@Composable
fun BarHandle(side: Int, move: (Int) -> Unit, hold: () -> Unit) {
    val held by rememberUpdatedState(hold)
    var menu by remember { mutableStateOf(false) }
    val moveTo by rememberUpdatedState(move)
    Box(
        Modifier.size(34.dp)
            .pointerInput(Unit) { detectTapGestures(onLongPress = { held() }) { menu = true } }
            .pointerInput(Unit) {
                var total = Offset.Zero
                detectDragGestures(
                    onDragStart = { total = Offset.Zero },
                    onDragEnd = {
                        if (total.getDistance() > 40.dp.toPx()) moveTo(
                            if (abs(total.x) > abs(total.y)) { if (total.x < 0) 2 else 3 } else { if (total.y < 0) 0 else 1 },
                        )
                    },
                ) { c, d -> c.consume(); total += d }
            },
        Alignment.Center,
    ) {
        Icon(Icons.move, "حرّك الشريط", Modifier.size(19.dp), tint = LocalContentColor.current.copy(alpha = 0.7f))
        DropdownMenu(menu, { menu = false }) {
            listOf("فوق" to 0, "تحت" to 1, "شمال" to 2, "يمين" to 3).forEach { (name, value) ->
                DropdownMenuItem({ Text(if (side == value) "✓ $name" else name) }, { menu = false; moveTo(value) })
            }
        }
    }
}

/** Lays a group of bar items along the bar: in a row, or in a column when the bar stands on a side. */
@Composable
fun Group(upright: Boolean, content: @Composable () -> Unit) =
    if (upright) Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    else Row(verticalAlignment = Alignment.CenterVertically) { content() }

/** A very small button that can be left anywhere on the screen. */
@Composable
fun TinyButton(press: () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    val prefs = LocalContext.current.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE)
    var at by remember { mutableStateOf(Offset(prefs.getFloat("tinyX", 0.02f), prefs.getFloat("tinyY", 0.02f))) }
    val pressed by rememberUpdatedState(press)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Box(
            Modifier.absoluteOffset {
                val s = 42.dp.toPx()
                IntOffset((at.x * (w - s)).roundToInt(), (at.y * (h - s)).roundToInt())
            }.size(42.dp)
                .pointerInput(w, h) {
                    detectDragGestures(
                        onDragEnd = { prefs.edit().putFloat("tinyX", at.x).putFloat("tinyY", at.y).apply() },
                    ) { c, d ->
                        c.consume()
                        val s = 42.dp.toPx()
                        at = Offset((at.x + d.x / (w - s)).coerceIn(0f, 1f), (at.y + d.y / (h - s)).coerceIn(0f, 1f))
                    }
                }
                .pointerInput(Unit) { detectTapGestures { pressed() } },
            Alignment.Center,
        ) {
            // the same shape and size as the full screen button in the circle
            Box(
                Modifier.size(42.dp).shadow(4.dp, CircleShape).background(BarColor, CircleShape).border(2.dp, Accent, CircleShape),
                Alignment.Center,
            ) { Icon(Icons.fullscreen, "إرجاع الشريط", Modifier.size(22.dp), tint = Accent) }
        }
    }
}
