package com.lormusic.app.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

internal fun Modifier.topBackdropBlur(state: HazeState, background: Color): Modifier = edgeBackdropBlur(state, background, false)

internal fun Modifier.bottomBackdropBlur(state: HazeState, background: Color): Modifier =
    edgeBackdropBlur(state, background, true)

private fun Modifier.edgeBackdropBlur(state: HazeState, background: Color, bottom: Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                if (bottom) Brush.verticalGradient(listOf(Color.Transparent, Color.Black))
                else Brush.verticalGradient(0f to Color.Black, .68f to Color.Black, 1f to Color.Transparent),
                blendMode = BlendMode.DstIn,
            )
        }
        .hazeEffect(state) {
            blurEnabled = true
            backgroundColor = background
            blurRadius = 52.dp
            if (com.lormusic.app.Strength.weak) inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(.4f)
            tints = listOf(HazeTint(background.copy(alpha = .24f)))
        }
