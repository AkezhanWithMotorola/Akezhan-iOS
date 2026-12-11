package com.lormusic.app.service

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal var autoMixActive by mutableStateOf(false)
    private set

internal fun autoMixPreferences(context: Context) = context.getSharedPreferences("auto_mix", Context.MODE_PRIVATE)

/** Keeps the media session on the primary player. A second decoder is used only during overlap. */
@OptIn(UnstableApi::class)
internal class AutoMixEngine(private val context: Context, private val primary: ExoPlayer) : Player.Listener {
    private val handler = Handler(primary.applicationLooper)
    private val prefs = autoMixPreferences(context)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = reset()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = reset()
    }
    private val analysisScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val analyzer = TrackAnalyzer(context)
    private var analysis: Job? = null
    private var analyzedPair: Pair<android.net.Uri, android.net.Uri>? = null
    private var edges: Pair<TrackEdge?, TrackEdge?>? = null
    private var transitionAttempted = false
    private var incoming: ExoPlayer? = null
    private var index = C.INDEX_UNSET
    private var start = 0L
    private var baseVolume = 1f
    private var levelMatch = 1.0
    private var handoff = false
    private val tick = object : Runnable {
        override fun run() {
            runCatching { update() }.onFailure { reset() }
            handler.postDelayed(this, if (autoMixActive) 35 else 180)
        }
    }

    init {
        primary.addListener(this)
        audioManager?.registerAudioDeviceCallback(devices, handler)
        handler.post(tick)
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (handoff) {
            if (!primary.playWhenReady || events.containsAny(Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) reset()
            return
        }
        if (events.containsAny(
                Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED
            )) {
            transitionAttempted = false
            cancelAnalysis()
            reset()
        } else if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && !primary.isPlaying) reset()
    }

    private fun update() {
        if (handoff) {
            if (!prefs.getBoolean("enabled", false) || !primary.playWhenReady || ExternalPlaybackSession.active) reset()
            return
        }
        val duration = primary.duration
        val next = primary.nextMediaItemIndex
        if (!prefs.getBoolean("enabled", false) || ExternalPlaybackSession.active || !primary.isPlaying ||
            primary.repeatMode == Player.REPEAT_MODE_ONE || primary.playbackParameters.speed != 1f ||
            duration < 8000 || next == C.INDEX_UNSET || next == primary.currentMediaItemIndex ||
            primary.volume == 0f && !autoMixActive) {
            cancelAnalysis()
            reset()
            return
        }
        val remaining = duration - primary.currentPosition
        val currentUri = primary.currentMediaItem?.localConfiguration?.uri
        val nextUri = primary.getMediaItemAt(next).localConfiguration?.uri
        if (remaining in 0..22_000 && currentUri != null && nextUri != null && analyzedPair != (currentUri to nextUri)) {
            cancelAnalysis()
            analyzedPair = currentUri to nextUri
            analysis = analysisScope.launch {
                edges = analyzer.measure(currentUri, true) to analyzer.measure(nextUri, false)
            }
        }
        val overlap = planOverlap(duration, edges)
        if (remaining > overlap + 3500 || remaining < 0) {
            reset()
            return
        }
        if (incoming == null && transitionAttempted) return
        val secondary = incoming ?: run {
            transitionAttempted = true
            index = next
            SharedPlayerHolder.newPlayer(context, false).also {
                incoming = it
                it.volume = 0f
                it.setMediaItem(primary.getMediaItemAt(next))
                it.prepare()
            }
        }
        if (next != index || secondary.playerError != null) {
            reset()
            return
        }
        if (!autoMixActive) {
            if (remaining !in 550..overlap || secondary.playbackState != Player.STATE_READY) return
            baseVolume = primary.volume
            val outgoingRms = edges?.first?.rms
            val incomingRms = edges?.second?.rms
            levelMatch = if (outgoingRms != null && incomingRms != null && outgoingRms > .005 && incomingRms > .005) {
                (outgoingRms / incomingRms).coerceIn(.70, 1.35)
            } else 1.0
            start = primary.currentPosition
            autoMixActive = true
            secondary.play()
        }
        if (!secondary.isPlaying) {
            if (remaining < 240) reset()
            return
        }
        val fraction = ((primary.currentPosition - start).toDouble() / (duration - start - 180).coerceAtLeast(1)).coerceIn(0.0, 1.0)
        // Extra headroom at the middle of the curve bounds the sum to the primary volume.
        val angle = fraction * PI / 2
        val fadeOut = cos(angle)
        val fadeIn = sin(angle) * (1.0 + (levelMatch - 1.0) * (1.0 - fraction))
        val headroom = (fadeOut + fadeIn).coerceAtLeast(1.0)
        primary.volume = (baseVolume * fadeOut / headroom).toFloat()
        secondary.volume = (baseVolume * fadeIn / headroom).toFloat()
        if (fraction >= 1.0) {
            val target = secondary.currentPosition
            handoff = true
            try {
                primary.seekTo(next, target)
                // Keep the prebuffered decoder playing while the session decoder seeks.
                handler.postDelayed(handoffTick, 35)
            } catch (error: RuntimeException) {
                reset()
            }
        }
    }

    private val handoffTick = object : Runnable {
        private var attempts = 0
        override fun run() {
            if (!handoff) { attempts = 0; return }
            if (!primary.playWhenReady || primary.currentMediaItemIndex != index || primary.isPlaying || ++attempts >= 30) {
                attempts = 0
                transitionAttempted = false
                cancelAnalysis()
                reset()
            } else handler.postDelayed(this, 35)
        }
    }

    private fun reset() {
        handler.removeCallbacks(handoffTick)
        handoff = false
        incoming?.release()
        incoming = null
        index = C.INDEX_UNSET
        if (autoMixActive) primary.volume = baseVolume
        autoMixActive = false
    }

    private fun cancelAnalysis() {
        analysis?.cancel()
        analysis = null
        analyzedPair = null
        edges = null
    }

    fun close() {
        analysisScope.cancel()
        handler.removeCallbacks(tick)
        primary.removeListener(this)
        audioManager?.unregisterAudioDeviceCallback(devices)
        reset()
    }
}
