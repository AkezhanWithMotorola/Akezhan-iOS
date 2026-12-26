package com.lormusic.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.lormusic.app.model.AppAccentColor

/** True while the colors come from the wallpaper (Material You) or from the cover. */
val LocalAdaptiveColors = staticCompositionLocalOf { false }

@Composable
fun LorMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    accentColor: AppAccentColor = AppAccentColor.PIXEL_BLUE,
    /** Liquid Glass keeps its controls blue; colors taken from the wallpaper win over it. */
    blueControls: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val cover = CoverColors.seed.takeIf { CoverColors.on }
    val adaptive = cover == null && dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        cover != null -> remember(cover, darkTheme) { buildColorScheme(cover, darkTheme) }
        adaptive -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> remember(accentColor, darkTheme, blueControls) {
            buildAccentColorScheme(accentColor, darkTheme).let { if (blueControls) it.withBlueControls(darkTheme) else it }
        }
    }

    val emoji = EmojiFont.file
    val typography = remember(emoji) {
        if (emoji != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) lorTypography(emoji) else LorTypography
    }
    CompositionLocalProvider(LocalAdaptiveColors provides (adaptive || cover != null)) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}
