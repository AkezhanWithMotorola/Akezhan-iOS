package com.lormusic.app.ui.components

import com.lormusic.app.ui.components.BlurredDialog as Dialog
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
    applyStatusInsets: Boolean = true, plainHeader: Boolean = false, buttonTint: Color? = null) {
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
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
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

/** Compact iOS-style prompt: neutral sheet, separated equal-width text actions. */
@Composable
fun IosPromptDialog(title: String, confirmLabel: String, cancelLabel: String,
    onConfirm: () -> Unit, onDismiss: () -> Unit, confirmEnabled: Boolean = true,
    content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val dialogView = androidx.compose.ui.platform.LocalView.current
        val blurRadiusPx = with(androidx.compose.ui.platform.LocalDensity.current) { 28.dp.roundToPx() }
        DisposableEffect(dialogView, blurRadiusPx) {
            val window = (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            if (android.os.Build.VERSION.SDK_INT >= 31 && window != null) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND or android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(.23f)
                window.attributes = window.attributes.apply { blurBehindRadius = blurRadiusPx }
            }
            onDispose {
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                }
            }
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth()) {
            Column {
                Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(title, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center)
                    content()
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(0.dp)) {
                        Text(cancelLabel, fontSize = 16.sp)
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
                    TextButton(onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(0.dp)) {
                        Text(confirmLabel, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
