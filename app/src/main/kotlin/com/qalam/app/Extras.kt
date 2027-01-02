package com.qalam.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlin.math.roundToInt

private const val CAMSCANNER = "com.intsig.camscanner"

/** A photo waiting to be put on the open page. */
object Pictures {
    var pending by mutableStateOf<Uri?>(null)

    /** Upright, and no larger than a page needs. */
    fun read(context: Context, uri: Uri): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = maxOf(info.size.width, info.size.height)
            if (long > 2000) decoder.setTargetSize(info.size.width * 2000 / long, info.size.height * 2000 / long)
        }
    }.getOrNull()
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

@Composable
fun PictureMenu(open: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val scanned = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK)
            GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages?.firstOrNull()?.let { Pictures.pending = it.imageUri }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) Pictures.pending = uri }
    fun scan() {
        val activity = context as? Activity ?: return
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true).setPageLimit(1)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
        val failed = { toast(context, L("الماسح غير متاح على هذا الجهاز. استخدم CamScanner", "The scanner is not available here. Use CamScanner")) }
        GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
            .addOnSuccessListener { scanned.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { failed() }
    }
    DropdownMenu(open, close) {
        DropdownMenuItem({ Text(L("تصوير وقص (ماسح مستندات)", "Scan and crop")) }, { close(); scan() })
        DropdownMenuItem({ Text(L("التصوير بـ CamScanner", "Use CamScanner")) }, {
            close()
            val app = context.packageManager.getLaunchIntentForPackage(CAMSCANNER)
            if (app != null) {
                toast(context, L("بعد التصوير: مشاركة ← صورة ← قلم", "Scan, then Share → Image → Qalam"))
                context.startActivity(app)
            } else runCatching {
                toast(context, L("ثبّت CamScanner أولاً", "Install CamScanner first"))
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$CAMSCANNER")))
            }
        })
        DropdownMenuItem({ Text(L("صورة من المعرض", "From the gallery")) }, { close(); gallery.launch("image/*") })
    }
}

/** Every app that can be opened from here. Android does not let one app live inside another, so it opens beside or over قلم. */
@Composable
fun AppsDialog(close: () -> Unit) {
    val context = LocalContext.current
    val apps = remember {
        val pm = context.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }.sortedBy { it.first.lowercase() }
    }
    fun start(name: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(name) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        // a floating window where the device allows it
        val screen = context.resources.displayMetrics
        val options = ActivityOptions.makeBasic().setLaunchBounds(
            android.graphics.Rect(screen.widthPixels / 8, screen.heightPixels / 8, screen.widthPixels * 7 / 8, screen.heightPixels * 7 / 8),
        )
        runCatching { context.startActivity(intent, options.toBundle()) }
            .onFailure { toast(context, L("تعذر فتح التطبيق", "Could not open the app")) }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(L("فتح تطبيق", "Open an app")) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(apps) { (label, name) ->
                    Text(label, Modifier.fillMaxWidth().clickable { close(); start(name) }.padding(vertical = 12.dp))
                }
            }
        },
        confirmButton = { TextButton(close) { Text(L("إلغاء")) } },
    )
}

/** The website windows floating over the page. They stay while pages are turned. */
object WebWindows {
    private class Window(val id: Int) {
        var x by mutableFloatStateOf(40f + id % 4 * 40f)
        var y by mutableFloatStateOf(120f + id % 4 * 40f)
        var w by mutableFloatStateOf(340f)
        var h by mutableFloatStateOf(380f)
        var address by mutableStateOf("https://www.google.com")
        var web: WebView? = null
    }

    private val open = mutableStateListOf<Window>()
    private var made = 0

    fun add() { open.add(Window(made++)) }

    /** [selecting]: with the selection tool a window is dragged from anywhere and pinched to resize. */
    @Composable
    fun Show(selecting: Boolean) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current.density
            val wide = constraints.maxWidth / density
            val tall = constraints.maxHeight / density
            open.toList().forEach { win -> key(win.id) { One(win, selecting, density, wide, tall) } }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun One(win: Window, selecting: Boolean, density: Float, wide: Float, tall: Float) {
        fun move(dx: Float, dy: Float) {
            win.x = (win.x + dx / density).coerceIn(60f - win.w, (wide - 60f).coerceAtLeast(0f))
            win.y = (win.y + dy / density).coerceIn(0f, (tall - 40f).coerceAtLeast(0f))
        }
        fun size(w: Float, h: Float) {
            win.w = w.coerceIn(200f, wide.coerceAtLeast(200f))
            win.h = h.coerceIn(160f, tall.coerceAtLeast(160f))
        }
        DisposableEffect(Unit) { onDispose { win.web = null } }
        Column(
            Modifier.offset { IntOffset((win.x * density).roundToInt(), (win.y * density).roundToInt()) }
                .requiredSize(win.w.dp, win.h.dp).shadow(8.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp)).background(Color.White)
                .border(if (selecting) 2.dp else 1.dp, if (selecting) Color(0xFF0066FF) else Color.LightGray, RoundedCornerShape(12.dp)),
        ) {
            // the top strip: pull it to move; back, the address, and close
            Row(
                Modifier.fillMaxWidth().height(40.dp).background(Color(0xFFEDEFF5))
                    .pointerInput(wide, tall) { detectDragGestures { c, d -> c.consume(); move(d.x, d.y) } },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("⠿", Modifier.padding(horizontal = 10.dp), color = Color.Gray)
                Text("‹", Modifier.clickable { win.web?.let { if (it.canGoBack()) it.goBack() } }.padding(horizontal = 10.dp), color = Color.Black, style = MaterialTheme.typography.titleLarge)
                var typed by remember { mutableStateOf("") }
                Box(Modifier.weight(1f).background(Color.White, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 5.dp)) {
                    if (typed.isEmpty()) Text(L("اكتب عنوان موقع أو ابحث", "Address or search"), color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                    BasicTextField(
                        typed, { typed = it }, Modifier.fillMaxWidth(), singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            val text = typed.trim()
                            if (text.isNotEmpty()) {
                                win.address = when {
                                    text.startsWith("https://") || text.startsWith("http://") -> text
                                    '.' in text && ' ' !in text -> "https://$text"
                                    else -> "https://www.google.com/search?q=" + Uri.encode(text)
                                }
                                win.web?.loadUrl(win.address)
                            }
                        }),
                    )
                }
                Text("✕", Modifier.clickable { open.remove(win) }.padding(horizontal = 12.dp), color = Color.Black)
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = object : WebViewClient() {
                                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) { win.address = url }
                            }
                            loadUrl(win.address)
                            win.web = this
                        }
                    },
                    onRelease = { it.destroy() },
                )
                if (selecting) Box(
                    Modifier.fillMaxSize().background(Color(0x110066FF)).pointerInput(wide, tall) {
                        detectTransformGestures { _, pan, zoom, _ -> move(pan.x, pan.y); size(win.w * zoom, win.h * zoom) }
                    },
                )
                // the corner: pull it to make the window bigger or smaller
                Box(
                    Modifier.align(Alignment.BottomEnd).size(34.dp).background(Color(0xCC0066FF), RoundedCornerShape(topStart = 14.dp))
                        .pointerInput(wide, tall) { detectDragGestures { c, d -> c.consume(); size(win.w + d.x / density, win.h + d.y / density) } },
                    Alignment.Center,
                ) { Text("⤡", color = Color.White) }
            }
        }
    }
}
