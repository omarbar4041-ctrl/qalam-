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
        title = { Text(L("الذكاء الاصطناعي")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Text(L("التطبيق مجاني، ويعمل الذكاء الاصطناعي بمفتاحك الخاص."))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(provider == Ai.CLAUDE, { provider = Ai.CLAUDE }, { Text("Claude") })
                    FilterChip(provider == Ai.GEMINI, { provider = Ai.GEMINI }, { Text(L("Gemini (له حد مجاني)")) })
                }
                Text(
                    if (provider == Ai.GEMINI) L("احصل على المفتاح من aistudio.google.com/apikey")
                    else L("احصل على المفتاح من console.anthropic.com (مدفوع حسب الاستخدام)"),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(key, { key = it.trim() }, Modifier.fillMaxWidth(), label = { Text(L("مفتاح API")) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(model, { model = it.trim() }, Modifier.fillMaxWidth(),
                    label = { Text(L("النموذج (الافتراضي: ${Ai.defaultModel(provider)})", "Model (empty = ${Ai.defaultModel(provider)})")) }, singleLine = true)
                SwitchRow(L("السماح للذكاء الاصطناعي بتغيير التصميم"), execute) { execute = it }
                Text(
                    L("تنبيه: تُرسل الصفحة إلى الخدمة عند طلب التلخيص أو الشرح. المفتاح محفوظ على جهازك فقط."),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton({
                prefs.edit().putString("aiProvider", provider).putString("aiKey", key).putString("aiModel", model)
                    .putBoolean("aiExecute", execute).apply()
                close()
            }) { Text(L("حفظ")) }
        },
        dismissButton = { TextButton(close) { Text(L("إلغاء")) } },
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
            result.onSuccess { answer = it }.onFailure { failure = it.message ?: L("حدثت مشكلة") }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text(L("الذكاء الاصطناعي")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                if (!ready) {
                    Text(L("أضف مفتاح الخدمة أولاً."))
                    Button({ settings = true }) { Text(L("إعدادات الذكاء")) }
                } else {
                    if (canAll) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!all, { all = false }, { Text(L("الصفحة الحالية")) })
                        FilterChip(all, { all = true }, { Text(L("الملف كله (أول 8 صفحات)")) })
                    }
                    SwitchRow(L("إرفاق محتوى الملف مع الطلب"), withContent) { withContent = it }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip({ run(L("لخّص هذا المحتوى في نقاط واضحة ومختصرة.")) }, { Text(L("لخّص")) })
                        AssistChip({ run(L("اشرح هذا المحتوى ببساطة كأنك تشرح لطالب.")) }, { Text(L("اشرح ببساطة")) })
                        AssistChip({ run(L("ضع 5 أسئلة مراجعة من هذا المحتوى مع إجاباتها.")) }, { Text(L("أسئلة مراجعة")) })
                    }
                    OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth(), label = { Text(L("اكتب طلبك (كتابة، تعديل، ترجمة…)")) }, minLines = 2)
                    Button({ run(prompt) }, enabled = !busy && prompt.isNotBlank()) { Text(L("إرسال")) }
                    if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp)
                        Text(L("جارٍ التفكير…"))
                    }
                    if (failure.isNotBlank()) Text(failure, color = MaterialTheme.colorScheme.error)
                    if (answer.isNotBlank()) {
                        SelectionContainer { Text(answer) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({
                                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                    .setPrimaryClip(ClipData.newPlainText("qalam", answer))
                                Toast.makeText(context, L("تم النسخ"), Toast.LENGTH_SHORT).show()
                            }) { Text(L("نسخ")) }
                            if (insert != null) TextButton({ insert(answer); close() }) { Text(L("أضف للصفحة")) }
                        }
                    }
                    extra()
                    TextButton({ settings = true }) { Text(L("إعدادات الذكاء")) }
                }
            }
        },
        confirmButton = { TextButton(close) { Text(L("إغلاق")) } },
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
        Text(L("تغيير التصميم بالأوامر"), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(request, { request = it }, Modifier.fillMaxWidth(), label = { Text(L("مثال: الوضع الليلي بتصميم نيون")) })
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
                    if (json == null) Toast.makeText(context, L("تعذر فهم الرد. أعد صياغة الطلب."), Toast.LENGTH_LONG).show()
                    else {
                        runCatching { apply(json) }.onFailure { Toast.makeText(context, L("تعذر تنفيذ الطلب"), Toast.LENGTH_LONG).show() }
                        json.optString("say").takeIf { it.isNotBlank() }?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                    }
                }.onFailure { Toast.makeText(context, it.message ?: L("حدثت مشكلة"), Toast.LENGTH_LONG).show() }
            }
        }, enabled = !busy && request.isNotBlank()) { Text(if (busy) L("جارٍ التنفيذ…") else L("نفّذ")) }
    }
}
