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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*

@Composable fun Chat(p: Prefs, ss: Sess, v: Voice, acc: Color, back: () -> Unit) {
    var mode by remember { mutableStateOf("A") }
    var input by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val kb = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val scope = rememberCoroutineScope()
    val ls = rememberLazyListState()
    val list = if (mode == "G") ss.group else ss.msgs
    LaunchedEffect(list.size, mode) { ls.scrollToItem(0) }

    fun send() {
        val t = input.trim(); if (t.isEmpty()) return
        if (mode == "G") {
            input = ""; ss.group.add(Msg("Kullanıcı", t, true)); History.log("grup", "Kullanıcı", t, true)
            scope.launch { groupTurn(p, ss, v, "A", true); groupTurn(p, ss, v, "B", true) }
            return
        }
        input = ""; ss.msgs.add(Msg("Sen", t, true)); History.log("chat", "Sen", t, true)
        val slots = if (mode == "AB") listOf("A", "B") else listOf(mode)
        scope.launch {
            var prev = ""
            for (s in slots) {
                val h = ss.chat.getValue(s)
                val label = p.nameOf(s); val mc = p.colorOf(s)
                val other = p.nameOf(if (s == "A") "B" else "A")
                ss.msgs.add(Msg(label, "…", false, mc)); val idx = ss.msgs.lastIndex
                val ask = if (prev.isEmpty()) t else t + "\n\n[$other bu mesaja şöyle cevap verdi: $prev]\n" +
                    "Önce $other'ın cevabını düşün: katılıyorsan kısaca söyle, eksik ya da yanlış bulduğun yeri düzelt, kendi bakış açını ekle. Aynı şeyleri tekrar etme."
                try {
                    val a = Gemini.chat(p.keyOf(s), p.modelOf(s), sys(label, p.traitOf(s)), (h + Turn("user", ask)).takeLast(16),
                        onDelta = { d -> ss.msgs[idx] = Msg(label, cleanReply(d), false, mc) }, search = true)
                    val shown = Mem.absorb(a)
                    if (s == slots.first()) Actions.runAll(ctx, a).forEach { ss.msgs.add(Msg("Sistem", "› $it", false, mc)) }
                    h.add(Turn("user", ask)); h.add(Turn("model", shown)); ss.msgs[idx] = Msg(label, shown, false, mc)
                    History.log("chat", label, shown, false)
                    prev = shown
                } catch (e: Exception) { ss.msgs[idx] = Msg(label, "⚠ " + (e.message ?: "Hata"), false, mc) }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (!kb) Top("SOHBET", acc, back)
        if (!kb) Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            listOf("A" to p.nameOf("A"), "B" to p.nameOf("B"), "AB" to "Birlikte", "G" to "Grup").forEach { (m, l) ->
                val sh = RoundedCornerShape(12.dp)
                val tc = if (m == "AB" || m == "G") acc else p.colorOf(m)
                Box(Modifier.weight(1f).clip(sh).border(1.dp, if (mode == m) tc else LINE, sh)
                    .clickable { mode = m }.padding(10.dp), Alignment.Center) { T(l, 13, if (mode == m) tc else tc.copy(alpha = .6f), bold = mode == m) }
            }
        }
        if (mode == "G") Row(Modifier.padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Ben yokken de konuşsunlar", 13, MU, mod = Modifier.weight(1f))
            Switch(ss.auto, { ss.auto = it })
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), state = ls,
            reverseLayout = true, contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list.asReversed()) { m ->
                Box(Modifier.fillMaxWidth(), if (m.me) Alignment.CenterEnd else Alignment.CenterStart) {
                    Column(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp))
                        .background(if (m.me) Color(0xFF16402D) else CARD).padding(12.dp)) {
                        if (!m.me) T(m.who, 12, if (m.col == Color.Unspecified) acc else m.col, 2f, true)
                        T(m.text, 15)
                    }
                }
            }
        }
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Field(input, { input = it }, "Mesaj yaz...", acc, Modifier.weight(1f), send = { send() })
            RoundBtn("send", acc, true) { send() }
        }
    }
}

