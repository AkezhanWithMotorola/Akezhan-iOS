package com.lormusic.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal val LocalBackPreview = compositionLocalOf<(Float) -> Unit> { {} }

@Composable
internal fun PreviewBackHandler(enabled: Boolean = true, previewOverride: ((Float) -> Unit)? = null, onBack: () -> Unit) {
    val context = LocalContext.current
    val predictive = remember(context) { predictiveBackPreference(context) }
    val preview = previewOverride ?: LocalBackPreview.current
    val commit by rememberUpdatedState(onBack)
    BackHandler(enabled && !predictive.value) { commit() }
    PredictiveBackHandler(enabled && predictive.value) { events ->
        var progress = 0f
        try {
            events.collect {
                progress = it.progress.coerceIn(0f, 1f)
                preview(progress)
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                Animatable(progress).animateTo(0f, tween(150)) { preview(value) }
            }
            throw cancelled
        }
        try {
            if (progress > 0f) {
                Animatable(progress).animateTo(2f, tween(160)) { preview(value) }
            }
            commit()
            if (progress > 0f) {
                repeat(3) { withFrameNanos { } }
            }
        } finally {
            preview(0f)
        }
    }
}

private var preference: MutableState<Boolean>? = null

internal fun predictiveBackPreference(context: android.content.Context): MutableState<Boolean> =
    preference ?: mutableStateOf(backPreferences(context).getBoolean("enabled", false)).also { preference = it }

internal fun backPreferences(context: android.content.Context) =
    context.getSharedPreferences("predictive_navigation", android.content.Context.MODE_PRIVATE)

internal fun Modifier.backPreviewTransform(progress: () -> Float): Modifier = graphicsLayer {
    val amount = progress()
    translationX = backPreviewTranslation(amount, size.width, minOf(size.width * .16f, 56.dp.toPx()))
    alpha = if (amount >= 1.98f) 0f else 1f
}


internal fun backPreviewTranslation(progress: Float, width: Float, gestureTravel: Float): Float =
    gestureTravel * progress.coerceIn(0f, 1f) +
        (width - gestureTravel) * (progress - 1f).coerceIn(0f, 1f)
