package com.qalam.app

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.qalam.app.core.*
import java.io.File
import kotlinx.coroutines.delay

private enum class Panel { NONE, TEXT, QUESTION, SNIPPET, SUMMARY }

@Composable
fun ArabicBar(library: Library, notebook: Notebook, color: Int, hasSelection: Boolean, view: () -> InkView?) {
    val context = LocalContext.current
    val snippets = remember { Snippets(File(context.filesDir, "snippets")) }
    val prefs = remember { context.getSharedPreferences("qalam", Context.MODE_PRIVATE) }
    var panel by remember { mutableStateOf(Panel.NONE) }
    var teacher by remember { mutableStateOf(prefs.getString("teacher", "") ?: "") }
    val summary = rememberExporter("application/pdf") { Pdf.export(library, notebook, it, teacher.trim()) }

    Row(Modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Menu(L("الإعراب"), Arabic.functions.map { it.name } + L("مفتاح الألوان")) { i ->
            val g = Arabic.functions.getOrNull(i)
            if (g != null) view()?.insertText(g.name, g.color, 32f) else view()?.insertLegend()
        }
        Menu(L("قوالب"), Template.entries.map { it.title }) { view()?.insertTemplate(Template.entries[it]) }
        TextButton(onClick = { panel = Panel.TEXT }) { Text(L("نص وتشكيل")) }
        TextButton(onClick = { panel = Panel.QUESTION }) { Text(L("سؤال اختيار")) }
        TextButton(onClick = { panel = Panel.SNIPPET }) { Text(L("قصاصاتي")) }
        TextButton(onClick = { view()?.startReplay() }) { Text(L("إعادة الكتابة")) }
        TextButton(onClick = { panel = Panel.SUMMARY }) { Text(L("ملخص الحصة")) }
    }

    val close = { panel = Panel.NONE }
    when (panel) {
        Panel.TEXT -> TextPanel(close) { view()?.insertText(it, color, 36f) }
        Panel.QUESTION -> QuestionPanel(close) { view()?.insertText(it, color, 34f) }
        Panel.SNIPPET -> {
            var name by remember { mutableStateOf("") }
            var names by remember { mutableStateOf(snippets.list()) }
            Form(L("قصاصاتي"), close) {
                if (hasSelection) {
                    OutlinedTextField(name, { name = it }, label = { Text(L("اسم القصاصة")) }, singleLine = true)
                    Button(onClick = { view()?.saveSnippet(snippets, name); close() }) { Text(L("حفظ المحدد")) }
                } else Text(L("لحفظ قصاصة جديدة: حدد الرسم أولاً بأداة «تحديد»."))
                names.forEach { n ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { view()?.insertSnippet(snippets, n); close() }, Modifier.weight(1f)) { Text(n) }
                        TextButton(onClick = { snippets.delete(n); names = snippets.list() }) { Text(L("حذف")) }
                    }
                }
            }
        }
        Panel.SUMMARY -> Form(L("ملخص الحصة (PDF للطالب)"), close) {
            OutlinedTextField(teacher, { teacher = it }, label = { Text(L("اسم المدرس للعلامة المائية")) }, singleLine = true)
            Text(L("الإجابات المخفية تظهر في الملخص."))
            Button(enabled = teacher.isNotBlank(), onClick = {
                prefs.edit().putString("teacher", teacher.trim()).apply()
                summary("${notebook.title}.pdf")
                close()
            }) { Text(L("تصدير")) }
        }
        Panel.NONE -> {}
    }
}

@Composable
private fun Menu(title: String, items: List<String>, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text(title) }
        DropdownMenu(open, { open = false }) {
            items.forEachIndexed { i, name -> DropdownMenuItem({ Text(name) }, { open = false; pick(i) }) }
        }
    }
}

@Composable
private fun Form(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text(title) },
    text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), content = content) },
    confirmButton = { TextButton(onClick = close) { Text(L("إغلاق")) } },
)

@Composable
private fun TextPanel(close: () -> Unit, insert: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue()) }
    fun type(s: String) {
        val from = value.selection.min
        val text = value.text.replaceRange(from, value.selection.max, s)
        value = TextFieldValue(text, TextRange(from + s.length))
    }
    Form(L("نص وتشكيل"), close) {
        OutlinedTextField(value, { value = it }, label = { Text(L("اكتب النص")) })
        listOf(Arabic.marks, Arabic.punctuation).forEach { keys ->
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                // marks are shown on a tatweel so they are visible
                keys.forEach { k ->
                    TextButton(onClick = { type(k) }) { Text(if (keys === Arabic.marks) "ـ$k" else k) }
                }
            }
        }
        Button(onClick = { insert(value.text); close() }) { Text(L("إضافة للصفحة")) }
    }
}

@Composable
private fun QuestionPanel(close: () -> Unit, insert: (String) -> Unit) {
    var question by remember { mutableStateOf("") }
    val choices = remember { mutableStateListOf("", "", "", "") }
    Form(L("سؤال اختيار من متعدد"), close) {
        OutlinedTextField(question, { question = it }, label = { Text(L("السؤال")) })
        choices.indices.forEach { i ->
            OutlinedTextField(choices[i], { choices[i] = it }, label = { Text(L("الاختيار ${i + 1}", "Choice ${i + 1}")) }, singleLine = true)
        }
        Button(enabled = question.isNotBlank(), onClick = {
            val letters = listOf("أ", "ب", "جـ", "د")
            val lines = choices.filter { it.isNotBlank() }.mapIndexed { i, c -> "${letters[i]}) $c" }
            insert((listOf(question) + lines).joinToString("\n"))
            close()
        }) { Text(L("إضافة للصفحة")) }
    }
}

/** Tap to cycle 30s, 60s, off. */
@Composable
fun QuestionTimer() {
    var left by remember { mutableIntStateOf(0) }
    var length by remember { mutableIntStateOf(0) }
    var run by remember { mutableIntStateOf(0) }
    LaunchedEffect(run) {
        left = length
        while (left > 0) { delay(1000); left-- }
    }
    TextButton(onClick = {
        length = when (length) { 0 -> 30; 30 -> 60; else -> 0 }
        run++
    }) { Text(if (length == 0) L("مؤقت") else if (left == 0) L("انتهى الوقت") else L("$left ث", "$left s")) }
}
