package com.novai.app

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.view.KeyEvent
import java.util.Locale

/** Yapay zekânın cevabındaki [[EYLEM: tür|değer]] etiketlerini telefonda çalıştırır. */
object Actions {
    private val re = Regex("""\[\[EYLEM:\s*([^|\]]+)\|\s*(.*?)]]""")
    private val tr = Locale("tr", "TR")

    fun runAll(ctx: Context, text: String): List<String> =
        re.findAll(text).take(3).mapNotNull { run(ctx, it.groupValues[1].trim().lowercase(tr), it.groupValues[2].trim()) }.toList()

    private fun go(ctx: Context, i: Intent) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(i) }

    private fun run(ctx: Context, kind: String, arg: String): String? {
        try {
            return when (kind) {
                "uygulama" -> openApp(ctx, arg)
                "müzik" -> media(ctx, arg.lowercase(tr))
                "ses" -> volume(ctx, arg.lowercase(tr))
                "fener" -> torch(ctx, arg)
                "zamanlayıcı" -> {
                    val sec = arg.filter { it.isDigit() }.toIntOrNull() ?: return null
                    go(ctx, Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, sec).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                    "Zamanlayıcı kuruldu: $sec saniye"
                }
                "alarm" -> {
                    val parts = arg.split(":", ".").map { it.trim().toInt() }
                    go(ctx, Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, parts[0])
                        .putExtra(AlarmClock.EXTRA_MINUTES, parts.getOrElse(1) { 0 }).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                    "Alarm kuruldu: $arg"
                }
                "ara" -> {
                    go(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + arg.filter { it.isDigit() || it == '+' })))
                    "Arama ekranı açıldı"
                }
                "web" -> {
                    val u = if (arg.startsWith("http")) arg else "https://www.google.com/search?q=" + Uri.encode(arg)
                    go(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(u)))
                    "Tarayıcı açıldı"
                }
                "harita" -> {
                    go(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(arg))))
                    "Harita açıldı: $arg"
                }
                else -> null
            }
        } catch (e: Exception) { return null }
    }

    private fun openApp(ctx: Context, name: String): String? {
        val pm = ctx.packageManager
        val list = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val q = name.lowercase(tr)
        val hit = list.firstOrNull { it.loadLabel(pm).toString().lowercase(tr) == q }
            ?: list.firstOrNull { it.loadLabel(pm).toString().lowercase(tr).contains(q) } ?: return null
        val i = pm.getLaunchIntentForPackage(hit.activityInfo.packageName) ?: return null
        go(ctx, i)
        return "${hit.loadLabel(pm)} açıldı"
    }

    private fun media(ctx: Context, a: String): String? {
        val code = when {
            a.startsWith("çal") || a.startsWith("devam") -> KeyEvent.KEYCODE_MEDIA_PLAY
            a.startsWith("dur") -> KeyEvent.KEYCODE_MEDIA_PAUSE
            a.startsWith("sonra") -> KeyEvent.KEYCODE_MEDIA_NEXT
            a.startsWith("önce") -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> return null
        }
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return "Müzik: $a"
    }

    private fun volume(ctx: Context, a: String): String? {
        val dir = when {
            a.startsWith("art") -> AudioManager.ADJUST_RAISE
            a.startsWith("azal") -> AudioManager.ADJUST_LOWER
            a.startsWith("sus") -> AudioManager.ADJUST_MUTE
            else -> return null
        }
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
        return "Ses ayarlandı"
    }

    private fun torch(ctx: Context, a: String): String? {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return null
        val on = a.lowercase(tr).startsWith("a")
        cm.setTorchMode(id, on)
        return if (on) "Fener açıldı" else "Fener kapandı"
    }
}
