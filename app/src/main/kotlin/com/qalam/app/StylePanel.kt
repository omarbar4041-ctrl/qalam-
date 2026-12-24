package com.qalam.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

val STYLE_COLORS = listOf(0xFFE53935, 0xFF1E63E9, 0xFF12A150, 0xFFF57C00, 0xFF8E24AA, 0xFF111111).map { it.toInt() }
private val STYLE_WIDTHS = listOf(2f, 4f, 7f, 11f)

/** The colour and thickness the "A" button gives to writing. */
@Composable
fun StylePanel(modifier: Modifier, color: Int, width: Float, setColor: (Int) -> Unit, setWidth: (Float) -> Unit, close: () -> Unit) = Column(
    modifier.padding(horizontal = 62.dp, vertical = 62.dp).panel(RoundedCornerShape(18.dp), BarColor, 6).padding(10.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        STYLE_COLORS.forEachIndexed { i, c ->
            Box(
                Modifier.size(30.dp).clip(CircleShape).border(2.dp, if (c == color) Color(c) else Color.Transparent, CircleShape)
                    .clickable { setColor(c) }.padding(5.dp).background(Color(c), CircleShape)
                    .semantics { contentDescription = "لون ${i + 1}" },
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        STYLE_WIDTHS.forEachIndexed { i, w ->
            Box(
                Modifier.size(44.dp, 30.dp).clip(RoundedCornerShape(9.dp))
                    .background(if (w == width) BarContent.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { setWidth(w) }.semantics { contentDescription = "سُمك ${i + 1}" },
                Alignment.Center,
            ) { Box(Modifier.size(28.dp, (1.5f + w * 0.8f).dp).background(Color(color), CircleShape)) }
        }
        androidx.compose.material3.Text("✕", Modifier.clip(CircleShape).clickable(onClick = close).padding(8.dp), color = BarContent)
    }
}
