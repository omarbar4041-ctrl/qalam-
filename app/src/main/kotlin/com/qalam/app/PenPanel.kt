package com.qalam.app

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qalam.app.core.PenNumber
import com.qalam.app.core.Tool
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A pen kept with its colour and thickness, one tap away. */
private data class Favourite(val tool: Tool, val color: Int, val width: Float)

private fun loadFavourites(context: Context) = (context.getSharedPreferences("qalam", Context.MODE_PRIVATE)
    .getString("favPens", "") ?: "").split(',').mapNotNull { entry ->
    val p = entry.split(':')
    runCatching { Favourite(Tool.valueOf(p[0]), p[1].toInt(), p[2].toFloat()) }.getOrNull()
}

private val softSet = listOf(0xFFE53935, 0xFFD81B60, 0xFF8E24AA, 0xFF3949AB, 0xFF039BE5, 0xFF00897B, 0xFF43A047, 0xFF6D4C41).map { it.toInt() }
private val deepSet = listOf(0xFFBC0A14, 0xFF7A1F3D, 0xFF3F1D75, 0xFF0D2C6E, 0xFF01579B, 0xFF004D40, 0xFF1B5E20, 0xFF37474F).map { it.toInt() }

/** The pen settings: pens standing in a row, thickness, line levelling and colours. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PenPanel(
    modifier: Modifier,
    kinds: List<Pair<Tool, String>>, anyRemoved: Boolean,
    tool: Tool, color: Color, width: Float, smoothing: Float, style: Int,
    mine: List<Int>,
    select: (Tool) -> Unit, remove: (Tool) -> Unit, restore: () -> Unit,
    setColor: (Color) -> Unit, setWidth: (Float) -> Unit, setSmoothing: (Float) -> Unit, setStyle: (Int) -> Unit,
    forgetColor: (Int) -> Unit, moreColors: () -> Unit, close: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("qalam", Context.MODE_PRIVATE) }
    val favourites = remember { mutableStateListOf<Favourite>().apply { addAll(loadFavourites(context)) } }
    fun keep() = prefs.edit().putString("favPens", favourites.joinToString(",") { "${it.tool.name}:${it.color}:${it.width}" }).apply()
    val current = favourites.firstOrNull { it.tool == tool && it.color == color.toArgb() && it.width == width }
    var recent by remember {
        mutableStateOf((prefs.getString("recentColors", "") ?: "").split(',').mapNotNull { it.toIntOrNull() })
    }
    // the colour in use joins the recent ones once it has stayed for a moment
    LaunchedEffect(color) {
        kotlinx.coroutines.delay(900)
        recent = (listOf(color.toArgb()) + recent).distinct().take(8)
        prefs.edit().putString("recentColors", recent.joinToString(",")).apply()
    }
    var removing by remember { mutableStateOf<Pair<Tool, String>?>(null) }

    val card = if (Ui.night) Color(0xFF25262E) else Color(0xFFF7F7F8)
    val line = if (Ui.night) Color(0xFFEDEDF2) else Color(0xFF26262B)
    Surface(
        modifier.padding(8.dp).widthIn(max = 380.dp).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
        shape = RoundedCornerShape(32.dp), color = card, contentColor = line, shadowElevation = 14.dp,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // right to left: the star and the close button end up on the left
            Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).clickable {
                    if (current != null) favourites.remove(current) else favourites.add(Favourite(tool, color.toArgb(), width))
                    while (favourites.size > 6) favourites.removeAt(0)
                    keep()
                }.semantics { contentDescription = "احفظ القلم في المفضلة" }, Alignment.Center) {
                    Text(if (current != null) "★" else "☆", fontSize = 26.sp)
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(36.dp).clip(CircleShape).background(line.copy(alpha = 0.08f)).clickable(onClick = close), Alignment.Center) {
                    Text("✕", fontSize = 18.sp)
                }
            }
            if (favourites.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
                favourites.forEach { f ->
                    Box(Modifier.size(36.dp).clip(CircleShape).background(line.copy(alpha = 0.06f))
                        .clickable { select(f.tool); setColor(Color(f.color)); setWidth(f.width) }, Alignment.Center) {
                        InkIcon(penIcon(f.tool), "قلم مفضل", Modifier.size(22.dp), line, Color(f.color))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(150.dp).padding(top = 4.dp), Arrangement.SpaceEvenly, Alignment.Bottom) {
                kinds.forEach { (kind, name) ->
                    val on = kind == tool
                    Column(
                        Modifier.width(62.dp).fillMaxHeight()
                            .combinedClickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = { select(kind) },
                                onLongClick = { if (kinds.size > 1) removing = kind to name },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.width(62.dp).weight(1f)) { pen(kind, if (on) color else restingColor(kind), on) }
                        Text(name, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, color = line.copy(alpha = if (on) 1f else 0.55f))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(line.copy(alpha = 0.12f)))
            if (anyRemoved) TextButton(onClick = restore) { Text("رجّع الأقلام المحذوفة") }

            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Step("−") { setWidth(stepped(width, -1)) }
                SizeTrack(width, setWidth, line, card, Modifier.weight(1f).padding(horizontal = 6.dp))
                Step("+") { setWidth(stepped(width, 1)) }
            }
            Text("نوع الخط", Modifier.fillMaxWidth().padding(bottom = 6.dp), fontSize = 17.sp)
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
                // solid, dashed, dotted: each button shows the line it draws
                listOf("خط متصل", "خط متقطع", "خط منقط").forEachIndexed { i, name ->
                    val on = style == i
                    Box(
                        Modifier.weight(1f).height(54.dp).panel(RoundedCornerShape(18.dp), card)
                            .border(if (on) 2.dp else 0.dp, if (on) Accent else Color.Transparent, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp)).clickable { setStyle(i) }.semantics { contentDescription = name },
                    ) {
                        Canvas(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                            val dash = when (i) {
                                1 -> PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 10.dp.toPx()))
                                2 -> PathEffect.dashPathEffect(floatArrayOf(0.1f, 9.dp.toPx()))
                                else -> null
                            }
                            drawLine(line, Offset(0f, center.y), Offset(size.width, center.y), 4.dp.toPx(), StrokeCap.Round, dash)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("تسوية الخطوط", Modifier.weight(1f), fontSize = 17.sp)
                Switch(smoothing > 0f, { setSmoothing(if (it) 0.5f else 0f) })
            }

            val pages = mine.chunked(8).ifEmpty { listOf(emptyList()) }
            val all = pages + listOf(softSet, deepSet) + listOf(recent)
            val pager = rememberPagerState { all.size }
            HorizontalPager(pager, Modifier.fillMaxWidth().padding(top = 12.dp)) { at ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                    all.getOrElse(at) { emptyList() }.forEach { value ->
                        Box(
                            Modifier.size(32.dp).clip(CircleShape).background(Color(value))
                                .border(1.dp, line.copy(alpha = 0.18f), CircleShape)
                                .combinedClickable(onClick = { setColor(Color(value)) }, onLongClick = { if (at < pages.size) forgetColor(value) }),
                            Alignment.Center,
                        ) {
                            if (color.toArgb() == value) Text("✓", fontSize = 18.sp,
                                color = if (Color(value).red + Color(value).green > 1.4f) Color.Black else Color.White)
                        }
                    }
                    Box(
                        Modifier.size(32.dp).clip(CircleShape)
                            .background(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                            .clickable(onClick = moreColors).semantics { contentDescription = "ألوان أكثر" },
                    )
                }
            }
            Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                all.indices.forEach { i ->
                    val shade = line.copy(alpha = if (pager.currentPage == i) 0.85f else 0.3f)
                    Canvas(Modifier.size(if (i == all.lastIndex) 14.dp else 9.dp)) {
                        drawCircle(shade)
                        // the last page is the recent colours, marked with a clock
                        if (i == all.lastIndex) {
                            drawLine(card, center, Offset(center.x, size.height * 0.2f), 2.dp.toPx())
                            drawLine(card, center, Offset(size.width * 0.75f, center.y), 2.dp.toPx())
                        }
                    }
                }
            }
        }
    }
    removing?.let { (kind, name) ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("حذف «$name»؟") },
            text = { Text("ترجع في أي وقت بزر «رجّع الأقلام المحذوفة».") },
            confirmButton = { TextButton({ remove(kind); removing = null }) { Text("حذف") } },
            dismissButton = { TextButton({ removing = null }) { Text("إلغاء") } },
        )
    }
}

/** Draws what is inside at a fraction of its usual size, text and touch areas with it. */
@Composable
fun Smaller(by: Float, content: @Composable () -> Unit) {
    val screen = androidx.compose.ui.platform.LocalDensity.current
    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(screen.density * by, screen.fontScale),
        content = content,
    )
}

