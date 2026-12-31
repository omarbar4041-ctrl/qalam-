package com.qalam.app

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import com.qalam.app.core.Backup

/**
 * When the person turned it on: one zip of the books a day in Downloads/Qalam, which stays even if the
 * app is removed. The last seven are kept.
 */
internal fun backupBooks(context: Context, now: Boolean = false) {
    val app = context.applicationContext
    val prefs = app.getSharedPreferences("qalam", Context.MODE_PRIVATE)
    if (!prefs.getBoolean("booksBackup", false)) return
    val day = java.time.LocalDate.now().toString()
    if (!now && prefs.getString("booksBackupDay", "") == day) return
    io.execute {
        val books = java.io.File(app.filesDir, "books")
        if (books.listFiles().isNullOrEmpty()) return@execute
        val result = runCatching {
            val store = app.contentResolver
            val downloads = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "qalam-books-$day.zip")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Qalam")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = store.insert(downloads, values)!!
            try {
                store.openOutputStream(uri)!!.use { Backup.write(app.filesDir, it, listOf("books")) }
            } catch (e: Exception) {
                store.delete(uri, null, null)
                throw e
            }
            store.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            prefs.edit().putString("booksBackupDay", day).apply()
            // older copies go only after the new one is complete
            val old = ArrayList<Long>()
            store.query(
                downloads, arrayOf(MediaStore.MediaColumns._ID),
                MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?", arrayOf("qalam-books-%"),
                MediaStore.MediaColumns.DATE_ADDED + " DESC",
            )?.use { while (it.moveToNext()) old.add(it.getLong(0)) }
            old.drop(7).forEach { store.delete(ContentUris.withAppendedId(downloads, it), null, null) }
        }
        result.onFailure {
            app.mainExecutor.execute { Toast.makeText(app, L("تعذر عمل نسخة الكتب", "Could not back up the books"), Toast.LENGTH_LONG).show() }
        }
    }
}
