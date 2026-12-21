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

/**
 * While the screen is shared the page is drawn twice and sent out, so a screen running at 120 or 144 Hz
 * is held at 60: the picture that leaves the tablet is 60 frames a second at most, and the extra frames
 * only make the sharing stutter and hang. It applies when a second screen is connected, or when the
 * reader switches it on (for mirroring such as Smart View, which the app cannot see).
 */
object Sharing {
    @Volatile var external = false
    @Volatile var manual = false
    val limit get() = external || manual
}

@Suppress("DEPRECATION")
private fun Activity.holdRefreshRate(limited: Boolean) {
    val display = windowManager.defaultDisplay
    val now = display.mode
    val same = display.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
    val pick = (if (limited) same.filter { it.refreshRate <= 61f }.maxByOrNull { it.refreshRate } else null)
        ?: same.maxByOrNull { it.refreshRate } ?: return
    window.attributes = window.attributes.apply { preferredDisplayModeId = pick.modeId; preferredRefreshRate = pick.refreshRate }
    if (android.os.Build.VERSION.SDK_INT >= 35) window.decorView.requestedFrameRate = pick.refreshRate
}

/** Shows only the page on a connected screen: no toolbars, no selection box. */
@Composable
fun ExternalScreen(holdSixty: Boolean, source: () -> InkView?) {
    val activity = LocalContext.current as Activity
    val current by rememberUpdatedState(source)
    val applied = remember { BooleanArray(1) } // survives recomposition, so the rate is only changed when it has to be
    fun rate() {
        val limited = Sharing.limit
        if (limited == applied[0]) return
        applied[0] = limited
        runCatching { activity.holdRefreshRate(limited) }
        current()?.applyFrameRate()
    }
    LaunchedEffect(holdSixty) { Sharing.manual = holdSixty; rate() }
    DisposableEffect(Unit) {
        val manager = activity.getSystemService(DisplayManager::class.java)
        var shown: Presentation? = null
        fun update() {
            val display = manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()
            Sharing.external = display != null
            rate()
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
            Sharing.external = false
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
    private var shownView: InkView? = null
    private var shownStamp = -1

    // looks at every screen frame whether the main screen drew something new, and draws again only then
    private val watch = object : Runnable {
        override fun run() {
            val v = source()
            if (v !== shownView || (v?.drawStamp ?: -1) != shownStamp) invalidate()
            postOnAnimation(this)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postOnAnimation(watch)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(watch)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val v = source()
        shownView = v
        shownStamp = v?.drawStamp ?: -1
        canvas.drawColor(Color.BLACK)
        v?.drawForAudience(canvas, width, height)
    }
}
