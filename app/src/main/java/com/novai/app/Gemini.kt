package com.novai.app

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class Pcm(val rate: Int, val data: ByteArray)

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

    private val cache = HashMap<String, List<String>>()
    private fun ver(n: String): Double =
        Regex("gemini-(\\d+(?:\\.\\d+)?)").find(n)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    /** "oto-flash" / "oto-pro" ise hesabındaki en yeni uygun modeli seçer. */
    suspend fun resolve(key: String, model: String): String {
        if (!model.startsWith("oto")) return model
        val pro = model.contains("pro")
        val list = cache[key] ?: listModels(key).also { cache[key] = it }
        val bad = listOf("image", "tts", "live", "audio", "embed", "robotics", "computer", "learnlm", "aqa", "customtools", "thinking", "exp")
        val ok = list.filter { n -> bad.none { n.contains(it) } }
        fun best(type: String, lite: Boolean) = ok.filter { it.contains("-$type") && it.contains("lite") == lite }
            .maxByOrNull { ver(it) * 10 - (if (it.contains("preview")) 0.5 else 0.0) }
        val r = if (pro) best("pro", false) ?: best("flash", false) ?: best("flash", true)
                else best("flash", true) ?: best("flash", false) ?: best("pro", false)
        return r ?: throw GeminiException("Uygun model bulunamadı. Ayarlar'dan model adını elle yaz.")
    }

    private val main = Handler(Looper.getMainLooper())

    private fun stream(path: String, key: String, body: String, onChunk: (String) -> Unit): Pair<Int, String> {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 60000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("x-goog-api-key", key)
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        if (code !in 200..299) return code to (c.errorStream?.bufferedReader()?.readText().orEmpty())
        c.inputStream.bufferedReader().useLines { lines ->
            for (l in lines) {
                if (l.startsWith("data:")) {
                    val j = l.removePrefix("data:").trim()
                    if (j.isNotEmpty()) onChunk(j)
                }
            }
        }
        return code to ""
    }

    /** Cevabı akış halinde alır: onDelta o ana kadarki tüm metinle çağrılır (ana iş parçacığında). */
    suspend fun chat(key: String, model: String, system: String, turns: List<Turn>,
                     onDelta: ((String) -> Unit)? = null, search: Boolean = false): String =
        withContext(Dispatchers.IO) {
            if (key.isBlank()) throw GeminiException("Bu API için anahtar yok. Ayarlar'dan ekle.")
            val mdl = resolve(key, model)
            val contents = JSONArray()
            turns.forEach { t ->
                val parts = JSONArray()
                t.image?.let {
                    parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", it)))
                }
                parts.put(JSONObject().put("text", t.text))
                contents.put(JSONObject().put("role", t.role).put("parts", parts))
            }
            val level = if (mdl.contains("pro")) "LOW" else "MINIMAL"
            fun body(think: Boolean, srch: Boolean): String {
                val o = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                    .put("contents", contents)
                if (think) o.put("generationConfig",
                    JSONObject().put("thinkingConfig", JSONObject().put("thinkingLevel", level)))
                if (srch) o.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                return o.toString()
            }
            val sb = StringBuilder()
            fun run(think: Boolean, srch: Boolean): Pair<Int, String> {
                sb.clear()
                return try {
                    stream("models/$mdl:streamGenerateContent?alt=sse", key, body(think, srch)) { j ->
                        val parts = runCatching {
                            JSONObject(j).optJSONArray("candidates")?.optJSONObject(0)
                                ?.optJSONObject("content")?.optJSONArray("parts")
                        }.getOrNull()
                        val n = parts?.length() ?: 0
                        for (i in 0 until n) sb.append(parts!!.getJSONObject(i).optString("text"))
                        if (onDelta != null && n > 0) { val snap = sb.toString(); main.post { onDelta(snap) } }
                    }
                } catch (e: Exception) { throw GeminiException("İnternete ulaşılamadı: ${e.message}", -1) }
            }
            var think = ver(mdl) >= 3.0
            var srch = search
            var (c, s) = run(think, srch)
            if (c == 400 && srch && errMsg(s).let { it.contains("search", true) || it.contains("tool", true) || it.contains("ground", true) }) {
                srch = false; val r = run(think, false); c = r.first; s = r.second
            }
            if (c == 400 && think && errMsg(s).contains("thinking", true)) { think = false; val r = run(false, srch); c = r.first; s = r.second }
            if (c != 200) throw GeminiException(errMsg(s), c)
            sb.toString().trim().ifEmpty { "(boş cevap)" }
        }

    @Volatile var ttsBlockedUntil = 0L
    private val ttsModels = HashMap<String, String>()

    private fun ttsModel(key: String): String? {
        ttsModels[key]?.let { return it }
        val (c, s) = call("models?pageSize=200", key, null)
        if (c != 200) return null
        val a = JSONObject(s).optJSONArray("models") ?: return null
        val names = (0 until a.length()).map { a.getJSONObject(it).getString("name").removePrefix("models/") }
            .filter { it.startsWith("gemini") && it.contains("tts") && !it.contains("pro") }
        val m = names.maxByOrNull { ver(it) * 10 + (if (it.contains("lite")) 0.5 else 0.0) }
        if (m != null) ttsModels[key] = m
        return m
    }

    private fun ttsBody(voice: String, text: String, alt: Boolean): String {
        val vc = if (alt) JSONObject().put("voice", voice)
                 else JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))
        return JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("voiceConfig", vc))).toString()
    }

    /** Gemini ses modeliyle konuşma üretir (bloklar, arka plan iş parçacığında çağır). Olmazsa null. */
    fun ttsPcm(key: String, voice: String, text: String): Pcm? {
        if (System.currentTimeMillis() < ttsBlockedUntil) return null
        try {
            val model = ttsModel(key)
            if (model == null) { ttsBlockedUntil = System.currentTimeMillis() + 45000; Status.tts = "Gemini ses modeli bulunamadı, telefon sesi kullanılıyor."; return null }
            var alt = false
            var r = call("models/$model:generateContent", key, ttsBody(voice, text, alt))
            if (r.first == 400) { alt = true; r = call("models/$model:generateContent", key, ttsBody(voice, text, alt)) }
            var daily = false
            if (r.first == 429) {
                daily = r.second.contains("PerDay", true)
                val m = Regex("retry in ([0-9.]+)s|\"retryDelay\":\\s*\"([0-9.]+)s\"").find(r.second)
                val wait = m?.let { x -> x.groupValues[1].ifEmpty { x.groupValues[2] }.toDoubleOrNull() } ?: 8.0
                if (!daily && wait <= 15.0) {
                    Thread.sleep((wait * 1000).toLong() + 500)
                    r = call("models/$model:generateContent", key, ttsBody(voice, text, alt))
                }
            }
            if (r.first != 200) { ttsBlockedUntil = System.currentTimeMillis() + (if (daily) 600000 else 45000); Status.tts = (if (r.first == 429) "Gemini ses kotası doldu (429)" else "Gemini sesi çalışmadı (${r.first})") + ": ${errMsg(r.second).take(90)}. Bir süre telefon sesi kullanılacak."; return null }
            val inl = JSONObject(r.second).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
                ?.optJSONArray("parts")?.optJSONObject(0)?.optJSONObject("inlineData") ?: return null
            val rate = Regex("rate=(\\d+)").find(inl.optString("mimeType"))?.groupValues?.get(1)?.toIntOrNull() ?: 24000
            Status.tts = "Gemini sesi çalışıyor."
            return Pcm(rate, Base64.decode(inl.optString("data"), Base64.DEFAULT))
        } catch (e: Exception) { return null }
    }

    fun b64(b: Bitmap): String {
        val sc = if (b.width > 1280) Bitmap.createScaledBitmap(b, 1280, b.height * 1280 / b.width, true) else b
        val o = ByteArrayOutputStream()
        sc.compress(Bitmap.CompressFormat.JPEG, 85, o)
        return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
    }
}
