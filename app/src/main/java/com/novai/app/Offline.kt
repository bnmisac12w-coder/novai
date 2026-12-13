package com.novai.app

import android.content.Context
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Telefonda çevrimdışı çalışan Supertonic Türkçe ses motoru (sherpa-onnx). */
object Offline {
    @Volatile var enabled = true
    @Volatile var ready = false
    @Volatile private var tts: OfflineTts? = null
    private val lock = Any()
    // Kadın 1, Kadın 2, Erkek 1, Erkek 2  ->  Supertonic konuşmacı numaraları
    private val SIDS = intArrayOf(0, 1, 5, 6)

    fun init(ctx: Context) {
        Thread {
            try {
                Status.offline = "Çevrimdışı ses modeli hazırlanıyor (ilk açılışta uzun sürebilir)..."
                val dir = File(ctx.filesDir, "supertonic")
                val marker = File(dir, ".ok")
                if (!marker.exists()) {
                    dir.mkdirs()
                    val names = ctx.assets.list("supertonic") ?: emptyArray()
                    for (n in names) {
                        ctx.assets.open("supertonic/$n").use { i -> File(dir, n).outputStream().use { o -> i.copyTo(o) } }
                    }
                    marker.writeText("ok")
                }
                fun p(n: String) = File(dir, n).absolutePath
                val cfg = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        supertonic = OfflineTtsSupertonicModelConfig(
                            durationPredictor = p("duration_predictor.int8.onnx"),
                            textEncoder = p("text_encoder.int8.onnx"),
                            vectorEstimator = p("vector_estimator.int8.onnx"),
                            vocoder = p("vocoder.int8.onnx"),
                            ttsJson = p("tts.json"),
                            unicodeIndexer = p("unicode_indexer.bin"),
                            voiceStyle = p("voice.bin"),
                        ),
                        numThreads = 3,
                        debug = false,
                        provider = "cpu",
                    ),
                )
                tts = OfflineTts(config = cfg)
                ready = true
                Status.offline = "Çevrimdışı ses hazır (Supertonic)."
            } catch (e: Throwable) {
                ready = false
                Status.offline = "Çevrimdışı ses açılamadı: ${e.message}"
            }
        }.start()
    }

    /** voice: 0..3 (Kadın 1, Kadın 2, Erkek 1, Erkek 2). Hazır değilse null döner. */
    fun synth(text: String, voice: Int): Pcm? {
        val t = tts ?: return null
        if (!ready || !enabled) return null
        return try {
            val a = synchronized(lock) {
                t.generateWithConfig(text, GenerationConfig(speed = 1.0f, sid = SIDS[voice.coerceIn(0, 3)],
                    numSteps = 5, extra = mapOf("lang" to "tr")))
            }
            val bb = ByteBuffer.allocate(a.samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in a.samples) bb.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            Pcm(a.sampleRate, bb.array())
        } catch (e: Throwable) {
            Status.offline = "Çevrimdışı ses hatası: ${e.message}"
            null
        }
    }
}
