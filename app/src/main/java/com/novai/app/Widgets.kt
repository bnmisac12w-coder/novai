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
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import kotlin.math.*

/* ---------- küçük bileşenler ---------- */
@Composable fun T(s: String, size: Int = 15, c: Color = TX, sp: Float = 0f, bold: Boolean = false,
                  mod: Modifier = Modifier, center: Boolean = false) =
    Text(s, mod, color = c, fontSize = size.sp, letterSpacing = sp.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = if (center) TextAlign.Center else null)

@Composable fun Field(v: String, on: (String) -> Unit, hint: String, acc: Color, mod: Modifier = Modifier,
                      pw: Boolean = false, send: (() -> Unit)? = null) {
    BasicTextField(v, on, mod, singleLine = true, textStyle = TextStyle(color = TX, fontSize = 16.sp),
        cursorBrush = SolidColor(acc),
        visualTransformation = if (pw) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(imeAction = if (send != null) ImeAction.Send else ImeAction.Done),
        keyboardActions = KeyboardActions(onSend = { send?.invoke() }),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().background(Color(0xFF0A130F), RoundedCornerShape(26.dp))
                .border(1.dp, LINE, RoundedCornerShape(26.dp)).padding(horizontal = 18.dp, vertical = 14.dp)) {
                if (v.isEmpty()) T(hint, 15, MU)
                inner()
            }
        })
}

@Composable fun Btn(label: String, acc: Color, ghost: Boolean = false, on: () -> Unit) {
    val sh = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().clip(sh).background(if (ghost) Color.Transparent else acc)
        .border(1.dp, if (ghost) LINE else acc, sh).clickable(onClick = on).padding(15.dp), Alignment.Center) {
        T(label, 15, if (ghost) acc else Color(0xFF04130B), bold = true)
    }
}

@Composable fun RoundBtn(label: String, acc: Color, filled: Boolean = false, on: () -> Unit) {
    Box(Modifier.size(52.dp).clip(CircleShape).background(if (filled) acc else Color.Transparent)
        .border(1.dp, if (filled) acc else LINE, CircleShape).clickable(onClick = on), Alignment.Center) {
        Ic(label, if (filled) Color(0xFF04130B) else TX, 24.dp)
    }
}

@Composable fun Top(title: String, acc: Color, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clickable(onClick = back).padding(end = 14.dp)) { Ic("back", acc, 28.dp) }
        T(title, 20, TX, 4f, true)
    }
}

/* ---------- halka (orb) ---------- */
@Composable fun Orb(color: Color, state: Int, mod: Modifier) {
    val t = rememberInfiniteTransition(label = "orb")
    val ph by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "ph")
    val rot by t.animateFloat(0f, 360f,
        infiniteRepeatable(tween(if (state == 1) 2500 else 7000, easing = LinearEasing)), label = "rot")
    val pulse by t.animateFloat(0.9f, 1.15f,
        infiniteRepeatable(tween(if (state == 2) 600 else 2400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pl")
    Canvas(mod) {
        val c = center
        val r = size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .6f), Color.Transparent), c, r * .4f * pulse), r * .4f * pulse, c)
        drawCircle(Color.White, r * .05f * pulse, c)
        for (i in 0..2) {
            val base = r * (.38f + i * .13f)
            val path = Path()
            for (k in 0..120) {
                val a = k / 120f * 2f * PI.toFloat()
                val rr = base * (1f + .06f * sin(3 * a + ph * (i + 1) + i) + .04f * sin(5 * a - ph * 2))
                val x = c.x + rr * cos(a); val y = c.y + rr * sin(a)
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, color.copy(alpha = .85f - i * .22f), style = Stroke(2.5f))
        }
        for (k in 0 until 90) {
            val a = k * (2f * PI.toFloat() / 90f)
            val long = k % 6 == 0
            val r1 = r * .86f; val r2 = r1 + r * (if (long) .05f else .025f)
            drawLine(color.copy(alpha = .5f), Offset(c.x + r1 * cos(a), c.y + r1 * sin(a)),
                Offset(c.x + r2 * cos(a), c.y + r2 * sin(a)), strokeWidth = if (long) 4f else 2f)
        }
        drawArc(color, rot, 70f, false, Offset(c.x - r * .95f, c.y - r * .95f), Size(r * 1.9f, r * 1.9f),
            style = Stroke(7f, cap = StrokeCap.Round))
    }
}



