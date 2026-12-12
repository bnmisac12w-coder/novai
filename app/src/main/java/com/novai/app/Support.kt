package com.novai.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.Locale
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger

object Status { var tts by mutableStateOf("") }

class Prefs(ctx: Context) {
    private val sp: SharedPreferences = try {
        EncryptedSharedPreferences.create(
            ctx, "novai_secure",
            MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) { ctx.getSharedPreferences("novai_plain", Context.MODE_PRIVATE) }

    var keyA by mutableStateOf(sp.getString("kA", "") ?: "")
    var keyB by mutableStateOf(sp.getString("kB", "") ?: "")
    var modelA by mutableStateOf(sp.getString("mA2", "oto-flash") ?: "oto-flash")
    var modelB by mutableStateOf(sp.getString("mB2", "oto-flash") ?: "oto-flash")
    var nameA by mutableStateOf(sp.getString("nA", "NOVA") ?: "NOVA")
    var nameB by mutableStateOf(sp.getString("nB", "ASENA") ?: "ASENA")
    var colA by mutableStateOf(sp.getInt("cA", 3))
    var colB by mutableStateOf(sp.getInt("cB", 1))
    var voiceA by mutableStateOf(sp.getInt("vA", 0))
    var voiceB by mutableStateOf(sp.getInt("vB", 2))
    var gvoice by mutableStateOf(sp.getBoolean("gv", true))
    var active by mutableStateOf(sp.getString("act", "A") ?: "A")
    var speak by mutableStateOf(sp.getBoolean("spk", true))

    fun save() {
        sp.edit().putString("kA", keyA).putString("kB", keyB).putString("mA2", modelA)
            .putString("mB2", modelB).putString("nA", nameA).putString("nB", nameB)
            .putInt("cA", colA).putInt("cB", colB).putString("act", active)
            .putInt("vA", voiceA).putInt("vB", voiceB).putBoolean("gv", gvoice)
            .putBoolean("spk", speak).apply()
    }

    fun wipe() {
        sp.edit().clear().apply()
        keyA = ""; keyB = ""; modelA = "oto-flash"; modelB = "oto-flash"
    }
}

class Voice(private val ctx: Context) {
    private var tts: TextToSpeech? = null
    private var rec: SpeechRecognizer? = null
    private class Item(val gen: Int, val text: String, val voice: Int, val fut: Future<Pcm?>)
    private val latches = ConcurrentHashMap<String, CountDownLatch>()
    private val fetchEx = Executors.newFixedThreadPool(2)
    private val q = LinkedBlockingQueue<Item>()
    private val gen = AtomicInteger(0)
    private val pending = AtomicInteger(0)
    @Volatile private var track: AudioTrack? = null
    @Volatile private var cbStart: () -> Unit = {}
    @Volatile private var cbIdle: () -> Unit = {}

    init {
        // Önce Google'ın kendi ses motorunu dene (üretici motorlarından çok daha doğal), yoksa varsayılana dön.
        tts = TextToSpeech(ctx, TextToSpeech.OnInitListener { st ->
            if (st == TextToSpeech.SUCCESS) setup()
            else tts = TextToSpeech(ctx, TextToSpeech.OnInitListener { setup() })
        }, "com.google.android.tts")
        Thread {
            while (true) {
                val item = q.take()
                try {
                    if (item.gen == gen.get()) {
                        val pcm = item.fut.get()
                        if (item.gen == gen.get()) {
                            cbStart()
                            if (pcm != null) play(pcm, item.gen) else fallback(item.text, item.voice)
                        }
                    }
                } catch (e: Exception) { }
                if (item.gen == gen.get() && pending.decrementAndGet() <= 0) { pending.set(0); cbIdle() }
            }
        }.apply { isDaemon = true; start() }
    }

    private fun setup() {
        tts?.language = Locale("tr", "TR")
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { latches.remove(utteranceId)?.countDown() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { latches.remove(utteranceId)?.countDown() }
        })
    }

    private fun play(p: Pcm, g: Int) {
        val frames = p.data.size / 2
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(p.rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(p.data.size).setTransferMode(AudioTrack.MODE_STATIC).build()
        track = t
        t.write(p.data, 0, p.data.size)
        t.play()
        val limit = System.currentTimeMillis() + frames * 1000L / p.rate + 2500
        while (g == gen.get() && t.playbackHeadPosition < frames - 200 && System.currentTimeMillis() < limit) Thread.sleep(40)
        try { t.stop() } catch (e: Exception) { }
        t.release(); track = null
    }

    private fun fallback(text: String, voice: Int) {
        val id = "f" + System.nanoTime()
        val l = CountDownLatch(1)
        latches[id] = l
        try {
            val vs = tts?.voices?.filter { it.locale.language == "tr" }
                ?.sortedWith(compareByDescending<android.speech.tts.Voice> { it.quality }.thenBy { it.name }) ?: emptyList()
            if (vs.isNotEmpty()) tts?.voice = vs[voice % vs.size]
        } catch (e: Exception) { }
        tts?.setPitch(when (voice) { 0 -> 1.1f; 1 -> 1.0f; 2 -> 0.92f; else -> 0.85f })
        tts?.setSpeechRate(1.0f)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        l.await(60, TimeUnit.SECONDS)
        latches.remove(id)
    }

    /** Metni sıraya ekler. Gemini sesi olmazsa telefonun sesine düşer. */
    fun add(t: String, voice: Int, key: String, gemini: Boolean, started: () -> Unit, idle: () -> Unit) {
        val clean = t.replace(Regex("[\\p{So}\\p{Cs}\\p{Sk}\\u200D\\uFE0F\\u20E3*#`_>~]"), "").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return
        cbStart = started; cbIdle = idle
        pending.incrementAndGet()
        val g = gen.get()
        val name = VOICES[voice.coerceIn(0, 3)]
        val fut = fetchEx.submit(Callable<Pcm?> { if (gemini && key.isNotBlank()) Gemini.ttsPcm(key, name, clean) else null })
        q.put(Item(g, clean, voice, fut))
    }

    fun reset() {
        gen.incrementAndGet(); q.clear(); pending.set(0)
        try { track?.stop() } catch (e: Exception) { }
        tts?.stop()
    }
    fun stopSpeak() = reset()

    /** Ana iş parçacığında çağır. onEnd(hata): hata null ise sorun yok. */
    fun listen(onText: (String) -> Unit, onEnd: (String?) -> Unit, onPartial: (String) -> Unit = {}) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onEnd("Bu telefonda konuşma tanıma yok."); return }
        rec?.destroy()
        val google = ComponentName("com.google.android.googlequicksearchbox",
            "com.google.android.voicesearch.serviceapi.GoogleRecognitionService")
        val hasGoogle = try { ctx.packageManager.getServiceInfo(google, 0); true } catch (e: Exception) { false }
        rec = if (hasGoogle) SpeechRecognizer.createSpeechRecognizer(ctx, google) else SpeechRecognizer.createSpeechRecognizer(ctx)
        rec?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) {
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onText)
                onEnd(null)
            }
            override fun onPartialResults(b: Bundle?) {
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
            }
            override fun onError(e: Int) {
                onEnd(when (e) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Seni anlayamadım, tekrar söyler misin?"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Ses duymadım."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofon izni yok."
                    else -> "Mikrofon hatası ($e)"
                })
            }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        rec?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500))
    }

    fun stopListen() { rec?.stopListening() }
    fun close() { reset(); tts?.shutdown(); rec?.destroy(); fetchEx.shutdownNow() }
}
