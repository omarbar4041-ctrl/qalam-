package com.qalam.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.addPathNodes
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
import kotlin.math.exp
import kotlin.math.hypot
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
    CircleLook.load(androidx.compose.ui.platform.LocalContext.current)
    if (CircleLook.classic) ClassicBubble(
        tool, erasing, color, colors, tools, width, onWidth, start, moved, onTool, onEraser, onColor, onMore, full, onFull,
        mode, openSlot, onOpenSlot, home, penColor, extras, extra, onForget, screen,
    ) else
    // the real size of the screen area, so a thrown circle bounces exactly at its edges
    BoxWithConstraints(Modifier.fillMaxSize()) {
        BubbleBody(
            constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(),
            tool, erasing, color, colors, tools, width, onWidth, start, moved, onTool, onEraser, onColor, onMore, full, onFull,
            mode, openSlot, onOpenSlot, home, penColor, extras, extra, onForget, screen,
        )
    }
}

/**
 * A small circle you can drag anywhere (its place is kept as a fraction of the screen, so it survives
 * turning the device). It shows the pen in hand, in its colour. Tap it: the same pen appears around it
 * in each of its colours, with a star to add more (tap the chosen colour to set the thickness). Tap the
 * circle again: the colours give way to the other tools. A third tap closes it.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BoxScope.BubbleBody(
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
    // 1: the pen in its colours, 2: the other tools
    var stage by remember { mutableIntStateOf(1) }
    val stageNow by rememberUpdatedState(stage)
    LaunchedEffect(open) { if (!open) { sizing = false } }
    // the little circles spring out again whenever the ring changes
    val pop = remember { Animatable(1f) }
    LaunchedEffect(stage) { pop.snapTo(0.6f); pop.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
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

    /**
     * Places [n] circles of [diameter] round the bubble: all the way round when there is room, and along
     * the open side when it sits near an edge, moving further out until they no longer touch each other.
     */
    fun place(n: Int, diameter: Dp, base: Dp): Pair<List<Offset>, Float> = with(density) {
        val edge = diameter.toPx() / 2 + 3.dp.toPx()
        val apart = diameter.toPx() + 2.dp.toPx()
        var r = base.toPx()
        var from = -90.0
        var step = 360.0 / n
        for (attempt in 0 until 40) {
            val spot = ringSpot(n, r, apart, pos.x - edge, w - edge - pos.x, pos.y - edge, h - edge - pos.y)
            if (spot != null) { from = spot.first; step = spot.second; break }
            r += 8.dp.toPx()
        }
        val reach = r * t * pop.value
        List(n) { i ->
            val a = Math.toRadians(from + step * i)
            Offset(pos.x + cos(a).toFloat() * reach, pos.y + sin(a).toFloat() * reach)
        } to r
    }

    @Composable
    fun Item(centre: Offset, diameter: Dp, selected: Boolean, fill: Color, onClick: () -> Unit, onHold: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
        Box(
            Modifier.align(Alignment.TopStart)
                .absoluteOffset { IntOffset(centre.x.roundToInt() - diameter.roundToPx() / 2, centre.y.roundToInt() - diameter.roundToPx() / 2) }
                .alpha(t).size(diameter)
                .then(if (fill == Glass) Modifier else Modifier.shadow(2.dp, CircleShape))
                .background(fill, CircleShape)
                .border(if (selected) 2.5.dp else 1.dp, if (selected) Accent else if (fill == Glass) Color.Black.copy(alpha = 0.14f) else BarContent.copy(alpha = 0.12f), CircleShape)
                .combinedClickable(onClick = onClick, onLongClick = onHold),
            Alignment.Center, content = content,
        )
    }

    if (open) Box(Modifier.fillMaxSize().onTouchOutside { setOpen(false); sizing = false })

    // how far out the ring ended up, so the thickness slider can stand clear of it
    var ringRadius = with(density) { 56.dp.toPx() }

    if (t > 0.01f) {
        if (mode == 2 || (mode == 0 && stage == 1)) {
            // the pen in hand, once in each colour; the newest are at the end, so a colour just added is always among them
            val shown = colors.takeLast(12)
            val (spots, r) = place(shown.size + 1, 32.dp, 46.dp)
            ringRadius = r
            Item(spots[0], 32.dp, false, Glass, { setOpen(false); sizing = false; onMore() }) {
                Icon(Icons.star, L("ألوان أكثر"), Modifier.size(18.dp), tint = Color(0xFF3D4460))
            }
            shown.forEachIndexed { i, c ->
                val chosen = !erasing && c == color
                Item(spots[i + 1], 32.dp, chosen, Glass, {
                    if (chosen) sizing = !sizing else { onColor(c); setOpen(false); sizing = false }
                }, { onForget(c) }) {
                    PenGlyph(tool, c, width, Modifier.size(23.dp))
                }
            }
        } else {
            // the usual tools, without the colours
            val n = tools.size + extras.size + if (screen) 1 else 0
            val (spots, r) = place(n, 32.dp, 48.dp)
            ringRadius = r
            tools.forEachIndexed { i, (kind, icon, name) ->
                val chosen = !erasing && kind == tool
                Item(spots[i], 32.dp, chosen, BarColor, {
                    if (mode == 1) {
                        if (chosen) sizing = !sizing else { onTool(kind); sizing = false }
                    } else {
                        // choosing a pen goes straight to that pen's colours
                        if (!chosen) onTool(kind)
                        stage = 1
                    }
                }) {
                    val art = BarArt.of(icon, penColor(kind), BarContent, false)
                    if (art != null) androidx.compose.foundation.Image(art, name, Modifier.size(23.dp))
                    else InkIcon(icon, name, Modifier.size(21.dp), ink = if (Ui.mono) null else penColor(kind), tint = BarContent)
                }
            }
            extras.forEachIndexed { i, id ->
                Item(spots[tools.size + i], 32.dp, false, BarColor, {}) { extra(id) }
            }
            if (screen) Item(spots[n - 1], 32.dp, full, BarColor, { onFull(); setOpen(false); sizing = false }) {
                Icon(Icons.fullscreen, L("ملء الشاشة"), Modifier.size(19.dp), tint = if (full) Accent else BarContent)
            }
        }
    }

    if (open && sizing && !erasing) {
        val panelW = 220.dp
        val below = pos.y < h / 2
        Surface(
            Modifier.align(Alignment.TopStart).absoluteOffset {
                val x = (pos.x - panelW.toPx() / 2).coerceIn(8.dp.toPx(), (w - panelW.toPx() - 8.dp.toPx()).coerceAtLeast(8.dp.toPx()))
                val gap = ringRadius + 24.dp.toPx()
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

    val half = 16.dp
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
                    onTap = {
                        if (!caught && !Guard.writing) {
                            sizing = false
                            when {
                                !openNow -> { stage = 1; setOpen(true) }
                                // a second tap: from the colours to the other tools
                                mode == 0 && stageNow == 1 -> stage = 2
                                else -> setOpen(false)
                            }
                        }
                    },
                )
            },
        Alignment.Center,
    ) {
        // a white disc in a clear halo, holding the pen in hand and a stroke of its line
        Box(
            Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f), CircleShape)
                .border(1.dp, Color.Black.copy(alpha = 0.12f), CircleShape).padding(3.dp)
                .shadow(3.dp, CircleShape).background(Color.White, CircleShape),
            Alignment.Center,
        ) {
            when {
                mode == 1 && !erasing -> PenGlyph(tool, color, width, Modifier.size(21.dp))
                erasing && mode != 2 -> Icon(Icons.eraser, null, Modifier.size(16.dp), tint = Color(0xFF3D4460))
                else -> PenGlyph(tool, color, width, Modifier.size(21.dp))
            }
        }
    }
}