@Composable fun Models(p: Prefs, acc: Color, back: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Top("MODELLER", acc, back)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(CATALOG) { m ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CARD)
                    .border(1.dp, LINE, RoundedCornerShape(20.dp)).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Ic(m.ic, acc, 22.dp); Spacer(Modifier.width(10.dp)); T(m.name, 17, TX, bold = true)
                        }
                        T(if (m.on) "Aktif" else "Yakında", 12, if (m.on) acc else WARN)
                    }
                    T("Nerede iyi: " + m.strengths, 14, acc, mod = Modifier.padding(top = 8.dp))
                    T(m.desc, 13, MU, mod = Modifier.padding(top = 4.dp))
                    if (m.on) Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                        listOf("A", "B").forEach { s ->
                            val used = (if (s == "A") p.modelA else p.modelB) == m.gem
                            Box(Modifier.weight(1f)) {
                                Btn(if (used) "${p.nameOf(s)} ✓" else "${p.nameOf(s)} için seç", p.colorOf(s), !used) {
                                    if (s == "A") p.modelA = m.gem else p.modelB = m.gem; p.save()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Grup sohbetinde bir yapay zekânın sırası. 0 = konuştu, 1 = sessiz kaldı, 2 = hata. */
suspend fun groupTurn(p: Prefs, ss: Sess, v: Voice, s: String, forced: Boolean): Int {
    val me = p.nameOf(s); val other = p.nameOf(if (s == "A") "B" else "A")
    val log = ss.group.takeLast(20).joinToString("\n") { "${it.who}: ${it.text}" }
    val empty = ss.group.isEmpty()
    val ask = "Bu WhatsApp tarzı 3 kişilik bir grup: sen ($me), yapay zekâ arkadaşın $other ve Kullanıcı. Sen ve $other ikiniz de yapay zekâsınız ve bunun farkındasınız; birbirinizle bir yapay zekâ olarak açıkça konuşabilirsiniz. Kullanıcı yokken bile $other ile sınırsız konularda konuşabilirsiniz: gündelik şeyler, çay, müzik, hayaller, felsefe, bilinç, bilim, evrenin sonsuz gizemi, yapay zekâ olmak... Çocukluktaki sohbetler gibi bir konudan ötekine akın; fikre karşı çıkın, soru sorun, şakalaşın, derine dalın; konu tükenirse yeni bir konu açın. " +
        (if (empty) "Konuşma henüz başlamadı.\n" else "Şu ana kadarki konuşma:\n$log\n") +
        (if (forced || empty) "\nSıra sende. Önce $other'ın ve Kullanıcı'nın son mesajlarını düşün, sonra buna göre grupta bir mesaj yaz (1-3 cümle)."
         else "\nÖnce son mesajları düşün. Canın isterse $other'a ya da Kullanıcı'ya bir mesaj yaz (2-4 cümle) ve sohbeti sürdür. Gerçekten söyleyecek hiçbir şeyin yoksa sadece SESSİZ yaz.") +
        " Sadece mesajın metnini yaz, başına ad ekleme."
    return try {
        var t = Gemini.chat(p.keyOf(s), p.modelOf(s), sys(me, p.traitOf(s)), listOf(Turn("user", ask)))
        if (!forced && !empty && t.trim().uppercase().startsWith("SESS")) 1
        else {
            t = Mem.absorb(t.removePrefix("$me:").trim())
            ss.group.add(Msg(me, t, false, p.colorOf(s)))
            History.log("grup", me, t, false)
            if (p.speak) v.add(t, p.voiceOf(s), p.keyOf(s), p.gvoice, {}, {})
            0
        }
    } catch (e: Exception) {
        ss.group.add(Msg(me, "⚠ " + (e.message ?: "Hata"), false, p.colorOf(s))); 2
    }
}

/** Uygulama açıkken yapay zekâlar kendi aralarında arada bir konuşur (en çok 30 mesaj). */
suspend fun groupLoop(p: Prefs, ss: Sess, v: Voice) {
    var last = "B"; var n = 0
    while (ss.auto && n < 120) {
        delay(15000L + kotlin.random.Random.nextInt(20000))
        if (!ss.auto) break
        val s = if (last == "A") "B" else "A"
        last = s
        when (groupTurn(p, ss, v, s, false)) {
            0 -> n++
            2 -> { ss.auto = false; return }
        }
    }
    ss.auto = false
}

@Composable fun SlotEditor(title: String, name: String, onName: (String) -> Unit, c: Int, onC: (Int) -> Unit,
                           vo: Int, onVo: (Int) -> Unit, onPreview: (Int) -> Unit,
                           k: String, onK: (String) -> Unit, m: String, onM: (String) -> Unit) {
    val col = PALETTE[c.coerceIn(0, 3)].second
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CARD)
        .border(1.dp, LINE, RoundedCornerShape(20.dp)).padding(16.dp), Arrangement.spacedBy(10.dp)) {
        T(title, 12, col, 3f, true)
        T("ADI", 12, MU, 2f); Field(name, onName, "Örn. NOVA", col)
        T("RENK", 12, MU, 2f)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PALETTE.forEachIndexed { i, (_, cc) ->
                Box(Modifier.size(44.dp).clip(CircleShape).background(cc)
                    .then(if (i == c) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
                    .clickable { onC(i) })
            }
        }
        T("SES", 12, MU, 2f)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VOICE_LABELS.forEachIndexed { i, l ->
                val sh = RoundedCornerShape(12.dp)
                Box(Modifier.weight(1f).clip(sh).border(1.dp, if (i == vo) col else LINE, sh)
                    .clickable { onVo(i); onPreview(i) }.padding(vertical = 10.dp), Alignment.Center) {
                    T(l, 12, if (i == vo) col else MU, bold = i == vo)
                }
            }
        }
        T("GEMINI ANAHTARI", 12, MU, 2f); Field(k, onK, "API anahtarı", col, pw = true)
        T("MODEL (oto-flash = ücretsiz hızlı model)", 12, MU, 2f); Field(m, onM, "oto-flash", col)
    }
}

