package com.qalam.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.wifi.WifiManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import org.json.JSONObject

private const val LATEST = "https://api.github.com/repos/omarbar4041-ctrl/qalam-/releases/latest"

private class Release(val code: Long, val url: String)

/** What the update dialog shows: nothing, a download with its progress (-1 = unknown), the install, or a failure. */
private sealed interface Phase {
    object Idle : Phase
    class Downloading(val percent: Int) : Phase
    object Installing : Phase
    class Failed(val text: String) : Phase
}

private var phase by mutableStateOf<Phase>(Phase.Idle)

private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = 15_000
    readTimeout = 30_000
}

/** The newest published build (null when it is not newer than this one); fails when it cannot be asked. */
private fun newer(context: Context): Result<Release?> = runCatching {
    val json = JSONObject(connect(LATEST).inputStream.bufferedReader().use { it.readText() })
    val code = json.getString("tag_name").removePrefix("v").toLong()
    val url = json.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
    val installed = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
    Release(code, url).takeIf { code > installed }
}

/** The update waiting to be offered. */
private var found by mutableStateOf<Release?>(null)

/** The settings button: asks now, and says so when there is nothing new or no connection. */
fun checkForUpdate(context: Context) {
    val app = context.applicationContext
    fun say(text: String) = Toast.makeText(app, text, Toast.LENGTH_LONG).show()
    if (phase is Phase.Downloading || phase == Phase.Installing) return
    say(L("بدوّر على تحديث..."))
    thread {
        val answer = newer(app)
        app.mainExecutor.execute {
            answer.onSuccess { release ->
                if (release == null) say(L("إنت على آخر نسخة (${versionName(app)})", "You have the latest version (${versionName(app)})")) else found = release
            }.onFailure { say(L("معرفتش أوصل للتحديثات. اتأكد إن النت شغال وجرّب تاني.")) }
        }
    }
}

fun versionName(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

/** Downloads the APK into an install session; Android then installs it over this app, keeping the notebooks. */
private fun install(context: Context, url: String) {
    phase = Phase.Downloading(0)
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    params.setAppPackageName(context.packageName)
    if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    val id = installer.createSession(params)
    try {
        installer.openSession(id).use { session ->
            session.openWrite("qalam.apk", 0, -1).use { out ->
                val connection = connect(url)
                val total = connection.contentLengthLong
                var done = 0L
                var last = -1
                connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        val percent = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else -1
                        if (percent != last) { last = percent; phase = Phase.Downloading(percent) }
                    }
                }
                if (total > 0 && done != total) throw java.io.IOException("incomplete download")
                session.fsync(out)
            }
            phase = Phase.Installing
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
                phase = Phase.Installing
                @Suppress("DEPRECATION")
                val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> phase = Phase.Idle
            else -> phase = Phase.Failed(L("تعذر تثبيت التحديث. جرّب تاني بعد شوية."))
        }
    }
}

/**
 * While the update runs the screen does not turn off by itself, and Wi-Fi is asked not to
 * save power, which on some phones makes a download crawl.
 */
@Composable
private fun StayAwake() {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        val wifi = view.context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = runCatching {
            wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "qalam-update")?.apply { acquire() }
        }.getOrNull()
        onDispose {
            view.keepScreenOn = before
            runCatching { lock?.release() }
        }
    }
}

/** Looks for an update once at launch and offers it. */
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        thread {
            val release = newer(context).getOrNull()
            context.mainExecutor.execute { if (release != null) found = release }
        }
    }
    if (phase is Phase.Downloading || phase == Phase.Installing) StayAwake()
    // the progress stays in the middle of the screen until the install ends, so it is clear nothing is lost
    when (val p = phase) {
        Phase.Idle -> Unit
        is Phase.Failed -> AlertDialog(
            onDismissRequest = { phase = Phase.Idle },
            title = { Text(L("التحديث ما كملش")) },
            text = { Text(p.text) },
            confirmButton = { TextButton({ phase = Phase.Idle }) { Text(L("تمام")) } },
        )
        else -> AlertDialog(
            onDismissRequest = {},
            title = { Text(if (p is Phase.Downloading) L("جاري تنزيل التحديث") else L("جاري التثبيت")) },
            text = {
                Column {
                    if (p is Phase.Downloading && p.percent >= 0) {
                        LinearProgressIndicator(progress = { p.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        Text("${p.percent}%")
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        Text(if (p is Phase.Downloading) L("استنى شوية...") else L("التطبيق هيقفل ويفتح تاني. دفاترك محفوظة."))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(L("الشاشة هتفضل منوّرة. متقفلش التطبيق ولا تخرج منه لحد ما يخلص."))
                }
            },
            confirmButton = {},
        )
    }
    val release = found ?: return
    AlertDialog(
        onDismissRequest = { found = null },
        title = { Text(L("فيه تحديث جديد")) },
        text = { Text(L("دفاترك هتفضل زي ما هي. التطبيق ممكن يقفل بعد التثبيت، افتحه تاني.")) },
        confirmButton = {
            TextButton({
                found = null
                phase = Phase.Downloading(0)
                thread {
                    runCatching { install(context, release.url) }.onFailure {
                        phase = Phase.Failed(L("تعذر تنزيل التحديث. اتأكد إن النت شغال وجرّب تاني."))
                    }
                }
            }) { Text(L("حدّث")) }
        },
        dismissButton = { TextButton({ found = null }) { Text(L("بعدين")) } },
    )
}
