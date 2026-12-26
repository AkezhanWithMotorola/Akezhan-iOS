package com.lormusic.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lormusic.app.beta190Text
import com.lormusic.app.data.Badge
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun Badge.title() = when (this) {
    Badge.AUTHOR -> beta190Text("Автор проекта", "Author", "Автор проєкту", "Autor des Projekts", "Autor projektu")
    Badge.COAUTHOR -> beta190Text("Соавтор", "Co-author", "Співавтор", "Co-Autor", "Współautor")
    Badge.CHECK -> beta190Text("Верифицирован", "Verified", "Верифіковано", "Verifiziert", "Zweryfikowany")
    Badge.SUPPORTER -> beta190Text("Поддержка", "Supporter", "Підтримка", "Unterstützer", "Wsparcie")
    Badge.BETA -> beta190Text("Бета-тестер", "Beta tester", "Бета-тестер", "Betatester", "Beta tester")
}

internal val Badge.color get() = when (this) { Badge.AUTHOR, Badge.COAUTHOR, Badge.CHECK -> Color(0xFF0A84FF); Badge.SUPPORTER -> Color(0xFFFF375F); Badge.BETA -> Color(0xFF30D158) }

/** The mark beside a name: a blue crown for the author, a blue check for co-authors and everybody who is verified. It springs up when it is [new]. */
@Composable
internal fun BadgeMark(badge: Badge, size: Dp = 18.dp, modifier: Modifier = Modifier, new: Boolean = false) {
    val grown = remember(badge) { Animatable(if (new) 0f else 1f) }; val drawn = remember(badge) { Animatable(if (new) 0f else 1f) }
    if (new) LaunchedEffect(badge) { grown.animateTo(1f, spring(.48f, 240f)) }
    if (new) LaunchedEffect(badge) { kotlinx.coroutines.delay(180); drawn.animateTo(1f, spring(.9f, 160f)) }
    val what = badge.title()
    Canvas(modifier.size(size).graphicsLayer { scaleX = grown.value; scaleY = grown.value; rotationZ = (1 - grown.value) * -40f }.semantics { contentDescription = what }) { badge(badge, drawn.value.coerceIn(0f, 1f)) }
}

/** The mark with its name, for the page of the user. */
@Composable
internal fun BadgeChip(badge: Badge, modifier: Modifier = Modifier) = Row(modifier.background(badge.color.copy(alpha = .16f), CircleShape).padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    BadgeMark(badge, 18.dp)
    Text(badge.title(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
}

/** @param drawn how much of the check is there, from 0 to 1. */
private fun DrawScope.badge(badge: Badge, drawn: Float) = scale(size.width / 24f, size.height / 24f, Offset.Zero) {
    val c = badge.color; val fill = Brush.linearGradient(listOf(lerp(c, Color.White, .22f), c, lerp(c, Color.Black, .12f)), Offset(6f, 1f), Offset(18f, 23f))
    when (badge) {
        Badge.AUTHOR -> {
            drawPath(CROWN, fill); drawPath(BAND, fill)
            for (x in floatArrayOf(2.6f, 12f, 21.4f)) drawCircle(fill, if (x == 12f) 1.9f else 1.6f, Offset(x, if (x == 12f) 3.6f else 7f))
            drawCircle(Color.White, 1.25f, Offset(12f, 14.6f), alpha = .92f * drawn)
        }
        Badge.COAUTHOR, Badge.CHECK -> {
            drawPath(ROSE, fill)
            val check = Path(); PathMeasure().apply { setPath(CHECK, false); getSegment(0f, length * drawn, check, true) }
            if (drawn > 0f) drawPath(check, Color.White, style = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Badge.SUPPORTER -> drawPath(HEART, fill)
        Badge.BETA -> { drawPath(FLASK, fill); drawPath(JUICE, Color.White, alpha = .88f) }
    }
}

/** Twelve soft waves around a circle. */
private val ROSE = Path().apply {
    for (i in 0..180) { val a = i / 180.0 * 2 * PI; val r = 10.35 + .85 * cos(12 * a); val x = (12 + r * sin(a)).toFloat(); val y = (12 - r * cos(a)).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }
    close()
}
private val CHECK = Path().apply { moveTo(7.7f, 12.3f); lineTo(10.7f, 15.3f); lineTo(16.4f, 9f) }
private val CROWN = Path().apply {
    moveTo(2.7f, 8f); cubicTo(4.6f, 10.6f, 6.6f, 11f, 8f, 9.6f); lineTo(12f, 4.4f); lineTo(16f, 9.6f); cubicTo(17.4f, 11f, 19.4f, 10.6f, 21.3f, 8f)
    lineTo(19.6f, 16.6f); quadraticTo(19.4f, 17.6f, 18.4f, 17.6f); lineTo(5.6f, 17.6f); quadraticTo(4.6f, 17.6f, 4.4f, 16.6f); close()
}
private val BAND = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(4.6f, 18.9f, 19.4f, 21.5f, androidx.compose.ui.geometry.CornerRadius(1.3f))) }
private val HEART = Path().apply { moveTo(12f, 21f); cubicTo(5f, 16.4f, 2.5f, 12.8f, 2.5f, 8.9f); cubicTo(2.5f, 5.9f, 4.8f, 3.7f, 7.5f, 3.7f); cubicTo(9.3f, 3.7f, 10.9f, 4.6f, 12f, 6.2f); cubicTo(13.1f, 4.6f, 14.7f, 3.7f, 16.5f, 3.7f); cubicTo(19.2f, 3.7f, 21.5f, 5.9f, 21.5f, 8.9f); cubicTo(21.5f, 12.8f, 19f, 16.4f, 12f, 21f); close() }
private val FLASK = Path().apply {
    moveTo(8.6f, 2.4f); lineTo(15.4f, 2.4f); lineTo(15.4f, 4.6f); lineTo(14.4f, 4.6f); lineTo(14.4f, 9f); lineTo(19.8f, 18f); cubicTo(20.8f, 19.8f, 19.7f, 21.8f, 17.6f, 21.8f); lineTo(6.4f, 21.8f); cubicTo(4.3f, 21.8f, 3.2f, 19.8f, 4.2f, 18f); lineTo(9.6f, 9f); lineTo(9.6f, 4.6f); lineTo(8.6f, 4.6f); close()
}
private val JUICE = Path().apply { moveTo(8.9f, 14f); lineTo(15.1f, 14f); lineTo(17.5f, 18.1f); quadraticTo(18.1f, 19.6f, 16.7f, 19.6f); lineTo(7.3f, 19.6f); quadraticTo(5.9f, 19.6f, 6.5f, 18.1f); close() }
