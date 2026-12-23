package com.lormusic.app.ui.components

import com.lormusic.app.haptic
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lormusic.app.R
import com.lormusic.app.data.LiquidGeometry
import com.lormusic.app.data.LiquidGeometry.smooth
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import io.github.ntvien.liquidglass.liquidGlass as sceneLiquidGlass

/** A message which drops out of the status bar. */
@Stable
class GlassBanner(val icon: ImageVector, val colors: List<Color>, val title: String, val text: String, val onClick: () -> Unit = {}) {
    internal val enter = Animatable(0f)
    internal val leave = Animatable(0f)
    internal var leaving by mutableStateOf(false)
}

@Stable
class GlassBannerState {
    internal val shown = mutableStateListOf<GlassBanner>()

    /** The banner on the screen makes room: it folds up while the new one unfolds. */
    fun show(banner: GlassBanner) {
        shown.forEach { it.leaving = true }
        shown += banner
    }
}

private val HEIGHT = 68.dp
private const val STAY = 4600L

/** @param glass false when the page under the banner is not the one the glass looks through. */
@Composable
fun GlassBannerHost(state: GlassBannerState, glass: Boolean, now: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        for (banner in state.shown) key(banner) { BannerView(banner, glass, now) { state.shown.remove(banner) } }
    }
}

@Composable
private fun BannerView(banner: GlassBanner, glass: Boolean, now: String, onGone: () -> Unit) {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(banner) { chime(context); view.haptic(com.lormusic.app.Haptic.SUCCESS) }
    LaunchedEffect(banner) { banner.enter.animateTo(1f, spring(.74f, 150f, .0005f)) }
    LaunchedEffect(banner) { delay(STAY); banner.leaving = true }
    val gone by rememberUpdatedState(onGone)
    LaunchedEffect(banner.leaving) {
        if (!banner.leaving) return@LaunchedEffect
        banner.leave.animateTo(1f, spring(Spring.DampingRatioNoBouncy, 130f, .002f))
        gone()
    }
    val status = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toFloat() }
    fun place(width: Float, density: Density): Rect = with(density) {
        val b = LiquidGeometry.banner(width, status, HEIGHT.toPx(), 12.dp.toPx(), banner.enter.value, banner.leave.value)
        Rect(b.left, b.top, b.right, b.bottom)
    }
    val shape = remember {
        RoundedCornerShape(object : CornerSize {
            override fun toPx(shapeSize: Size, density: Density) = shapeSize.minDimension * .4f
        })
    }
    fun seen() = smooth(0f, .06f, banner.enter.value) * (1f - smooth(.86f, 1f, banner.leave.value))
    val scheme = MaterialTheme.colorScheme
    val glassy = glass && LocalLiquidGlassEnabled.current && !LocalPureMaterialYou.current && isLiquidGlassSupported()

    Box(
        Modifier
            .layout { measurable, constraints ->
                val at = place(constraints.maxWidth.toFloat(), this)
                val child = measurable.measure(Constraints.fixed(at.width.roundToInt().coerceAtLeast(1), at.height.roundToInt().coerceAtLeast(1)))
                layout(constraints.maxWidth, constraints.maxHeight) { child.placeWithLayer(at.left.roundToInt(), at.top.roundToInt()) { alpha = seen() } }
            }
            .then(if (glassy) Modifier.sceneLiquidGlass(headerGlassStyle(true, dock = true).copy(blur = 10.dp), shape)
                else Modifier.clip(shape).background(scheme.surfaceContainerHigh.copy(alpha = .97f)))
    )
    // Laid out once at full size and squeezed together with the glass, like the picture in a drop.
    Row(
        Modifier
            .layout { measurable, constraints ->
                val width = constraints.maxWidth - 24.dp.roundToPx()
                val child = measurable.measure(Constraints.fixed(width, HEIGHT.roundToPx()))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    child.placeWithLayer(0, 0) {
                        val at = place(constraints.maxWidth.toFloat(), this)
                        transformOrigin = TransformOrigin(0f, 0f)
                        translationX = at.left
                        translationY = at.top
                        scaleX = at.width / width
                        scaleY = at.height / HEIGHT.toPx()
                        alpha = seen() * smooth(.05f, .3f, banner.enter.value)
                    }
                }
            }
            .pointerInput(banner) { detectVerticalDragGestures { change, amount -> change.consume(); if (amount < -4f) banner.leaving = true } }
            .clickable(remember { MutableInteractionSource() }, null) { banner.leaving = true; banner.onClick() }
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(42.dp).background(Brush.linearGradient(banner.colors), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Icon(banner.icon, null, Modifier.size(24.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(banner.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
            Text(banner.text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
        }
        Text(now, Modifier.align(Alignment.Top).padding(top = 14.dp), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}

/** Not over music: a chime in the middle of a song only gets in the way. */
private fun chime(context: android.content.Context) {
    val audio = context.getSystemService(AudioManager::class.java) ?: return
    if (audio.isMusicActive) return
    runCatching {
        MediaPlayer.create(context, R.raw.banner_chime, AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            AudioManager.AUDIO_SESSION_ID_GENERATE)?.apply {
            setOnCompletionListener { it.release() }
            start()
        }
    }
}
