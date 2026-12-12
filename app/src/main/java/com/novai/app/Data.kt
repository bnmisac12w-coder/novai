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

val BG = Color(0xFF060B09); val CARD = Color(0xFF0F1A16); val LINE = Color(0xFF1F3A2F)
val TX = Color(0xFFE8F3EE); val MU = Color(0xFF7F9A8F); val WARN = Color(0xFFFFAB3D)
val PALETTE = listOf("Mavi" to Color(0xFF5CC8FF), "Turuncu" to Color(0xFFFFB347),
    "Kırmızı" to Color(0xFFFF4D4D), "Yeşil" to Color(0xFF7DFFB3))
fun Prefs.nameOf(s: String) = if (s == "A") nameA else nameB
fun Prefs.colorOf(s: String) = PALETTE[(if (s == "A") colA else colB).coerceIn(0, 3)].second
fun Prefs.keyOf(s: String) = if (s == "A") keyA else keyB
fun Prefs.modelOf(s: String) = if (s == "A") modelA else modelB
fun Prefs.voiceOf(s: String) = if (s == "A") voiceA else voiceB
fun Prefs.traitOf(s: String) = if (s == "A") "Neşeli, esprili ve meraklısın." else "Sakin, düşünceli ve hafif alaycısın."
val VOICES = listOf("Kore", "Aoede", "Puck", "Charon")
val VOICE_LABELS = listOf("Kadın 1", "Kadın 2", "Erkek 1", "Erkek 2")

class Mdl(val name: String, val ic: String, val on: Boolean, val strengths: String, val desc: String, val gem: String)
val CATALOG = listOf(
    Mdl("Nova Sohbet", "chat", true, "Günlük konuşma, hızlı soru-cevap, mesaj yazma, çeviri.", "Hızlı ve ucuz. Ana ekran bununla açılır.", "oto-flash"),
    Mdl("Nova Derin", "spark", true, "Zor sorular, ödev, uzun metin analizi, kod yazma, planlama.", "Daha yavaş ama daha akıllı.", "oto-pro"),
    Mdl("Nova Ses", "mic", true, "Eller serbest konuşma, araba kullanırken kısa sesli cevaplar.", "Telefonun konuşma tanıma ve seslendirmesiyle çalışır.", "oto-flash"),
    Mdl("Nova Göz", "camera", true, "Fotoğraftan yazı okuma, nesne tanıma, soru çözme.", "Kamera veya galeriden resim gönder.", "oto-flash"),
    Mdl("Nova Nota", "note", false, "Ruh haline göre şarkı önerisi, çal/durdur komutları.", "Müzik uygulamasını kontrol eder.", "oto-flash"),
    Mdl("Nova Eller", "gear", false, "Uygulama açma, ayar değiştirme, arka planda iş yapma.", "Erişilebilirlik Servisi gerektirir.", "oto-pro"),
    Mdl("Nova Köprü", "laptop", false, "Bilgisayarda uygulama açma, dosya bulma, takvim.", "QR ile telefon-bilgisayar eşleşmesi.", "oto-flash"),
    Mdl("Nova Anı", "book", false, "Seni tanıması: adın, tercihlerin, tekrarlayan işlerin.", "Veriler yalnızca cihazda kalır.", "oto-flash"))

fun cleanReply(t: String) = t.substringBefore("[[").trimEnd()

fun sys(chip: String, trait: String = ""): String {
    val mem = if (Mem.facts.isEmpty()) "" else " Kullanıcı hakkında bildiklerin: ${Mem.facts.joinToString("; ")}."
    return "Sen $chip, kullanıcının telefonundaki Türkçe asistansın. Kendini $chip olarak tanıt. $trait " +
        "Kısa, net ve samimi cevap ver. Emoji kullanma. Telefonu veya uygulamaları kontrol edemediğini gerekirse dürüstçe söyle." + mem +
        " Kullanıcı kendisiyle ilgili kalıcı bir kişisel bilgi söylerse (adı, yaşı, şehri, işi, ailesi, sevdikleri, alışkanlıkları gibi) " +
        "cevabının en sonuna, ayrı satırda [[HAFIZA: kısa bilgi]] ekle. Başka hiçbir zaman ekleme ve bu etiketten bahsetme."
}

class Msg(val who: String, val text: String, val me: Boolean, val col: Color = Color.Unspecified)
class Sess {
    val lines = mutableStateListOf<Pair<Boolean, String>>()
    val hist = mutableListOf<Turn>()
    val msgs = mutableStateListOf<Msg>()
    val group = mutableStateListOf<Msg>()
    var auto by mutableStateOf(false)
    val chat = mapOf("A" to mutableListOf<Turn>(), "B" to mutableListOf<Turn>())
}
enum class Scr { Key, Home, Chat, Models, Set }

