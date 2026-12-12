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

@Composable fun Chat(p: Prefs, ss: Sess, acc: Color, back: () -> Unit) {
    var mode by remember { mutableStateOf("A") }
    var input by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ls = rememberLazyListState()
    LaunchedEffect(ss.msgs.size) { if (ss.msgs.isNotEmpty()) ls.animateScrollToItem(ss.msgs.lastIndex) }

    fun send() {
        val t = input.trim(); if (t.isEmpty()) return
        input = ""; ss.msgs.add(Msg("Sen", t, true))
        val slots = if (mode == "AB") listOf("A", "B") else listOf(mode)
        slots.forEach { s ->
            val h = ss.chat.getValue(s)
            val key = if (s == "A") p.keyA else p.keyB
            val model = if (s == "A") p.modelA else p.modelB
            val label = p.nameOf(s); val mc = p.colorOf(s)
            ss.msgs.add(Msg(label, "…", false, mc)); val idx = ss.msgs.lastIndex
            scope.launch {
                try {
                    val a = Gemini.chat(key, model, sys(label), (h + Turn("user", t)).takeLast(16),
                        onDelta = { d -> ss.msgs[idx] = Msg(label, d, false, mc) })
                    h.add(Turn("user", t)); h.add(Turn("model", a)); ss.msgs[idx] = Msg(label, a, false, mc)
                } catch (e: Exception) { ss.msgs[idx] = Msg(label, "⚠ " + (e.message ?: "Hata"), false, mc) }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Top("SOHBET", acc, back)
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            listOf("A" to p.nameOf("A"), "B" to p.nameOf("B"), "AB" to "İkisi birlikte").forEach { (m, l) ->
                val sh = RoundedCornerShape(12.dp)
                val tc = if (m == "AB") acc else p.colorOf(m)
                Box(Modifier.weight(1f).clip(sh).border(1.dp, if (mode == m) tc else LINE, sh)
                    .clickable { mode = m }.padding(10.dp), Alignment.Center) { T(l, 13, if (mode == m) tc else tc.copy(alpha = .6f), bold = mode == m) }
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 14.dp), state = ls,
            contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(ss.msgs) { m ->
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
            RoundBtn("➤", acc, true) { send() }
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
                        T(m.ic + "  " + m.name, 17, TX, bold = true, mod = Modifier.weight(1f))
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

@Composable fun SlotEditor(title: String, name: String, onName: (String) -> Unit, c: Int, onC: (Int) -> Unit,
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
        T("GEMINI ANAHTARI", 12, MU, 2f); Field(k, onK, "API anahtarı", col, pw = true)
        T("MODEL (oto-flash ve oto-pro kendi seçer)", 12, MU, 2f); Field(m, onM, "oto-flash", col)
    }
}

@Composable fun Settings(p: Prefs, acc: Color, back: () -> Unit, wiped: () -> Unit) {
    var kA by remember { mutableStateOf(p.keyA) }; var mA by remember { mutableStateOf(p.modelA) }
    var kB by remember { mutableStateOf(p.keyB) }; var mB by remember { mutableStateOf(p.modelB) }
    var nA by remember { mutableStateOf(p.nameA) }; var nB by remember { mutableStateOf(p.nameB) }
    var cA by remember { mutableIntStateOf(p.colA) }; var cB by remember { mutableIntStateOf(p.colB) }
    var saved by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Top("AYARLAR", acc, back)
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 30.dp), Arrangement.spacedBy(14.dp)) {
            SlotEditor("1. YAPAY ZEKÂ", nA, { nA = it }, cA, { cA = it }, kA, { kA = it }, mA, { mA = it })
            SlotEditor("2. YAPAY ZEKÂ", nB, { nB = it }, cB, { cB = it }, kB, { kB = it }, mB, { mB = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Cevapları sesli oku", 15, TX, mod = Modifier.weight(1f))
                Switch(p.speak, { p.speak = it; p.save() })
            }
            Btn("Kaydet", acc) {
                p.keyA = Gemini.clean(kA); p.keyB = Gemini.clean(kB)
                p.modelA = mA.trim().ifEmpty { "oto-flash" }; p.modelB = mB.trim().ifEmpty { "oto-pro" }
                p.nameA = nA.trim().ifEmpty { "NOVA" }.take(12); p.nameB = nB.trim().ifEmpty { "ASENA" }.take(12)
                p.colA = cA; p.colB = cB
                p.save(); saved = "Kaydedildi."
            }
            if (saved.isNotEmpty()) T(saved, 13, MU)
            T("Anahtarlar yalnızca bu telefonun Anahtar Deposu'nda saklanır.", 12, MU)
            Btn(if (confirm) "Emin misin? Tekrar dokun" else "Anahtarları ve verileri sil", WARN, true) {
                if (confirm) { p.wipe(); wiped() } else confirm = true
            }
        }
    }
}
