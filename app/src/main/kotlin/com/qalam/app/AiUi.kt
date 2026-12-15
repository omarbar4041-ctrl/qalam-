package com.qalam.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSettingsDialog(prefs: SharedPreferences, close: () -> Unit) {
    var provider by remember { mutableStateOf(prefs.getString("aiProvider", Ai.CLAUDE) ?: Ai.CLAUDE) }
    var key by remember { mutableStateOf(prefs.getString("aiKey", "").orEmpty()) }
    var model by remember { mutableStateOf(prefs.getString("aiModel", "").orEmpty()) }
    var execute by remember { mutableStateOf(prefs.getBoolean("aiExecute", false)) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("الذكاء الاصطناعي") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Text("التطبيق مجاني. الذكاء بيشتغل بمفتاحك إنت، والحساب عند الخدمة اللي تختارها.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(provider == Ai.CLAUDE, { provider = Ai.CLAUDE }, { Text("Claude") })
                    FilterChip(provider == Ai.GEMINI, { provider = Ai.GEMINI }, { Text("Gemini (فيه حد مجاني)") })
                }
                Text(
                    if (provider == Ai.GEMINI) "المفتاح بتاخده من aistudio.google.com/apikey"
                    else "المفتاح بتاخده من console.anthropic.com، وبيتحاسب على الاستخدام",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(key, { key = it.trim() }, Modifier.fillMaxWidth(), label = { Text("مفتاح API") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(model, { model = it.trim() }, Modifier.fillMaxWidth(),
                    label = { Text("الموديل (فاضي = ${Ai.defaultModel(provider)})") }, singleLine = true)
                SwitchRow("اسمح للذكاء بتنفيذ أوامر تغيير التصميم", execute) { execute = it }
                Text(
                    "تنبيه: لما تطلب تلخيص أو شرح، الصفحة (صورة أو نص) بتتبعت للخدمة دي. المفتاح محفوظ على جهازك بس.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton({
                prefs.edit().putString("aiProvider", provider).putString("aiKey", key).putString("aiModel", model)
                    .putBoolean("aiExecute", execute).apply()
                close()
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(close) { Text("إلغاء") } },
    )
}

/**
 * Summarise, explain or write from the file. [gather] returns the words and the page pictures to send
 * (all of the file, or just what is open); [insert], when given, puts an answer on the page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiDialog(
    prefs: SharedPreferences, canAll: Boolean, gather: suspend (all: Boolean) -> Pair<String, List<Bitmap>>,
    insert: ((String) -> Unit)?, close: () -> Unit, extra: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    var withContent by remember { mutableStateOf(true) }
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("") }
    var failure by remember { mutableStateOf("") }
    var ready by remember { mutableStateOf(Ai.ready(prefs)) }
    if (settings) AiSettingsDialog(prefs) { settings = false; ready = Ai.ready(prefs) }

    fun run(request: String) {
        if (busy || request.isBlank()) return
        busy = true; answer = ""; failure = ""
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val (text, pages) = if (withContent) gather(all) else "" to emptyList()
                    val full = if (text.isBlank()) request else "محتوى الملف:\n$text\n\nالطلب: $request"
                    Ai.ask(Ai.config(prefs), Ai.SYSTEM, full, pages.map(Ai::jpeg)).getOrThrow()
                }
            }
            result.onSuccess { answer = it }.onFailure { failure = it.message ?: "حصلت مشكلة" }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("الذكاء الاصطناعي") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                if (!ready) {
                    Text("لازم تحط مفتاح الخدمة الأول.")
                    Button({ settings = true }) { Text("إعدادات الذكاء") }
                } else {
                    if (canAll) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!all, { all = false }, { Text("الصفحة الحالية") })
                        FilterChip(all, { all = true }, { Text("الملف كله (أول 8 صفحات)") })
                    }
                    SwitchRow("ابعت محتوى الملف مع الطلب", withContent) { withContent = it }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip({ run("لخّص المحتوى ده في نقاط واضحة ومختصرة.") }, { Text("لخّص") })
                        AssistChip({ run("اشرح المحتوى ده بشكل مبسط كأنك بتشرح لطالب.") }, { Text("اشرح ببساطة") })
                        AssistChip({ run("اعمل 5 أسئلة مراجعة من المحتوى ده مع إجاباتها.") }, { Text("أسئلة مراجعة") })
                    }
                    OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth(), label = { Text("اطلب أي حاجة (اكتب، عدّل، ترجم...)") }, minLines = 2)
                    Button({ run(prompt) }, enabled = !busy && prompt.isNotBlank()) { Text("إرسال") }
                    if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp)
                        Text("بفكر...")
                    }
                    if (failure.isNotBlank()) Text(failure, color = MaterialTheme.colorScheme.error)
                    if (answer.isNotBlank()) {
                        SelectionContainer { Text(answer) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({
                                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                    .setPrimaryClip(ClipData.newPlainText("qalam", answer))
                                Toast.makeText(context, "اتنسخ", Toast.LENGTH_SHORT).show()
                            }) { Text("انسخ") }
                            if (insert != null) TextButton({ insert(answer); close() }) { Text("أضف للصفحة") }
                        }
                    }
                    extra()
                    TextButton({ settings = true }) { Text("إعدادات الذكاء") }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("إغلاق") } },
    )
}

/**
 * A request in words that the assistant turns into design changes. [doc] says which settings exist,
 * and [apply] makes the changes it asks for. Shown only when the person allowed it in the AI settings.
 */
@Composable
fun AiCommandBox(prefs: SharedPreferences, doc: String, apply: (JSONObject) -> Unit) {
    if (!Ai.canExecute(prefs)) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Text("اطلب تغيير التصميم بالكلام", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(request, { request = it }, Modifier.fillMaxWidth(), label = { Text("مثلاً: خليه ليلي بتصميم نيون") })
        Button({
            busy = true
            scope.launch {
                val system = "أنت تنفّذ طلبات تغيير إعدادات تصميم تطبيق «قلم». ردّ بكائن JSON واحد فقط بلا أي نص آخر. " +
                    "كل المفاتيح اختيارية، وحط فقط ما يحتاجه الطلب. المفتاح say جملة قصيرة بالعربية تقول ما تغيّر، " +
                    "أو سبب أنك لم تستطع. الإعدادات المتاحة:\n$doc"
                val result = withContext(Dispatchers.IO) { Ai.ask(Ai.config(prefs), system, request) }
                busy = false
                result.onSuccess { text ->
                    val json = Ai.json(text)
                    if (json == null) Toast.makeText(context, "ما فهمتش الرد، جرّب تصيغ الطلب بشكل تاني", Toast.LENGTH_LONG).show()
                    else {
                        runCatching { apply(json) }.onFailure { Toast.makeText(context, "تعذر تنفيذ الطلب", Toast.LENGTH_LONG).show() }
                        json.optString("say").takeIf { it.isNotBlank() }?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                    }
                }.onFailure { Toast.makeText(context, it.message ?: "حصلت مشكلة", Toast.LENGTH_LONG).show() }
            }
        }, enabled = !busy && request.isNotBlank()) { Text(if (busy) "بنفّذ..." else "نفّذ") }
    }
}
