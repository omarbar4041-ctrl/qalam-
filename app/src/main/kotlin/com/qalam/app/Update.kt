package com.qalam.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.wifi.WifiManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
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
    say(L("جارٍ البحث عن تحديث…"))
    thread {
        val answer = newer(app)
        app.mainExecutor.execute {
            answer.onSuccess { release ->
                if (release == null) say(L("لديك أحدث إصدار (${versionName(app)})", "You have the latest version (${versionName(app)})")) else found = release
            }.onFailure { say(L("تعذر الوصول إلى التحديثات. تحقق من الاتصال ثم أعد المحاولة.")) }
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
            else -> phase = Phase.Failed(L("تعذر تثبيت التحديث. أعد المحاولة لاحقاً."))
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
        is Phase.Failed -> UpdateCard({ phase = Phase.Idle }, "!", L("لم يكتمل التحديث"), p.text) {
            MainButton(L("حسناً")) { phase = Phase.Idle }
        }
        else -> {
            val percent = (p as? Phase.Downloading)?.percent ?: -1
            UpdateCard(
                {}, null,
                if (p is Phase.Downloading) L("جارٍ تنزيل التحديث") else L("جارٍ التثبيت"),
                L("يُرجى إبقاء التطبيق مفتوحاً. ملاحظاتك محفوظة."),
                percent,
            ) {}
        }
    }
    val release = found ?: return
    UpdateCard({ found = null }, "↓", L("يتوفر تحديث جديد"), L("تبقى ملاحظاتك كما هي. قد يُغلق التطبيق بعد التثبيت.")) {
        TextButton({ found = null }) { Text(L("لاحقاً")) }
        MainButton(L("تحديث الآن")) {
            found = null
            phase = Phase.Downloading(0)
            thread {
                runCatching { install(context, release.url) }.onFailure {
                    phase = Phase.Failed(L("تعذر تنزيل التحديث. تحقق من الاتصال بالإنترنت ثم أعد المحاولة."))
                }
            }
        }
    }
}

@Composable
private fun MainButton(label: String, press: () -> Unit) = Button(press, shape = RoundedCornerShape(24.dp)) { Text(label) }

/** The update window: a round sign or the progress ring, a title, one line, and the buttons. */
@Composable
private fun UpdateCard(
    dismiss: () -> Unit, sign: String?, title: String, line: String, percent: Int = -1,
    buttons: @Composable RowScope.() -> Unit,
) = Dialog(dismiss) {
    Surface(shape = RoundedCornerShape(28.dp), color = BarColor, contentColor = BarContent, shadowElevation = 10.dp) {
        Column(Modifier.widthIn(max = 340.dp).fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(104.dp), Alignment.Center) {
                if (sign != null) Box(Modifier.size(84.dp).background(Accent.copy(alpha = 0.12f), CircleShape), Alignment.Center) {
                    Text(sign, color = Accent, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                } else if (percent >= 0) {
                    CircularProgressIndicator(
                        progress = { percent / 100f }, modifier = Modifier.fillMaxSize(), color = Accent,
                        strokeWidth = 8.dp, trackColor = Accent.copy(alpha = 0.14f),
                    )
                    Text("$percent%", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                } else CircularProgressIndicator(Modifier.fillMaxSize(), color = Accent, strokeWidth = 8.dp)
            }
            Spacer(Modifier.height(20.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(line, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = buttons)
        }
    }
}
