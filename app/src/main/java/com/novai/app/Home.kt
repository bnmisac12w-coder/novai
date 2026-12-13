package com.novai.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import kotlin.math.*

/* ---------- uygulama ---------- */
@Composable fun App(p: Prefs, v: Voice) {
    var scr by remember { mutableStateOf(if (p.keyA.isEmpty()) Scr.Key else Scr.Home) }
    val ss = remember { Sess() }
    LaunchedEffect(ss.auto) { if (ss.auto) groupLoop(p, ss, v) }
    BackHandler(scr != Scr.Home && scr != Scr.Key) { scr = Scr.Home }
    val acc = p.colorOf(p.active)
    Box(Modifier.fillMaxSize().background(BG).statusBarsPadding().navigationBarsPadding().imePadding()) {
        when (scr) {
            Scr.Key -> KeyScreen(p, acc) { scr = Scr.Home }
            Scr.Home -> Home(p, v, ss, acc) { scr = it }
            Scr.Chat -> Chat(p, ss, v, acc) { scr = Scr.Home }
            Scr.Models -> Models(p, acc) { scr = Scr.Home }
            Scr.Set -> Settings(p, acc, v, { scr = Scr.Home }, { scr = Scr.Key })
        }
    }
}

@Composable fun KeyScreen(p: Prefs, acc: Color, done: () -> Unit) {
    var k by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var raw by remember { mutableStateOf("") }
    var force by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun accept(key: String) { p.keyA = key; p.save(); done() }
    Column(Modifier.fillMaxSize().padding(26.dp), Arrangement.Center) {
        T("N O V A I", 34, TX, 4f, true)
        Spacer(Modifier.height(10.dp))
        T("Başlamak için Gemini API anahtarını gir. Anahtar sadece bu telefonda saklanır.", 15, MU)
        Spacer(Modifier.height(24.dp))
        Field(k, { k = it }, "API anahtarı", acc, pw = true)
        Spacer(Modifier.height(14.dp))
        Btn(if (busy) "Kontrol ediliyor..." else "Devam et", acc) {
            val key = Gemini.clean(k)
            if (key.isEmpty()) { msg = "Anahtar boş." }
            else if (!busy) {
                busy = true; msg = ""; raw = ""; force = false
                scope.launch {
                    try { Gemini.listModels(key); accept(key) }
                    catch (e: Exception) {
                        val code = (e as? GeminiException)?.code ?: -1
                        raw = e.message ?: ""
                        msg = when (code) {
                            -1 -> "İnternete ulaşılamadı."
                            400 -> "Anahtar Google tarafından kabul edilmedi. Doğru kopyaladığından emin ol."
                            403 -> "Anahtar geçerli görünüyor ama bu hizmete erişim kapalı."
                            429 -> "Anahtar geçerli, kullanım sınırına takılmış."
                            else -> "Beklenmeyen hata ($code)."
                        }
                        if (code == 429) accept(key) else force = true
                    }
                    busy = false
                }
            }
        }
        if (msg.isNotEmpty()) { Spacer(Modifier.height(12.dp)); T(msg, 14, WARN) }
        if (raw.isNotEmpty()) T(raw, 11, MU, mod = Modifier.padding(top = 4.dp))
        if (force) {
            Spacer(Modifier.height(14.dp))
            Btn("Yine de kaydet ve devam et", acc, true) { val key = Gemini.clean(k); if (key.isNotEmpty()) accept(key) }
        }
    }
}

