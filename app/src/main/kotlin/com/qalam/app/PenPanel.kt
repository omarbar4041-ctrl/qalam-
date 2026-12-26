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
    addColor: (Int) -> Unit, forgetColor: (Int) -> Unit, moreColors: () -> Unit, close: () -> Unit,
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

    val line = BarContent
    BarCard(modifier, 320.dp, L("القلم"), close, extra = {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).clickable {
            if (current != null) favourites.remove(current) else favourites.add(Favourite(tool, color.toArgb(), width))
            while (favourites.size > 6) favourites.removeAt(0)
            keep()
        }.semantics { contentDescription = L("احفظ القلم في المفضلة") }, Alignment.Center) {
            Text(if (current != null) "★" else "☆", fontSize = 22.sp)
        }
    }) {
            if (favourites.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
                favourites.forEach { f ->
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(line.copy(alpha = 0.07f))
                        .clickable { select(f.tool); setColor(Color(f.color)); setWidth(f.width) }, Alignment.Center) {
                        InkIcon(penIcon(f.tool), L("قلم مفضل"), Modifier.size(22.dp), line, Color(f.color))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(128.dp), Arrangement.SpaceEvenly, Alignment.Bottom) {
                kinds.forEach { (kind, name) ->
                    val on = kind == tool
                    Column(
                        Modifier.weight(1f, fill = false).width(62.dp).fillMaxHeight()
                            .combinedClickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = { select(kind) },
                                onLongClick = { if (kinds.size > 1) removing = kind to name },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.width(62.dp).weight(1f)) { pen(kind, if (on) color else if (Ui.mono) Color(0xFF55585F) else restingColor(kind), on) }
                        Text(L(name), fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, color = line.copy(alpha = if (on) 1f else 0.55f))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(line.copy(alpha = 0.12f)))
            if (anyRemoved) TextButton(onClick = restore) { Text(L("رجّع الأقلام المحذوفة"), color = Pick) }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Step("−") { setWidth(stepped(width, -1)) }
                SizeTrack(width, setWidth, line, BarColor, Modifier.weight(1f).padding(horizontal = 4.dp))
                Step("+") { setWidth(stepped(width, 1)) }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                // solid, dashed, dotted: each button shows the line it draws
                listOf(L("خط متصل"), L("خط متقطع"), L("خط منقط")).forEachIndexed { i, name ->
                    Choose(Modifier.weight(1f), name, style == i, { setStyle(i) }) { ink ->
                        Canvas(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                            val dash = when (i) {
                                1 -> PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 10.dp.toPx()))
                                2 -> PathEffect.dashPathEffect(floatArrayOf(0.1f, 9.dp.toPx()))
                                else -> null
                            }
                            drawLine(ink, Offset(0f, center.y), Offset(size.width, center.y), 4.dp.toPx(), StrokeCap.Round, dash)
                        }
                    }
                }
            }
            ColorShelf(mine, color.toArgb(), (recent + softSet + deepSet).distinct(), { setColor(Color(it)) }, addColor, forgetColor, moreColors)
            BarSwitch(L("تسوية الخطوط"), smoothing > 0f) { setSmoothing(if (it) 0.5f else 0f) }
    }
    removing?.let { (kind, name) ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(L("حذف «$name»؟", "Delete «${L(name)}»?")) },
            text = { Text(L("ترجع في أي وقت بزر «رجّع الأقلام المحذوفة».")) },
            confirmButton = { TextButton({ remove(kind); removing = null }) { Text(L("حذف")) } },
            dismissButton = { TextButton({ removing = null }) { Text(L("إلغاء")) } },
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
