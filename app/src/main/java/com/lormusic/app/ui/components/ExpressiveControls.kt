package com.lormusic.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lormusic.app.R
import com.lormusic.app.model.AppIconOption
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

@Composable
fun WavyPlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary
) {
    val view = LocalView.current

    val waveMorph by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "waveMorph"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "wavyButtonRotation")
    val continuousAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 10000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shapeAngle"
    )

    val iconMorph by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "iconMorph"
    )

    val pressScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.02f else 1.0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pressScale"
    )

    Box(
        modifier = modifier
            .size(size)
            .scale(pressScale)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val minDim = this.size.minDimension

            val baseRadius = minDim * 0.445f
            val gentleWaveAmp = minDim * 0.0195f * waveMorph

            rotate(degrees = continuousAngle * waveMorph, pivot = Offset(cx, cy)) {
                val wavyPath = buildSmoothCookiePath(
                    cx = cx,
                    cy = cy,
                    baseRadius = baseRadius,
                    amplitude = gentleWaveAmp,
                    lobes = 12
                )
                drawPath(path = wavyPath, color = containerColor)
            }

            if (iconMorph < 0.5f) {
                val alpha = 1f - (iconMorph * 2f)
                val triSize = minDim * 0.27f
                val playPath = Path().apply {
                    moveTo(cx - triSize * 0.35f, cy - triSize * 0.52f)
                    lineTo(cx + triSize * 0.62f, cy)
                    lineTo(cx - triSize * 0.35f, cy + triSize * 0.52f)
                    close()
                }
                drawPath(path = playPath, color = contentColor.copy(alpha = alpha))
            } else {
                val alpha = (iconMorph - 0.5f) * 2f
                val barWidth = minDim * 0.082f
                val barHeight = minDim * 0.28f
                val gap = minDim * 0.062f
                val corner = CornerRadius(minDim * 0.014f, minDim * 0.014f)

                drawRoundRect(
                    color = contentColor.copy(alpha = alpha),
                    topLeft = Offset(cx - gap / 2f - barWidth, cy - barHeight / 2f),
                    size = Size(barWidth, barHeight),
                    cornerRadius = corner
                )

                drawRoundRect(
                    color = contentColor.copy(alpha = alpha),
                    topLeft = Offset(cx + gap / 2f, cy - barHeight / 2f),
                    size = Size(barWidth, barHeight),
                    cornerRadius = corner
                )
            }
        }
    }
}

@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color? = null
) {
    val shapeCount = 7
    val infiniteTransition = rememberInfiniteTransition(label = "expressiveLoader")

    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = shapeCount.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = shapeCount * 680, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "morphPhase"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val minDim = this.size.minDimension

            if (containerColor != null) {
                drawCircle(
                    color = containerColor,
                    radius = minDim * 0.48f,
                    center = Offset(cx, cy)
                )
            }

            val stepIndex = floor(phase).toInt()
            val rawFraction = (phase - stepIndex).coerceIn(0f, 1f)

            val morphFraction = FastOutSlowInEasing.transform(rawFraction)

            val currentShapeIdx = stepIndex % shapeCount
            val nextShapeIdx = (stepIndex + 1) % shapeCount

            val rotationDegrees = (stepIndex * 135f) + (morphFraction * 135f)
            val pulseScale = 1f + 0.06f * sin(rawFraction * PI.toFloat())
            val baseR = minDim * (if (containerColor != null) 0.30f else 0.38f) * pulseScale

            rotate(degrees = rotationDegrees, pivot = Offset(cx, cy)) {
                val path = Path()
                val steps = 160
                for (i in 0..steps) {
                    val theta = (i.toFloat() / steps.toFloat()) * (2f * PI.toFloat())
                    val r1 = evalExpressiveShapeRadius(currentShapeIdx, theta)
                    val r2 = evalExpressiveShapeRadius(nextShapeIdx, theta)
                    val r = baseR * (r1 + (r2 - r1) * morphFraction)
                    val x = cx + r * cos(theta)
                    val y = cy + r * sin(theta)
                    if (i == 0) {
                        path.moveTo(x, y)
                    } else {
                        path.lineTo(x, y)
                    }
                }
                path.close()
                drawPath(path = path, color = color)
            }
        }
    }
}

