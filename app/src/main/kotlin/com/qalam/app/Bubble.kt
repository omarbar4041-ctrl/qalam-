package com.qalam.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.qalam.app.core.Tool
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The app is laid out right to left; the bubble works in plain screen coordinates, so it is laid out left to right. */
@Composable
fun BoxScope.Bubble(
    tool: Tool, erasing: Boolean, color: Color, colors: List<Color>, tools: List<Triple<Tool, ImageVector, String>>,
    width: Float, onWidth: (Float) -> Unit,
    start: Offset, moved: (Offset) -> Unit,
    onTool: (Tool) -> Unit, onEraser: () -> Unit, onColor: (Color) -> Unit, onMore: () -> Unit,
    full: Boolean, onFull: () -> Unit,
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(Modifier.fillMaxSize()) {
        BubbleBody(tool, erasing, color, colors, tools, width, onWidth, start, moved, onTool, onEraser, onColor, onMore, full, onFull)
    }
}

/**
 * A small circle you can drag anywhere (its place is kept as a fraction of the screen, so it survives
 * turning the device). Tap it: the colours form a ring around it and the pens fan out beyond the ring,
 * towards the middle of the screen. Tap the pen that is already chosen to set its thickness.
 */
@Composable
private fun BoxScope.BubbleBody(
    tool: Tool, erasing: Boolean, color: Color, colors: List<Color>, tools: List<Triple<Tool, ImageVector, String>>,
    width: Float, onWidth: (Float) -> Unit,
    start: Offset, moved: (Offset) -> Unit,
    onTool: (Tool) -> Unit, onEraser: () -> Unit, onColor: (Color) -> Unit, onMore: () -> Unit,
    full: Boolean, onFull: () -> Unit,
) {
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val w = with(density) { config.screenWidthDp.dp.toPx() }
    val h = with(density) { config.screenHeightDp.dp.toPx() }
    var frac by remember {
        mutableStateOf(if (start.x in 0f..1f && start.y in 0f..1f) start else Offset(0.94f, 0.5f))
    }
    val size by rememberUpdatedState(Offset(w, h))
    val pos = Offset(frac.x * w, frac.y * h)
    var open by remember { mutableStateOf(false) }
    var sizing by remember { mutableStateOf(false) }
    val t by animateFloatAsState(if (open) 1f else 0f, label = "bubble")
    val toCentre = atan2(h / 2 - pos.y, w / 2 - pos.x)

    fun ring(radius: Dp, i: Int, n: Int): Offset {
        val angle = i * 2 * Math.PI / n - Math.PI / 2
        val r = with(density) { radius.toPx() } * t
        return Offset(pos.x + cos(angle).toFloat() * r, pos.y + sin(angle).toFloat() * r)
    }

    fun fan(radius: Dp, i: Int, n: Int): Offset {
        val angle = toCentre + Math.toRadians(-90.0 + 180.0 * (i + 0.5) / n)
        val r = with(density) { radius.toPx() } * t
        return Offset(pos.x + cos(angle).toFloat() * r, pos.y + sin(angle).toFloat() * r)
    }

    @Composable
    fun Item(centre: Offset, diameter: Dp, selected: Boolean, fill: Color, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
        Box(
            Modifier.align(Alignment.TopStart)
                .absoluteOffset { IntOffset(centre.x.roundToInt() - diameter.roundToPx() / 2, centre.y.roundToInt() - diameter.roundToPx() / 2) }
                .alpha(t).size(diameter).shadow(4.dp, CircleShape).background(fill, CircleShape)
                .border(if (selected) 3.dp else 1.dp, if (selected) Accent else Color.Black.copy(alpha = 0.12f), CircleShape)
                .clickable(onClick = onClick),
            Alignment.Center, content = content,
        )
    }

    if (open) Box(Modifier.fillMaxSize().onTouchOutside { open = false; sizing = false })

    if (t > 0.01f) {
        // colours: a full circle around the bubble
        val shown = colors.take(10)
        shown.forEachIndexed { i, c ->
            Item(ring(64.dp, i, shown.size + 1), 28.dp, c == color, c, { onColor(c); open = false; sizing = false }) {}
        }
        Item(ring(64.dp, shown.size, shown.size + 1), 28.dp, false, BarColor, { open = false; sizing = false; onMore() }) {
            Icon(Icons.plus, "ألوان أكثر", Modifier.size(16.dp), tint = BarContent)
        }
        // pens: an arc beyond the colours
        val pens = tools.size + 2
        tools.forEachIndexed { i, (kind, icon, name) ->
            val chosen = !erasing && kind == tool
            Item(fan(112.dp, i, pens), 38.dp, chosen, BarColor, { if (chosen) sizing = !sizing else { onTool(kind); sizing = false } }) {
                Icon(icon, name, Modifier.size(22.dp), tint = if (chosen) Accent else BarContent)
            }
        }
        Item(fan(112.dp, tools.size, pens), 38.dp, erasing, BarColor, { onEraser(); sizing = false }) {
            Icon(Icons.eraser, "ممحاة", Modifier.size(22.dp), tint = if (erasing) Accent else BarContent)
        }
        Item(fan(112.dp, tools.size + 1, pens), 38.dp, full, BarColor, { onFull(); open = false; sizing = false }) {
            Icon(Icons.fullscreen, "ملء الشاشة", Modifier.size(22.dp), tint = if (full) Accent else BarContent)
        }
    }

    if (open && sizing && !erasing) {
        val panelW = 220.dp
        val below = pos.y < h / 2
        Surface(
            Modifier.align(Alignment.TopStart).absoluteOffset {
                val x = (pos.x - panelW.toPx() / 2).coerceIn(8.dp.toPx(), (w - panelW.toPx() - 8.dp.toPx()).coerceAtLeast(8.dp.toPx()))
                val y = if (below) pos.y + 150.dp.toPx() else pos.y - 150.dp.toPx() - 56.dp.toPx()
                IntOffset(x.roundToInt(), y.coerceIn(8.dp.toPx(), (h - 64.dp.toPx()).coerceAtLeast(8.dp.toPx())).roundToInt())
            }.width(panelW),
            shape = RoundedCornerShape(28.dp), color = BarColor, contentColor = BarContent, shadowElevation = 10.dp,
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp), Alignment.Center) {
                    Box(Modifier.size((4 + width * 1.8f).dp).background(color, CircleShape))
                }
                Slider(width, onWidth, Modifier.weight(1f), valueRange = 0.5f..6f)
            }
        }
    }

    val half = 19.dp
    Box(
        Modifier.align(Alignment.TopStart)
            .absoluteOffset { IntOffset(pos.x.roundToInt() - half.roundToPx(), pos.y.roundToInt() - half.roundToPx()) }
            .size(half * 2).shadow(8.dp, CircleShape).background(color, CircleShape).border(3.dp, Color.White, CircleShape)
            .pointerInput(Unit) {
                detectDragGestures(onDragEnd = { moved(frac) }) { c, d ->
                    c.consume()
                    val m = 22.dp.toPx()
                    val (sw, sh) = size.let { it.x to it.y }
                    val x = (frac.x * sw + d.x).coerceIn(m, (sw - m).coerceAtLeast(m))
                    val y = (frac.y * sh + d.y).coerceIn(m, (sh - m).coerceAtLeast(m))
                    frac = Offset(x / sw, y / sh)
                }
            }
            .pointerInput(Unit) { detectTapGestures { open = !open; if (!open) sizing = false } },
        Alignment.Center,
    ) {
        val icon = if (erasing) Icons.eraser else tools.firstOrNull { it.first == tool }?.second
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = if (color.luminance() > 0.55f) Color.Black else Color.White)
    }
}

/**
 * Two strips on the left and right edges. Drag on one to move the current page around, in any
 * direction, while the pen stays exactly as it is. They never turn pages.
 */
@Composable
fun BoxScope.PanStrips(pan: (Float) -> Unit, fling: (Float) -> Unit, stop: () -> Unit) {
    @Composable
    fun Strip(modifier: Modifier) {
        Box(
            modifier.size(34.dp, 260.dp).pointerInput(Unit) {
                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                detectDragGestures(
                    onDragStart = { tracker.resetTracking(); stop() },
                    onDragEnd = { fling(tracker.calculateVelocity().y) },
                    onDragCancel = { fling(0f) },
                ) { c, d -> c.consume(); tracker.addPosition(c.uptimeMillis, c.position); pan(d.y) }
            },
            Alignment.Center,
        ) {
            Box(Modifier.size(5.dp, 80.dp).background(BarContent.copy(alpha = 0.25f), RoundedCornerShape(3.dp)))
        }
    }
    Strip(Modifier.align(Alignment.CenterStart))
    Strip(Modifier.align(Alignment.CenterEnd))
}

/** A clear layer behind a floating panel: touching it closes the panel without drawing. */
fun Modifier.onTouchOutside(close: () -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown().consume()
        close()
    }
}
