package com.qalam.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qalam.app.core.PageInfo
import com.qalam.app.core.Paper

/**
 * The colours of paper, each shown as a piece of that paper. The first ones are the tinted papers;
 * the last two are black and green sheets, laid as a colour of the page itself.
 */
object Sheets {
    private val dark = intArrayOf(0xFF1C1C1E.toInt(), 0xFF234E3A.toInt())
    val colors: IntArray = Tints.colors + dark
    private val tinted = Tints.colors.size

    fun tintOf(at: Int) = if (at in 0 until tinted) at else 0
    fun fillOf(at: Int) = if (at in tinted until colors.size) colors[at] else 0

    /** Which sample a page is showing, or -1 for a colour of its own. */
    fun of(info: PageInfo): Int {
        val shown = paperColorOf(info)
        return colors.indexOfFirst { it == shown }
    }

    /** The old boards are plain paper in a dark colour. */
    fun ruling(paper: Paper) = if (paper == Paper.BLACKBOARD || paper == Paper.GREENBOARD) Paper.WHITE else paper

    fun dress(info: PageInfo, paper: Paper, at: Int) =
        info.copy(paper = paper, tint = tintOf(at), fill = fillOf(at), fillType = 0, bg = "", grid = false)
}

private val rulings = listOf(Paper.WHITE to "فارغة", Paper.LINED to "مسطّرة", Paper.GRID to "مربعات", Paper.DOTS to "منقّط", Paper.CALLIGRAPHY to "خط عربي")

@Composable
private fun Sample(paper: Paper, color: Int, on: Boolean, width: Int, name: String, pick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    val line = if (isDark(color)) Color(0x66FFFFFF) else Color(0xFF9DB0C8)
    Canvas(
        Modifier.size(width.dp, (width * 1.3f).dp).clip(shape).semantics { contentDescription = name }.clickable(onClick = pick)
            .border(if (on) 3.dp else 1.dp, if (on) Color(0xFF2E7D74) else Color(0xFFB9BEBD), shape),
    ) {
        drawRect(Color(color))
        val thin = 1.dp.toPx()
        val step = size.height / if (paper == Paper.GRID) 7f else 6f
        if (paper == Paper.DOTS) {
            var y = step
            while (y < size.height - 1) {
                var x = step
                while (x < size.width - 1) { drawCircle(line, thin * 0.9f, Offset(x, y)); x += step }
                y += step
            }
        } else if (paper != Paper.WHITE) {
            var y = step
            while (y < size.height - 1) {
                drawLine(line, Offset(0f, y), Offset(size.width, y), thin)
                if (paper == Paper.CALLIGRAPHY) drawLine(Color(0x99D98C8C), Offset(0f, y - step * 0.4f), Offset(size.width, y - step * 0.4f), thin)
                y += step
            }
        }
        if (paper == Paper.GRID) {
            var x = step
            while (x < size.width - 1) {
                drawLine(line, Offset(x, 0f), Offset(x, size.height), thin)
                x += step
            }
        }
    }
}

/** The ruling and the colour of a sheet, both chosen by looking at them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaperPicker(paper: Paper, colorAt: Int, choose: (Paper, Int) -> Unit) {
    val now = Sheets.ruling(paper)
    val color = Sheets.colors.getOrElse(colorAt) { Sheets.colors[0] }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rulings.forEach { (p, name) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Sample(p, color, now == p, 48, L(name)) { choose(p, colorAt.coerceAtLeast(0)) }
                    Text(L(name), fontSize = 11.sp)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Sheets.colors.forEachIndexed { i, c -> Sample(now, c, colorAt == i, 38, "${i + 1}") { choose(now, i) } }
        }
    }
}
