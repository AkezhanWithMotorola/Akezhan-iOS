package com.lormusic.app.ui.components

import com.lormusic.app.Haptic
import com.lormusic.app.haptic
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
import androidx.compose.foundation.shape.CircleShape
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
                view.haptic(Haptic.FIRM)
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
    Box(modifier.size(size).then(if (containerColor != null) Modifier.background(containerColor, CircleShape) else Modifier), Alignment.Center) {
        // The places were measured for a blob which filled them; spokes look right a little smaller.
        IosSpinner(size = if (containerColor != null) size * .6f else size * .82f, color = color)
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
        val (back, front) = when (option) {
            AppIconOption.HOOK -> R.drawable.icon_hook_back to R.drawable.icon_hook_front
            AppIconOption.NIGHT -> R.drawable.icon_night_back to R.drawable.icon_night_front
            AppIconOption.FLAT -> R.drawable.icon_flat_back to R.drawable.icon_flat_front
            AppIconOption.VINYL -> R.drawable.icon_vinyl_back to R.drawable.icon_vinyl_front
            AppIconOption.SNOW -> R.drawable.icon_snow_back to R.drawable.icon_snow_front
            AppIconOption.SUNSET -> R.drawable.icon_sunset_back to R.drawable.icon_sunset_front
            AppIconOption.MINT -> R.drawable.icon_mint_back to R.drawable.icon_mint_front
            AppIconOption.GLASS -> R.drawable.icon_glass_back to R.drawable.icon_glass_front
        }
        // The home screen shows the inner 72 of the 108 units.
        for (layer in listOf(back, front)) Image(painterResource(layer), option.label.takeIf { layer == front }, Modifier.requiredSize(size * 1.5f))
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
