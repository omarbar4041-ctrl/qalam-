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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.qalam.app.core.*
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Runs on its own low-priority threads; journal reads are locked against writes, so nothing half-written is read. */
suspend fun <T> onWriter(block: () -> T): Result<T> = suspendCoroutine { c ->
    thumbs.execute { c.resume(runCatching(block)) }
}

fun thumbnail(library: Library, notebook: String, info: PageInfo, w: Int = 300): Bitmap {
    val strokes = Journal(library.journalFile(notebook, info.id)).load().strokes()
    val frame = frameOf(info, strokes)
    val k = w / frame.width()
    val bitmap = Bitmap.createBitmap(w, (frame.height() * k).toInt().coerceIn(1, w * 6), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(k, k)
    canvas.translate(-frame.left, -frame.top)
    Renderer().apply { images = Pdf.images(library, notebook); view = frame }
        .page(canvas, info, Pdf.background(library, notebook, info, 600), strokes)
    return bitmap
}

@Composable
fun BoxScope.PagesBar(library: Library, notebook: Notebook, current: Int, pick: (Int) -> Unit, move: (Int) -> Unit, delete: () -> Unit, close: () -> Unit) {
    val state = rememberLazyListState()
    var asking by remember { mutableStateOf(false) }
    if (asking) PageNumberDialog(notebook.pages.size, { asking = false }) { pick(it); close() }
    LaunchedEffect(current) { state.animateScrollToItem(current) }
    Surface(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
        shape = RoundedCornerShape(30.dp), color = BarColor, contentColor = BarContent, shadowElevation = 18.dp,
        border = BorderStroke(1.dp, BarContent.copy(alpha = 0.08f)),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L("الصفحات"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                TextButton(onClick = delete, enabled = notebook.pages.size > 1) { Text(L("حذف الصفحة"), color = if (notebook.pages.size > 1) Color(0xFFD32F2F) else Color.Unspecified) }
                TextButton(onClick = { asking = true }) { Text(L("اذهب لرقم صفحة")) }
                TextButton(onClick = { move(current - 1) }, enabled = current > 0) { Text(L("قدّم الصفحة")) }
                TextButton(onClick = { move(current + 1) }, enabled = current < notebook.pages.lastIndex) { Text(L("أخّر الصفحة")) }
                TextButton(onClick = close) { Text(L("إغلاق")) }
            }
            LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(notebook.pages, key = { _, p -> p.id }) { i, info ->
                    val image by produceState<Bitmap?>(null, info.id) { value = onWriter { thumbnail(library, notebook.id, info) }.getOrNull() }
                    Column(Modifier.clickable { pick(i); close() }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(96.dp, (96 * (if (info.aspect > 0f) info.aspect else 1.3f)).dp).clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .border(if (i == current) 3.dp else 1.dp, if (i == current) Accent else BarContent.copy(alpha = 0.2f), RoundedCornerShape(12.dp)),
                        ) { image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit) } }
                        Text(info.title.ifBlank { "${i + 1}" }, color = if (i == current) Accent else BarContent, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun PageNumberDialog(count: Int, dismiss: () -> Unit, go: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    // Arabic and Latin digits are both accepted
    val number = text.toIntOrNull()?.takeIf { it in 1..count }
    fun submit() { number?.let { dismiss(); go(it - 1) } }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(L("اذهب إلى صفحة")) },
        text = {
            OutlinedTextField(
                text, { new -> text = new.mapNotNull { it.digitToIntOrNull() }.joinToString("").take(5) },
                Modifier.focusRequester(focus), singleLine = true,
                label = { Text(L("رقم من 1 إلى $count", "A number from 1 to $count")) },
                isError = text.isNotEmpty() && number == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = { TextButton({ submit() }, enabled = number != null) { Text(L("اذهب")) } },
        dismissButton = { TextButton(dismiss) { Text(L("إلغاء")) } },
    )
}
