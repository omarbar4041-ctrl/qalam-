package com.qalam.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.qalam.app.core.Tool
import kotlin.math.roundToInt

/** A small movable circle; tap it to pick a pen or colour without going to the toolbar. */
@Composable
fun BoxScope.Bubble(
    tool: Tool, color: Color, colors: List<Color>, tools: List<Triple<Tool, ImageVector, String>>,
    onTool: (Tool) -> Unit, onColor: (Color) -> Unit,
) {
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.align(Alignment.CenterStart).absoluteOffset { IntOffset(x.roundToInt(), y.roundToInt()) }.padding(8.dp),
        Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(40.dp).shadow(6.dp, CircleShape).background(Color.White, CircleShape).border(2.dp, Accent, CircleShape).padding(5.dp)
                .background(color, CircleShape)
                .pointerInput(Unit) { detectDragGestures { c, d -> c.consume(); x += d.x; y += d.y } }
                .pointerInput(Unit) { detectTapGestures { open = !open } }
        )
        if (open) Surface(shape = MaterialTheme.shapes.large, shadowElevation = 8.dp, color = BarColor) {
            Column(Modifier.padding(6.dp).width(184.dp), Arrangement.spacedBy(6.dp)) {
                tools.chunked(5).forEach { row ->
                    Row {
                        row.forEach { (t, icon, name) ->
                            Box(
                                Modifier.size(34.dp).clickable { onTool(t) }
                                    .background(if (t == tool) Accent else Color.Transparent, MaterialTheme.shapes.small),
                                Alignment.Center,
                            ) { Icon(icon, name, Modifier.size(20.dp), tint = if (t == tool) Color.White else BarContent) }
                        }
                    }
                }
                colors.chunked(6).forEach { row ->
                    Row {
                        row.forEach { c ->
                            Box(Modifier.size(30.dp).clickable { onColor(c) }.padding(3.dp)
                                .border(if (c == color) 3.dp else 1.dp, if (c == color) Accent else Color.Gray, CircleShape)
                                .padding(2.dp).background(c, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

/** A thin tab on the edge: swipe on it to turn pages, tap it for the page list. */
@Composable
fun BoxScope.FlipStrip(flip: (Int) -> Unit, tap: () -> Unit) {
    var sum by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.align(Alignment.BottomEnd).padding(10.dp).size(110.dp, 44.dp)
            .background(BarColor.copy(alpha = 0.55f), MaterialTheme.shapes.large)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { sum = 0f }) { c, d ->
                    c.consume()
                    sum += d
                    // like turning the page of an Arabic book: drag to the right for the next page
                    if (sum > 70f) { flip(1); sum = 0f } else if (sum < -70f) { flip(-1); sum = 0f }
                }
            }
            .pointerInput(Unit) { detectTapGestures { tap() } },
        Alignment.Center,
    ) { Text("⇄ صفحات", color = BarContent, style = MaterialTheme.typography.labelMedium) }
}
