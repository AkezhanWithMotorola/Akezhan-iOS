package com.lormusic.app.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.os.PowerManager
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lormusic.app.data.AnimatedCovers
import com.lormusic.app.model.Song
import java.io.File

/** The films which have been seen, so that a loop of twenty seconds is fetched once. */
@OptIn(UnstableApi::class)
private object Films {
    private var cache: SimpleCache? = null
    @Synchronized fun of(context: Context): SimpleCache = cache ?: SimpleCache(File(context.applicationContext.cacheDir, "films"), LeastRecentlyUsedCacheEvictor(160L * 1024 * 1024), StandaloneDatabaseProvider(context.applicationContext)).also { cache = it }
}

/** Only the cover which was opened last moves: the one under the lyrics stands still meanwhile. */
private val stage = mutableStateListOf<Any>()

/**
 * The moving cover of the album, if it has one. It lies over the still picture and fades in with its first frame, so nothing is seen as long as there is no film. It never makes a sound and stands still when
 * the music does.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun AnimatedCover(song: Song, playing: Boolean, modifier: Modifier = Modifier) {
    if (!animatedCovers) return
    val context = LocalContext.current
    var film by remember(song.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(song.id) {
        if (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) return@LaunchedEffect
        // Whoever only leafs through the songs does not ask for every one of them.
        kotlinx.coroutines.delay(900)
        film = AnimatedCovers.find(context, song)
    }
    val address = film ?: return
    key(address) { Film(address, playing, { AnimatedCovers.forget(context, song); film = null }, modifier) }
}

/** The moving photo of an artist; when it cannot be played, the still one stays. */
@OptIn(UnstableApi::class)
@Composable
internal fun ArtistFilm(address: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current; var broken by remember(address) { mutableStateOf(false) }; var ready by remember(address) { mutableStateOf(false) }
    LaunchedEffect(address) { kotlinx.coroutines.delay(700); ready = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true }
    if (ready && !broken) key(address) { Film(address, true, { broken = true }, modifier) }
}

@OptIn(UnstableApi::class)
@Composable
private fun Film(address: String, playing: Boolean, onBroken: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val broken by rememberUpdatedState(onBroken)
    var shown by remember { mutableStateOf(false) }
    var awake by remember { mutableStateOf(true) }
    val me = remember { Any() }
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val player = remember {
        val mobile = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
        val data = CacheDataSource.Factory().setCache(Films.of(context)).setUpstreamDataSourceFactory(DefaultDataSource.Factory(context)).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        ExoPlayer.Builder(context.applicationContext).setMediaSourceFactory(DefaultMediaSourceFactory(data))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(4000, 12_000, 700, 1500).setTargetBufferBytes(12 * 1024 * 1024).build()).build().apply {
                val side = if (mobile) 640 else 1100
                trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(side, side).setMaxVideoBitrate(if (mobile) 1_200_000 else 4_200_000).setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                volume = 0f; repeatMode = Player.REPEAT_MODE_ONE; videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                setMediaItem(MediaItem.fromUri(address)); prepare()
            }
    }
    DisposableEffect(player) {
        stage += me
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { shown = true }
            override fun onPlayerError(error: PlaybackException) {
                shown = false
                // Without the net it is not the film's fault.
                if (error.errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED && error.errorCode != PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) broken()
            }
        }
        player.addListener(listener)
        val watch = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) awake = true else if (event == Lifecycle.Event.ON_STOP) awake = false }
        life.addObserver(watch)
        onDispose { life.removeObserver(watch); stage -= me; player.release() }
    }
    val runs = playing && awake && stage.lastOrNull() === me
    LaunchedEffect(player, runs) { player.playWhenReady = runs }
    val seen by animateFloatAsState(if (shown) 1f else 0f, tween(700), label = "animatedCover")
    AndroidView({ TextureView(it).apply { isOpaque = false; player.setVideoTextureView(this) } }, modifier.graphicsLayer { alpha = seen })
}