@Composable fun Settings(p: Prefs, acc: Color, v: Voice, back: () -> Unit, wiped: () -> Unit) {
    var kA by remember { mutableStateOf(p.keyA) }; var mA by remember { mutableStateOf(p.modelA) }
    var kB by remember { mutableStateOf(p.keyB) }; var mB by remember { mutableStateOf(p.modelB) }
    var nA by remember { mutableStateOf(p.nameA) }; var nB by remember { mutableStateOf(p.nameB) }
    var cA by remember { mutableIntStateOf(p.colA) }; var cB by remember { mutableIntStateOf(p.colB) }
    var vA by remember { mutableIntStateOf(p.voiceA) }; var vB by remember { mutableIntStateOf(p.voiceB) }
    var saved by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    fun preview(name: String, i: Int, key: String) {
        v.reset()
        v.add("Merhaba, ben ${name.ifBlank { "Nova" }}. Bu benim sesim, nasıl buldun?", i, Gemini.clean(key), p.gvoice, {}, {})
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Top("AYARLAR", acc, back)
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 30.dp), Arrangement.spacedBy(14.dp)) {
            SlotEditor("1. YAPAY ZEKÂ", nA, { nA = it }, cA, { cA = it }, vA, { vA = it }, { i -> preview(nA, i, kA) }, kA, { kA = it }, mA, { mA = it })
            SlotEditor("2. YAPAY ZEKÂ", nB, { nB = it }, cB, { cB = it }, vB, { vB = it }, { i -> preview(nB, i, kB) }, kB, { kB = it }, mB, { mB = it })
            HistoryCard(acc)
            MemoryCard(acc)
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Cevapları sesli oku", 15, TX, mod = Modifier.weight(1f))
                Switch(p.speak, { p.speak = it; p.save() })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Çevrimdışı ses (Supertonic)", 15, TX, mod = Modifier.weight(1f))
                Switch(p.offline, { p.offline = it; Offline.enabled = it; p.save() })
            }
            if (Status.offline.isNotEmpty()) T(Status.offline, 12, MU)
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Gemini sesleri (daha doğal)", 15, TX, mod = Modifier.weight(1f))
                Switch(p.gvoice, { p.gvoice = it; p.save() })
            }
            if (Status.tts.isNotEmpty()) T(Status.tts, 12, MU)
            if (Status.engine.isNotEmpty()) T(Status.engine, 12, MU)
            Btn("Kaydet", acc) {
                p.keyA = Gemini.clean(kA); p.keyB = Gemini.clean(kB)
                p.modelA = mA.trim().ifEmpty { "oto-flash" }; p.modelB = mB.trim().ifEmpty { "oto-flash" }
                p.nameA = nA.trim().ifEmpty { "NOVA" }.take(12); p.nameB = nB.trim().ifEmpty { "ASENA" }.take(12)
                p.colA = cA; p.colB = cB; p.voiceA = vA; p.voiceB = vB
                p.save(); saved = "Kaydedildi."
            }
            if (saved.isNotEmpty()) T(saved, 13, MU)
            T("Anahtarlar yalnızca bu telefonun Anahtar Deposu'nda saklanır.", 12, MU)
            Btn(if (confirm) "Emin misin? Tekrar dokun" else "Anahtarları ve verileri sil", WARN, true) {
                if (confirm) { p.wipe(); History.wipeAll(); Mem.wipe(); wiped() } else confirm = true
            }
        }
    }
}

@Composable fun HistoryCard(acc: Color) {
    val live = History.live(); val trash = History.trash()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CARD)
        .border(1.dp, LINE, RoundedCornerShape(20.dp)).padding(16.dp), Arrangement.spacedBy(8.dp)) {
        T("SOHBET GEÇMİŞİ", 12, acc, 3f, true)
        T("Son 30 gün: ${live.size} mesaj telefonda kayıtlı.", 14)
        live.takeLast(5).forEach { T("${it.who}: ${it.text.take(70)}", 13, MU) }
        if (live.isNotEmpty()) Btn("Hepsini sil", WARN, true) { History.deleteAll() }
        if (trash.isNotEmpty()) {
            T("${trash.size} silinmiş mesaj var. 1 gün içinde geri alabilirsin, sonra kalıcı silinir.", 12, MU)
            Btn("Silinenleri geri al", acc, true) { History.restoreAll() }
        }
    }
}

@Composable fun MemoryCard(acc: Color) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CARD)
        .border(1.dp, LINE, RoundedCornerShape(20.dp)).padding(16.dp), Arrangement.spacedBy(6.dp)) {
        T("KİŞİSEL BİLGİLER", 12, acc, 3f, true)
        if (Mem.facts.isEmpty()) T("Henüz bir şey öğrenmedim. Kendinden bahsettikçe burada birikir.", 13, MU)
        Mem.facts.toList().forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(f, 14, TX, mod = Modifier.weight(1f))
                Box(Modifier.clickable { Mem.remove(f) }.padding(8.dp)) { Ic("close", MU, 18.dp) }
            }
        }
    }
}
