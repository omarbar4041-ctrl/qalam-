package com.qalam.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
fun BoxScope.PagesBar(library: Library, notebook: Notebook, current: Int, pick: (Int) -> Unit, move: (Int) -> Unit, close: () -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(current) { state.animateScrollToItem(current) }
    Surface(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
        shape = RoundedCornerShape(30.dp), color = BarColor, contentColor = BarContent, shadowElevation = 18.dp,
        border = BorderStroke(1.dp, BarContent.copy(alpha = 0.08f)),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("الصفحات", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                TextButton(onClick = { move(current - 1) }, enabled = current > 0) { Text("قدّم الصفحة") }
                TextButton(onClick = { move(current + 1) }, enabled = current < notebook.pages.lastIndex) { Text("أخّر الصفحة") }
                TextButton(onClick = close) { Text("إغلاق") }
            }
            LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(notebook.pages, key = { _, p -> p.id }) { i, info ->
                    val image by produceState<Bitmap?>(null, info.id) { value = onWriter { thumbnail(library, notebook.id, info) }.getOrNull() }
                    Column(Modifier.clickable { pick(i); close() }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(96.dp, (96 * info.aspect).dp).clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .border(if (i == current) 3.dp else 1.dp, if (i == current) Accent else BarContent.copy(alpha = 0.2f), RoundedCornerShape(12.dp)),
                        ) { image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) } }
                        Text(info.title.ifBlank { "${i + 1}" }, color = if (i == current) Accent else BarContent, maxLines = 1)
                    }
                }
            }
        }
    }
}
