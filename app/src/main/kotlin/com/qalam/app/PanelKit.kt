package com.qalam.app

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The parts the pen and highlighter settings are made of. They take their colours and corners from the
 * toolbar, so the cards look like a piece of it in every style: white, night, or plain black pictures.
 */

/** What marks the chosen thing, the same square the toolbar puts behind the chosen tool. */
val Pick: Color get() = if (Ui.mono) Color(0xFF111111) else Color(0xFF3B7CF6)

@Composable
fun BarCard(modifier: Modifier, width: Dp, title: String, close: () -> Unit, extra: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier.padding(8.dp).widthIn(max = width).fillMaxWidth().pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
    shape = RoundedCornerShape(16.dp), color = BarColor, contentColor = BarContent, shadowElevation = 8.dp,
    border = BorderStroke(1.dp, BarContent.copy(alpha = 0.10f)),
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 16.sp)
            extra()
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).clickable(onClick = close).semantics { contentDescription = L("إغلاق") }, Alignment.Center) {
                Text("✕", fontSize = 16.sp)
            }
        }
        content()
    }
}

/** One button of a row of choices, drawn like a button of the toolbar. */
@Composable
fun Choose(modifier: Modifier, name: String, on: Boolean, press: () -> Unit, content: @Composable (Color) -> Unit) = Box(
    modifier.height(40.dp).clip(RoundedCornerShape(9.dp))
        .background(if (on) Pick else BarContent.copy(alpha = 0.07f))
        .clickable(onClick = press).semantics { contentDescription = name },
    Alignment.Center,
) { content(if (on) Color.White else BarContent) }

@Composable
fun BarSwitch(name: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), fontSize = 15.sp)
    Switch(
        on, set,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White, checkedTrackColor = Pick, checkedBorderColor = Pick,
            uncheckedThumbColor = BarContent.copy(alpha = 0.55f), uncheckedTrackColor = BarContent.copy(alpha = 0.06f),
            uncheckedBorderColor = BarContent.copy(alpha = 0.3f),
        ),
    )
}

/**
 * The person's own colours, all of them in view, six in a row. The "+" opens ready shades that are added
 * with one touch, and the full colour picker. A long press removes a colour.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ColorShelf(
    mine: List<Int>, current: Int, ready: List<Int>,
    use: (Int) -> Unit, add: (Int) -> Unit, forget: (Int) -> Unit, moreColors: () -> Unit,
) {
    var adding by remember { mutableStateOf(false) }

    @Composable
    fun Dot(value: Int, chosen: Boolean, press: () -> Unit, long: (() -> Unit)? = null) = Box(
        Modifier.size(36.dp).clip(CircleShape)
            .border(2.dp, if (chosen) Pick else Color.Transparent, CircleShape)
            .combinedClickable(onClick = press, onLongClick = long).padding(4.dp)
            .background(Color(value), CircleShape).border(1.dp, BarContent.copy(alpha = 0.18f), CircleShape),
        Alignment.Center,
    ) { if (chosen) Text("✓", fontSize = 15.sp, color = if (Color(value).luminance() > 0.45f) Color.Black else Color.White) }

    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(4.dp), maxItemsInEachRow = 6) {
        mine.forEach { value -> Dot(value, current == value, { use(value) }, { forget(value) }) }
        Choose(Modifier.width(36.dp).height(36.dp), L("أضف لون"), adding, { adding = !adding }) { Text(if (adding) "−" else "+", fontSize = 22.sp, color = it) }
    }
    if (adding) Column(
        Modifier.fillMaxWidth().background(BarContent.copy(alpha = 0.05f), RoundedCornerShape(12.dp)).padding(8.dp),
        Arrangement.spacedBy(6.dp),
    ) {
        Text(L("المس لوناً لإضافته، واضغط مطولاً على لونك لحذفه"), fontSize = 12.sp, color = BarContent.copy(alpha = 0.6f))
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Arrangement.spacedBy(4.dp)) {
            ready.filter { it !in mine }.forEach { value -> Dot(value, false, { add(value); use(value) }) }
        }
        Choose(Modifier.fillMaxWidth(), L("لون مخصص"), false, moreColors) { Text(L("لون مخصص…"), fontSize = 14.sp, color = it) }
    }
}
