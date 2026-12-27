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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * The pen circle over other apps. With the finger on, the screen is a sheet of glass to write on;
 * with it off, touches go straight through to whatever is underneath and only the small circle is left.
 */
class FloatService : Service() {
    private lateinit var windows: WindowManager
    private lateinit var sheet: Ink
    private lateinit var circle: LinearLayout
    private lateinit var menu: LinearLayout
    private lateinit var sheetAt: WindowManager.LayoutParams
    private lateinit var circleAt: WindowManager.LayoutParams
    private var writing = false
    private var added = false

    override fun onBind(intent: Intent?): IBinder? = null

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

    private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(26).toFloat() }

    private fun key(text: String, color: Int = Color.WHITE, press: (TextView) -> Unit) = TextView(this).apply {
        this.text = text
        setTextColor(color)
        textSize = 20f
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(42))
        setOnClickListener { press(this) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun build() {
        windows = getSystemService(WindowManager::class.java)
        sheet = Ink(this)
        sheetAt = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        circleAt = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT).apply { x = dp(12); y = dp(140) }

        menu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val finger = key("☝") { setWriting(!writing, it) }
        menu.addView(finger)
        listOf(Color.BLACK, 0xFFE50914.toInt(), 0xFF0057FF.toInt(), 0xFF00A152.toInt(), 0xFFFFD600.toInt()).forEach { color ->
            menu.addView(key("●", if (color == Color.BLACK) Color.LTGRAY else color) { sheet.color = color })
        }
        menu.addView(key("〰") {
            sheet.thick = when (sheet.thick) { 3 -> 6; 6 -> 12; else -> 3 }
            Toast.makeText(this, L("السمك ${sheet.thick}", "Size ${sheet.thick}"), Toast.LENGTH_SHORT).show()
        })
        menu.addView(key("↶") { sheet.undo() })
        menu.addView(key("🗑") { sheet.clear() })
        menu.addView(key("✕") { stopSelf() })

        val head = TextView(this).apply {
            text = "✎"
            setTextColor(Color.WHITE)
            textSize = 24f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }
        // pulled to move, pressed to open and close
        var fromX = 0f; var fromY = 0f; var atX = 0; var atY = 0; var moved = false
        head.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { fromX = e.rawX; fromY = e.rawY; atX = circleAt.x; atY = circleAt.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - fromX) > dp(8) || abs(e.rawY - fromY) > dp(8)) moved = true
                    if (moved) {
                        circleAt.x = atX + (e.rawX - fromX).toInt()
                        circleAt.y = atY + (e.rawY - fromY).toInt()
                        windows.updateViewLayout(circle, circleAt)
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) menu.visibility = if (menu.visibility == View.GONE) View.VISIBLE else View.GONE
            }
            true
        }
        circle = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(0xE6262833.toInt())
            addView(head)
            addView(menu)
        }
        passThrough()
        windows.addView(sheet, sheetAt)
        windows.addView(circle, circleAt)
        added = true
        circle.alpha = 0.6f
    }

    /** Android lets touches through a window of another app only while it is a little see-through. */
    private fun passThrough() {
        sheetAt.flags = sheetAt.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        sheetAt.alpha = if (Build.VERSION.SDK_INT >= 31) getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch else 1f
    }

    private fun setWriting(on: Boolean, button: TextView) {
        writing = on
        if (on) {
            sheetAt.flags = sheetAt.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            sheetAt.alpha = 1f
        } else passThrough()
        windows.updateViewLayout(sheet, sheetAt)
        button.background = if (on) round(0xFF0066FF.toInt()) else null
        circle.alpha = if (on) 1f else 0.6f
    }

    override fun onDestroy() {
        if (added) {
            runCatching { windows.removeView(sheet) }
            runCatching { windows.removeView(circle) }
            added = false
        }
        super.onDestroy()
    }

    /** What is written over the other apps. Every touch leaves its mark, a dot included. */
    private class Ink(context: Context) : View(context) {
        private class Line(val path: Path, val color: Int, val width: Float)

        private val lines = ArrayList<Line>()
        private var live: Line? = null
        var color = 0xFFE50914.toInt()
        var thick = 6
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }

        fun undo() { lines.removeLastOrNull(); invalidate() }
        fun clear() { lines.clear(); invalidate() }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    requestUnbufferedDispatch(e)
                    val path = Path().apply { moveTo(e.x, e.y); lineTo(e.x + 0.1f, e.y) }
                    live = Line(path, color, thick * resources.displayMetrics.density).also { lines.add(it) }
                }
                MotionEvent.ACTION_MOVE -> live?.path?.let { path ->
                    for (i in 0 until e.historySize) path.lineTo(e.getHistoricalX(i), e.getHistoricalY(i))
                    path.lineTo(e.x, e.y)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> live = null
            }
            invalidate()
            return true
        }

        override fun onDraw(canvas: Canvas) {
            for (line in lines) {
                paint.color = line.color
                paint.strokeWidth = line.width
                canvas.drawPath(line.path, paint)
            }
        }
    }

    companion object {
        private const val STOP = "stop"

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
