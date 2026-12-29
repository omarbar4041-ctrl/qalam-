package com.qalam.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.graphics.Path
import android.graphics.PointF
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.qalam.app.core.ScrollMeter
import kotlin.math.abs
import kotlin.math.hypot

/**
 * What only an accessibility service may do, for the circle over other apps: move the phone under the
 * writing with two fingers, and hear which screen is shown and how far it scrolled, so the writing
 * stays with what it was written on. It never reads the words on the screen.
 */
class QalamAccess : AccessibilityService() {
    private val meter = ScrollMeter()

    override fun onServiceConnected() { live = this }
    override fun onDestroy() { if (live === this) live = null; super.onDestroy() }
    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val app = e.packageName?.toString() ?: return
        // our own windows, the status bar and the keyboard are not another screen
        if (app == packageName || app == "com.android.systemui" || app == keyboard()) return
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val name = e.className?.toString() ?: return
                // menus, dialogs and toasts report too: only a real screen of an app counts
                if (runCatching { packageManager.getActivityInfo(ComponentName(app, name), 0) }.isFailure) return
                meter.forget()
                screen = "$app/$name"
                onScreen?.invoke("$app/$name")
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                val (dx, dy) = meter.moved("$app/${e.windowId}/${e.className}", e.scrollDeltaX, e.scrollDeltaY, e.scrollX, e.scrollY)
                if (dx != 0 || dy != 0) onScroll?.invoke(dx, dy)
            }
        }
    }

    private fun keyboard() = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    /** Does on the phone underneath what two fingers did on the writing sheet. */
    fun replay(one: List<PointF>, two: List<PointF>, ms: Long, done: () -> Unit) {
        fun apart(i: Int, j: Int) = hypot(one[i].x - two[j].x, one[i].y - two[j].y)
        val pinch = abs(apart(one.lastIndex, two.lastIndex) - apart(0, 0)) > 40 * resources.displayMetrics.density
        fun path(points: List<PointF>) = Path().apply {
            moveTo(points[0].x.coerceAtLeast(0f), points[0].y.coerceAtLeast(0f))
            points.drop(1).forEach { lineTo(it.x.coerceAtLeast(0f), it.y.coerceAtLeast(0f)) }
        }
        // two fingers moving together scroll as one finger does; only a pinch needs both
        val lines = if (pinch) listOf(one, two) else listOf(List(minOf(one.size, two.size)) {
            PointF((one[it].x + two[it].x) / 2, (one[it].y + two[it].y) / 2)
        })
        val gesture = GestureDescription.Builder()
        lines.forEach { gesture.addStroke(GestureDescription.StrokeDescription(path(it), 0, ms.coerceIn(60, 3000))) }
        val told = object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) = done()
            override fun onCancelled(d: GestureDescription?) = done()
        }
        if (!dispatchGesture(gesture.build(), told, null)) done()
    }

    companion object {
        var live: QalamAccess? = null
        /** The screen last seen, so writing begun before the first change is known to belong to it. */
        var screen: String? = null
        var onScroll: ((Int, Int) -> Unit)? = null
        var onScreen: ((String) -> Unit)? = null
    }
}
