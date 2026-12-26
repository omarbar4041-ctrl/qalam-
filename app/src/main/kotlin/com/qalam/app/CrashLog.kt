package com.qalam.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

/** Keeps the reason of a crash, so the next launch can show it instead of it being lost. */
object CrashLog {
    private fun file(context: Context) = File(context.filesDir, "crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                file(app).writeText(
                    L("قلم ${versionName(app)} · ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.SDK_INT}\n", "Qalam ${versionName(app)} · ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.SDK_INT}\n") +
                        "thread: ${thread.name}\n" + android.util.Log.getStackTraceString(error).take(5000),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? = runCatching { file(context).takeIf { it.isFile }?.readText() }.getOrNull()
    fun clear(context: Context) { runCatching { file(context).delete() } }
}

/** Offers the last crash's details for copying, once. */
@Composable
fun CrashReport() {
    val context = LocalContext.current
    var report by remember { mutableStateOf(CrashLog.read(context)) }
    val text = report ?: return
    AlertDialog(
        onDismissRequest = { CrashLog.clear(context); report = null },
        title = { Text(L("التطبيق وقف المرة اللي فاتت")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(L("دوس «نسخ» وابعت النص ده لـClaude عشان يعرف السبب بالظبط ويصلّحه."))
                Text(text.take(1800), Modifier.padding(top = 10.dp), fontSize = 11.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("crash", text))
                }
                CrashLog.clear(context)
                report = null
            }) { Text(L("نسخ")) }
        },
        dismissButton = { TextButton(onClick = { CrashLog.clear(context); report = null }) { Text(L("إغلاق")) } },
    )
}
