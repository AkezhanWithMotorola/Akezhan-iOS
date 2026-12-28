package com.lormusic.app.swiftui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.akezhan.screens.Door
import com.akezhan.swift.F0
import com.akezhan.swift.F1
import com.akezhan.ui.Host
import com.lormusic.app.beta190Text
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.ui.components.FullWindowDialog
import com.lormusic.app.ui.components.LocalDialogBottomInset
import com.lormusic.app.ui.components.LocalDialogTopInset
import com.lormusic.app.ui.theme.CoverColors
import com.lormusic.app.viewmodel.PlayerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/*
 * The door to the interface in Swift: a composable is what the rest of the app understands. What lies behind it is Swift, translated to Java:
 * the screens and the way to the player in src/main/swift, what draws them and the view itself in src/main/swiftui.
 */

/** The app as written in Swift, over the whole window. */
@Composable
internal fun SwiftDialog(player: PlayerViewModel, close: () -> Unit) = FullWindowDialog(onDismissRequest = close, whole = true) { SwiftApp(player, LocalDialogTopInset.current, LocalDialogBottomInset.current, close) }

@Composable
internal fun SwiftApp(player: PlayerViewModel, top: Dp, bottom: Dp, close: () -> Unit) {
    val context = LocalContext.current; val language = LocalStrings.current; val shut by rememberUpdatedState(close)
    val door = remember { Door.makePlayerContextLanguage(player, context.applicationContext, language) }
    DisposableEffect(door) { onDispose { door.leave() } }
    SideEffect { if (door.music.language !== language) door.music.language = language }
    val song = player.currentSong.value
    LaunchedEffect(song?.id, song?.albumArtUri) { if (song != null) { val c = CoverColors.of(context, song); door.music.light = (c.toArgb() and 0xFFFFFF).toLong(); door.music.deep = (lerp(c, Color.Black, .55f).toArgb() and 0xFFFFFF).toLong() } }
    LaunchedEffect(song?.id) { if (song != null) com.lormusic.app.data.AudioFormats.learn(context, song) }
    LaunchedEffect(Unit) { while (true) { door.music.hear(); delay(700) } }
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f; val density = LocalDensity.current; val keys = WindowInsets.ime.getBottom(density) / density.density
    var host by remember { mutableStateOf<Host?>(null) }
    AndroidView({ c ->
        door.hostContextDarkClose(c, dark, F0 { shut(); null }).also { v ->
            host = v
            v.shade = F1 { d ->
                var p = v.parent; while (p != null && p !is DialogWindowProvider) p = p.parent
                (p as? DialogWindowProvider)?.window?.let { WindowCompat.getInsetsController(it, v).run { isAppearanceLightStatusBars = !d; isAppearanceLightNavigationBars = !d } }; null
            }
        }
    }, Modifier.fillMaxSize()) { it.fit(top.value.toDouble(), bottom.value.toDouble(), keys.toDouble(), dark) }
    PredictiveBackHandler { going -> try { going.collect { host?.lean(it.progress.toDouble()) }; if (host?.back() != true) shut() } catch (e: CancellationException) { host?.lean(0.0); throw e } }
}

/** The way there, on the page of settings. */
@Composable
internal fun SwiftCard(open: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFFFF9A2E), Color(0xFFF05138), Color(0xFFD9235B)))).clickable(onClick = open).padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(beta190Text("Интерфейс iOS", "iOS interface", "Інтерфейс iOS", "iOS-Oberfläche", "Interfejs iOS"), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(beta190Text("Рисует сам Swift, переведённый в Java", "Drawn by Swift itself, translated to Java", "Малює сам Swift, перекладений на Java", "Von Swift selbst gezeichnet, in Java übersetzt", "Rysuje sam Swift, przetłumaczony na Javę"), color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
    }
    Icon(androidx.compose.material.icons.Icons.Rounded.Code, null, Modifier.size(34.dp), tint = Color.White)
}