@Composable fun Home(p: Prefs, v: Voice, ss: Sess, acc: Color, go: (Scr) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    val col = if (state == 1) WARN else acc
    val kb = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(p.active) { runCatching { Gemini.resolve(p.keyOf(p.active), p.modelOf(p.active)) } }

    fun ask(q: String, img: String? = null) {
        if (q.isBlank() && img == null) return
        val sl = p.active
        ss.lines.add(true to q.ifBlank { "[Görsel]" })
        History.log("home", "Sen", q.ifBlank { "[Görsel]" }, true)
        state = 1; v.reset()
        var spoken = 0
        fun flush(text: String, final: Boolean) {
            if (!p.speak) return
            val from = spoken.coerceAtMost(text.length)
            val tail = text.substring(from)
            val end = if (final) tail.length
                else if (tail.length < (if (from == 0) 60 else 260)) 0
                else Regex("""[.!?]\s|\n""").findAll(tail).lastOrNull()?.range?.last?.plus(1) ?: 0
            if (end > 0) { v.add(tail.substring(0, end), p.voiceOf(sl), p.keyOf(sl), p.gvoice, { state = 2 }, { state = 0 }); spoken = from + end }
        }
        val prompt = q.ifBlank { "Bu görseli incele: içinde ne olduğunu 1-2 cümleyle özetle (yazı varsa oku), sonra bu görselle ne yapmak istediğimi sor." }
        val turn = Turn("user", prompt, img)
        scope.launch {
            try {
                var li = -1
                val a = Gemini.chat(p.keyOf(sl), p.modelOf(sl), sys(p.nameOf(sl), p.traitOf(sl)), (ss.hist + turn).takeLast(12), search = true,
                    onDelta = { t0 ->
                        val t = cleanReply(t0)
                        if (li < 0) { ss.lines.add(false to t); li = ss.lines.lastIndex } else ss.lines[li] = false to t
                        flush(t, false)
                    })
                val shown = Mem.absorb(a)
                Actions.runAll(ctx, a).forEach { ss.lines.add(false to "› $it") }
                for (i in ss.hist.indices) { val h = ss.hist[i]; if (h.image != null) ss.hist[i] = Turn(h.role, h.text) }
                ss.hist.add(turn); ss.hist.add(Turn("model", shown))
                if (li < 0) ss.lines.add(false to shown) else ss.lines[li] = false to shown
                History.log("home", p.nameOf(sl), shown, false)
                flush(shown, true)
                if (!p.speak || shown.isBlank()) state = 0
            } catch (e: Exception) { ss.lines.add(false to "⚠ " + (e.message ?: "Hata")); state = 0 }
        }
    }
    fun startListen() {
        listening = true; v.stopSpeak()
        v.listen({ text = ""; ask(it) }, { err -> listening = false; if (err != null) ss.lines.add(false to "⚠ $err") }, { part -> text = part })
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) startListen() else ss.lines.add(false to "⚠ Mikrofon izni gerekli.")
    }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { b ->
        if (b != null) { val q = text; text = ""; ask(q, Gemini.b64(b)) }
    }
    val gal = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) {
            val o = BitmapFactory.Options().apply { inSampleSize = 2 }
            val b = ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            if (b != null) { val q = text; text = ""; ask(q, Gemini.b64(b)) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Row(Modifier.clickable { menu = true }, verticalAlignment = Alignment.CenterVertically) {
                    T(p.nameOf(p.active).chunked(1).joinToString(" "), 22, acc, 4f, true)
                    Spacer(Modifier.width(8.dp)); Ic("down", acc, 20.dp)
                }
                DropdownMenu(menu, { menu = false }) {
                    listOf("A", "B").forEach { c ->
                        DropdownMenuItem(text = { T(p.nameOf(c), 16, p.colorOf(c), 3f, true) },
                            onClick = { p.active = c; p.save(); ss.hist.clear(); menu = false })
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.clickable { go(Scr.Chat) }.padding(8.dp)) { Ic("chat", TX, 24.dp) }
            Box(Modifier.clickable { go(Scr.Models) }.padding(8.dp)) { Ic("grid", TX, 24.dp) }
            Box(Modifier.clickable { go(Scr.Set) }.padding(8.dp)) { Ic("gear", TX, 24.dp) }
        }
        Box(Modifier.fillMaxWidth(), Alignment.Center) { Orb(col, state, Modifier.size(if (kb) 170.dp else 260.dp)) }
        val label = when { state == 1 -> "DÜŞÜNÜYOR"; state == 2 -> "KONUŞUYOR"; listening -> "DİNLİYOR"; else -> "MİKROFON KAPALI" }
        T(label, 14, col, 6f, center = true, mod = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        val fs = rememberLazyListState()
        LaunchedEffect(ss.lines.size) { fs.scrollToItem(0) }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp), state = fs, reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(ss.lines.asReversed()) { i, (u, t) ->
                val m = Modifier.fillMaxWidth().alpha((1f - i * 0.2f).coerceAtLeast(0.3f))
                if (u) T(t.uppercase(), 11, MU, 1f, mod = m, center = true) else T(t, 15, TX, mod = m, center = true)
            }
        }
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            RoundBtn("image", acc) { gal.launch("image/*") }
            Field(text, { text = it }, "Yaz...", acc, Modifier.weight(1f), send = { val q = text; text = ""; ask(q) })
            RoundBtn("camera", acc) { cam.launch(null) }
            RoundBtn(if (listening) "stop" else "mic", acc, listening) {
                if (listening) v.stopListen()
                else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListen()
                else perm.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}