/** Çizilmiş vektör ikonlar (emoji yok). */
@Composable fun Ic(n: String, c: Color, sz: Dp = 24.dp) {
    Canvas(Modifier.size(sz)) {
        val k = size.minDimension / 24f
        val st = Stroke(2f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val fl = androidx.compose.ui.graphics.drawscope.Fill
        fun o(x: Float, y: Float) = Offset(x * k, y * k)
        fun line(a: Float, b: Float, x: Float, y: Float) = drawLine(c, o(a, b), o(x, y), 2f * k, StrokeCap.Round)
        fun pl(vararg p: Float, close: Boolean = false, fill: Boolean = false) {
            val path = Path(); path.moveTo(p[0] * k, p[1] * k)
            var i = 2
            while (i < p.size) { path.lineTo(p[i] * k, p[i + 1] * k); i += 2 }
            if (close) path.close()
            drawPath(path, c, style = if (fill) fl else st)
        }
        fun rr(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Boolean = false) =
            drawRoundRect(c, o(x, y), Size(w * k, h * k), CornerRadius(r * k), style = if (fill) fl else st)
        fun ci(x: Float, y: Float, r: Float, fill: Boolean = false) =
            drawCircle(c, r * k, o(x, y), style = if (fill) fl else st)
        when (n) {
            "mic" -> { rr(9f, 3f, 6f, 11f, 3f); drawArc(c, 0f, 180f, false, o(6f, 7f), Size(12f * k, 10f * k), style = st); line(12f, 17f, 12f, 21f); line(9f, 21f, 15f, 21f) }
            "stop" -> rr(7f, 7f, 10f, 10f, 2f, true)
            "camera" -> { rr(3f, 7f, 18f, 12f, 3f); ci(12f, 13f, 3.5f); pl(9f, 7f, 10.5f, 4.5f, 13.5f, 4.5f, 15f, 7f) }
            "image" -> { rr(3f, 4f, 18f, 16f, 3f); ci(9f, 10f, 1.6f, true); pl(4f, 18f, 10f, 12.5f, 14f, 16.5f, 17f, 13.5f, 20f, 17f) }
            "send" -> pl(3f, 4f, 21f, 12f, 3f, 20f, 7f, 12f, close = true, fill = true)
            "gear" -> {
                ci(12f, 12f, 6f); ci(12f, 12f, 2.4f)
                for (i in 0 until 8) {
                    val a = i * PI.toFloat() / 4f
                    line(12f + 6f * cos(a), 12f + 6f * sin(a), 12f + 9f * cos(a), 12f + 9f * sin(a))
                }
            }
            "chat" -> { rr(3f, 4f, 18f, 12f, 3f); pl(8f, 16f, 8f, 20.5f, 12.5f, 16f) }
            "grid" -> { rr(4f, 4f, 6f, 6f, 1.5f); rr(14f, 4f, 6f, 6f, 1.5f); rr(4f, 14f, 6f, 6f, 1.5f); rr(14f, 14f, 6f, 6f, 1.5f) }
            "back" -> pl(15f, 5f, 8f, 12f, 15f, 19f)
            "down" -> pl(6f, 9f, 12f, 15f, 18f, 9f)
            "trash" -> { line(4f, 7f, 20f, 7f); pl(9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f); pl(6f, 7f, 7f, 20f, 17f, 20f, 18f, 7f) }
            "spark" -> pl(12f, 3f, 14f, 10f, 21f, 12f, 14f, 14f, 12f, 21f, 10f, 14f, 3f, 12f, 10f, 10f, close = true)
            "note" -> { ci(8f, 18f, 3f, true); line(11f, 18f, 11f, 5f); pl(11f, 5f, 18f, 7f) }
            "laptop" -> { rr(5f, 5f, 14f, 10f, 2f); line(2f, 19f, 22f, 19f) }
            "book" -> { rr(5f, 4f, 14f, 16f, 2f); line(9f, 4f, 9f, 20f) }
            "person" -> { ci(12f, 8f, 3.5f); drawArc(c, 180f, 180f, false, o(5f, 14f), Size(14f * k, 12f * k), style = st) }
            "close" -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
            else -> {}
        }
    }
}
