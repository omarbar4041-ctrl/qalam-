package com.qalam.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

/** Shows only the page on a connected screen: no toolbars, no selection box. */
@Composable
fun ExternalScreen(source: () -> InkView?) {
    val activity = LocalContext.current as Activity
    val current by rememberUpdatedState(source)
    DisposableEffect(Unit) {
        val manager = activity.getSystemService(DisplayManager::class.java)
        var shown: Presentation? = null
        fun update() {
            val display = manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()
            if (shown?.display?.displayId == display?.displayId && shown?.isShowing == true) return
            shown?.dismiss()
            shown = display?.let { runCatching { PageScreen(activity, it) { current() }.apply { show() } }.getOrNull() }
        }
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = update()
            override fun onDisplayRemoved(id: Int) = update()
            override fun onDisplayChanged(id: Int) {}
        }
        manager.registerDisplayListener(listener, null)
        update()
        onDispose {
            manager.unregisterDisplayListener(listener)
            shown?.dismiss()
        }
    }
}

private class PageScreen(context: Context, display: Display, private val source: () -> InkView?) :
    Presentation(context, display) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(AudienceView(context, source))
    }
}

@SuppressLint("ViewConstructor")
private class AudienceView(context: Context, private val source: () -> InkView?) : View(context) {
    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        source()?.drawForAudience(canvas, width, height)
        postInvalidateDelayed(33)
    }
}
