package com.lormusic.app.swiftui

import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import com.akezhan.screens.Ask
import com.akezhan.screens.AskItem
import com.akezhan.screens.AskScreen
import com.akezhan.screens.Door
import com.akezhan.screens.ForYou
import com.akezhan.screens.ForYouView
import com.akezhan.screens.Mix
import com.akezhan.screens.SleepTimer
import com.akezhan.screens.SleepTimerDoor
import com.akezhan.swift.F0
import com.akezhan.swift.F1
import com.akezhan.swift.F2
import com.akezhan.swift.SwiftArray
import com.akezhan.swift.SwiftSet
import com.akezhan.ui.Host
import com.lormusic.app.R
import com.lormusic.app.data.Explicit
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.model.Song
import com.lormusic.app.service.Shelf
import com.lormusic.app.ui.components.FullWindowDialog
import com.lormusic.app.ui.components.LocalDialogBottomInset
import com.lormusic.app.ui.components.LocalDialogTopInset
import com.lormusic.app.ui.components.title
import kotlinx.coroutines.CancellationException

/*
 * The door to what is written in Swift: a composable is what the rest of the app understands. What lies behind it is Swift, translated to Java:
 * the questions and the shelf of the first page in src/main/swift, what draws them and the view itself in src/main/swiftui.
 */

/** What may stand between the title of a question and its buttons. */
internal object Items {
    fun note(text: String): AskItem = AskItem.note(text)
    fun wrong(text: String): AskItem = AskItem.wrong(text)
    fun busy(): AskItem = AskItem.busy()
    fun field(title: String, text: String, hint: String = "", secret: Boolean = false, wrong: Boolean = false, said: (String) -> Unit): AskItem = AskItem.field(title, text, hint, secret, wrong, F1 { said(it); null })
    fun turn(title: String, on: Boolean, act: () -> Unit): AskItem = AskItem.turn(title, on, F0 { act(); null })
    fun choice(title: String, names: List<String>, chosen: String, said: (String) -> Unit): AskItem = AskItem.choice(title, SwiftArray.from(names), chosen, F1 { said(it); null })
    fun button(title: String, strong: Boolean = false, red: Boolean = false, act: () -> Unit): AskItem = AskItem.button(title, strong, red, F0 { act(); null })
    fun songs(title: String, songs: SwiftArray<Song>, chosen: Collection<String>, said: (String) -> Unit): AskItem = AskItem.songs(title, songs, SwiftSet.from(SwiftArray.from(chosen)), F1 { said(it); null })
}

/**
 * A question of the app. It looks the same with Material You, with Liquid Glass and without: Swift draws all of it.
 * It goes when the caller takes it away, not by itself. @param busy nothing can be changed. @param stays it cannot be left. @param songs whose covers its [items] show.
 */
@Composable
internal fun SwiftAlert(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    message: String? = null,
    cancelLabel: String? = null,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    busy: Boolean = false,
    stays: Boolean = busy,
    items: List<AskItem> = emptyList(),
    songs: List<Song> = emptyList(),
) {
    val context = LocalContext.current; val language = LocalStrings.current
    val confirm by rememberUpdatedState(onConfirm); val leave by rememberUpdatedState { if (!stays) onDismiss() }; val known by rememberUpdatedState(songs)
    val ask = remember { Door.prepare(context.applicationContext); Ask.make().apply { setConfirm(F0 { confirm(); null }); setLeave(F0 { leave(); null }) } }
    val door = remember { Door.makeContextLanguageSongs(context.applicationContext, language, F1 { id -> known.firstOrNull { it.id == id } }) }
    DisposableEffect(door) { onDispose { door.leave() } }
    SideEffect { ask.tell(title, message, confirmLabel, cancelLabel, destructive, confirmEnabled, busy, SwiftArray.from(items)) }
    val dark = isDark()
    FullWindowDialog(onDismissRequest = { leave() }, whole = true) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            // It comes by itself and dims what lies behind it; the way out is left to the window, which outlives it.
            window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); window?.setWindowAnimations(R.style.AskAnimation); onDispose { }
        }
        val density = LocalDensity.current; val keys = with(density) { WindowInsets.ime.getBottom(density).toDp() }
        val top = LocalDialogTopInset.current; val bottom = maxOf(LocalDialogBottomInset.current, keys)
        var host by remember { mutableStateOf<Host?>(null) }
        AndroidView({ c -> door.hostContextViewDarkClose(c, AskScreen.makeAsk(ask), dark, F0 { leave(); null }).also { host = it } }, Modifier.fillMaxSize()) { it.fit(top.value.toDouble(), bottom.value.toDouble(), 0.0, dark) }
        PredictiveBackHandler { going -> try { going.collect { }; if (host?.back() != true) leave() } catch (e: CancellationException) { throw e } }
    }
}

