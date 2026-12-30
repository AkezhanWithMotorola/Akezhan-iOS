package com.lormusic.app.swiftui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import com.akezhan.screens.AkeHookApp
import com.akezhan.screens.Door
import com.akezhan.screens.Notice
import com.akezhan.screens.PhoneMusic
import com.akezhan.swift.F0
import com.akezhan.swift.F1
import com.akezhan.ui.Host
import com.lormusic.app.AppNotices
import com.lormusic.app.NoticeSwitches
import com.lormusic.app.notification
import com.lormusic.app.model.resolveStrings
import com.lormusic.app.ui.theme.CoverColors
import com.lormusic.app.viewmodel.PlayerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/*
 * «iOS-свифтер»: the whole app as written in Swift. Android asks for what only it can ask for: permissions, the word of the listener before a file goes, the way back.
 * Nothing here is drawn by Compose, and nothing is of Material 3.
 */
@Composable
internal fun SwiftApp(player: PlayerViewModel, dark: Boolean) {
    val context = LocalContext.current; val app = context.applicationContext; val activity = context as? Activity
    val language = player.appLanguage.value; val strings = remember(language) { resolveStrings(language) }
    val phone = remember { Door.prepare(app); PhoneMusic.makePlayerContextLanguage(player, app, strings) }
    val door = remember { Door.makeContextLanguageSongs(app, strings, F1 { phone.song(it) }) }
    DisposableEffect(door) { onDispose { door.leave() } }

    val erased = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { player.onDeviceDeletePermissionResult(it.resultCode == Activity.RESULT_OK) }
    val music = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val allowed = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (it[music] == true) player.rescanLocalMusic() }
    LaunchedEffect(Unit) {
        val wanted = listOfNotNull(music, Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 }).filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) allowed.launch(wanted.toTypedArray())
    }
    SideEffect {
        phone.setEraser(F1 { song -> player.deleteSongFromDevice(song) { erased.launch(IntentSenderRequest.Builder(it).build()) }; null })
        phone.setGoodbye(F0 { player.setIosSwifter(false); null })
        if (phone.language !== strings) phone.language = strings
    }

    val song = player.currentSong.value
    LaunchedEffect(song?.id, song?.albumArtUri) { if (song != null) { val c = CoverColors.of(context, song); phone.light = c.rgb(); phone.deep = lerp(c, Color.Black, .55f).rgb() } }
    LaunchedEffect(song?.id) { if (song != null) com.lormusic.app.data.AudioFormats.learn(context, song) }
    LaunchedEffect(Unit) { while (true) { phone.hear(); delay(700) } }
    Notices(player, phone, context)

    val density = LocalDensity.current
    fun WindowInsets.up() = getTop(density) / density.density
    fun WindowInsets.down() = getBottom(density) / density.density
    val top = WindowInsets.statusBars.union(WindowInsets.displayCutout).up(); val bottom = WindowInsets.navigationBars.down(); val keys = WindowInsets.ime.down()
    var host by remember { mutableStateOf<Host?>(null) }
    // The camera and the buttons of a phone which lies on its side stand beside the page.
    Box(Modifier.fillMaxSize().background(if (dark) Color.Black else Color(0xFFF2F2F7)).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))) {
        AndroidView({ c ->
            door.hostContextViewDarkClose(c, AkeHookApp.makeMusic(phone), dark, F0 { null }).also { v ->
                host = v
                v.shade = F1 { d -> activity?.window?.let { w -> WindowCompat.getInsetsController(w, v).run { isAppearanceLightStatusBars = !d; isAppearanceLightNavigationBars = !d } }; null }
            }
        }, Modifier.fillMaxSize()) { it.fit(top.toDouble(), bottom.toDouble(), keys.toDouble(), dark) }
    }
    var asked by remember { mutableLongStateOf(0L) }
    PredictiveBackHandler { going ->
        try {
            going.collect { host?.lean(it.progress.toDouble()) }
            if (host?.back() != true) {
                val now = System.currentTimeMillis()
                if (now - asked < 2000) activity?.finish() else { asked = now; host?.lean(0.0); player.statusMessage.value = strings.pressBackAgainToExit }
            }
        } catch (e: CancellationException) { host?.lean(0.0); throw e }
    }
}

/** What the app has to say: a line of its own at the top, or a notice of Android when nobody looks. */
@Composable
private fun Notices(player: PlayerViewModel, phone: PhoneMusic, context: Context) {
    val switches = remember { NoticeSwitches.of(context) }
    fun looks() = (context as? androidx.activity.ComponentActivity)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true
    val said = player.statusMessage.value
    LaunchedEffect(said) { if (said != null) { phone.notice = Notice.makeIconTitleText("info.circle.fill", said, ""); player.clearStatusMessage() } }
    val shown = phone.notice
    LaunchedEffect(shown) { if (shown != null) { delay(2600); if (phone.notice === shown) phone.notice = null } }
    LaunchedEffect(player) {
        for (id in player.achievements.notifications) {
            if (!switches.achievements) continue
            val (title, name) = player.achievements.notification(id, player.appLanguage.value.contentLanguageCode).split(" · ", limit = 2)
            if (looks()) { phone.notice = Notice.makeIconTitleText("trophy.fill", title, name); delay(2700) } else AppNotices.achievement(context, id, title, name)
        }
    }
    LaunchedEffect(player) {
        AppNotices.schedule(context, switches.updates)
        for (update in player.updateNotices) {
            val language = player.appLanguage.value.contentLanguageCode
            if (looks()) phone.notice = Notice.makeIconTitleText("arrow.down.circle.fill", AppNotices.updateTitle(language), AppNotices.updateText(language, update.versionName))
            else if (switches.firstTime(update.versionName)) AppNotices.update(context, update.versionName)
        }
    }
    LaunchedEffect(AppNotices.updateRequested) { if (AppNotices.updateRequested) { AppNotices.updateRequested = false; phone.updateOn() } }
}

private fun Color.rgb() = (toArgb() and 0xFFFFFF).toLong()
