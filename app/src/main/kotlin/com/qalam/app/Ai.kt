package com.qalam.app

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** Talks to the assistant service chosen in the settings, with the key the person entered. */
object Ai {
    const val CLAUDE = "claude"
    const val GEMINI = "gemini"

    const val SYSTEM = "أنت مساعد داخل تطبيق «قلم» للكتابة والتدريس. قد يصلك صور لصفحات (بخط اليد أو مطبوعة) أو نص. " +
        "اقرأها بدقة ولا تخترع ما ليس فيها. أجب بلغة الطلب، وبالعربية المبسطة إن كان الطلب بالعربية. " +
        "اكتب نصًا عاديًا بلا رموز ماركداون مثل ** أو #، واستخدم الشرطة (-) للقوائم."

    class Config(val provider: String, val key: String, val model: String)

    fun defaultModel(provider: String) = if (provider == GEMINI) "gemini-flash-latest" else "claude-sonnet-5-5"

    fun config(prefs: SharedPreferences): Config {
        val provider = prefs.getString("aiProvider", CLAUDE) ?: CLAUDE
        val model = prefs.getString("aiModel", "").orEmpty().trim().ifBlank { defaultModel(provider) }
        return Config(provider, prefs.getString("aiKey", "").orEmpty().trim(), model)
    }

    fun ready(prefs: SharedPreferences) = config(prefs).key.isNotBlank()
    fun canExecute(prefs: SharedPreferences) = ready(prefs) && prefs.getBoolean("aiExecute", false)

    /** A page picture small enough to send. */
    fun jpeg(bitmap: Bitmap): ByteArray {
        val longest = maxOf(bitmap.width, bitmap.height)
        val shown = if (longest > 1600) {
            val k = 1600f / longest
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * k).toInt().coerceAtLeast(1), (bitmap.height * k).toInt().coerceAtLeast(1), true)
        } else bitmap
        return ByteArrayOutputStream().also { shown.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }

    /** Blocking: call it away from the main thread. */
    fun ask(config: Config, system: String, text: String, images: List<ByteArray> = emptyList()): Result<String> = runCatching {
        require(config.key.isNotBlank()) { L("حط مفتاح الذكاء الاصطناعي في الإعدادات") }
        val claude = config.provider == CLAUDE
        val url = if (claude) "https://api.anthropic.com/v1/messages"
        else "https://generativelanguage.googleapis.com/v1beta/models/${config.model}:generateContent"
        val body = if (claude) {
            val content = JSONArray()
            images.forEach {
                content.put(JSONObject().put("type", "image").put("source", JSONObject()
                    .put("type", "base64").put("media_type", "image/jpeg").put("data", Base64.encodeToString(it, Base64.NO_WRAP))))
            }
            content.put(JSONObject().put("type", "text").put("text", text))
            JSONObject().put("model", config.model).put("max_tokens", 2500).put("system", system)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        } else {
            val parts = JSONArray()
            images.forEach {
                parts.put(JSONObject().put("inline_data", JSONObject()
                    .put("mime_type", "image/jpeg").put("data", Base64.encodeToString(it, Base64.NO_WRAP))))
            }
            parts.put(JSONObject().put("text", text))
            JSONObject().put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("content-type", "application/json")
            if (claude) {
                setRequestProperty("x-api-key", config.key)
                setRequestProperty("anthropic-version", "2023-06-01")
            } else setRequestProperty("x-goog-api-key", config.key)
        }
        connection.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = connection.responseCode
        val answer = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val reason = runCatching { JSONObject(answer).getJSONObject("error").getString("message") }.getOrDefault(answer.take(200))
            error(when (code) {
                401, 403 -> L("المفتاح مرفوض. اتأكد إنه صح. ($reason)", "The key was rejected. Check that it is correct. ($reason)")
                429 -> L("وصلت للحد المسموح. استنى شوية وجرّب. ($reason)", "You reached the limit. Wait a bit and try again. ($reason)")
                else -> L("فشل الطلب ($code): $reason", "Request failed ($code): $reason")
            })
        }
        val json = JSONObject(answer)
        val out = StringBuilder()
        if (claude) {
            val content = json.getJSONArray("content")
            for (i in 0 until content.length()) content.getJSONObject(i).optString("text").let(out::append)
        } else {
            val parts = json.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            for (i in 0 until parts.length()) parts.getJSONObject(i).optString("text").let(out::append)
        }
        out.toString().trim().ifBlank { error(L("الرد جه فاضي")) }
    }

    /** The JSON object in an answer that may have words around it. */
    fun json(text: String): JSONObject? = runCatching {
        JSONObject(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1))
    }.getOrNull()

    /** Long text broken into lines that fit a text box. */
    fun wrap(text: String, width: Int): String = text.lines().joinToString("\n") { line ->
        val out = StringBuilder()
        var length = 0
        for (word in line.split(' ')) {
            if (length > 0 && length + 1 + word.length > width) { out.append('\n'); length = 0 }
            else if (length > 0) { out.append(' '); length++ }
            out.append(word); length += word.length
        }
        out.toString()
    }
}