/** One number up or down, and ten at a time above a hundred. */
internal fun stepped(width: Float, way: Int): Float {
    val n = PenNumber.of(width)
    val by = if (n > 100 || (n == 100 && way > 0)) 10 else 1
    return PenNumber.width((n + way * by).coerceIn(1, PenNumber.of(PEN_SIZES.endInclusive))).coerceIn(PEN_SIZES)
}

@Composable
internal fun Step(sign: String, press: () -> Unit) = Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = press), Alignment.Center) {
    Text(sign, fontSize = 30.sp)
}

/** A dotted track whose knob shows the thickness as a number. Thin sizes get most of the room. */
@Composable
internal fun SizeTrack(width: Float, set: (Float) -> Unit, line: Color, card: Color, modifier: Modifier) {
    val setNow by rememberUpdatedState(set)
    val low = sqrt(PEN_SIZES.start)
    val high = sqrt(PEN_SIZES.endInclusive)
    val at = ((sqrt(width) - low) / (high - low)).coerceIn(0f, 1f)
    val knob = 42.dp
    BoxWithConstraints(
        modifier.height(46.dp).pointerInput(Unit) {
            awaitEachGesture {
                // it grows towards the left, as the rest of the screen reads
                fun report(x: Float) {
                    val half = knob.toPx() / 2
                    val t = 1f - ((x - half) / (size.width - 2 * half)).coerceIn(0f, 1f)
                    val root = low + t * (high - low)
                    setNow(PenNumber.width(PenNumber.of((root * root).coerceIn(PEN_SIZES))).coerceIn(PEN_SIZES))
                }
                val down = awaitFirstDown()
                down.consume()
                report(down.position.x)
                drag(down.id) { it.consume(); report(it.position.x) }
            }
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val h = 24.dp.toPx()
            drawRoundRect(line.copy(alpha = 0.07f), Offset(0f, center.y - h / 2), Size(size.width, h), CornerRadius(h / 2))
            for (i in 0..9) {
                val x = 14.dp.toPx() + (size.width - 28.dp.toPx()) * i / 9f
                drawCircle(line.copy(alpha = 0.22f), (3.6f - i * 0.22f).dp.toPx(), Offset(x, center.y))
            }
        }
        val room = maxWidth - knob
        // placed from the start side, which is the right: thin sizes sit on the right
        Surface(
            Modifier.align(Alignment.CenterStart).padding(start = room * at).size(knob),
            shape = CircleShape, color = card, shadowElevation = 4.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(String.format(java.util.Locale("ar", "EG"), "%d", PenNumber.of(width)), fontSize = 14.sp, color = line)
            }
        }
    }
}

