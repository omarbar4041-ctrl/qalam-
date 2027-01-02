package com.qalam.app

import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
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

/** A flat surface with a hairline edge; [lift] is the faint shadow of the things that float over the page. */
fun Modifier.panel(shape: androidx.compose.ui.graphics.Shape, base: Color, lift: Int = 0): Modifier = this
    .shadow(lift.dp, shape)
    .background(base, shape)
    .border(1.dp, BarContent.copy(alpha = 0.10f), shape)

/** The six dots that are pulled to move something. */
@Composable
fun GripDots(modifier: Modifier = Modifier, upright: Boolean = false) = Canvas(modifier.size(if (upright) 22.dp else 16.dp, if (upright) 16.dp else 22.dp)) {
    val across = if (upright) 3 else 2
    val down = if (upright) 2 else 3
    for (i in 0 until across) for (j in 0 until down) {
        val at = Offset(size.width * (i + 0.5f) / across, size.height * (j + 0.5f) / down)
        drawCircle(if (Ui.night) Color(0xFF8D90A0) else Color(0xFFB9BCC6), 2.dp.toPx(), at)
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
            NavKey(Icons.plus, L("صفحة جديدة"), true, add)
            NavKey(Icons.previous, L("السابقة"), index > 0, previous)
            Box(
                Modifier.padding(3.dp).height(34.dp).widthIn(min = if (upright) 40.dp else 58.dp)
                    .border(2.dp, BarContent.copy(alpha = 0.7f), RoundedCornerShape(17.dp)).clip(RoundedCornerShape(17.dp))
                    .combinedClickable(onClick = pages, onLongClick = hide).padding(horizontal = 6.dp),
                Alignment.Center,
            ) { Text("${index + 1}/$count", color = BarContent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
            NavKey(Icons.next, L("التالية"), index < count - 1, next)
            Box(Modifier.size(38.dp).then(grip).semantics { contentDescription = L("تحريك شريط الصفحات") }, Alignment.Center) { GripDots(upright = upright) }
        }
        // the one holder keeps the grip alive while the bar turns from lying to standing
        Box(
            Modifier.absoluteOffset { IntOffset(left().roundToInt(), top().roundToInt()) }
                // measured with its margin, so it can never be pushed off the screen
                .onSizeChanged { size = it }
                .padding(6.dp)
                .panel(RoundedCornerShape(24.dp), BarColor, 3)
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
) { InkIcon(icon, name, Modifier.size(22.dp), BarContent.copy(alpha = if (enabled) 1f else 0.28f), null) }

/**
 * The knob at the right edge. It comes up while the page moves, and pulling it goes through the document:
 * its travel from top to bottom stands for the whole length, so a short pull is a short way.
 */
@Composable
fun ScrollKnob(
    at: State<Float?>, stamp: IntState, left: Boolean = false, start: () -> Unit, to: (Float) -> Unit, end: () -> Unit,
    /** What to show beside the handle while it is held. */
    label: () -> String,
) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val position = at.value
        val moved = stamp.intValue
        var held by remember { mutableStateOf(false) }
        var shown by remember { mutableStateOf(false) }
        var mine by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(moved, held) {
            if (moved == 0) return@LaunchedEffect
            shown = true
            if (!held) { kotlinx.coroutines.delay(800); shown = false }
        }
        val now by rememberUpdatedState(position)
        val begin by rememberUpdatedState(start)
        val go by rememberUpdatedState(to)
        val finish by rememberUpdatedState(end)
        if ((shown || held) && position != null) BoxWithConstraints(Modifier.fillMaxSize()) {
            val tall = 46.dp
            val room = constraints.maxHeight.toFloat()
            val here = if (held) mine else position
            Box(
                Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd).padding(horizontal = 4.dp)
                    .offset { IntOffset(0, (here * (room - tall.toPx()).coerceAtLeast(0f)).roundToInt()) }
                    .size(28.dp, tall)
                    .panel(RoundedCornerShape(14.dp), if (held) Accent else BarColor, 3)
                    .pointerInput(room) {
                        // held from the first touch, so a press alone already shows the page number
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            mine = now ?: 0f; held = true; begin()
                            try {
                                drag(down.id) { c ->
                                    val d = c.positionChange()
                                    c.consume()
                                    mine = (mine + d.y / (room - tall.toPx()).coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    go(mine)
                                }
                            } finally {
                                held = false; finish()
                            }
                        }
                    }
                    .semantics { contentDescription = L("اسحب للتنقل في الملف") },
                Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val tint = if (held) Color.White else BarContent
                    InkIcon(Icons.chevUp, null, Modifier.size(16.dp), tint, null)
                    Box(Modifier.size(11.dp, 2.dp).background(tint.copy(alpha = 0.45f), RoundedCornerShape(2.dp)))
                    InkIcon(Icons.chevDown, null, Modifier.size(16.dp), tint, null)
                }
            }
            if (held) Box(
                Modifier.align(if (left) Alignment.TopStart else Alignment.TopEnd).padding(horizontal = 44.dp)
                    .offset { IntOffset(0, (here * (room - tall.toPx()).coerceAtLeast(0f)).roundToInt()) }
                    .height(tall),
                Alignment.Center,
            ) {
                // read again as the page moves under the handle
                val text = remember(moved, here) { label() }
                // a small tag, level with the middle of the handle
                Box(Modifier.height(26.dp).panel(RoundedCornerShape(9.dp), Accent, 4).padding(horizontal = 9.dp), Alignment.Center) {
                    androidx.compose.material3.Text(text, color = Color.White, style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
