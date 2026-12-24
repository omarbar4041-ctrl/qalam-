package com.qalam.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** A raised key: lighter on top, darker below, throwing a soft shadow. */
fun Modifier.raised(shape: androidx.compose.ui.graphics.Shape, base: Color, depth: Int = 4): Modifier = this
    .shadow(depth.dp, shape)
    .background(Brush.verticalGradient(listOf(lerp(base, Color.White, if (Ui.night) 0.10f else 0.9f), lerp(base, Color.Black, 0.07f))), shape)
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (Ui.night) 0.18f else 0.95f), Color.Black.copy(alpha = 0.16f))), shape)

/** The six dots that are pulled to move something. */
@Composable
fun GripDots(modifier: Modifier = Modifier, upright: Boolean = false) = Canvas(modifier.size(if (upright) 22.dp else 16.dp, if (upright) 16.dp else 22.dp)) {
    val across = if (upright) 3 else 2
    val down = if (upright) 2 else 3
    for (i in 0 until across) for (j in 0 until down) {
        val at = Offset(size.width * (i + 0.5f) / across, size.height * (j + 0.5f) / down)
        drawCircle(Color.Black.copy(alpha = 0.18f), 2.4.dp.toPx(), at + Offset(0f, 1.dp.toPx()))
        drawCircle(if (Ui.night) Color(0xFF8D90A0) else Color(0xFFB9BCC6), 2.4.dp.toPx(), at)
    }
}

/**
 * The page bar: add a page, the one before, the number, the one after. It lives on its own, is pulled by
 * its dots to anywhere, and stands upright when it is brought to the right or left edge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PageNav(
    index: Int, count: Int,
    add: () -> Unit, previous: () -> Unit, next: () -> Unit, pages: () -> Unit, hide: () -> Unit,
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    val prefs = LocalContext.current.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE)
    var at by remember { mutableStateOf(Offset(prefs.getFloat("navX", 0.5f), prefs.getFloat("navY", 0.97f))) }
    /** 0 lying down, 2 at the left edge, 3 at the right edge. */
    var side by remember { mutableIntStateOf(prefs.getInt("navSide", 0)) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        fun left() = when (side) { 2 -> 0f; 3 -> (w - size.width).coerceAtLeast(0f); else -> at.x * (w - size.width).coerceAtLeast(0f) }
        fun top() = at.y * (h - size.height).coerceAtLeast(0f)
        val upright = side != 0

        val grip = Modifier
            .pointerInput(w, h) {
                var finger = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        finger = Offset(left() + size.width / 2f, top() + size.height / 2f)
                        if (side != 0) at = Offset(if (side == 2) 0f else 1f, at.y)
                    },
                    onDragEnd = { prefs.edit().putFloat("navX", at.x).putFloat("navY", at.y).putInt("navSide", side).apply() },
                ) { c, d ->
                    c.consume()
                    finger += d
                    // near an edge it takes that edge's side; the shape changes without letting go
                    val edge = 70.dp.toPx()
                    side = when {
                        finger.x < edge -> 2
                        finger.x > w - edge -> 3
                        else -> 0
                    }
                    at = Offset(
                        ((finger.x - size.width / 2f) / (w - size.width).coerceAtLeast(1f)).coerceIn(0f, 1f),
                        ((finger.y - size.height / 2f) / (h - size.height).coerceAtLeast(1f)).coerceIn(0f, 1f),
                    )
                }
            }
            .pointerInput(Unit) { detectTapGestures(onLongPress = { hide() }) }

        val items: @Composable () -> Unit = {
            NavKey(Icons.plus, "صفحة جديدة", true, add)
            NavKey(Icons.previous, "السابقة", index > 0, previous)
            Box(
                Modifier.padding(3.dp).height(34.dp).widthIn(min = if (upright) 40.dp else 58.dp)
                    .raised(RoundedCornerShape(17.dp), BarColor, 2).clip(RoundedCornerShape(17.dp))
                    .combinedClickable(onClick = pages, onLongClick = hide).padding(horizontal = 6.dp),
                Alignment.Center,
            ) { Text("${index + 1}/$count", color = BarContent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
            NavKey(Icons.next, "التالية", index < count - 1, next)
            Box(Modifier.size(38.dp).then(grip).semantics { contentDescription = "حرّك شريط الصفحات" }, Alignment.Center) { GripDots(upright = upright) }
        }
        // the one holder keeps the grip alive while the bar turns from lying to standing
        Box(
            Modifier.absoluteOffset { IntOffset(left().roundToInt(), top().roundToInt()) }
                // measured with its margin, so it can never be pushed off the screen
                .onSizeChanged { size = it }
                .padding(6.dp)
                .raised(RoundedCornerShape(24.dp), BarColor, 8)
                .padding(4.dp),
        ) { Turning(upright, items) }
    }
}

