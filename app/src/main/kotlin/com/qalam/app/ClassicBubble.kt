package com.qalam.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.qalam.app.core.Tool
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Which design the circle wears, remembered between launches. */
object CircleLook {
    var classic by mutableStateOf(false)
        private set
    private var loaded = false

    private fun prefs(context: android.content.Context) = context.getSharedPreferences("circleLook", android.content.Context.MODE_PRIVATE)

    fun load(context: android.content.Context) {
        if (loaded) return
        loaded = true
        classic = prefs(context).getBoolean("classic", false)
    }

    fun choose(context: android.content.Context, old: Boolean) {
        loaded = true
        classic = old
        prefs(context).edit().putBoolean("classic", old).apply()
    }
}

/** The earlier design of the circle (up to v1.10): the colours in a ring and the pens beyond it. */
@Composable
fun BoxScope.ClassicBubble(
    tool: Tool, erasing: Boolean, color: Color, colors: List<Color>, tools: List<Triple<Tool, ImageVector, String>>,
    width: Float, onWidth: (Float) -> Unit,
    start: Offset, moved: (Offset) -> Unit,
    onTool: (Tool) -> Unit, onEraser: () -> Unit, onColor: (Color) -> Unit, onMore: () -> Unit,
    full: Boolean, onFull: () -> Unit,
    /** 0: one circle with the colours around it and the pens beyond. 1: only pens and thickness. 2: only colours. */
    mode: Int = 0,
    /** Which circle is open (0: none), shared by both circles so that opening one closes the other. */
    openSlot: Int = 0, onOpenSlot: (Int) -> Unit = {},
    home: Offset = Offset(0.94f, 0.5f),
    /** The colour each pen last wrote with. */
    penColor: (Tool) -> Color = { color },
    /** The bar's own buttons, shown in the circle too, so both always look and act the same. */
    extras: List<String> = emptyList(), extra: @Composable (String) -> Unit = {},
    /** A colour was held down: ask whether to delete it. */
    onForget: (Color) -> Unit = {},
    /** False outside the app, where there is no full screen to switch to. */
    screen: Boolean = true,
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    // the real size of the screen area, so a thrown circle bounces exactly at its edges
    BoxWithConstraints(Modifier.fillMaxSize()) {
        ClassicBody(
            constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(),
            tool, erasing, color, colors, tools, width, onWidth, start, moved, onTool, onEraser, onColor, onMore, full, onFull,
            mode, openSlot, onOpenSlot, home, penColor, extras, extra, onForget, screen,
        )
    }
}

