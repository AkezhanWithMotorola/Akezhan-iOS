package com.lormusic.app.ui.components

import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.lormusic.app.Haptic
import com.lormusic.app.haptic
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import com.lormusic.app.R
import com.lormusic.app.ui.theme.LocalAdaptiveColors
import io.github.ntvien.liquidglass.GlassDefaults
import io.github.ntvien.liquidglass.LocalGlassBackdrops
import io.github.ntvien.liquidglass.LocalGlassSceneTop
import io.github.ntvien.liquidglass.liquidGlass as sceneLiquidGlass

/** Longer labels do not fit side by side, so the buttons are stacked, as iOS does. */
private const val SIDE_BY_SIDE_LABEL = 14

private val DialogShape = RoundedCornerShape(34.dp)

/**
 * iOS 26 style alert: text on the left and equal capsule buttons. The filled button is the safe choice, so with
 * [destructive] it is Cancel and the action itself is red.
 *
 * With Liquid Glass on it is drawn inside the app window as real glass over the page. Inside another window, or with
 * [inScene] off (something other than the page is on screen), it opens as a normal dialog with a solid surface.
 */
@Composable
fun IosAlertDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    message: String? = null,
    cancelLabel: String? = null,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    inScene: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    val top = LocalGlassSceneTop.current
    val view = LocalView.current
    val inDialogWindow = remember(view) {
        generateSequence<Any>(view) { (it as? View)?.parent }.any { it is DialogWindowProvider }
    }
    val body: @Composable (Boolean) -> Unit = { glass ->
        AlertBody(title, message, confirmLabel, cancelLabel, destructive, confirmEnabled, glass, onConfirm, onDismiss, content)
    }
    val scene = top.takeIf {
        inScene && !inDialogWindow && LocalLiquidGlassEnabled.current && !LocalPureMaterialYou.current && isLiquidGlassSupported()
    }
    if (scene != null) {
        // The entry is composed at the root of the scene: bring this place's theme, strings and glass settings along.
        val locals by rememberUpdatedState(currentCompositionLocalContext)
        val currentBody by rememberUpdatedState(body)
        val currentDismiss by rememberUpdatedState(onDismiss)
        val key = remember { Any() }
        val closing = remember { mutableStateOf(false) }
        DisposableEffect(scene, key) {
            closing.value = false
            scene.show(key) {
                val pageBackdrops = LocalGlassBackdrops.current
                CompositionLocalProvider(locals) {
                    CompositionLocalProvider(LocalGlassBackdrops provides pageBackdrops) {
                        SceneAlert(closing.value, { scene.remove(key) }, { currentDismiss() }) { currentBody(true) }
                    }
                }
            }
            onDispose { closing.value = true } // The scene keeps the alert until it has faded out.
        }
    } else {
        Dialog(onDismissRequest = onDismiss) {
            BlurBehindDialog()
            body(false)
        }
    }
}

/** Dialog with form fields; kept for its callers. */
@Composable
fun IosPromptDialog(title: String, confirmLabel: String, cancelLabel: String,
    onConfirm: () -> Unit, onDismiss: () -> Unit, confirmEnabled: Boolean = true,
    inScene: Boolean = true, content: @Composable () -> Unit) =
    IosAlertDialog(title, confirmLabel, onConfirm, onDismiss, cancelLabel = cancelLabel,
        confirmEnabled = confirmEnabled, inScene = inScene, content = content)

@Composable
private fun SceneAlert(closing: Boolean, onClosed: () -> Unit, onDismiss: () -> Unit, body: @Composable () -> Unit) {
    BackHandler(enabled = !closing, onBack = onDismiss)
    val appear = remember { Animatable(0f) }
    LaunchedEffect(closing) {
        if (closing) {
            appear.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
            onClosed()
        } else appear.animateTo(1f, spring(.82f, 420f))
    }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = .32f * appear.value.coerceIn(0f, 1f)) }
            .then(
                if (closing) Modifier.pointerInput(Unit) {
                    // Fading out: a second tap must not repeat the action.
                    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
                } else Modifier.pointerInput(Unit) { detectTapGestures { onDismiss() } }
            )
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.graphicsLayer {
            alpha = appear.value.coerceIn(0f, 1f)
            scaleX = if (closing) .92f + .08f * appear.value else 1.12f - .12f * appear.value
            scaleY = scaleX
        }.padding(24.dp)) // Inside the layer: a fading layer cuts the shadow at its own bounds.
        { body() }
    }
}

