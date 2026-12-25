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

/** The highlighter settings, in the same card as the pens: a sample line, colours, thickness, density. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun HighlighterPanel(
    modifier: Modifier,
    color: Color, width: Float, density: Float, smoothing: Float, straight: Boolean, level: Boolean,
    mine: List<Int>,
    setColor: (Color) -> Unit, setWidth: (Float) -> Unit, setDensity: (Float) -> Unit, setSmoothing: (Float) -> Unit,
    setStraight: (Boolean) -> Unit, setLevel: (Boolean) -> Unit,
    forgetColor: (Int) -> Unit, moreColors: () -> Unit, close: () -> Unit,
) {
    val card = if (Ui.night) Color(0xFF25262E) else Color(0xFFF7F7F8)
    val line = if (Ui.night) Color(0xFFEDEDF2) else Color(0xFF26262B)
    Surface(
        modifier.padding(8.dp).width(340.dp).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
        shape = RoundedCornerShape(32.dp), color = card, contentColor = line, shadowElevation = 14.dp,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("الهايلايتر", Modifier.weight(1f), fontSize = 18.sp)
                Box(Modifier.size(36.dp).clip(CircleShape).background(line.copy(alpha = 0.08f)).clickable(onClick = close), Alignment.Center) {
                    Text("✕", fontSize = 18.sp)
                }
            }
            // what it will look like over words
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(64.dp).background(Color.White, RoundedCornerShape(18.dp)), Alignment.Center) {
                Text("قلم للكتابة والتدريس", color = Color(0xFF1A1A1A), fontSize = 19.sp)
                Canvas(Modifier.fillMaxSize().padding(horizontal = 46.dp)) {
                    val thick = (12f + width * 2.2f).coerceAtMost(48f).dp.toPx()
                    val path = Path().apply {
                        moveTo(0f, center.y)
                        if (straight) lineTo(size.width, center.y)
                        else cubicTo(size.width * 0.33f, center.y - 5.dp.toPx(), size.width * 0.66f, center.y + 5.dp.toPx(), size.width, center.y)
                    }
                    drawPath(path, color.copy(alpha = density), style = Stroke(thick, cap = StrokeCap.Round))
                }
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                mine.forEach { value ->
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(Color(value))
                            .border(1.dp, line.copy(alpha = 0.15f), CircleShape)
                            .combinedClickable(onClick = { setColor(Color(value)) }, onLongClick = { forgetColor(value) }),
                        Alignment.Center,
                    ) { if (color.toArgb() == value) Text("✓", fontSize = 18.sp, color = Color(0xFF1A1A1A)) }
                }
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(line.copy(alpha = 0.08f))
                        .clickable(onClick = moreColors).semantics { contentDescription = "أضف لون" },
                    Alignment.Center,
                ) { Text("+", fontSize = 22.sp) }
            }
            Text("السمك", Modifier.padding(top = 6.dp), fontSize = 15.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Step("−") { setWidth(stepped(width, -1)) }
                SizeTrack(width, setWidth, line, card, Modifier.weight(1f).padding(horizontal = 6.dp))
                Step("+") { setWidth(stepped(width, 1)) }
            }
            Text("الكثافة ${(density * 100).toInt()}%", Modifier.padding(top = 6.dp), fontSize = 15.sp)
            Slider(density, setDensity, valueRange = 0.1f..0.85f)
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(10.dp)) {
                // free hand or ruler straight: each button shows the line it draws
                listOf(false, true).forEach { ruled ->
                    val on = straight == ruled
                    Box(
                        Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(18.dp)).background(line.copy(alpha = 0.05f))
                            .border(if (on) 2.dp else 0.dp, if (on) Accent else Color.Transparent, RoundedCornerShape(18.dp))
                            .clickable { setStraight(ruled) }.semantics { contentDescription = if (ruled) "خط مستقيم" else "خط حر" },
                    ) {
                        Canvas(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                            val path = Path().apply {
                                moveTo(0f, center.y)
                                if (ruled) lineTo(size.width, center.y)
                                else cubicTo(size.width * 0.3f, center.y - 12.dp.toPx(), size.width * 0.7f, center.y + 12.dp.toPx(), size.width, center.y)
                            }
                            drawPath(path, color.copy(alpha = 1f), style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
                        }
                    }
                }
            }
            Toggle("عدّل الميل البسيط على السطر", level, setLevel)
            Toggle("تسوية الخطوط", smoothing > 0f) { setSmoothing(if (it) 0.5f else 0f) }
        }
    }
}

@Composable
private fun Toggle(name: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), fontSize = 15.sp)
    Switch(on, set)
}
