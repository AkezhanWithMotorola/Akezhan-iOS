package com.lormusic.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val SPOKES = 8

/** Opacity of the spoke [behind] places after the bright one: the tail fades to a tenth. */
internal fun spokeAlpha(behind: Int) = 1f - .9f * Math.floorMod(behind, SPOKES) / (SPOKES - 1)

/**
 * The spinner of iOS 14: eight rounded spokes, the bright one walks round in steps.
 * Proportions come from "IOS 14 Spinner (Community)" in Figma, 44 px: the spokes run from 7.1 to 20.6 px off the
 * centre and are 5.8 px thick.
 */
@Composable
fun IosSpinner(modifier: Modifier = Modifier, size: Dp = 24.dp, color: Color = LocalContentColor.current) {
    val step by rememberInfiniteTransition(label = "spinner").animateValue(
        0, SPOKES, Int.VectorConverter, infiniteRepeatable(tween(800, easing = LinearEasing)), label = "spoke")
    Canvas(modifier.progressSemantics().size(size)) {
        val unit = this.size.minDimension / 44f
        val width = 5.8f * unit
        for (spoke in 0 until SPOKES) rotate(spoke * 360f / SPOKES) {
            drawLine(color, Offset(center.x, center.y - 7.1f * unit - width / 2f), Offset(center.x, center.y - 20.6f * unit + width / 2f),
                width, StrokeCap.Round, alpha = spokeAlpha(step - spoke) * color.alpha.coerceIn(0f, 1f))
        }
    }
}
