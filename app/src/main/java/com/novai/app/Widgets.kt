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
        T(label, 20, if (filled) Color(0xFF04130B) else TX)
    }
}

@Composable fun Top(title: String, acc: Color, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        T("‹", 30, acc, mod = Modifier.clickable(onClick = back).padding(end = 14.dp))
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
