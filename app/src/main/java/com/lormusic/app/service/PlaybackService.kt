package com.lormusic.app.service

import com.lormusic.app.data.Explicit
import kotlinx.coroutines.*
import androidx.media3.common.MediaItem
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.lormusic.app.MainActivity
import com.lormusic.app.R
import com.lormusic.app.data.SoundCloudRepository
import com.lormusic.app.data.YouTubeMusicRepository

class PlaybackService : MediaSessionService() {

    companion object {
        /** Starting it again is not free: Android then makes the main thread wait for unsaved preferences. */
        @Volatile
        internal var started = false
            private set
    }

    private var mediaSession: MediaSession? = null
    private var autoMix: AutoMixEngine? = null
    private var radio: RadioHost? = null
    private var learn: Player.Listener? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = SharedPlayerHolder.getOrCreate(this)
        autoMix = AutoMixEngine(this, player).also { radio = RadioHost(this, player, it) }
        val activityIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            activityIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val shown = ShownPlayer(player)
        Explicit.open(this)
        Explicit.told = { id -> main.post { if (player.currentMediaItem?.mediaId == id) shown.refresh() } }
        // The page asks the shops when it shows a song; with the page closed nobody would.
        learn = object : Player.Listener {
            private var asking: Job? = null
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                asking?.cancel(); if (item == null || Explicit.known(item.mediaId) != null) return
                asking = scope.launch { delay(2500); Explicit.learn(this@PlaybackService, PlayerMemory.song(item).let { s -> if (s.durationMs > 0) s else s.copy(durationMs = player.duration.coerceAtLeast(0)) }) }
            }
        }.also { player.addListener(it) }
        val session = MediaSession.Builder(this, shown)
            .setSessionActivity(pendingIntent)
            .build()
        mediaSession = session
        addSession(session)

        val notificationProvider = DefaultMediaNotificationProvider(this)
        notificationProvider.setSmallIcon(R.drawable.ic_note_hook)
        setMediaNotificationProvider(notificationProvider)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        started = true
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            started = false
            stopSelf()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        started = false
        scope.cancel(); Explicit.told = null
        learn?.let { SharedPlayerHolder.getOrCreate(this).removeListener(it) }; learn = null
        radio?.close()
        radio = null
        autoMix?.close()
        autoMix = null
        mediaSession?.let {
            removeSession(it)
            it.release()
        }
        mediaSession = null
        super.onDestroy()
    }
}

object SharedPlayerHolder {
    @Volatile
    private var player: Deck? = null
    internal val sound = MixSound()
    /** Songs which the listener asked to play next: AutoMix leaves them where they are. */
    internal val chosen: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    @OptIn(UnstableApi::class)
    fun getOrCreate(context: Context): Deck {
        return player ?: synchronized(this) {
            player ?: newPlayer(context, true, sound).also { player = it; it.addListener(Rescue(context, it)); it.addListener(AudioLevels); PlayerMemory.watch(context.applicationContext, it) }
        }
    }

    /** Files, and streams whose addresses are asked for when they are opened. */
    @OptIn(UnstableApi::class)
    internal fun sources(appContext: Context): DefaultMediaSourceFactory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(YouTubeMusicRepository.ANDROID_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)

        val baseDataSourceFactory = DefaultDataSource.Factory(appContext, httpFactory)
        val resolvingDataSourceFactory = ResolvingDataSource.Factory(baseDataSourceFactory) { dataSpec ->
            val resolvedUri = when {
                dataSpec.uri.scheme == "yt-hls" -> YouTubeMusicRepository.resolveHlsUriForExoPlayer(dataSpec.uri)
                dataSpec.uri.scheme == "yt" -> YouTubeMusicRepository.resolveStreamUriForExoPlayer(dataSpec.uri)
                dataSpec.uri.scheme == "sc" -> SoundCloudRepository.resolveStreamUriForExoPlayer(dataSpec.uri)
                else -> YouTubeMusicRepository.resolveStreamUriForExoPlayer(dataSpec.uri)
            }
            if (resolvedUri != dataSpec.uri) {
                dataSpec.withUri(resolvedUri)
            } else {
                dataSpec
            }
        }
        return DefaultMediaSourceFactory(resolvingDataSourceFactory).setLoadErrorHandlingPolicy(Rescue.patience)
    }

    /** What reads the songs for the player of the app. */
    internal var opens: (Context) -> Opener = ::PhoneOpener

    /** The player of the app, or the one of Media3 when the listener wants that. @param main the one which is seen and which asks for the audio focus; the other one only helps to cross over. */
    @OptIn(UnstableApi::class)
    internal fun newPlayer(context: Context, main: Boolean, sound: MixSound): Deck {
        val app = context.applicationContext
        SoundTuning.start(app)
        if (!SoundTuning.own || OwnDeck.broken != null) return ExoDeck(newExo(app, main, main, sound))
        val (bus, session) = OwnDeck.bus(app)
        val chain = OwnSound(sound, listOf(HighsSound(SoundTuning::model) { SoundTuning.highs }, EffectSound { SoundTuning.effect }), { SoundTuning.highs || SoundTuning.effect.effect != Effect.NONE }, if (main) AudioLevels::heard else null)
        return OwnDeck(app, main, chain, bus, opens(app), session) { ExoDeck(newExo(app, false, main, sound).also { it.audioSessionId = session }) }
    }

    @OptIn(UnstableApi::class)
    private fun newExo(context: Context, audioFocus: Boolean, watched: Boolean, sound: MixSound): ExoPlayer {
        val appContext = context.applicationContext
                // The bars on screen follow the main player; the second one only helps to cross over.
                val builder = ExoPlayer.Builder(appContext, AudioLevels.renderers(appContext, sound, watched))
                return builder
                    .setMediaSourceFactory(sources(appContext))
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                            .build(),
                        audioFocus
                    )
                    .setHandleAudioBecomingNoisy(audioFocus || !watched)
                    .setWakeMode(C.WAKE_MODE_NETWORK)
                    .build()
    }
}