private fun evalExpressiveShapeRadius(shapeIndex: Int, theta: Float): Float {
    return when (shapeIndex % 7) {
        0 -> 1.0f + 0.14f * cos(8f * theta) - 0.02f * cos(16f * theta)
        1 -> 1.0f + 0.18f * cos(4f * theta) - 0.03f * cos(8f * theta)
        2 -> 1.0f + 0.11f * cos(5f * theta) - 0.02f * cos(10f * theta)
        3 -> 1.0f + 0.10f * cos(7f * theta) - 0.015f * cos(14f * theta)
        4 -> 1.0f + 0.22f * cos(2f * (theta - 0.6f))
        5 -> 1.0f + 0.085f * cos(9f * theta) - 0.012f * cos(18f * theta)
        else -> 1.0f + 0.22f * cos(4f * (theta + 0.785f)) - 0.04f * cos(8f * (theta + 0.785f))
    }
}

@Composable
fun AppIconVectorPreview(
    option: AppIconOption,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp,
    cornerRadius: Dp = 18.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        when (option) {
            AppIconOption.WINTER, AppIconOption.VICE_CITY, AppIconOption.MINT, AppIconOption.IOS_STYLE -> {
                val resource = when (option) {
                    AppIconOption.WINTER -> R.drawable.icon_preview_winter
                    AppIconOption.VICE_CITY -> R.drawable.icon_preview_vice_city
                    AppIconOption.IOS_STYLE -> R.drawable.icon_preview_ios_style
                    else -> R.drawable.icon_preview_mint
                }
                Image(painterResource(resource), option.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            AppIconOption.PULSE -> {
                Image(painter=painterResource(R.drawable.icon_preview_pulse),contentDescription=option.label,contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())
            }
            AppIconOption.REGULAR -> {
                Image(
                    painter = painterResource(id = R.drawable.icon_preview_regular),
                    contentDescription = option.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            AppIconOption.MINIMAL -> {
                Image(
                    painter = painterResource(id = R.drawable.icon_preview_minimal),
                    contentDescription = option.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            AppIconOption.OLD -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = this.size.width
                    val h = this.size.height
                    val cx = w / 2f
                    val cy = h / 2f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF0E0B16),
                                Color(0xFF2D1B69),
                                Color(0xFF6750FF)
                            )
                        )
                    )
                    val teal = Color(0xFF00D5B8)
                    val pink = Color(0xFFFF4D8D)
                    drawCircle(
                        color = teal,
                        radius = w * 0.085f,
                        center = Offset(cx - w * 0.06f, cy + h * 0.10f)
                    )
                    drawLine(
                        color = teal,
                        start = Offset(cx + w * 0.01f, cy + h * 0.10f),
                        end = Offset(cx + w * 0.01f, cy - h * 0.16f),
                        strokeWidth = w * 0.05f,
                        cap = StrokeCap.Round
                    )
                    drawRoundRect(
                        color = teal,
                        topLeft = Offset(cx + w * 0.01f, cy - h * 0.18f),
                        size = Size(w * 0.15f, h * 0.07f),
                        cornerRadius = CornerRadius(w * 0.02f)
                    )
                    drawCircle(
                        color = pink,
                        radius = w * 0.055f,
                        center = Offset(cx + w * 0.12f, cy + h * 0.05f)
                    )
                }
            }
        }
    }
}

private fun DrawScope.buildSmoothCookiePath(
    cx: Float,
    cy: Float,
    baseRadius: Float,
    amplitude: Float,
    lobes: Int,
    steps: Int = 240
): Path {
    val path = Path()
    for (i in 0..steps) {
        val theta = (i.toFloat() / steps.toFloat()) * (2f * PI.toFloat())
        val wave = 0.88f * cos(lobes * theta) - 0.12f * cos(2f * lobes * theta)
        val r = baseRadius + amplitude * wave
        val x = cx + r * cos(theta)
        val y = cy + r * sin(theta)
        if (i == 0) {
            path.moveTo(x, y)
        } else {
            path.lineTo(x, y)
        }
    }
    path.close()
    return path
}

class ExpressiveScallopShape(
    val lobes: Int = 12,
    val depth: Float = 0.12f
) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density
    ): androidx.compose.ui.graphics.Outline {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val rBase = minOf(cx, cy) * 0.96f
        val path = Path()
        val steps = lobes * 16
        for (i in 0..steps) {
            val theta = (i.toFloat() / steps.toFloat()) * (2f * PI.toFloat())
            val wave = 0.88f * cos(lobes * theta) - 0.12f * cos(2f * lobes * theta)
            val r = rBase * (1.0f - depth + depth * wave)
            val x = cx + r * cos(theta)
            val y = cy + r * sin(theta)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return androidx.compose.ui.graphics.Outline.Generic(path)
    }
}
