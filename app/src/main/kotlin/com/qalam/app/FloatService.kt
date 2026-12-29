package com.qalam.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import android.widget.Toast
import kotlin.math.abs

/**
 * The pen circle over other apps. With the finger on, the screen is a sheet of glass to write on;
 * with it off, touches go straight through to whatever is underneath and only the small circle is left.
 */
class FloatService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    private val life = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = life
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    private lateinit var windows: WindowManager
    private lateinit var state: FloatState
    private val pen = FloatPen()
    private lateinit var sheet: FloatInk
    private lateinit var sheetAt: WindowManager.LayoutParams
    private var open: ComposeView? = null
    private var openAt: WindowManager.LayoutParams? = null
    private val dots = ArrayList<View>()
    private var added = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        life.currentState = Lifecycle.State.RESUMED
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        notice()
        if (!added) runCatching { build() }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    private fun notice() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("float", L("الدائرة العائمة", "Floating circle"), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, FloatService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, "float")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(L("دائرة قلم شغالة", "Qalam circle is on"))
            .setContentText(L("اضغط لإغلاقها", "Press to close it"))
            .setContentIntent(stop)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(7, note)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.LEFT }

    private fun compose(content: @Composable () -> Unit) = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@FloatService)
        setViewTreeSavedStateRegistryOwner(this@FloatService)
        setContent(content)
    }

    private fun build() {
        // the service may be running without the app's screen ever having been opened
        val prefs = getSharedPreferences("qalam", MODE_PRIVATE)
        TextFonts.load(this)
        Lang.english = prefs.getBoolean("english", false)
        Ui.night = prefs.getBoolean("night", false)
        Ui.mono = prefs.getBoolean("mono", false)
        Ui.classic = true
        CircleLook.load(this)
        windows = getSystemService(WindowManager::class.java)
        state = FloatState(this)
        sheet = FloatInk(this, pen)
        sheetAt = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        passThrough()
        // the same choice as in the app: the screen does not lock while the circle is there
        if (prefs.getBoolean("awake", false)) sheetAt.flags = sheetAt.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        sheet.blocked = ::underDot
        sheet.passGesture = ::passGesture
        QalamAccess.onScroll = sheet::scrolled
        QalamAccess.onScreen = sheet::show
        QalamAccess.screen?.let(sheet::show)
        windows.addView(sheet, sheetAt)
        added = true
        // one circle, or one for pens and one for colours, as inside the app
        if (prefs.getBoolean("twoBubbles", false)) { dot(1, "bfx", "bfy", 0.94f, 0.5f); dot(2, "bcx", "bcy", 0.94f, 0.76f) }
        else dot(0, "bfx", "bfy", 0.94f, 0.5f)
        // writing or using the phone: its own button, outside the circle
        dot(FINGER, "ffx", "ffy", 0.94f, 0.34f)
    }

    /** Two fingers on the writing sheet move the phone underneath: the sheet steps aside while they are replayed. */
    private fun passGesture(one: List<PointF>, two: List<PointF>, ms: Long) {
        val access = QalamAccess.live
        if (access == null) {
            askAccess()
            return
        }
        passThrough()
        windows.updateViewLayout(sheet, sheetAt)
        sheet.postDelayed({
            access.replay(one, two, ms) {
                sheet.post { if (added && state.finger) { writingSheet(); windows.updateViewLayout(sheet, sheetAt) } }
            }
        }, 90)
    }

    private fun askAccess() {
        Toast.makeText(this, L("لتحريك الهاتف بإصبعين: فعّل «قلم» من إمكانية الوصول", "To move the phone with two fingers, turn on Qalam in Accessibility"), Toast.LENGTH_LONG).show()
        // the settings open once by themselves; after that only the reminder shows
        if (state.prefs.getBoolean("askedAccess", false)) return
        state.prefs.edit().putBoolean("askedAccess", true).apply()
        setWriting(false)
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun writingSheet() {
        sheetAt.flags = sheetAt.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        sheetAt.alpha = 1f
    }

    /** A closed circle in its own small window: pulled to move it, pressed to open it. */
    @SuppressLint("ClickableViewAccessibility")
    private fun dot(mode: Int, keyX: String, keyY: String, homeX: Float, homeY: Float) {
        val screen = resources.displayMetrics
        fun place(value: Float, home: Float) = if (value in 0f..1f) value else home
        val at = params(dp(44), dp(44))
        // it stays exactly where it was put, also when its guard reaches past the edge
        at.flags = at.flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        fun put(f: Offset) {
            at.x = (f.x * screen.widthPixels - at.width / 2).toInt()
            at.y = (f.y * screen.heightPixels - at.height / 2).toInt()
        }
        var frac = Offset(place(state.prefs.getFloat(keyX, -1f), homeX), place(state.prefs.getFloat(keyY, -1f), homeY))
        put(frac)
        val holder = object : FrameLayout(this) {
            var fromX = 0f
            var fromY = 0f
            var startX = 0
            var startY = 0
            var moved = false
            var ignored = false
            override fun onInterceptTouchEvent(e: MotionEvent) = true
            override fun onTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        fromX = e.rawX; fromY = e.rawY; startX = at.x; startY = at.y; moved = false
                        // the guard around the circle only swallows touches, and so does the hand while writing
                        ignored = sheet.writing || abs(e.x - width / 2) > dp(22) || abs(e.y - height / 2) > dp(22)
                    }
                    MotionEvent.ACTION_MOVE -> if (!ignored) {
                        // while writing is on, the circle moves only after being held still for a moment
                        if (!moved && state.finger && e.eventTime - e.downTime < 450) {
                            if (abs(e.rawX - fromX) > dp(8) || abs(e.rawY - fromY) > dp(8)) ignored = true
                        } else if (abs(e.rawX - fromX) > dp(8) || abs(e.rawY - fromY) > dp(8)) moved = true
                        if (moved) {
                            at.x = startX + (e.rawX - fromX).toInt()
                            at.y = startY + (e.rawY - fromY).toInt()
                            windows.updateViewLayout(this, at)
                        }
                    }
                    MotionEvent.ACTION_UP -> if (!ignored) {
                        frac = Offset(
                            ((at.x + at.width / 2) / screen.widthPixels.toFloat()).coerceIn(0f, 1f),
                            ((at.y + at.height / 2) / screen.heightPixels.toFloat()).coerceIn(0f, 1f),
                        )
                        if (moved) state.prefs.edit().putFloat(keyX, frac.x).putFloat(keyY, frac.y).apply()
                        else if (mode == FINGER) setWriting(!state.finger)
                        else openCircle(mode, frac) { f ->
                            frac = f
                            state.prefs.edit().putFloat(keyX, f.x).putFloat(keyY, f.y).apply()
                            put(f)
                            windows.updateViewLayout(this, at)
                        }
                    }
                }
                return true
            }
        }
        holder.setViewTreeLifecycleOwner(this)
        holder.setViewTreeSavedStateRegistryOwner(this)
        holder.addView(compose { if (mode == FINGER) FingerDot(state) else FloatDot(state, mode) }, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER))
        windows.addView(holder, at)
        dots.add(holder)
    }

    private fun underDot(x: Float, y: Float): Boolean {
        val here = IntArray(2)
        val there = IntArray(2)
        sheet.getLocationOnScreen(here)
        return dots.any {
            it.getLocationOnScreen(there)
            val dx = x + here[0] - (there[0] + it.width / 2)
            val dy = y + here[1] - (there[1] + it.height / 2)
            it.visibility == View.VISIBLE && dx * dx + dy * dy <= dp(34) * dp(34)
        }
    }

    /** While writing is on, each circle's window grows into a guard that swallows the touches around it. */
    private fun guard(on: Boolean) = dots.forEach { dot ->
        val at = dot.layoutParams as WindowManager.LayoutParams
        val size = dp(if (on) 68 else 44)
        at.x += (at.width - size) / 2
        at.y += (at.height - size) / 2
        at.width = size
        at.height = size
        dot.background = if (on) GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x1F000000) } else null
        windows.updateViewLayout(dot, at)
    }

    private fun openCircle(mode: Int, start: Offset, moved: (Offset) -> Unit) {
        if (open != null) return
        val at = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        val view = compose {
            FloatCircle(
                state, mode, start, moved,
                setFinger = { setWriting(it) },
                undo = { sheet.undo() }, redo = { sheet.redo() }, clear = { sheet.clear() },
                type = { state.apply(pen); sheet.type(it) },
                keyboard = { on -> focus(on) },
                close = { closeCircle() },
                quit = { stopSelf() },
            )
        }
        windows.addView(view, at)
        open = view
        openAt = at
        dots.forEach { it.visibility = View.GONE }
    }

    private fun focus(on: Boolean) {
        val view = open ?: return
        val at = openAt ?: return
        at.flags = if (on) at.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else at.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        windows.updateViewLayout(view, at)
    }

    private fun closeCircle() {
        val view = open ?: return
        open = null
        openAt = null
        state.panel = ""
        state.apply(pen)
        // after the touch that closed it is over
        view.post { runCatching { windows.removeView(view) } }
        dots.forEach { it.visibility = View.VISIBLE }
    }

    /** Android lets touches through a window of another app only while it is a little see-through. */
    private fun passThrough() {
        sheetAt.flags = sheetAt.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        sheetAt.alpha = if (Build.VERSION.SDK_INT >= 31) getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch else 1f
    }

    private fun setWriting(on: Boolean) {
        state.finger = on
        state.apply(pen)
        if (on) writingSheet() else passThrough()
        windows.updateViewLayout(sheet, sheetAt)
        guard(on)
    }

    override fun onDestroy() {
        life.currentState = Lifecycle.State.DESTROYED
        QalamAccess.onScroll = null
        QalamAccess.onScreen = null
        if (added) {
            runCatching { windows.removeView(sheet) }
            dots.forEach { runCatching { windows.removeView(it) } }
            open?.let { runCatching { windows.removeView(it) } }
            added = false
        }
        super.onDestroy()
    }

    companion object {
        private const val STOP = "stop"
        private const val FINGER = -1

        /** Starts the circle and steps out of قلم; asks first for the permission to show over other apps. */
        fun open(activity: Activity) {
            if (!Settings.canDrawOverlays(activity)) {
                Toast.makeText(activity, L("فعّل «الظهور فوق التطبيقات» لقلم، وارجع دوس الزر تاني", "Allow Qalam to show over other apps, then press again"), Toast.LENGTH_LONG).show()
                runCatching {
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${activity.packageName}")))
                }
                return
            }
            activity.startForegroundService(Intent(activity, FloatService::class.java))
            activity.moveTaskToBack(true)
        }
    }
}
