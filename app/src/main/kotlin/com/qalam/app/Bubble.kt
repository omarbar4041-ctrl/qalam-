package com.qalam.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.qalam.app.core.Tool
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A small circle you can drag anywhere. Tap it and the pens fan out in an arc around it,
 * with the colours in a second arc behind them. The arcs always open towards the middle of the screen.
 */
/** The app is laid out right to left; the bubble works in plain screen coordinates, so it is laid out left to right. */
@Composable
fun BoxScope.Bubble(
    tool: Tool, erasing: Boolean, color: Color, colors: List<Color>, tools: List<Triple<Tool, ImageVector, String>>,
    start: Offset, moved: (Offset) -> Unit,
    onTool: (Tool) -> Unit, onEraser: () -> Unit, onColor: (Color) -> Unit, onMore: () -> Unit,
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(Modifier.fillMaxSize()) {
        BubbleBody(tool, erasing, color, colors, tools, start, moved, onTool, onEraser, onColor, onMore)
    }
}

@Composable
private fun BoxScope.BubbleBody(
    tool: Tool, erasing: Boolean, color: Color, colors: List<Color>, tools: List<Triple<Tool, ImageVector, String>>,
    start: Offset, moved: (Offset) -> Unit,
    onTool: (Tool) -> Unit, onEraser: () -> Unit, onColor: (Color) -> Unit, onMore: () -> Unit,
) {
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val w = with(density) { config.screenWidthDp.dp.toPx() }
    val h = with(density) { config.screenHeightDp.dp.toPx() }
    var pos by remember {
        mutableStateOf(if (start.x < 0f) Offset(w - with(density) { 44.dp.toPx() }, h / 2) else start)
    }
    var open by remember { mutableStateOf(false) }
    val t by animateFloatAsState(if (open) 1f else 0f, label = "bubble")
    val side = if (pos.x < w / 2) 1f else -1f

    fun at(radius: Dp, i: Int, n: Int): Offset {
        val angle = Math.toRadians(-90.0 + 180.0 * (i + 0.5) / n)
        val r = with(density) { radius.toPx() } * t
        return Offset(pos.x + side * cos(angle).toFloat() * r, pos.y + sin(angle).toFloat() * r)
    }

    @Composable
    fun Item(centre: Offset, size: Dp, selected: Boolean, fill: Color, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
        Box(
            Modifier.align(Alignment.TopStart)
                .absoluteOffset { IntOffset(centre.x.roundToInt() - size.roundToPx() / 2, centre.y.roundToInt() - size.roundToPx() / 2) }
                .alpha(t).size(size).shadow(4.dp, CircleShape).background(fill, CircleShape)
                .border(if (selected) 3.dp else 1.dp, if (selected) Accent else Color.Black.copy(alpha = 0.12f), CircleShape)
                .clickable(onClick = onClick),
            Alignment.Center, content = content,
        )
    }

    if (t > 0.01f) {
        val pens = tools.size + 1
        tools.forEachIndexed { i, (kind, icon, name) ->
            Item(at(80.dp, i, pens), 38.dp, !erasing && kind == tool, BarColor, { onTool(kind) }) {
                Icon(icon, name, Modifier.size(22.dp), tint = if (!erasing && kind == tool) Accent else BarContent)
            }
        }
        Item(at(80.dp, tools.size, pens), 38.dp, erasing, BarColor, onEraser) {
            Icon(Icons.eraser, "ممحاة", Modifier.size(22.dp), tint = if (erasing) Accent else BarContent)
        }
        val shown = colors.take(9)
        shown.forEachIndexed { i, c ->
            Item(at(132.dp, i, shown.size + 1), 32.dp, c == color, c, { onColor(c); open = false }) {}
        }
        Item(at(132.dp, shown.size, shown.size + 1), 32.dp, false, BarColor, { open = false; onMore() }) {
            Icon(Icons.plus, "ألوان أكثر", Modifier.size(18.dp), tint = BarContent)
        }
    }

    val half = 24.dp
    Box(
        Modifier.align(Alignment.TopStart)
            .absoluteOffset { IntOffset(pos.x.roundToInt() - half.roundToPx(), pos.y.roundToInt() - half.roundToPx()) }
            .size(half * 2).shadow(8.dp, CircleShape).background(color, CircleShape).border(3.dp, Color.White, CircleShape)
            .pointerInput(Unit) {
                detectDragGestures(onDragEnd = { moved(pos) }) { c, d ->
                    c.consume()
                    val m = 24.dp.toPx()
                    val edge = 150.dp.toPx()
                    pos = Offset(
                        (pos.x + d.x).coerceIn(m, (w - m).coerceAtLeast(m)),
                        (pos.y + d.y).coerceIn(minOf(edge, h / 2), maxOf(h - edge, h / 2)),
                    )
                }
            }
            .pointerInput(Unit) { detectTapGestures { open = !open } },
        Alignment.Center,
    ) {
        val icon = if (erasing) Icons.eraser else tools.firstOrNull { it.first == tool }?.second
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = if (color.luminance() > 0.55f) Color.Black else Color.White)
    }
}

/**
 * Two small, very sensitive strips on the left and right edges. A short swipe turns the page and
 * never touches the pen, so the other hand can flip while the pen stays ready.
 */
@Composable
fun BoxScope.FlipStrips(flip: (Int) -> Unit) {
    val haptic = LocalHapticFeedback.current
    @Composable
    fun Strip(modifier: Modifier, tapDirection: Int) {
        var sum by remember { mutableFloatStateOf(0f) }
        Box(
            modifier.size(30.dp, 190.dp)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(onDragStart = { sum = 0f }) { c, d ->
                        c.consume()
                        sum += d
                        // dragging right goes to the next page, like pulling a page across an Arabic book
                        if (sum > 24f) { flip(1); sum = 0f; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        else if (sum < -24f) { flip(-1); sum = 0f; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    }
                }
                .pointerInput(Unit) { detectTapGestures { flip(tapDirection); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } },
            Alignment.Center,
        ) {
            Box(Modifier.size(4.dp, 64.dp).background(BarContent.copy(alpha = 0.22f), RoundedCornerShape(2.dp)))
        }
    }
    Strip(Modifier.align(Alignment.CenterStart), -1)
    Strip(Modifier.align(Alignment.CenterEnd), 1)
}