/** The sleep timer, one for the whole app. @param left seconds until the music stops. @param choose so many minutes, null switches it off. */
@Composable
internal fun SwiftSleepTimer(left: Int?, choose: (Int?) -> Unit, close: () -> Unit) {
    val context = LocalContext.current; val language = LocalStrings.current; val total = com.lormusic.app.viewmodel.sleepFrom
    val pick by rememberUpdatedState(choose); val shut by rememberUpdatedState(close)
    val timer = remember { Door.prepare(context.applicationContext); SleepTimer.make().apply { setSet(F1 { m -> pick(m?.toInt()); null }); setLeave(F0 { shut(); null }) } }
    val door = remember { Door.makeContextLanguageSongs(context.applicationContext, language, F1 { null }) }
    DisposableEffect(door) { onDispose { door.leave() } }
    SideEffect { timer.tell(left?.toLong(), total.toLong(), language) }
    val dark = isDark()
    FullWindowDialog(onDismissRequest = { shut() }, whole = true) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) { window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); window?.setWindowAnimations(R.style.AskAnimation); onDispose { } }
        val top = LocalDialogTopInset.current; val bottom = LocalDialogBottomInset.current
        var host by remember { mutableStateOf<Host?>(null) }
        AndroidView({ c -> door.hostContextViewDarkClose(c, SleepTimerDoor.makeTimer(timer), dark, F0 { shut(); null }).also { host = it } }, Modifier.fillMaxSize()) { it.fit(top.value.toDouble(), bottom.value.toDouble(), 0.0, dark) }
        PredictiveBackHandler { going -> try { going.collect { }; if (host?.back() != true) shut() } catch (e: CancellationException) { throw e } }
    }
}

/** The rows «Для тебя» as large cards. @param side how much further than its place it reaches on both sides: cards run out at the edge of the screen. */
@Composable
internal fun SwiftForYou(place: ForYouPlace, shelves: List<Shelf>, filling: Boolean, current: Song?, playing: Boolean, side: Dp, play: (List<Song>, Int, String) -> Unit, more: (Song) -> Unit, refresh: () -> Unit, modifier: Modifier = Modifier) {
    val language = LocalStrings.current; val model = place.model
    val onPlay by rememberUpdatedState(play); val onMore by rememberUpdatedState(more); val onRefresh by rememberUpdatedState(refresh)
    val titles = shelves.map { it.title() }; val tint = (MaterialTheme.colorScheme.primary.toArgb() and 0xFFFFFF).toLong(); val dark = isDark()
    val mixes = remember(shelves, titles) { SwiftArray.from(shelves.mapIndexed { i, s -> Mix.makeIdTitleSongs("$i${s.kind}${s.about}", titles[i], SwiftArray.from(s.songs)) }) }
    val explicit = remember(shelves) { derivedStateOf { shelves.flatMap { it.songs }.filter { Explicit.of(it) == true }.mapTo(LinkedHashSet()) { it.id } } }.value
    SideEffect {
        model.setPlay(F2 { mix, i -> onPlay(mix.songs.toList(), i.toInt(), mix.title); null }); model.setMore(F1 { onMore(it); null }); model.setRefresh(F0 { onRefresh(); null })
        if (model.mixes !== mixes) model.mixes = mixes
        if (model.now != current?.id) model.now = current?.id
        if (model.isPlaying != playing) model.isPlaying = playing
        if (model.isFilling != filling) model.isFilling = filling
        if (model.tint != tint) model.tint = tint
        if (model.language !== language) model.language = language
        place.explicit(explicit)
    }
    if (shelves.isEmpty() && !filling) return
    val tall = if (shelves.isEmpty()) 72.dp else FOR_YOU_TALL.dp
    AndroidView({ c -> place.host(c, language, dark) }, modifier.layout { m, c ->
        val extra = side.roundToPx(); val p = m.measure(c.copy(minWidth = c.maxWidth + 2 * extra, maxWidth = c.maxWidth + 2 * extra))
        layout(c.maxWidth, p.height) { p.place(-extra, 0) }
    }.height(tall)) { it.fit(0.0, 0.0, 0.0, dark) }
}

private const val FOR_YOU_TALL = 542

/** What the shelf remembers while it is rolled out of sight. */
internal class ForYouPlace(context: android.content.Context) {
    init { Door.prepare(context.applicationContext) }
    private val app = context.applicationContext
    val model: ForYou = ForYou.make()
    private var door: Door? = null; private var view: Host? = null; private var marked: Set<String> = emptySet()

    fun explicit(ids: Set<String>) { if (ids != marked) { marked = ids; model.explicit = SwiftSet.from(SwiftArray.from(ids)) } }

    fun host(context: android.content.Context, language: Any?, dark: Boolean): Host {
        view?.takeIf { it.context === context }?.let { (it.parent as? ViewGroup)?.removeView(it); return it }
        leave()
        val d = Door.makeContextLanguageSongs(app, language, F1 { model.song(it) }); door = d
        return d.hostContextViewDarkClose(context, ForYouView.makeModel(model), dark, F0 { null }).also { view = it }
    }

    fun leave() { door?.leave(); door = null; view = null }
}

@Composable
internal fun rememberForYou(): ForYouPlace {
    val context = LocalContext.current; val place = remember { ForYouPlace(context) }
    DisposableEffect(place) { onDispose { place.leave() } }
    return place
}

@Composable
private fun isDark() = MaterialTheme.colorScheme.background.luminance() < .5f