/** The white of the little circles, a touch see-through so the page shows behind them. */
private val Glass = Color.White.copy(alpha = 0.94f)

/**
 * Where [n] circles go on a ring of radius [r]: the angle of the first and the step between them (degrees),
 * or null when they do not fit there. [left], [right], [up] and [down] are the room on each side.
 */
private fun ringSpot(n: Int, r: Float, apart: Float, left: Float, right: Float, up: Float, down: Float): Pair<Double, Double>? {
    val free = BooleanArray(360) { a ->
        val x = cos(Math.toRadians(a.toDouble())) * r
        val y = sin(Math.toRadians(a.toDouble())) * r
        x >= -left && x <= right && y >= -up && y <= down
    }
    // the angle two neighbours need so that they do not overlap
    val need = Math.toDegrees(2 * kotlin.math.asin((apart / (2 * r)).coerceAtMost(1f).toDouble()))
    if (free.all { it }) return if (need * n <= 360.0) -90.0 to 360.0 / n else null
    var best = 0
    var length = 0
    var run = 0
    for (i in 0 until 720) {
        run = if (free[i % 360]) run + 1 else 0
        if (run > length && run <= 360) { length = run; best = (i - run + 1) % 360 }
    }
    val span = (length - 1).coerceAtLeast(0).toDouble()
    if (n == 1) return (best + span / 2) to 0.0
    if (need * (n - 1) > span) return null
    val step = minOf(span / (n - 1), maxOf(need, 360.0 / n))
    return (best + (span - step * (n - 1)) / 2) to step
}

/** A slanted pen in [color] with the tip of its kind, over a wavy line as thick as it writes. */
@Composable
fun PenGlyph(tool: Tool, color: Color, width: Float, modifier: Modifier = Modifier) {
    val thick = sizeDot(width, 1.2f, 3.4f)
    val art = remember(tool, color, thick) { penGlyph(tool, color.copy(alpha = 1f), thick) }
    androidx.compose.foundation.Image(art, null, modifier)
}

