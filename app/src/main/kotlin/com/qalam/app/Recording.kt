package com.qalam.app

import android.Manifest
import android.app.*
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.qalam.app.core.Chapters
import kotlin.math.max
import kotlin.math.min

enum class RecordState { IDLE, RECORDING, PAUSED }

/** Foreground service: records the screen and microphone into Movies/Qalam. */
class RecordService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var output: ParcelFileDescriptor? = null
    private var uri: Uri? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> runCatching { start(intent) }.onFailure {
                toast(L("تعذر بدء التسجيل: ${it.message}", "Could not start recording: ${it.message}"))
                finish(keep = false)
            }
            PAUSE -> if (state == RecordState.RECORDING) { recorder?.pause(); chapters?.pause(now()); state = RecordState.PAUSED }
            RESUME -> if (state == RecordState.PAUSED) { recorder?.resume(); chapters?.resume(now()); state = RecordState.RECORDING }
            else -> finish(keep = true)
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun start(intent: Intent) {
        if (recorder != null) return
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("record", L("التسجيل"), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, RecordService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, "record")
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle(L("قلم يسجل الشاشة"))
            .addAction(Notification.Action.Builder(null, L("إيقاف"), stop).build())
            .build()
        // the foreground service must be running before the projection is requested
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(1, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        }

        val data = intent.getParcelableExtra<Intent>("data")!!
        val media = getSystemService(MediaProjectionManager::class.java)
            .getMediaProjection(intent.getIntExtra("code", 0), data)!!
        projection = media
        media.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = finish(keep = true)
        }, Handler(Looper.getMainLooper()))

        // keep the screen's shape, at most 1920x1080, with even sides
        val metrics = resources.displayMetrics
        val long = max(metrics.widthPixels, metrics.heightPixels).toFloat()
        val short = min(metrics.widthPixels, metrics.heightPixels).toFloat()
        val k = min(1f, min(1920f / long, 1080f / short))
        val width = (metrics.widthPixels * k).toInt() / 2 * 2
        val height = (metrics.heightPixels * k).toInt() / 2 * 2

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "qalam-${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Qalam")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val target = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)!!
        uri = target
        val file = contentResolver.openFileDescriptor(target, "rw")!!
        output = file

        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        recorder = r
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioEncodingBitRate(128_000)
        r.setAudioSamplingRate(44_100)
        r.setVideoSize(width, height)
        r.setVideoFrameRate(30)
        r.setVideoEncodingBitRate(8_000_000)
        r.setOutputFile(file.fileDescriptor)
        r.prepare()
        display = media.createVirtualDisplay(
            "qalam", width, height, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null,
        )
        r.start()
        chapters = Chapters(now()).also { it.mark(now(), title) }
        state = RecordState.RECORDING
    }

    private fun finish(keep: Boolean) {
        val r = recorder
        recorder = null
        val target = uri
        uri = null
        val saved = keep && r != null && runCatching { r.stop() }.isSuccess
        r?.release()
        display?.release(); display = null
        output?.close(); output = null
        if (target != null) {
            if (saved) {
                contentResolver.update(target, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                toast(L("تم حفظ الفيديو في Movies/Qalam"))
                saveChapters()
            } else contentResolver.delete(target, null, null)
        }
        projection?.let { projection = null; it.stop() }
        chapters = null
        state = RecordState.IDLE
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun saveChapters() {
        val text = chapters?.text().orEmpty()
        if (text.isEmpty()) return
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "qalam-chapters-${System.currentTimeMillis()}.txt")
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/Qalam")
            }
            val target = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            contentResolver.openOutputStream(target)!!.use { it.write(text.toByteArray()) }
        }.onFailure { toast(L("تعذر حفظ فهرس الفيديو")) }
    }

    override fun onDestroy() {
        if (recorder != null) finish(keep = true)
        super.onDestroy()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    companion object {
        const val START = "start"
        const val STOP = "stop"
        const val PAUSE = "pause"
        const val RESUME = "resume"
        var state by mutableStateOf(RecordState.IDLE)
            private set
        private var chapters: Chapters? = null
        private var title = ""
        private fun now() = SystemClock.elapsedRealtime()

        /** Called when the teacher moves to another page. */
        fun chapter(name: String) {
            title = name
            chapters?.mark(now(), name)
        }
    }
}

private fun Context.command(action: String) {
    startService(Intent(this, RecordService::class.java).setAction(action))
}

@Composable
fun RecordButtons() {
    val activity = LocalContext.current as Activity
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            activity.startForegroundService(
                Intent(activity, RecordService::class.java).setAction(RecordService.START)
                    .putExtra("code", result.resultCode).putExtra("data", data),
            )
        }
    }
    fun ask() = capture.launch(activity.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) ask() else Toast.makeText(activity, L("التسجيل يحتاج إذن الميكروفون"), Toast.LENGTH_LONG).show()
    }
    val state = RecordService.state

    // the video size is fixed once recording starts, so the screen must not rotate
    LaunchedEffect(state == RecordState.IDLE) {
        activity.requestedOrientation =
            if (state == RecordState.IDLE) Turn.wanted(activity)
            else ActivityInfo.SCREEN_ORIENTATION_LOCKED
    }

    if (state == RecordState.IDLE) {
        TextButton(onClick = {
            if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) ask()
            else microphone.launch(Manifest.permission.RECORD_AUDIO)
        }) { Text(L("● تسجيل")) }
    } else {
        TextButton(onClick = {
            activity.command(if (state == RecordState.PAUSED) RecordService.RESUME else RecordService.PAUSE)
        }) { Text(if (state == RecordState.PAUSED) L("استئناف") else L("إيقاف مؤقت")) }
        TextButton(onClick = { activity.command(RecordService.STOP) }) { Text(L("■ إنهاء التسجيل")) }
    }
}
