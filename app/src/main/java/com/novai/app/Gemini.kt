package com.novai.app

import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class GeminiException(msg: String, val code: Int = 0) : Exception(msg)

/** role: "user" veya "model"; image: base64 JPEG (isteğe bağlı) */
data class Turn(val role: String, val text: String, val image: String? = null)

object Gemini {
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/"

    /** Boşluk, satır sonu, tırnak ve görünmez karakterleri temizler. */
    fun clean(k: String) = k.filter { it.code in 33..126 && it != '"' && it != '\'' }

    private fun call(path: String, key: String, body: String?): Pair<Int, String> {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 60000
        c.setRequestProperty("x-goog-api-key", key)
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val s = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        return code to s
    }

    private fun errMsg(s: String) =
        try { JSONObject(s).getJSONObject("error").getString("message") } catch (e: Exception) { s.take(200) }

    private fun net(path: String, key: String, body: String?): Pair<Int, String> =
        try { call(path, key, body) } catch (e: Exception) { throw GeminiException("İnternete ulaşılamadı: ${e.message}", -1) }

    suspend fun listModels(key: String): List<String> = withContext(Dispatchers.IO) {
        val (c, s) = net("models?pageSize=200", key, null)
        if (c != 200) throw GeminiException(errMsg(s), c)
        val a = JSONObject(s).optJSONArray("models") ?: JSONArray()
        (0 until a.length()).map { a.getJSONObject(it).getString("name").removePrefix("models/") }
            .filter { it.startsWith("gemini") }
    }

    suspend fun chat(key: String, model: String, system: String, turns: List<Turn>): String =
        withContext(Dispatchers.IO) {
            if (key.isBlank()) throw GeminiException("Bu API için anahtar yok. Ayarlar'dan ekle.")
            val contents = JSONArray()
            turns.forEach { t ->
                val parts = JSONArray()
                t.image?.let {
                    parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", it)))
                }
                parts.put(JSONObject().put("text", t.text))
                contents.put(JSONObject().put("role", t.role).put("parts", parts))
            }
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                .put("contents", contents).toString()
            val (c, s) = net("models/$model:generateContent", key, body)
            if (c != 200) throw GeminiException(errMsg(s), c)
            val parts = JSONObject(s).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
            val n = parts?.length() ?: 0
            (0 until n).joinToString("") { parts!!.getJSONObject(it).optString("text") }
                .trim().ifEmpty { "(boş cevap)" }
        }

    fun b64(b: Bitmap): String {
        val sc = if (b.width > 1280) Bitmap.createScaledBitmap(b, 1280, b.height * 1280 / b.width, true) else b
        val o = ByteArrayOutputStream()
        sc.compress(Bitmap.CompressFormat.JPEG, 85, o)
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
    }
}
