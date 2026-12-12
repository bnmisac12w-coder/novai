package com.novai.app

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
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
    var modelB by mutableStateOf(sp.getString("mB2", "oto-pro") ?: "oto-pro")
    var nameA by mutableStateOf(sp.getString("nA", "NOVA") ?: "NOVA")
    var nameB by mutableStateOf(sp.getString("nB", "ASENA") ?: "ASENA")
    var colA by mutableStateOf(sp.getInt("cA", 3))
    var colB by mutableStateOf(sp.getInt("cB", 1))
    var active by mutableStateOf(sp.getString("act", "A") ?: "A")
    var speak by mutableStateOf(sp.getBoolean("spk", true))

    fun save() {
        sp.edit().putString("kA", keyA).putString("kB", keyB).putString("mA2", modelA)
            .putString("mB2", modelB).putString("nA", nameA).putString("nB", nameB)
            .putInt("cA", colA).putInt("cB", colB).putString("act", active)
            .putBoolean("spk", speak).apply()
    }

    fun wipe() {
        sp.edit().clear().apply()
        keyA = ""; keyB = ""; modelA = "oto-flash"; modelB = "oto-pro"
    }
}

class Voice(private val ctx: Context) {
    private var tts: TextToSpeech? = TextToSpeech(ctx) { }
    private var rec: SpeechRecognizer? = null

    init { tts?.language = Locale("tr", "TR") }

    fun say(t: String, started: () -> Unit, finished: () -> Unit) {
        tts?.language = Locale("tr", "TR")
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { started() }
            override fun onDone(utteranceId: String?) { finished() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { finished() }
        })
        tts?.speak(t, TextToSpeech.QUEUE_FLUSH, null, "nova")
    }

    private var pending = 0
    fun reset() { tts?.stop(); pending = 0 }

    /** Metni sıraya ekler; önceki cümle bitince okur. */
    fun add(t: String, started: () -> Unit, idle: () -> Unit) {
        val clean = t.replace(Regex("[*#`_>]"), "").trim()
        if (clean.isEmpty()) return
        pending++
        tts?.language = Locale("tr", "TR")
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { started() }
            override fun onDone(utteranceId: String?) { pending--; if (pending <= 0) idle() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { pending--; if (pending <= 0) idle() }
        })
        tts?.speak(clean, TextToSpeech.QUEUE_ADD, null, "n" + System.nanoTime())
    }

    fun stopSpeak() { tts?.stop() }

    /** Ana iş parçacığında çağır. onEnd(hata) : hata null ise sorun yok. */
    fun listen(onText: (String) -> Unit, onEnd: (String?) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onEnd("Bu telefonda konuşma tanıma yok."); return }
        rec?.destroy()
        rec = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) {
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onText)
                onEnd(null)
            }
            override fun onError(e: Int) {
                onEnd(if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) null
                      else "Mikrofon hatası ($e)")
            }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        rec?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR"))
    }

    fun stopListen() { rec?.stopListening() }
    fun close() { tts?.shutdown(); rec?.destroy() }
}
