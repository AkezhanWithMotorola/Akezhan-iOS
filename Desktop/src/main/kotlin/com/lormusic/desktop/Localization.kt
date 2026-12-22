package com.lormusic.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.google.gson.reflect.TypeToken
import kotlin.math.cos
import kotlin.math.sin

val LocalLanguage = staticCompositionLocalOf { "ru" }
private val dictionaries = mutableMapOf<String, Map<String, String>>()

@Composable
fun t(text: String): String = translate(LocalLanguage.current, text)

internal fun translate(lang: String, text: String): String {
    if (lang == "ru") return text
    val map =
        dictionaries.getOrPut(lang) {
            runCatching {
                    val raw =
                        object {}
                            .javaClass
                            .getResourceAsStream("/i18n-$lang.json")!!
                            .bufferedReader()
                            .readText()
                    gson.fromJson<Map<String, String>>(
                        raw,
                        object : TypeToken<Map<String, String>>() {}.type,
                    )
                }
                .getOrDefault(emptyMap())
        }
    return map[text] ?: text
}

@Composable
fun Flag(code: String) {
    Canvas(Modifier.size(30.dp, 21.dp).clip(RoundedCornerShape(4.dp))) {
        val w = size.width
        val h = size.height
        when (code) {
            "ru" -> {
                drawRect(Color.White)
                drawRect(Color(0xFF2454BB), Offset(0f, h / 3), Size(w, h / 3))
                drawRect(Color(0xFFD04449), Offset(0f, h * 2 / 3), Size(w, h / 3))
            }
            "en" -> {
                drawRect(Color.White)
                drawRect(Color(0xFFCE3046), Offset(w * .41f, 0f), Size(w * .18f, h))
                drawRect(Color(0xFFCE3046), Offset(0f, h * .39f), Size(w, h * .22f))
            }
            "uk" -> {
                drawRect(Color(0xFF2878CC))
                drawRect(Color(0xFFFFD34B), Offset(0f, h / 2), Size(w, h / 2))
            }
            "pl" -> {
                drawRect(Color.White)
                drawRect(Color(0xFFDC3C58), Offset(0f, h / 2), Size(w, h / 2))
            }
            "de" -> {
                drawRect(Color(0xFF222222))
                drawRect(Color(0xFFC93E42), Offset(0f, h / 3), Size(w, h / 3))
                drawRect(Color(0xFFF4CD48), Offset(0f, h * 2 / 3), Size(w, h / 3))
            }
            "kk" -> {
                val gold = Color(0xFFFFC928)
                drawRect(Color(0xFF00AFCA))
                val ox = w * 0.10f
                val step = h / 7f
                for (i in 0 until 7) {
                    val cy = step * (i + 0.5f)
                    val d = Path().apply {
                        moveTo(ox, cy - step * 0.36f)
                        lineTo(ox + w * 0.036f, cy)
                        lineTo(ox, cy + step * 0.36f)
                        lineTo(ox - w * 0.036f, cy)
                        close()
                    }
                    drawPath(d, gold)
                }
                val sx = w * 0.54f
                val sy = h * 0.43f
                val sr = h * 0.145f
                val outerR = h * 0.255f
                val rayStroke = (h * 0.032f).coerceAtLeast(1f)
                for (i in 0 until 16) {
                    val angle = i * (2.0 * Math.PI / 16.0)
                    val c = cos(angle).toFloat()
                    val s = sin(angle).toFloat()
                    drawLine(
                        gold,
                        Offset(sx + c * (sr * 1.05f), sy + s * (sr * 1.05f)),
                        Offset(sx + c * outerR, sy + s * outerR),
                        strokeWidth = rayStroke,
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(gold, sr, Offset(sx, sy))
                val wing = Path().apply {
                    moveTo(sx - w * 0.20f, sy + h * 0.24f)
                    quadraticBezierTo(sx - w * 0.07f, sy + h * 0.33f, sx, sy + h * 0.28f)
                    quadraticBezierTo(sx + w * 0.07f, sy + h * 0.33f, sx + w * 0.20f, sy + h * 0.24f)
                }
                drawPath(wing, gold, style = Stroke(width = (h * 0.075f).coerceAtLeast(1.4f), cap = StrokeCap.Round))
            }
        }
    }
}
