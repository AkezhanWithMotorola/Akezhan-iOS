package com.lormusic.app.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

internal var blurredCover by mutableStateOf(false)
    private set
internal var classicSlider by mutableStateOf(false)
    private set

@Composable
internal fun PlayerBetaPreferences() {
    val context = LocalContext.current
    LaunchedEffect(context) {
        val prefs = context.getSharedPreferences("player_beta_190", 0)
        blurredCover = prefs.getBoolean("blurred_cover", true)
        classicSlider = prefs.getBoolean("classic_slider", false)
    }
}

internal fun savePlayerBetaOption(context: android.content.Context, key: String, enabled: Boolean) {
    when (key) {
        "blurred_cover" -> blurredCover = enabled
        "classic_slider" -> classicSlider = enabled
    }
    context.getSharedPreferences("player_beta_190", 0).edit().putBoolean(key, enabled).apply()
}
