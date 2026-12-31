package com.qalam.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.qalam.app.core.*

/** The events of the story across the whole work, in the order the writer puts them. */
@Composable
internal fun Timeline(books: Books, work: Work, close: () -> Unit) {
    var events by remember { mutableStateOf(books.events(work.id)) }
    // the place being edited: -1 is a new event, null is none
    var editing by remember { mutableStateOf<Int?>(null) }
    var removing by remember { mutableStateOf<Int?>(null) }
    fun keep(next: List<Event>) { if (runCatching { books.setEvents(work.id, next) }.isSuccess) events = next }
    fun move(i: Int, by: Int) {
        if (i + by !in events.indices) return
        keep(events.toMutableList().apply { add(i + by, removeAt(i)) })
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(L("الخط الزمني", "Timeline")) },
        text = {
            if (events.isEmpty()) Text(L("ضيف أحداث القصة بالترتيب، واربط كل حدث بفصله.", "Add the events of the story in order, and tie each to its chapter."))
            LazyColumn {
                itemsIndexed(events) { i, e ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        if (e.time.isNotBlank()) Text(e.time, fontWeight = FontWeight.Bold)
                        Text(e.what)
                        work.node(e.node)?.let { Text(it.title, style = MaterialTheme.typography.bodySmall) }
                        Row {
                            TextButton({ move(i, -1) }) { Text("↑") }
                            TextButton({ move(i, 1) }) { Text("↓") }
                            TextButton({ editing = i }) { Text(L("تعديل", "Edit")) }
                            TextButton({ removing = i }) { Text(L("حذف")) }
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { Button({ editing = -1 }) { Text(L("حدث جديد", "New event")) } },
        dismissButton = { TextButton(close) { Text(L("إغلاق", "Close")) } },
    )
    editing?.let { at ->
        val old = events.getOrNull(at)
        var time by remember(at) { mutableStateOf(old?.time.orEmpty()) }
        var what by remember(at) { mutableStateOf(old?.what.orEmpty()) }
        var node by remember(at) { mutableStateOf(old?.node.orEmpty()) }
        var choosing by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(L("حدث", "Event")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(time, { time = it }, label = { Text(L("الوقت (سنة، يوم، ليلة...)", "When")) })
                    OutlinedTextField(what, { what = it }, label = { Text(L("اللي حصل", "What happens")) })
                    Box {
                        OutlinedButton({ choosing = true }) { Text(work.node(node)?.title ?: L("اربطه بفصل", "Tie to a chapter")) }
                        DropdownMenu(choosing, { choosing = false }) {
                            work.tree().forEach { (n, depth) -> DropdownMenuItem({ Text("  ".repeat(depth) + n.title) }, { node = n.id; choosing = false }) }
                        }
                    }
                }
            },
            confirmButton = {
                Button({
                    if (what.isNotBlank()) {
                        val event = Event(time.trim(), what.trim(), node)
                        keep(if (old == null) events + event else events.toMutableList().apply { set(at, event) })
                    }
                    editing = null
                }) { Text(L("حفظ", "Save")) }
            },
            dismissButton = { TextButton({ editing = null }) { Text(L("إلغاء")) } },
        )
    }
    removing?.let { i -> Confirm(L("حذف الحدث ده؟", "Delete this event?"), { removing = null }) { keep(events.filterIndexed { n, _ -> n != i }) } }
}