@Composable
private fun BlurBehindDialog() {
    val view = LocalView.current
    val radius = with(LocalDensity.current) { 28.dp.roundToPx() }
    DisposableEffect(view, radius) {
        val window = (view.parent as? DialogWindowProvider)?.window
        window?.setWindowAnimations(R.style.LorAlertAnimation) // Also plays when the dialog is dismissed.
        if (Build.VERSION.SDK_INT >= 31 && window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(.23f)
            window.attributes = window.attributes.apply { blurBehindRadius = radius }
        }
        onDispose { if (Build.VERSION.SDK_INT >= 31) window?.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND) }
    }
}

@Composable
private fun AlertBody(
    title: String,
    message: String?,
    confirmLabel: String,
    cancelLabel: String?,
    destructive: Boolean,
    confirmEnabled: Boolean,
    glass: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    content: (@Composable () -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val light = scheme.surface.luminance() > .5f
    val material = LocalPureMaterialYou.current
    val adaptive = material || LocalAdaptiveColors.current
    val accent = if (adaptive) scheme.primary else if (light) Color(0xFF007AFF) else Color(0xFF0A84FF)
    val onAccent = if (adaptive) scheme.onPrimary else Color.White
    val danger = if (material) scheme.error else if (light) Color(0xFFFF3B30) else Color(0xFFFF6961)
    val text = if (light) Color.Black else Color.White
    val quiet = text.copy(alpha = if (light) .08f else .14f)
    val fill = if (light) Color(0xFFF2F2F2) else Color(0xFF262628)
    val surface = if (glass) {
        Modifier.sceneLiquidGlass(
            style = GlassDefaults.card().copy(
                blur = 44.dp, lensHeight = 24.dp, lensAmount = 48.dp, vibrancy = true,
                surface = fill.copy(alpha = .70f), fallbackSurface = fill,
                chromaticAberration = true, highlightWidth = 1.dp, highlightAlpha = .9f, shadowRadius = 24.dp,
            ),
            shape = DialogShape,
        )
    } else Modifier.clip(DialogShape).background(if (material) scheme.surfaceContainerHigh else fill)

    val stacked = cancelLabel != null && maxOf(confirmLabel.length, cancelLabel.length) > SIDE_BY_SIDE_LABEL
    val cancelFilled = destructive && cancelLabel != null
    CompositionLocalProvider(LocalContentColor provides text) {
        Column(
            Modifier
                .widthIn(max = 330.dp)
                .fillMaxWidth()
                .semantics { paneTitle = title }
                .then(surface)
                .pointerInput(Unit) { detectTapGestures { } } // Taps on the alert must not reach the scrim.
                .drawBehind {
                    // The filled button lights up the glass around it.
                    val x = if (cancelLabel == null || stacked) .5f else if (cancelFilled) .27f else .73f
                    drawRect(Brush.radialGradient(listOf(accent.copy(alpha = .20f), Color.Transparent),
                        Offset(size.width * x, size.height), size.width * .62f))
                }
                .padding(14.dp),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(title, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                message?.let { Text(it, fontSize = 15.sp, lineHeight = 20.sp, color = text.copy(alpha = .85f)) }
                content?.let { Box(Modifier.padding(top = 6.dp)) { it() } }
            }
            val confirm: @Composable (Modifier) -> Unit = { modifier ->
                AlertButton(confirmLabel, if (destructive) quiet else accent, if (destructive) danger else onAccent,
                    confirmEnabled, modifier, onConfirm)
            }
            val cancel: @Composable (Modifier) -> Unit = { modifier ->
                AlertButton(cancelLabel.orEmpty(), if (cancelFilled) accent else quiet,
                    if (cancelFilled) onAccent else text, true, modifier, onDismiss)
            }
            if (cancelLabel == null) confirm(Modifier.fillMaxWidth())
            else if (stacked) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                confirm(Modifier.fillMaxWidth())
                cancel(Modifier.fillMaxWidth())
            } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                cancel(Modifier.weight(1f))
                confirm(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AlertButton(label: String, fill: Color, color: Color, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 1.05f else 1f, spring(.5f, 420f), label = "alertButton")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (enabled) 1f else .4f)
            .heightIn(min = 50.dp)
            .clip(CircleShape)
            .background(fill)
            .clickable(interaction, LocalIndication.current, enabled = enabled, role = Role.Button) { view.haptic(Haptic.TAP); onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = color, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}
