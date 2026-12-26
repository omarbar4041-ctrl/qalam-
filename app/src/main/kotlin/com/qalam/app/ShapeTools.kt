package com.qalam.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.qalam.app.core.Shape

/** The families of the shapes strip, in the order they stand in it. */
const val GROUP_TABLE = 3
const val GROUP_AUTO = 4

private val groups = listOf(
    listOf(Triple(Shape.RECT, "rect", L("مربع")), Triple(Shape.CIRCLE, "circle", L("دايرة")), Triple(Shape.TRIANGLE, "triangle", L("مثلث"))),
    listOf(Triple(Shape.AXES, "axes1", L("محورين")), Triple(Shape.QUADS, "quads", L("أربع أرباع")), Triple(Shape.NUMBER_LINE, "numbers", L("خط الأعداد"))),
    listOf(Triple(Shape.CUBE, "box3d", L("متوازي مستطيلات")), Triple(Shape.CONE, "cone", L("مخروط")), Triple(Shape.TETRA, "tetra", L("هرم"))),
    emptyList(),
    emptyList(),
    listOf(Triple(Shape.ARROW, "arrow", L("سهم")), Triple(Shape.LINK, "link", L("سهم ربط")), Triple(Shape.BRACKET, "bracket", L("قوس")), Triple(Shape.COVER, "cover", L("إخفاء الإجابة"))),
)

/** The first shape of a family, taken when the family is chosen. */
fun firstShape(group: Int) = when (group) {
    GROUP_TABLE -> Shape.TABLE
    GROUP_AUTO -> Shape.AUTO
    else -> groups[group].first().first
}

/** Three shapes of the chosen family, and under them (when opened) the families themselves. */
@Composable
fun ShapeStrip(group: Int, shape: Shape, open: Boolean, pickShape: (Shape) -> Unit, pickGroup: (Int) -> Unit, toggle: () -> Unit) {
    val off = group == GROUP_TABLE || group == GROUP_AUTO
    (if (off) groups[0] else groups[group]).forEach { (of, art, name) ->
        FlyKey(art, name, soft = !off && shape == of, faded = off) { if (!off) pickShape(of) }
    }
    if (open) {
        Divider()
        listOf("shapes2d" to L("أشكال"), "axes" to L("محاور"), "cube" to L("مجسمات"), "table" to L("جدول"), "auto" to L("تعرّف على الرسمة"), "arrow" to L("أسهم وإخفاء"))
            .forEachIndexed { i, (art, name) -> FlyKey(art, name, on = group == i) { pickGroup(i) } }
        Divider()
    }
    FlyKey(if (open) "less" else "more", if (open) L("أقل") else L("أنواع أكتر")) { toggle() }
}

@Composable
private fun Divider() = Box(Modifier.padding(3.dp).size(18.dp, 2.dp).background(BarContent.copy(alpha = 0.16f), RoundedCornerShape(1.dp)))

/** The table's window: its colour, then a finger dragged over the little squares says how many columns and rows. */
@Composable
fun TablePicker(modifier: Modifier, style: Int, setStyle: (Int) -> Unit, make: (Int, Int) -> Unit) = Column(
    modifier.padding(horizontal = 104.dp, vertical = 16.dp).panel(RoundedCornerShape(16.dp), BarColor, 6)
        .verticalScroll(rememberScrollState()).padding(12.dp),
    Arrangement.spacedBy(6.dp),
) {
    var columns by remember { mutableIntStateOf(0) }
    var rows by remember { mutableIntStateOf(0) }
    val now by rememberUpdatedState(make)
    Text(L("جدول"), color = BarContent)
    Text(L("النمط"), color = BarContent.copy(alpha = 0.55f))
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TableArt.fills.forEachIndexed { i, fill ->
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (i == style) BarContent.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { setStyle(i) }.semantics { contentDescription = L("نمط ${i + 1}", "Style ${i + 1}") },
                Alignment.Center,
            ) {
                Canvas(Modifier.size(18.dp)) {
                    val corner = CornerRadius(3.dp.toPx())
                    drawRoundRect(Color(fill), cornerRadius = corner)
                    drawRoundRect(Color(0xFF8E8E86), cornerRadius = corner, style = Stroke(1.dp.toPx()))
                    drawLine(Color(0xFF8E8E86), Offset(center.x, 0f), Offset(center.x, size.height), 1.dp.toPx())
                    drawLine(Color(0xFF8E8E86), Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
                }
            }
        }
    }
    Text(L("جدول $columns × $rows", "Table $columns × $rows"), color = BarContent.copy(alpha = 0.55f))
    // the first column is the one on the right, as Arabic reads
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(
            Modifier.size(150.dp).semantics { contentDescription = L("اسحب لاختيار عدد الأعمدة والصفوف") }.pointerInput(Unit) {
                awaitEachGesture {
                    var c = awaitFirstDown()
                    while (c.pressed) {
                        c.consume()
                        columns = (10 - (c.position.x / size.width * 10).toInt()).coerceIn(1, 10)
                        rows = ((c.position.y / size.height * 10).toInt() + 1).coerceIn(1, 10)
                        c = awaitPointerEvent().changes.firstOrNull { it.id == c.id } ?: break
                    }
                    // lifted: make it; a cancelled touch leaves nothing
                    if (!c.pressed && columns > 0) now(columns, rows)
                    columns = 0
                    rows = 0
                }
            },
        ) {
            val step = size.width / 10
            for (x in 0 until 10) for (y in 0 until 10) {
                val chosen = 10 - x <= columns && y < rows
                val at = Offset(x * step + 1.dp.toPx(), y * step + 1.dp.toPx())
                val cell = Size(step - 2.dp.toPx(), step - 2.dp.toPx())
                if (chosen) drawRect(Color(0xFF3B7CF6), at, cell, style = Stroke(1.5.dp.toPx()))
                else drawRect(Color(0x22888888), at, cell)
            }
        }
    }
}
