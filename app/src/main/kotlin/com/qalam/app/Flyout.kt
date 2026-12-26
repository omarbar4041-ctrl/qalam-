package com.qalam.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import kotlin.math.exp
import kotlin.math.ln

/**
 * The little strip that opens beside a tool: standing next to a standing bar (or the circle), lying under or
 * over a lying one. It always opens towards the middle of the screen and stays whole on it.
 */
@Composable
fun Flyout(upright: Boolean, content: @Composable () -> Unit) {
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 12.dp.roundToPx() }
    val place = remember(upright, gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val x: Int
                val y: Int
                if (upright) {
                    x = if (anchorBounds.center.x > windowSize.width / 2) anchorBounds.left - gap - popupContentSize.width else anchorBounds.right + gap
                    y = anchorBounds.center.y - popupContentSize.height / 2
                } else {
                    x = anchorBounds.center.x - popupContentSize.width / 2
                    y = if (anchorBounds.center.y > windowSize.height / 2) anchorBounds.top - gap - popupContentSize.height else anchorBounds.bottom + gap
                }
                return IntOffset(
                    x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                    y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
                )
            }
        }
    }
    Popup(popupPositionProvider = place) {
        Box(Modifier.padding(4.dp).panel(RoundedCornerShape(14.dp), BarColor, 4).padding(3.dp)) {
            if (upright) Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { content() }
            else Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) { content() }
        }
    }
}

/** One button of a strip. The chosen one is blue. */
@Composable
fun FlyKey(id: String, name: String, on: Boolean = false, soft: Boolean = false, faded: Boolean = false, press: () -> Unit) = Box(
    Modifier.padding(1.dp).size(34.dp).clip(RoundedCornerShape(9.dp))
        .background(if (on) Color(0xFF3B7CF6) else if (soft) BarContent.copy(alpha = 0.12f) else Color.Transparent)
        .clickable(onClick = press).semantics { contentDescription = name },
    Alignment.Center,
) {
    Image(BarArt.small(id, if (Ui.night) Color(0xFFD5D7E0) else Color(0xFF4A4D57), on), null, Modifier.size(21.dp), alpha = if (faded) 0.3f else 1f)
}

/** The eraser's size: a short track that fills with blue as it grows, on the same scale as the other size sliders. */
@Composable
fun FlySize(value: Float, range: ClosedFloatingPointRange<Float>, upright: Boolean, set: (Float) -> Unit) {
    val low = ln(range.start)
    val high = ln(range.endInclusive)
    val part = ((ln(value.coerceIn(range.start, range.endInclusive)) - low) / (high - low)).coerceIn(0f, 1f)
    val now by rememberUpdatedState(set)
    Box(
        Modifier.padding(4.dp).size(if (upright) 26.dp else 96.dp, if (upright) 96.dp else 26.dp)
            .background(BarContent.copy(alpha = 0.07f), RoundedCornerShape(10.dp))
            .semantics { contentDescription = L("حجم الممحاة") }
            .pointerInput(upright) {
                awaitEachGesture {
                    fun take(x: Float, y: Float) {
                        val at = (if (upright) y / size.height else x / size.width).coerceIn(0f, 1f)
                        now(exp(low + (high - low) * at))
                    }
                    var c = awaitFirstDown()
                    while (c.pressed) {
                        take(c.position.x, c.position.y)
                        c.consume()
                        c = awaitPointerEvent().changes.firstOrNull { it.id == c.id } ?: break
                    }
                }
            },
        Alignment.TopCenter,
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val wide = 7.dp.toPx()
            val from = if (upright) androidx.compose.ui.geometry.Offset(size.width / 2, 0f) else androidx.compose.ui.geometry.Offset(0f, size.height / 2)
            val end = if (upright) androidx.compose.ui.geometry.Offset(size.width / 2, size.height) else androidx.compose.ui.geometry.Offset(size.width, size.height / 2)
            val at = if (upright) androidx.compose.ui.geometry.Offset(size.width / 2, size.height * part) else androidx.compose.ui.geometry.Offset(size.width * part, size.height / 2)
            val round = androidx.compose.ui.graphics.StrokeCap.Round
            drawLine(Color(0x33888888), from, end, wide, round)
            drawLine(Color(0xFF3B7CF6), from, at, wide, round)
            drawCircle(Color.White, 7.dp.toPx(), at)
            drawCircle(Color(0x66888888), 7.dp.toPx(), at, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
    }
}