/**
 * A small circle you can drag anywhere (its place is kept as a fraction of the screen, so it survives
 * turning the device). Tap it: the colours form a ring around it and the pens fan out beyond the ring,
 * towards the middle of the screen. Tap the pen that is already chosen to set its thickness.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BoxScope.ClassicBody(
    w: Float, h: Float,
    tool: Tool, erasing: Boolean, color: Color, colors: List<Color>, tools: List<Triple<Tool, ImageVector, String>>,
    width: Float, onWidth: (Float) -> Unit,
    start: Offset, moved: (Offset) -> Unit,
    onTool: (Tool) -> Unit, onEraser: () -> Unit, onColor: (Color) -> Unit, onMore: () -> Unit,
    full: Boolean, onFull: () -> Unit,
    mode: Int, openSlot: Int, onOpenSlot: (Int) -> Unit, home: Offset, penColor: (Tool) -> Color,
    extras: List<String>, extra: @Composable (String) -> Unit, onForget: (Color) -> Unit, screen: Boolean,
) {
    val density = LocalDensity.current
    var frac by remember {
        mutableStateOf(if (start.x in 0f..1f && start.y in 0f..1f) start else home)
    }
    val size by rememberUpdatedState(Offset(w, h))
    val pos = Offset(frac.x * w, frac.y * h)
    // the circle's own number is its mode (1 pens, 2 colours), 3 when it is the only one
    val slot = if (mode == 0) 3 else mode
    val open = openSlot == slot
    fun setOpen(value: Boolean) = onOpenSlot(if (value) slot else 0)
    var sizing by remember { mutableStateOf(false) }
    val openNow by rememberUpdatedState(open)
    LaunchedEffect(open) { if (!open) sizing = false }
    val t by animateFloatAsState(if (open) 1f else 0f, label = "bubble")
    val scope = rememberCoroutineScope()
    var flight by remember { mutableStateOf<Job?>(null) }
    val saveAt by rememberUpdatedState(moved)

    /** Lets a thrown circle fly on, bouncing off the edges and slowing until it rests. */
    fun throwIt(vx0: Float, vy0: Float) {
        val dp = density.density
        // a gentle release just leaves the circle where it was put
        if (hypot(vx0, vy0) < 500f * dp) { saveAt(frac); return }
        flight = scope.launch {
            var vx = vx0
            var vy = vy0
            var last = withFrameNanos { it }
            while (hypot(vx, vy) > 60f * dp) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                val m = 25f * dp
                val sw = size.x
                val sh = size.y
                val right = (sw - m).coerceAtLeast(m)
                val bottom = (sh - m).coerceAtLeast(m)
                var x = frac.x * sw + vx * dt
                var y = frac.y * sh + vy * dt
                // each knock keeps most of the speed, like a ball
                if (x < m) { x = m; vx = abs(vx) * 0.82f }
                if (x > right) { x = right; vx = -abs(vx) * 0.82f }
                if (y < m) { y = m; vy = abs(vy) * 0.82f }
                if (y > bottom) { y = bottom; vy = -abs(vy) * 0.82f }
                val slow = exp(-1.1f * dt)
                vx *= slow
                vy *= slow
                frac = Offset(x / sw, y / sh)
            }
            saveAt(frac)
        }
    }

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
    fun Item(centre: Offset, diameter: Dp, selected: Boolean, fill: Color, onClick: () -> Unit, onHold: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
        Box(
            Modifier.align(Alignment.TopStart)
                .absoluteOffset { IntOffset(centre.x.roundToInt() - diameter.roundToPx() / 2, centre.y.roundToInt() - diameter.roundToPx() / 2) }
                .alpha(t).size(diameter).shadow(2.dp, CircleShape).background(fill, CircleShape)
                .border(if (selected) 3.dp else if (fill == BarColor) 1.dp else 1.5.dp, if (selected) Accent else if (fill == BarColor) BarContent.copy(alpha = 0.12f) else Color.White, CircleShape)
                .combinedClickable(onClick = onClick, onLongClick = onHold),
            Alignment.Center, content = content,
        )
    }

    if (open) Box(Modifier.fillMaxSize().onTouchOutside { setOpen(false); sizing = false })

    if (t > 0.01f) {
        if (mode != 1) {
            // colours: a full circle around the bubble
            // the newest are at the end, so a colour just added is always among them
            val shown = colors.takeLast(if (mode == 2) 18 else 15)
            val around = if (mode == 2) 62.dp else 56.dp
            // with many colours the dots get smaller, so they stay side by side
            val dotSize = minOf(30.dp, around * (2f * Math.PI.toFloat() / (shown.size + 1)) - 1.dp)
            shown.forEachIndexed { i, c ->
                Item(ring(around, i, shown.size + 1), dotSize, c == color, c, { onColor(c); setOpen(false); sizing = false }, { onForget(c) }) {}
            }
            Item(ring(around, shown.size, shown.size + 1), dotSize, false, BarColor, { setOpen(false); sizing = false; onMore() }) {
                Icon(Icons.plus, L("ألوان أكثر"), Modifier.size(16.dp), tint = BarContent)
            }
        }
        if (mode != 2) {
            // pens: an arc beyond the colours (or close to the circle, when the colours have a circle of their own)
            val pens = tools.size + extras.size + if (screen) 1 else 0
            // wide enough that the buttons do not sit on each other
            // (half a circle holds them, a hair apart; never closer in than the ring of colours)
            val reach = maxOf(if (mode == 1) 62.dp else 88.dp, (pens * 35f / Math.PI.toFloat()).dp)
            tools.forEachIndexed { i, (kind, icon, name) ->
                val chosen = !erasing && kind == tool
                Item(fan(reach, i, pens), 34.dp, chosen, BarColor, { if (chosen) sizing = !sizing else { onTool(kind); sizing = false } }) {
                    val art = BarArt.of(icon, penColor(kind), BarContent, false)
                    if (art != null) androidx.compose.foundation.Image(art, name, Modifier.size(26.dp))
                    else InkIcon(icon, name, Modifier.size(25.dp), ink = if (Ui.mono) null else penColor(kind), tint = BarContent)
                }
            }
            extras.forEachIndexed { i, id ->
                Item(fan(reach, tools.size + i, pens), 34.dp, false, BarColor, {}) { extra(id) }
            }
            if (screen) Item(fan(reach, tools.size + extras.size, pens), 34.dp, full, BarColor, { onFull(); setOpen(false); sizing = false }) {
                Icon(Icons.fullscreen, L("ملء الشاشة"), Modifier.size(22.dp), tint = if (full) Accent else BarContent)
            }
        }
    }

    if (open && sizing && !erasing && mode != 2) {
        val panelW = 220.dp
        val below = pos.y < h / 2
        Surface(
            Modifier.align(Alignment.TopStart).absoluteOffset {
                val x = (pos.x - panelW.toPx() / 2).coerceIn(8.dp.toPx(), (w - panelW.toPx() - 8.dp.toPx()).coerceAtLeast(8.dp.toPx()))
                val gap = 135.dp.toPx()
                val y = if (below) pos.y + gap else pos.y - gap - 56.dp.toPx()
                IntOffset(x.roundToInt(), y.coerceIn(8.dp.toPx(), (h - 64.dp.toPx()).coerceAtLeast(8.dp.toPx())).roundToInt())
            }.width(panelW),
            shape = RoundedCornerShape(28.dp), color = BarColor, contentColor = BarContent, shadowElevation = 10.dp,
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp), Alignment.Center) {
                    Box(Modifier.size(sizeDot(width, 3f, 28f).dp).background(color, CircleShape))
                }
                SizeSlider(width, onWidth, PEN_SIZES, Modifier.weight(1f), color)
            }
        }
    }

    val half = 23.dp
    Box(
        Modifier.align(Alignment.TopStart)
            .absoluteOffset { IntOffset(pos.x.roundToInt() - half.roundToPx(), pos.y.roundToInt() - half.roundToPx()) }
            .size(half * 2)
            // inside the app only: outside it the circle has its own window
            .then(if (screen) Modifier.noWriting() else Modifier)
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                var total = Offset.Zero
                var still = false
                detectDragGestures(
                    onDragStart = { still = Guard.writing; flight?.cancel(); tracker.resetTracking(); total = Offset.Zero },
                    onDragEnd = onDragEnd@{
                        if (still) return@onDragEnd
                        val v = tracker.calculateVelocity()
                        val most = 5000.dp.toPx()
                        throwIt(v.x.coerceIn(-most, most), v.y.coerceIn(-most, most))
                    },
                    onDragCancel = { saveAt(frac) },
                ) { c, d ->
                    c.consume()
                    if (still) return@detectDragGestures
                    // measured from the finger's own path, because the circle moves under it
                    total += d
                    tracker.addPosition(c.uptimeMillis, total)
                    val m = 25.dp.toPx()
                    val (sw, sh) = size.let { it.x to it.y }
                    val x = (frac.x * sw + d.x).coerceIn(m, (sw - m).coerceAtLeast(m))
                    val y = (frac.y * sh + d.y).coerceIn(m, (sh - m).coerceAtLeast(m))
                    frac = Offset(x / sw, y / sh)
                }
            }
            .pointerInput(Unit) {
                var caught = false
                detectTapGestures(
                    onPress = {
                        // touching a flying circle catches it instead of opening it
                        caught = flight?.isActive == true
                        if (caught) { flight?.cancel(); saveAt(frac) }
                    },
                    onTap = { if (!caught && !Guard.writing) { setOpen(!openNow); sizing = false } },
                )
            },
        Alignment.Center,
    ) {
        // a dot of the pen's own colour, growing with the thickness of its line
        val dot = sizeDot(width, 30f, 44f).dp
        // a thin white rim round the colour
        Box(Modifier.size(dot).shadow(2.dp, CircleShape).background(color, CircleShape).border(1.7.dp, Color.White, CircleShape))
        if (mode != 2) {
            val icon = if (erasing) Icons.eraser else tools.firstOrNull { it.first == tool }?.second
            val ink = if (color.luminance() > 0.55f) Color.Black else Color.White
            if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint = ink)
        }
    }
}

/** How wide to show a pen of [width]: from [small] for the finest to [large] for the thickest. */
private fun sizeDot(width: Float, small: Float, large: Float): Float {
    val t = ((width - PEN_SIZES.start) / (PEN_SIZES.endInclusive - PEN_SIZES.start)).coerceIn(0f, 1f)
    // the square root gives the fine sizes, where most writing is done, a change that can be seen
    return small + (large - small) * kotlin.math.sqrt(t)
}