private fun restingColor(tool: Tool) = when (tool) {
    Tool.TEACHER -> Color(0xFFD8453B)
    Tool.BALLPOINT -> Color(0xFF1A73C9)
    Tool.CALLIGRAPHY -> Color(0xFF2B2D33)
    Tool.RUQAA -> Color(0xFF2E9E5B)
    else -> Color(0xFF7B4FC4)
}

/** One pen standing upright. The chosen one stands taller and has just drawn a small curl. */
private fun DrawScope.pen(kind: Tool, ink: Color, chosen: Boolean) {
    val w = size.width
    val h = size.height
    val mid = w / 2
    val top = if (chosen) h * 0.14f else h * 0.34f
    val u = w / 62f
    fun path(vararg p: Float) = Path().apply {
        moveTo(mid + p[0] * u, top + p[1] * u)
        var i = 2
        while (i < p.size) { lineTo(mid + p[i] * u, top + p[i + 1] * u); i += 2 }
        close()
    }
    fun part(color: Color, y: Float, half: Float, height: Float, round: Float = 2f) =
        drawRoundRect(color, Offset(mid - half * u, top + y * u), Size(2 * half * u, height * u), CornerRadius(round * u))
    val metal = Brush.horizontalGradient(listOf(Color(0xFFB9BCC4), Color(0xFFF4F5F7), Color(0xFFA9ACB5)), mid - 14 * u, mid + 14 * u)
    val body = Brush.horizontalGradient(listOf(Color(0xFFDADCE1), Color(0xFFFDFDFE), Color(0xFFD2D4DA)), mid - 14 * u, mid + 14 * u)
    val rest = h - top
    when (kind) {
        Tool.BALLPOINT -> {
            drawPath(path(-3f, 14f, -1.5f, 4f, 1.5f, 4f, 3f, 14f), ink)
            drawPath(path(-12f, 62f, -4f, 14f, 4f, 14f, 12f, 62f), body)
            drawRect(body, Offset(mid - 13 * u, top + 62 * u), Size(26 * u, rest))
            part(ink, 66f, 13.5f, 20f)
        }
        Tool.THULUTH -> {
            drawPath(path(-8f, 14f, -1f, 2f, 9f, 8f, 10f, 46f, -10f, 46f), ink)
            drawPath(path(-10f, 40f, 10f, 40f, 12f, 66f, -12f, 66f), body)
            drawRect(body, Offset(mid - 13 * u, top + 62 * u), Size(26 * u, rest))
            part(ink, 66f, 13.5f, 20f)
        }
        else -> {
            // a nib: pointed for the liquid pen, cut straight for naskh, cut on a slant for ruqaa
            val nib = when (kind) {
                Tool.TEACHER -> path(0f, 0f, 14f, 34f, 9f, 52f, -9f, 52f, -14f, 34f)
                Tool.CALLIGRAPHY -> path(-5f, 4f, 5f, 4f, 14f, 34f, 9f, 52f, -9f, 52f, -14f, 34f)
                else -> path(-6f, 9f, 6f, 1f, 14f, 34f, 9f, 52f, -9f, 52f, -14f, 34f)
            }
            drawPath(nib, metal)
            drawLine(if (chosen) ink else Color(0xFF55585F), Offset(mid, top + 6 * u), Offset(mid, top + 34 * u), 1.6f * u)
            drawCircle(if (chosen) ink else Color(0xFF55585F), 2.6f * u, Offset(mid, top + 35 * u))
            part(Color(0xFF2B2D33), 50f, 12.5f, 5f)
            if (kind == Tool.TEACHER) part(ink, 54f, 13f, rest / u, 4f)
            else {
                part(if (kind == Tool.CALLIGRAPHY) Color(0xFF2B2D33) else ink, 54f, 12f, 24f)
                drawRect(body, Offset(mid - 13 * u, top + 76 * u), Size(26 * u, rest))
            }
        }
    }
    if (chosen) {
        val curl = Path().apply {
            moveTo(mid - 4 * u, top - 3 * u)
            cubicTo(mid - 12 * u, top - 14 * u, mid - 24 * u, top - 14 * u, mid - 19 * u, top - 7 * u)
            cubicTo(mid - 14 * u, top - 1 * u, mid - 20 * u, top + 3 * u, mid - 27 * u, top)
        }
        drawPath(curl, ink, style = Stroke(3f * u, cap = StrokeCap.Round))
    }
}