private fun penGlyph(tool: Tool, color: Color, thick: Float): ImageVector {
    val marker = tool == Tool.HIGHLIGHTER
    // a pale colour gets a darker edge, so it can be seen on the white circle
    val edge = if (color.luminance() > 0.6f) Color.Black.copy(alpha = 0.45f) else color
    val b = ImageVector.Builder("glyph", 24.dp, 24.dp, 24f, 24f)
    fun shape(path: String, fill: Color) = b.addPath(
        addPathNodes(path), fill = SolidColor(fill), stroke = SolidColor(edge), strokeLineWidth = 0.7f, strokeLineJoin = StrokeJoin.Round,
    )
    // the barrel, wider for the highlighter, with a white band
    shape(if (marker) "M16.6 1.2 L22.3 6.9 L13.6 15.6 L7.9 9.9 Z" else "M17.4 1.8 C18.2 1 19.4 1 20.2 1.8 L21.7 3.3 C22.5 4.1 22.5 5.3 21.7 6.1 L13 14.8 L8.7 10.5 Z", color)
    b.addPath(addPathNodes(if (marker) "M10.2 7.6 L15.9 13.3" else "M10.9 8.3 L15.2 12.6"), stroke = SolidColor(Color.White), strokeLineWidth = 1.1f)
    shape(
        when (tool) {
            Tool.HIGHLIGHTER -> "M7.9 9.9 L13.6 15.6 L9.4 17.4 L6.1 14.1 Z"
            Tool.BALLPOINT -> "M8.7 10.5 L13 14.8 L8 16.6 L6.9 15.5 Z"
            Tool.TEACHER, Tool.INK, Tool.PENCIL -> "M8.7 10.5 L13 14.8 C11.6 16.6 9 17.4 5.6 17.9 C6.1 14.5 6.9 11.9 8.7 10.5 Z"
            else -> "M8.7 10.5 L13 14.8 L9.6 18.2 L5.3 13.9 Z"
        },
        if (tool == Tool.BALLPOINT) Color(0xFF3D4460) else color,
    )
    b.addPath(
        addPathNodes("M3 21.6 C5.5 18.4 8.5 18.8 10.5 20.6 C12.8 22.6 15.5 22.4 17.3 20.4 C18.4 19.2 19.8 19 21 19.6"),
        stroke = SolidColor(if (marker) color.copy(alpha = 0.55f) else edge),
        strokeLineWidth = if (marker) thick + 1.4f else thick, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    )
    return b.build()
}

/** How wide to show a pen of [width]: from [small] for the finest to [large] for the thickest. */
private fun sizeDot(width: Float, small: Float, large: Float): Float {
    val t = ((width - PEN_SIZES.start) / (PEN_SIZES.endInclusive - PEN_SIZES.start)).coerceIn(0f, 1f)
    // in equal steps, as the number is
    return small + (large - small) * t
}

/**
 * Two strips on the left and right edges. Drag on one to move the current page around, in any
 * direction, while the pen stays exactly as it is. They never turn pages.
 */
@Composable
fun BoxScope.PanStrips(pan: (Float) -> Unit, fling: (Float) -> Unit, stop: () -> Unit, left: Boolean = true, right: Boolean = true) {
    @Composable
    fun Strip(modifier: Modifier) {
        Box(
            modifier.width(30.dp).fillMaxHeight().pointerInput(Unit) {
                val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                detectDragGestures(
                    onDragStart = { tracker.resetTracking(); stop() },
                    onDragEnd = { fling(tracker.calculateVelocity().y) },
                    onDragCancel = { fling(0f) },
                ) { c, d -> c.consume(); tracker.addPosition(c.uptimeMillis, c.position); pan(d.y) }
            },
            Alignment.Center,
        ) {
            Box(Modifier.width(4.dp).fillMaxHeight().padding(vertical = 10.dp).background(BarContent.copy(alpha = 0.25f), RoundedCornerShape(3.dp)))
        }
    }
    // left and right are screen sides, whatever the layout direction
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    if (left) Strip(Modifier.align(if (rtl) Alignment.CenterEnd else Alignment.CenterStart))
    if (right) Strip(Modifier.align(if (rtl) Alignment.CenterStart else Alignment.CenterEnd))
}

/** A clear layer behind a floating panel: touching it closes the panel without drawing. */
fun Modifier.onTouchOutside(close: () -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown().consume()
        close()
    }
}

/** The thinnest and thickest a pen or highlighter can be. */
val PEN_SIZES = 0.1f..30f

/** The eraser's radius, in dp. */
val ERASER_SIZES = 1f..200f

/** A size slider: pens in equal steps; the eraser, with its far wider range, on a logarithmic scale. */
@Composable
fun SizeSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, tint: Color? = null) {
    val even = range == PEN_SIZES
    fun to(v: Float) = if (even) v else kotlin.math.ln(v)
    Slider(
        to(value.coerceIn(range.start, range.endInclusive)),
        { onChange((if (even) it else kotlin.math.exp(it)).coerceIn(range.start, range.endInclusive)) },
        modifier,
        valueRange = to(range.start)..to(range.endInclusive),
        colors = if (tint == null) SliderDefaults.colors() else SliderDefaults.colors(thumbColor = tint, activeTrackColor = tint),
    )
}
