package com.qalam.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.toArgb
import com.qalam.app.core.Tool
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext

val STYLE_COLORS = listOf(0xFFE53935, 0xFF1E63E9, 0xFF12A150, 0xFFF57C00, 0xFF8E24AA, 0xFF111111).map { it.toInt() }
/** The colour and thickness the "A" button gives to writing. */
@Composable
fun StylePanel(modifier: Modifier, mine: MyColors, color: Int, width: Float, setColor: (Int) -> Unit, setWidth: (Float) -> Unit, close: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("qalam", android.content.Context.MODE_PRIVATE)
    var added by remember { mutableStateOf(prefs.getString("styleAdded", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }) }
    var picking by remember { mutableStateOf(false) }
    if (picking) ColorDialog(mine, Color(color), Tool.BALLPOINT, { picking = false }) {
        val picked = it.toArgb()
        if (picked !in STYLE_COLORS) {
            added = (added - picked + picked).takeLast(3)
            prefs.edit().putString("styleAdded", added.joinToString(",")).apply()
        }
        setColor(picked)
    }
    Smaller(0.85f) {
        Column(
            modifier.padding(horizontal = 62.dp, vertical = 62.dp).width(300.dp).panel(RoundedCornerShape(18.dp), BarColor, 6).padding(10.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                (STYLE_COLORS + added).forEachIndexed { i, c ->
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).border(2.dp, if (c == color) Color(c) else Color.Transparent, CircleShape)
                            .clickable { setColor(c) }.padding(4.dp).background(Color(c), CircleShape)
                            .semantics { contentDescription = L("لون ${i + 1}", "Colour ${i + 1}") },
                    )
                }
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(BarContent.copy(alpha = 0.08f))
                        .clickable { picking = true }.semantics { contentDescription = L("أضف لون") },
                    Alignment.Center,
                ) { Text("+", color = BarContent) }
                Text("✕", Modifier.clip(CircleShape).clickable(onClick = close).padding(8.dp), color = BarContent)
            }
            // the same numbers as the pens, 1 to 300
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Step("−") { setWidth(stepped(width, -1)) }
                SizeTrack(width, setWidth, BarContent, BarColor, Modifier.weight(1f).padding(horizontal = 4.dp))
                Step("+") { setWidth(stepped(width, 1)) }
            }
        }
    }
}
