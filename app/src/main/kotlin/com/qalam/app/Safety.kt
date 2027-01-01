package com.qalam.app

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qalam.app.core.Backup
import com.qalam.app.core.Library
import com.qalam.app.core.Notebook

/** Deleted notebooks and pages: bring back, or remove for good. */
@Composable
internal fun Bin(library: Library, changed: () -> Unit, close: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    val items = remember(version) { library.trashed() }
    var erasing by remember { mutableStateOf<Notebook?>(null) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(L("المحذوفات", "Bin")) },
        text = {
            if (items.isEmpty()) Text(L("فاضية. المحذوف بيفضل هنا 30 يوم.", "Empty. Deleted things stay here for 30 days."))
            LazyColumn {
                items(items) { (n, _) ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(n.title)
                        Row {
                            TextButton({ library.restoreTrashed(n.id); version++; changed() }) { Text(L("استرجاع", "Restore")) }
                            TextButton({ erasing = n }) { Text(L("مسح نهائي", "Erase")) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text(L("إغلاق", "Close")) } },
    )
    erasing?.let { n ->
        Confirm(L("مسح «${n.title}» نهائياً؟", "Erase «${n.title}» for good?"), { erasing = null }) { library.erase(n.id); version++ }
    }
}

private val copying = java.util.concurrent.atomic.AtomicBoolean()

/**
 * When the person turned it on: one zip of everything a day in Downloads/Qalam, which stays even if
 * the app is removed. The last three are kept. It runs on its own thread so writing never waits.
 */
internal fun autoBackup(context: Context, now: Boolean = false) {
    val app = context.applicationContext
    val prefs = app.getSharedPreferences("qalam", Context.MODE_PRIVATE)
    if (!prefs.getBoolean("autoBackup", false)) return
    val day = java.time.LocalDate.now().toString()
    if (!now && prefs.getString("autoBackupDay", "") == day) return
    if (!copying.compareAndSet(false, true)) return
    Thread {
        val result = runCatching {
            val store = app.contentResolver
            val downloads = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "qalam-auto-$day.zip")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Qalam")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = store.insert(downloads, values)!!
            try {
                store.openOutputStream(uri)!!.use { Backup.write(app.filesDir, it) }
            } catch (e: Exception) {
                store.delete(uri, null, null)
                throw e
            }
            store.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            prefs.edit().putString("autoBackupDay", day).apply()
            // older copies go only after the new one is complete
            val old = ArrayList<Long>()
            store.query(
                downloads, arrayOf(MediaStore.MediaColumns._ID),
                MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?", arrayOf("qalam-auto-%"),
                MediaStore.MediaColumns.DATE_ADDED + " DESC",
            )?.use { while (it.moveToNext()) old.add(it.getLong(0)) }
            old.drop(3).forEach { store.delete(ContentUris.withAppendedId(downloads, it), null, null) }
        }
        copying.set(false)
        app.mainExecutor.execute {
            val text = if (result.isSuccess) L("اتعملت نسخة احتياطية في التنزيلات/Qalam", "Backup saved in Downloads/Qalam")
            else L("تعذر عمل النسخة الاحتياطية، راجع المساحة", "Could not back up; check free space")
            if (now || result.isFailure) Toast.makeText(app, text, Toast.LENGTH_LONG).show()
        }
    }.start()
}
