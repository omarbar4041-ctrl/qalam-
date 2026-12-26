package com.qalam.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Ready highlighter shades, offered by the "+" of the colours. */
private val readyShades = listOf(
    0xFFFFF176, 0xFFFFD54F, 0xFFFFAB91, 0xFFEF9A9A, 0xFFF48FB1, 0xFFCE93D8, 0xFFB39DDB, 0xFF9FA8DA,
    0xFF90CAF9, 0xFF80DEEA, 0xFF80CBC4, 0xFFA5D6A7, 0xFFC5E1A5, 0xFFE6EE9C, 0xFFBCAAA4, 0xFFB0BEC5,
).map { it.toInt() }

/** The highlighter settings, a card of the toolbar's own look: colours, thickness, density and the kind of line. */
@Composable
fun HighlighterPanel(
    modifier: Modifier,
    color: Color, width: Float, density: Float, smoothing: Float, straight: Boolean, level: Boolean,
    mine: List<Int>,
    setColor: (Color) -> Unit, setWidth: (Float) -> Unit, setDensity: (Float) -> Unit, setSmoothing: (Float) -> Unit,
    setStraight: (Boolean) -> Unit, setLevel: (Boolean) -> Unit,
    addColor: (Int) -> Unit, forgetColor: (Int) -> Unit, moreColors: () -> Unit, close: () -> Unit,
) = BarCard(modifier, 300.dp, L("الهايلايتر"), close) {
    // what it will look like over words
    Box(
        Modifier.fillMaxWidth().height(52.dp).background(Color.White, RoundedCornerShape(12.dp))
            .border(1.dp, BarContent.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
        Alignment.Center,
    ) {
        Text(L("قلم للكتابة والتدريس"), color = Color(0xFF1A1A1A), fontSize = 17.sp)
        Canvas(Modifier.fillMaxSize().padding(horizontal = 44.dp)) {
            val thick = (12f + width * 2.2f).coerceAtMost(40f).dp.toPx()
            val path = Path().apply {
                moveTo(0f, center.y)
                if (straight) lineTo(size.width, center.y)
                else cubicTo(size.width * 0.33f, center.y - 4.dp.toPx(), size.width * 0.66f, center.y + 4.dp.toPx(), size.width, center.y)
            }
            drawPath(path, color.copy(alpha = density), style = Stroke(thick, cap = StrokeCap.Butt))
        }
    }
    ColorShelf(mine, color.toArgb(), readyShades, { setColor(Color(it)) }, addColor, forgetColor, moreColors)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Step("−") { setWidth(stepped(width, -1)) }
        SizeTrack(width, setWidth, BarContent, BarColor, Modifier.weight(1f).padding(horizontal = 4.dp))
        Step("+") { setWidth(stepped(width, 1)) }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(L("الكثافة"), fontSize = 15.sp)
        Slider(
            density, setDensity, Modifier.weight(1f).padding(horizontal = 8.dp), valueRange = 0.1f..0.85f,
            colors = SliderDefaults.colors(thumbColor = Pick, activeTrackColor = Pick, inactiveTrackColor = BarContent.copy(alpha = 0.12f)),
        )
        Text("${(density * 100).toInt()}%", fontSize = 13.sp)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        // free hand or ruler straight: each button shows the line it draws
        listOf(false, true).forEach { ruled ->
            Choose(Modifier.weight(1f), if (ruled) L("خط مستقيم") else L("خط حر"), straight == ruled, { setStraight(ruled) }) { ink ->
                Canvas(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                    val path = Path().apply {
                        moveTo(0f, center.y)
                        if (ruled) lineTo(size.width, center.y)
                        else cubicTo(size.width * 0.3f, center.y - 10.dp.toPx(), size.width * 0.7f, center.y + 10.dp.toPx(), size.width, center.y)
                    }
                    drawPath(path, ink, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
    }
    BarSwitch(L("عدّل الميل البسيط على السطر"), level, setLevel)
    BarSwitch(L("تسوية الخطوط"), smoothing > 0f) { setSmoothing(if (it) 0.5f else 0f) }
}
