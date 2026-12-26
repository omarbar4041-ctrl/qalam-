package com.qalam.app

import android.app.Activity
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.roundToInt

/** Hides the system bars while presenting. */
@Composable
fun Immersive(enabled: Boolean) {
    val activity = LocalContext.current as Activity
    DisposableEffect(enabled) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (enabled) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        // the status and navigation bars stay hidden everywhere (see MainActivity)
        onDispose {}
    }
}

/** Small toolbar that can be dragged by its handle (either hand) and collapsed. */
@Composable
fun BoxScope.FloatingBar(content: @Composable RowScope.() -> Unit) {
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    var hidden by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.align(Alignment.BottomCenter).offset { IntOffset(x.roundToInt(), y.roundToInt()) }.padding(12.dp),
        shape = MaterialTheme.shapes.large,
        shadowElevation = 6.dp,
        tonalElevation = 3.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⠿", Modifier.pointerInput(Unit) {
                detectDragGestures { change, drag -> change.consume(); x += drag.x; y += drag.y }
            }.padding(16.dp))
            TextButton(onClick = { hidden = !hidden }) { Text(if (hidden) L("إظهار") else L("إخفاء")) }
            if (!hidden) Row(
                Modifier.widthIn(max = 520.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}
