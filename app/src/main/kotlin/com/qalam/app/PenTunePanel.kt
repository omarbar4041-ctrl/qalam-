package com.qalam.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Sliders that change the platforms pen while the page stays open to write on and compare. */
@Composable
fun PenTunePanel(modifier: Modifier, changed: () -> Unit, close: () -> Unit) = Surface(
    modifier.fillMaxWidth().padding(8.dp), shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 12.dp,
) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
        @Composable
        fun Line(name: String, value: Float, range: ClosedFloatingPointRange<Float>, set: (Float) -> Unit) =
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$name  ${"%.2f".format(value)}", Modifier.width(150.dp), style = MaterialTheme.typography.bodySmall)
                Slider(value, { set(it); changed() }, Modifier.weight(1f).height(32.dp), valueRange = range)
            }
        Line("السمك", PenTune.body, 0.5f..2.5f) { PenTune.body = it }
        Line("سمك الأطراف", PenTune.tip, 0.15f..1.8f) { PenTune.tip = it }
        Line("طول الطرف", PenTune.reach, 1f..40f) { PenTune.reach = it }
        Line("تأثير الضغط", PenTune.pressure, 0f..1f) { PenTune.pressure = it }
        Line("النازل أتقل", PenTune.down, 0f..0.7f) { PenTune.down = it }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            TextButton(onClick = { PenTune.reset(); changed() }) { Text("رجّع الأصلي") }
            Button(onClick = close) { Text("احفظ") }
        }
    }
}
