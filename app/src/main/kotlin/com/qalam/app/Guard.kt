package com.qalam.app

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.qalam.app.core.NoWriteZones

/** Keeps the pen away from the floating circle, and the circle still while the pen is writing. */
object Guard {
    val zones = NoWriteZones()
    private var wroteAt = -10_000L

    fun wrote() { wroteAt = SystemClock.uptimeMillis() }

    /** A line is being written, or was a moment ago: a touch on the circle is most likely the hand. */
    val writing get() = SystemClock.uptimeMillis() - wroteAt < 500

    /** How far around the centre of the circle nothing is written, in dp. */
    const val RADIUS = 40f
}

/** Marks the place of a circle on the page as closed to writing, for as long as it is there. */
@Composable
fun Modifier.noWriting(): Modifier {
    val key = remember { Any() }
    val radius = with(LocalDensity.current) { Guard.RADIUS.dp.toPx() }
    DisposableEffect(key) { onDispose { Guard.zones.remove(key) } }
    return onGloballyPositioned {
        val at = it.positionInWindow()
        Guard.zones.put(key, at.x + it.size.width / 2f, at.y + it.size.height / 2f, radius)
    }
}
