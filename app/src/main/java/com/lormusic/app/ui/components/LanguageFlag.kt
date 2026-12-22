package com.lormusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lormusic.app.model.AppLanguage
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Original vector flags, drawn at the current display density. */
@Composable
fun LanguageFlag(language: AppLanguage, width: Dp = 36.dp, height: Dp = 24.dp) {
    if (language == AppLanguage.RANDOM) {
        Icon(Icons.Default.Casino, null, Modifier.size(width, height))
        return
    }
    if (language == AppLanguage.SYSTEM) {
        Icon(Icons.Default.Language, null, Modifier.size(width, height))
        return
    }
    Canvas(Modifier.size(width, height).clip(RoundedCornerShape(4.dp))) {
        fun stripe(color: Color, y: Float, h: Float) =
            drawRect(color, Offset(0f, size.height * y), Size(size.width, size.height * h))
        drawRect(Color.White)
        when (language) {
            AppLanguage.RU -> {
                stripe(Color(0xFF0039A6), 1f / 3f, 1f / 3f)
                stripe(Color(0xFFD52B1E), 2f / 3f, 1f / 3f)
            }
            AppLanguage.KK -> {
                val sky = Color(0xFF00AFCA)
                val gold = Color(0xFFFEC50C)
                drawRect(sky)

                // Left vertical national ornament pattern (diamonds + side ticks)
                val ox = size.width * 0.11f
                val step = size.height / 5.5f
                val halfW = size.width * 0.036f
                val halfH = step * 0.34f
                for (i in 0..4) {
                    val cy = step * (i + 0.75f)
                    val diamond = Path().apply {
                        moveTo(ox, cy - halfH)
                        lineTo(ox + halfW, cy)
                        lineTo(ox, cy + halfH)
                        lineTo(ox - halfW, cy)
                        close()
                    }
                    drawPath(diamond, color = gold)
                }
                drawLine(
                    color = gold,
                    start = Offset(ox - halfW * 1.45f, size.height * 0.08f),
                    end = Offset(ox - halfW * 1.45f, size.height * 0.92f),
                    strokeWidth = size.width * 0.016f,
                    cap = StrokeCap.Round
                )

                // Center sun with 16 rays
                val sunCenter = Offset(size.width * 0.56f, size.height * 0.43f)
                val sunR = size.height * 0.145f
                val rayInner = sunR * 1.18f
                val rayOuter = sunR * 1.78f
                for (k in 0 until 16) {
                    val angle = k * (2.0 * PI / 16.0)
                    val dx = cos(angle).toFloat()
                    val dy = sin(angle).toFloat()
                    drawLine(
                        color = gold,
                        start = Offset(sunCenter.x + dx * rayInner, sunCenter.y + dy * rayInner),
                        end = Offset(sunCenter.x + dx * rayOuter, sunCenter.y + dy * rayOuter),
                        strokeWidth = size.height * 0.032f,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(color = gold, radius = sunR, center = sunCenter)

                // Soaring steppe eagle silhouette under the sun
                val eagle = Path().apply {
                    val ex = sunCenter.x
                    val ey = size.height * 0.76f
                    moveTo(ex - size.width * 0.22f, ey - size.height * 0.10f)
                    quadraticTo(ex - size.width * 0.10f, ey + size.height * 0.04f, ex, ey - size.height * 0.01f)
                    quadraticTo(ex + size.width * 0.10f, ey + size.height * 0.04f, ex + size.width * 0.22f, ey - size.height * 0.10f)
                }
                drawPath(
                    eagle,
                    color = gold,
                    style = Stroke(width = size.height * 0.075f, cap = StrokeCap.Round)
                )
            }
            AppLanguage.EN -> {
                drawRect(Color(0xFF012169))
                val diagW = size.height * 0.16f
                drawLine(Color.White, Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = diagW)
                drawLine(Color.White, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = diagW)
                drawLine(Color(0xFFC8102E), Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = diagW * 0.52f)
                drawLine(Color(0xFFC8102E), Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = diagW * 0.52f)
                drawRect(Color.White, Offset(size.width * 0.38f, 0f), Size(size.width * 0.24f, size.height))
                stripe(Color.White, 0.34f, 0.32f)
                drawRect(Color(0xFFC8102E), Offset(size.width * 0.43f, 0f), Size(size.width * 0.14f, size.height))
                stripe(Color(0xFFC8102E), 0.41f, 0.18f)
            }
            AppLanguage.UK -> {
                stripe(Color(0xFF0057B7), 0f, 0.5f)
                stripe(Color(0xFFFFD700), 0.5f, 0.5f)
            }
            AppLanguage.DE -> {
                stripe(Color.Black, 0f, 1f / 3f)
                stripe(Color(0xFFDD0000), 1f / 3f, 1f / 3f)
                stripe(Color(0xFFFFCE00), 2f / 3f, 1f / 3f)
            }
            AppLanguage.PL -> stripe(Color(0xFFDC143C), 0.5f, 0.5f)
            AppLanguage.SYSTEM, AppLanguage.RANDOM -> Unit
        }
    }
}
