package com.qalam.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import org.json.JSONObject

private const val LATEST = "https://api.github.com/repos/omarbar4041-ctrl/qalam-/releases/latest"

private class Release(val code: Long, val url: String)

private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = 15_000
    readTimeout = 30_000
}

/** The newest published build, or null when offline, nothing is published or it is not newer. */
private fun newer(context: Context): Release? = runCatching {
    val json = JSONObject(connect(LATEST).inputStream.bufferedReader().use { it.readText() })
    val code = json.getString("tag_name").removePrefix("v").toLong()
    val url = json.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
    val installed = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
    Release(code, url).takeIf { code > installed }
}.getOrNull()

/** Downloads the APK into an install session; Android then installs it over this app, keeping the notebooks. */
private fun install(context: Context, url: String) {
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    params.setAppPackageName(context.packageName)
    if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    val id = installer.createSession(params)
    try {
        installer.openSession(id).use { session ->
            session.openWrite("qalam.apk", 0, -1).use { out ->
                connect(url).inputStream.use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val done = PendingIntent.getBroadcast(context, id, Intent(context, UpdateReceiver::class.java), flags)
            session.commit(done.intentSender)
        }
    } catch (e: Exception) {
        runCatching { installer.abandonSession(id) }
        throw e
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> Toast.makeText(context, "تعذر تثبيت التحديث", Toast.LENGTH_LONG).show()
        }
    }
}

/** Looks for an update once at launch and offers it. */
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current.applicationContext
    var found by remember { mutableStateOf<Release?>(null) }
    LaunchedEffect(Unit) {
        thread {
            val release = newer(context)
            context.mainExecutor.execute { found = release }
        }
    }
    val release = found ?: return
    AlertDialog(
        onDismissRequest = { found = null },
        title = { Text("فيه تحديث جديد") },
        text = { Text("دفاترك هتفضل زي ما هي. التطبيق ممكن يقفل بعد التثبيت، افتحه تاني.") },
        confirmButton = {
            TextButton({
                found = null
                Toast.makeText(context, "جاري تنزيل التحديث...", Toast.LENGTH_LONG).show()
                thread {
                    runCatching { install(context, release.url) }.onFailure {
                        context.mainExecutor.execute { Toast.makeText(context, "تعذر تنزيل التحديث", Toast.LENGTH_LONG).show() }
                    }
                }
            }) { Text("حدّث") }
        },
        dismissButton = { TextButton({ found = null }) { Text("بعدين") } },
    )
}