/** A row or a column of the same children, without building them again when it turns. */
@Composable
fun Turning(upright: Boolean, content: @Composable () -> Unit) = androidx.compose.ui.layout.Layout(content) { children, constraints ->
    val placed = children.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
    val width = if (upright) placed.maxOf { it.width } else placed.sumOf { it.width }
    val height = if (upright) placed.sumOf { it.height } else placed.maxOf { it.height }
    layout(width, height) {
        var at = 0
        placed.forEach {
            if (upright) { it.place((width - it.width) / 2, at); at += it.height }
            else { it.place(at, (height - it.height) / 2); at += it.width }
        }
    }
}

@Composable
private fun NavKey(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, enabled: Boolean, press: () -> Unit) = Box(
    Modifier.size(40.dp).clip(CircleShape).clickable(enabled = enabled, onClick = press),
    Alignment.Center,
) { Solid(icon, name, Modifier.size(22.dp), BarContent.copy(alpha = if (enabled) 1f else 0.28f), null) }

/** An icon that stands off the surface: a shadow under it, and light falling on it from above. */
@Composable
fun Solid(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String?, modifier: Modifier, tint: Color, ink: Color?) = Box(modifier) {
    InkIcon(icon, null, Modifier.fillMaxSize().offset(0.8.dp, 1.6.dp).alpha(0.28f * tint.alpha), Color.Black, ink?.let { Color.Black })
    InkIcon(
        icon, name,
        Modifier.fillMaxSize()
            .graphicsLayerOffscreen()
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent, Color.Black.copy(alpha = 0.30f))),
                    blendMode = BlendMode.SrcAtop,
                )
            },
        tint, ink,
    )
}

private fun Modifier.graphicsLayerOffscreen() = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)

/**
 * The knob at the right edge. It comes up while the page moves, and pulling it goes through the document:
 * its travel from top to bottom stands for the whole length, so a short pull is a short way.
 */
@Composable
fun ScrollKnob(at: State<Float?>, stamp: IntState, start: () -> Unit, to: (Float) -> Unit, end: () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val position = at.value
        val moved = stamp.intValue
        var held by remember { mutableStateOf(false) }
        var shown by remember { mutableStateOf(false) }
        var mine by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(moved, held) {
            if (moved == 0) return@LaunchedEffect
            shown = true
            if (!held) { kotlinx.coroutines.delay(2500); shown = false }
        }
        val now by rememberUpdatedState(position)
        val begin by rememberUpdatedState(start)
        val go by rememberUpdatedState(to)
        val finish by rememberUpdatedState(end)
        if ((shown || held) && position != null) BoxWithConstraints(Modifier.fillMaxSize()) {
            val tall = 66.dp
            val room = constraints.maxHeight.toFloat()
            val here = if (held) mine else position
            Box(
                Modifier.align(Alignment.TopEnd).padding(end = 4.dp)
                    .offset { IntOffset(0, (here * (room - tall.toPx()).coerceAtLeast(0f)).roundToInt()) }
                    .size(42.dp, tall)
                    .raised(RoundedCornerShape(21.dp), if (held) Accent else BarColor, 8)
                    .pointerInput(room) {
                        detectDragGestures(
                            onDragStart = { mine = now ?: 0f; held = true; begin() },
                            onDragEnd = { held = false; finish() },
                            onDragCancel = { held = false; finish() },
                        ) { c, d ->
                            c.consume()
                            mine = (mine + d.y / (room - tall.toPx()).coerceAtLeast(1f)).coerceIn(0f, 1f)
                            go(mine)
                        }
                    }
                    .semantics { contentDescription = "اسحب للتنقل في الملف" },
                Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val tint = if (held) Color.White else BarContent
                    Solid(Icons.chevUp, null, Modifier.size(22.dp), tint, null)
                    Box(Modifier.size(16.dp, 3.dp).background(tint.copy(alpha = 0.45f), RoundedCornerShape(2.dp)))
                    Solid(Icons.chevDown, null, Modifier.size(22.dp), tint, null)
                }
            }
        }
    }
