package com.qalam.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.qalam.app.core.*
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Runs on the same thread that writes the pages, so it never reads a half-written file. */
private suspend fun <T> onWriter(block: () -> T): Result<T> = suspendCoroutine { c ->
    io.execute { c.resume(runCatching(block)) }
}

fun thumbnail(library: Library, notebook: String, info: PageInfo, w: Int = 300): Bitmap {
    val bitmap = Bitmap.createBitmap(w, (w * info.aspect).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(w / PAGE_W, w / PAGE_W)
    val strokes = Journal(library.journalFile(notebook, info.id)).load().strokes()
    Renderer().apply { images = Pdf.images(library, notebook) }
        .page(canvas, info, Pdf.background(library, notebook, info, 600), strokes)
    return bitmap
}

@Composable
fun PagePicker(library: Library, notebook: Notebook, current: Int, pick: (Int) -> Unit, move: (Int) -> Unit, close: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text("اختار الصفحة") },
    text = {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(notebook.pages, key = { _, p -> p.id }) { i, info ->
                val image by produceState<Bitmap?>(null, info.id) { value = onWriter { thumbnail(library, notebook.id, info) }.getOrNull() }
                Column(Modifier.clickable { pick(i); close() }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(110.dp, (110 * info.aspect).dp)
                            .border(if (i == current) 3.dp else 1.dp, if (i == current) Accent else MaterialTheme.colorScheme.outline),
                    ) { image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) } }
                    Text("${i + 1}")
                }
            }
        }
    },
    confirmButton = { TextButton(onClick = close) { Text("إغلاق") } },
    dismissButton = {
        Row {
            TextButton(onClick = { move(current - 1) }, enabled = current > 0) { Text("قدّم الصفحة") }
            TextButton(onClick = { move(current + 1) }, enabled = current < notebook.pages.lastIndex) { Text("أخّر الصفحة") }
        }
    },
)
