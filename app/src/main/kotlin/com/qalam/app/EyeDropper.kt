package com.qalam.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private fun activityOf(context: Context): Activity? =
    generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()

/** The night veil darkens what is on screen; this gives back the colour as it really is. */
private fun unveiled(color: Int, night: Boolean): Int {
    if (!night) return color or 0xFF000000.toInt()
    fun up(v: Int) = (v * 255f / (255 - 0x55)).roundToInt().coerceIn(0, 255)
    return android.graphics.Color.rgb(
        up(android.graphics.Color.red(color)), up(android.graphics.Color.green(color)), up(android.graphics.Color.blue(color)),
    )
}

/**
 * Takes a colour from anywhere in the app: the screen is photographed without any dialog on it, then
 * the finger is put down (and may slide) on the wanted spot, and the colour under it is taken on lifting.
 */
@Composable
fun EyeDropper(take: (Int) -> Unit, cancel: () -> Unit) {
    val activity = activityOf(LocalContext.current)
    var shot by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // a moment for the panel that asked for this to leave the screen
        delay(250)
        val window = activity?.window
        val screen = window?.decorView
        if (window == null || screen == null || screen.width <= 0 || screen.height <= 0) {
            failed = true
            return@LaunchedEffect
        }
        val bitmap = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        runCatching {
            PixelCopy.request(window, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) shot = bitmap else failed = true
            }, Handler(Looper.getMainLooper()))
        }.onFailure { failed = true }
    }
    if (failed) {
        LaunchedEffect(Unit) {
            android.widget.Toast.makeText(activity, L("ماقدرتش آخد اللون من الشاشة", "Could not read the screen"), android.widget.Toast.LENGTH_SHORT).show()
            cancel()
        }
        return
    }
    Dialog(onDismissRequest = cancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.apply {
                setDimAmount(0f)
                addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
        }
        var at by remember { mutableStateOf<Offset?>(null) }
        var color by remember { mutableIntStateOf(0) }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        fun look(p: Offset): Boolean {
                            val picture = shot ?: return false
                            val here = IntArray(2).also { view.getLocationOnScreen(it) }
                            val there = IntArray(2).also { activity?.window?.decorView?.getLocationOnScreen(it) }
                            val x = (p.x + here[0] - there[0]).toInt().coerceIn(0, picture.width - 1)
                            val y = (p.y + here[1] - there[1]).toInt().coerceIn(0, picture.height - 1)
                            color = unveiled(picture.getPixel(x, y), Ui.night)
                            at = p
                            return true
                        }
                        val down = awaitFirstDown()
                        down.consume()
                        var read = look(down.position)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) {
                                if (read) take(color)
                                break
                            }
                            read = look(change.position) || read
                        }
                    }
                },
            ) {
                Row(
                    Modifier.align(Alignment.TopCenter).padding(top = 40.dp)
                        .background(Color(0xEE111111), RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(L("المس اللون اللي عايزه", "Touch the colour you want"), color = Color.White)
                    Text(L("إلغاء"), Modifier.clickable(onClick = cancel).padding(start = 16.dp, top = 8.dp, bottom = 8.dp), color = Color(0xFF8AB4FF))
                }
                // the colour under the finger, held above it where it can be seen
                at?.let { p ->
                    Box(
                        Modifier.offset {
                            val size = 72.dp.roundToPx()
                            val above = p.y - 130.dp.toPx()
                            IntOffset(p.x.roundToInt() - size / 2, (if (above > 0) above else p.y + 60.dp.toPx()).roundToInt())
                        }.size(72.dp).background(Color(color), CircleShape).border(4.dp, Color.White, CircleShape)
                            .border(1.dp, Color.Black, CircleShape),
                    )
                    // the exact spot being read
                    Box(
                        Modifier.offset { IntOffset((p.x - 6.dp.toPx()).roundToInt(), (p.y - 6.dp.toPx()).roundToInt()) }
                            .size(12.dp).border(2.dp, Color.White, CircleShape).border(1.dp, Color.Black, CircleShape),
                    )
                }
            }
        }
    }
}
