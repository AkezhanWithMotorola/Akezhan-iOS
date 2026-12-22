package com.lormusic.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog as M3AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog as ComposeDialog
import androidx.compose.ui.window.DialogProperties
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import java.util.UUID

val LocalDialogBlurCount = compositionLocalOf<MutableIntState> { mutableIntStateOf(0) }
val LocalAppHazeState = compositionLocalOf<HazeState?> { null }
val LocalAppBlurEnabled = compositionLocalOf { true }
val LocalDialogOverlayHost = compositionLocalOf<DialogOverlayHost?> { null }

class DialogOverlayEntry(
    val id: String,
    onDismiss: () -> Unit,
    dismissOnClickOutside: Boolean,
    dismissOnBackPress: Boolean,
    content: @Composable () -> Unit
) {
    var onDismiss by mutableStateOf(onDismiss)
    var dismissOnClickOutside by mutableStateOf(dismissOnClickOutside)
    var dismissOnBackPress by mutableStateOf(dismissOnBackPress)
    var content by mutableStateOf(content)
}

class DialogOverlayHost {
    val entries = mutableStateListOf<DialogOverlayEntry>()

    fun upsert(entry: DialogOverlayEntry) {
        if (entries.none { it.id == entry.id }) {
            entries.add(entry)
        }
    }

    fun remove(id: String) {
        entries.removeAll { it.id == id }
    }
}

@Composable
fun DialogOverlayHostRenderer(host: DialogOverlayHost) {
    val active = host.entries.lastOrNull()
    if (active != null && active.dismissOnBackPress) {
        BackHandler { active.onDismiss() }
    }
    AnimatedVisibility(
        visible = active != null,
        enter = fadeIn(tween(170)),
        exit = fadeOut(tween(140)),
        modifier = Modifier.fillMaxSize()
    ) {
        val current = active ?: return@AnimatedVisibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.44f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    if (current.dismissOnClickOutside) current.onDismiss()
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 24.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                current.content()
            }
        }
    }
}

@Composable
fun BlurredDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit
) {
    ComposeDialog(
        onDismissRequest = onDismissRequest,
        properties = properties,
        content = content
    )
}

@Composable
fun BlurredAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(28.dp),
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties()
) {
    val host = LocalDialogOverlayHost.current
    val hazeState = LocalAppHazeState.current
    val enableBlur = LocalAppBlurEnabled.current
    val useGlass = LocalLiquidGlassEnabled.current
    val isPureMy = LocalPureMaterialYou.current
    val isLegacy = LocalLegacyDesign.current

    if (host == null || hazeState == null || isLegacy) {
        M3AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
            shape = shape,
            containerColor = containerColor,
            iconContentColor = iconContentColor,
            titleContentColor = titleContentColor,
            textContentColor = textContentColor,
            tonalElevation = tonalElevation,
            properties = properties
        )
        return
    }

    val entryId = remember { UUID.randomUUID().toString() }
    val cardContent: @Composable () -> Unit = {
        val baseSurface = MaterialTheme.colorScheme.surfaceContainerHigh
        val blurBgModifier = when {
            isPureMy || !enableBlur -> Modifier
                .background(baseSurface, shape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), shape)
            useGlass && isLiquidGlassSupported() -> Modifier
                .liquidGlass(shape as? androidx.compose.foundation.shape.CornerBasedShape ?: RoundedCornerShape(28.dp), hazeState = hazeState, enableBlur = true)
                .background(baseSurface.copy(alpha = 0.32f), shape)
            else -> Modifier
                .hazeEffect(state = hazeState) {
                    blurEnabled = true
                    backgroundColor = baseSurface
                    blurRadius = 38.dp
                    tints = listOf(HazeTint(baseSurface.copy(alpha = 0.56f)))
                }
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.05f)
                        )
                    ),
                    shape = shape
                )
        }

        Box(
            modifier = modifier
                .widthIn(min = 280.dp, max = 380.dp)
                .shadow(
                    elevation = 20.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.55f)
                )
                .clip(shape)
                .then(blurBgModifier)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                if (icon != null) {
                    CompositionLocalProvider(LocalContentColor provides iconContentColor) {
                        Box(
                            modifier = Modifier
                                .padding(bottom = 16.dp)
                                .align(Alignment.CenterHorizontally)
                        ) {
                            icon()
                        }
                    }
                }
                if (title != null) {
                    CompositionLocalProvider(LocalContentColor provides titleContentColor) {
                        ProvideTextStyle(MaterialTheme.typography.headlineSmall) {
                            Box(
                                modifier = Modifier
                                    .padding(bottom = 16.dp)
                                    .align(if (icon != null) Alignment.CenterHorizontally else Alignment.Start)
                            ) {
                                title()
                            }
                        }
                    }
                }
                if (text != null) {
                    CompositionLocalProvider(LocalContentColor provides textContentColor) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .padding(bottom = 24.dp)
                                    .align(Alignment.Start)
                            ) {
                                text()
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                    val borderBrush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isDark) 0.28f else 0.45f),
                            Color.White.copy(alpha = if (isDark) 0.08f else 0.14f)
                        )
                    )
                    if (dismissButton != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isDark) Color.White.copy(alpha = 0.09f)
                                    else Color.Black.copy(alpha = 0.06f)
                                )
                                .border(1.dp, borderBrush, CircleShape),
                            contentAlignment = Alignment.Center,
                            propagateMinConstraints = true
                        ) {
                            CompositionLocalProvider(
                                LocalContentColor provides MaterialTheme.colorScheme.onSurface
                            ) {
                                ProvideTextStyle(
                                    MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                                    )
                                ) {
                                    dismissButton()
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.36f else 0.22f))
                            .border(1.dp, borderBrush, CircleShape),
                        contentAlignment = Alignment.Center,
                        propagateMinConstraints = true
                    ) {
                        CompositionLocalProvider(
                            LocalContentColor provides MaterialTheme.colorScheme.onSurface
                        ) {
                            ProvideTextStyle(
                                MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                                )
                            ) {
                                confirmButton()
                            }
                        }
                    }
                }
            }
        }
    }

    val entry = remember {
        DialogOverlayEntry(
            id = entryId,
            onDismiss = onDismissRequest,
            dismissOnClickOutside = properties.dismissOnClickOutside,
            dismissOnBackPress = properties.dismissOnBackPress,
            content = cardContent
        )
    }
    SideEffect {
        entry.onDismiss = onDismissRequest
        entry.dismissOnClickOutside = properties.dismissOnClickOutside
        entry.dismissOnBackPress = properties.dismissOnBackPress
        entry.content = cardContent
        host.upsert(entry)
    }
    DisposableEffect(host, entryId) {
        host.upsert(entry)
        onDispose { host.remove(entryId) }
    }
}
