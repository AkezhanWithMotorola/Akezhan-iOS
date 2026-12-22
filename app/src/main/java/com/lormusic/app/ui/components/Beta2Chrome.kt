package com.lormusic.app.ui.components

import io.github.ntvien.liquidglass.liquidGlass as systemLiquidGlass
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lormusic.app.model.LocalStrings
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

val LocalMaterialArrows = staticCompositionLocalOf { false }

@Composable
fun LegacyScreenHeader(title: String, onBack: () -> Unit, onAction: () -> Unit,
    hazeState: HazeState?, enableBlur: Boolean, useLiquidGlass: Boolean,
    actionIcon: ImageVector = Icons.Filled.MoreVert, actionLabel: String = LocalStrings.current.actions,
    applyStatusInsets: Boolean = true, plainHeader: Boolean = false, buttonTint: Color? = null,
    /** With [plainHeader]: 0 at the top of the page, 1 once content has scrolled under the header. */
    scrolledUnder: () -> Float = { 0f },
    /** Fades the title, for pages whose large icon still names them. */
    titleAlpha: () -> Float = { 1f }) {
    val topScrimColor = MaterialTheme.colorScheme.background
    val pureMy = LocalPureMaterialYou.current
    @Composable
    fun buttonSurface(): Modifier = if (buttonTint != null && useLiquidGlass && !pureMy && isLiquidGlassSupported()) {
        Modifier.systemHeaderGlass(enableBlur, buttonTint)
    } else {
        Modifier.liquidGlassBubble(CircleShape, hazeState, enableBlur, useLiquidGlass)
    }
    Box(Modifier.fillMaxWidth()) {
        if (!plainHeader && enableBlur && !pureMy && hazeState != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .topBackdropBlur(hazeState, topScrimColor)
            )
        } else if (!plainHeader) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                topScrimColor.copy(alpha = 0.96f),
                                topScrimColor.copy(alpha = 0.78f),
                                topScrimColor.copy(alpha = 0.42f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        if (plainHeader) {
            // The page is tinted, so what scrolls under the title melts into that tint, not into the plain background.
            val tint = buttonTint?.let { lerp(topScrimColor, it, .42f) } ?: topScrimColor
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = scrolledUnder().coerceIn(0f, 1f) }
                    .then(
                        if (enableBlur && !pureMy && hazeState != null) Modifier.topBackdropBlur(hazeState, tint)
                        else Modifier.background(Brush.verticalGradient(0f to tint, .7f to tint.copy(alpha = .94f), 1f to Color.Transparent))
                    )
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (applyStatusInsets) Modifier.statusBarsPadding() else Modifier)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .then(buttonSurface())
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                IosBackChevron(color = MaterialTheme.colorScheme.onSurface)
            }
            Box(Modifier.weight(1f).graphicsLayer { alpha = titleAlpha() }, contentAlignment = Alignment.Center) {
                if (plainHeader) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else Box(
                    Modifier
                        .height(40.dp)
                        .widthIn(max = 260.dp)
                        .animateContentSize(animationSpec = tween(220))
                        .clip(RoundedCornerShape(22.dp))
                        .liquidGlassBubble(RoundedCornerShape(22.dp), hazeState, enableBlur, useLiquidGlass)
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = title,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(200)).togetherWith(fadeOut(animationSpec = tween(150)))
                        },
                        label = "legacyHeaderTitleAnim"
                    ) { titleText ->
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Box(
                Modifier
                    .size(40.dp)
                    .then(buttonSurface())
                    .clickable(onClick = onAction),
                contentAlignment = Alignment.Center
            ) {
                Icon(actionIcon, actionLabel, tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun Modifier.systemHeaderGlass(enableBlur: Boolean, tint: Color): Modifier =
    systemLiquidGlass(
        style = headerGlassStyle(enableBlur).copy(
            surface = tint.copy(alpha = .11f),
            fallbackSurface = tint.copy(alpha = .24f),
            highlightAlpha = .85f,
            highlightWidth = 1.dp,
        ),
        shape = CircleShape,
        interaction = io.github.ntvien.liquidglass.rememberGlassInteraction(),
    )
