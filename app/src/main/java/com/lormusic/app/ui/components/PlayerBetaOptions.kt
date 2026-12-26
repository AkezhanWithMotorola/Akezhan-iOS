package com.lormusic.app.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

internal var blurredCover by mutableStateOf(false)
    private set
internal var classicSlider by mutableStateOf(false)
    private set

/** Small covers are redrawn larger by a network. */
internal var sharpCovers by mutableStateOf(true)
    private set
/** Covers which move, where Apple Music has them. */
internal var animatedCovers by mutableStateOf(true)
    private set

@Composable
internal fun PlayerBetaPreferences() {
    val context = LocalContext.current
    LaunchedEffect(context) {
        val prefs = context.getSharedPreferences("player_beta_190", 0)
        blurredCover = prefs.getBoolean("blurred_cover", true)
        classicSlider = prefs.getBoolean("classic_slider", false)
        sharpCovers = prefs.getBoolean("sharp_covers", true)
        animatedCovers = prefs.getBoolean("animated_covers", true)
    }
}

internal fun savePlayerBetaOption(context: android.content.Context, key: String, enabled: Boolean) {
    when (key) {
        "blurred_cover" -> blurredCover = enabled
        "classic_slider" -> classicSlider = enabled
        "sharp_covers" -> sharpCovers = enabled
        "animated_covers" -> animatedCovers = enabled
    }
    context.getSharedPreferences("player_beta_190", 0).edit().putBoolean(key, enabled).apply()
}
