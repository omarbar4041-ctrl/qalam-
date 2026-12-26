package com.qalam.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

/** Asks for the camera only when the teacher turns the window on. */
@Composable
fun rememberCameraToggle(visible: Boolean, change: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { change(it) }
    return {
        when {
            visible -> change(false)
            context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED -> change(true)
            else -> ask.launch(Manifest.permission.CAMERA)
        }
    }
}

/** Draggable front camera preview; the screen recording captures it. */
@Composable
fun BoxScope.CameraWindow() {
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    var camera by remember { mutableStateOf<CameraPreview?>(null) }
    DisposableEffect(Unit) { onDispose { camera?.close() } }
    Box(
        Modifier.align(Alignment.Center).offset { IntOffset(x.roundToInt(), y.roundToInt()) }.size(200.dp, 150.dp)
    ) {
        AndroidView(factory = { context -> CameraPreview(context).also { camera = it } })
        // transparent layer on top, because the native view would swallow the drag
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            detectDragGestures { change, drag -> change.consume(); x += drag.x; y += drag.y }
        })
    }
}

class CameraPreview(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    private var device: CameraDevice? = null
    private var closed = false

    init { surfaceTextureListener = this }

    @SuppressLint("MissingPermission")
    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        closed = false
        runCatching {
            val manager = context.getSystemService(CameraManager::class.java)
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_FRONT
            } ?: manager.cameraIdList.first()
            texture.setDefaultBufferSize(640, 480)
            val surface = Surface(texture)
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(opened: CameraDevice) {
                    if (closed) { opened.close(); return }
                    device = opened
                    runCatching {
                        val request = opened.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply { addTarget(surface) }
                        @Suppress("DEPRECATION")
                        opened.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(session: CameraCaptureSession) {
                                runCatching { session.setRepeatingRequest(request.build(), null, null) }
                            }
                            override fun onConfigureFailed(session: CameraCaptureSession) = failed()
                        }, null)
                    }.onFailure { failed() }
                }
                override fun onDisconnected(camera: CameraDevice) = camera.close()
                override fun onError(camera: CameraDevice, error: Int) { camera.close(); failed() }
            }, Handler(Looper.getMainLooper()))
        }.onFailure { failed() }
    }

    private fun failed() = Toast.makeText(context, L("تعذر تشغيل الكاميرا"), Toast.LENGTH_SHORT).show()

    fun close() {
        closed = true
        device?.close()
        device = null
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {}
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean { close(); return true }
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
}
