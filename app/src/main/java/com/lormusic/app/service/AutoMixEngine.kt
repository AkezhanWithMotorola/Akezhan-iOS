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
import kotlin.math.pow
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
    private val model = runCatching { MixModel(org.json.JSONObject(context.assets.open(MixModel.FILE).bufferedReader().use { it.readText() })) }
        .onFailure { android.util.Log.w("AutoMix", "No model, tracks only fade", it) }.getOrNull()
    private val outgoingBass = SharedPlayerHolder.bass
    private var incomingBass = BassCut()
    private var plan: MixPlan? = null
    /** Looks for the song to follow the one which plays now. */
    private var picking: Job? = null
    private var pickedFor: String? = null
    private var clash = false
    private var start = 0L
    /** When to look again whether the beats fall together, and until when the next track is hurried or held back. */
    private var checkAt = 0L
    private var nudgeUntil = 0L
    private var wait = 180L
    private var baseVolume = 1f
    private var levelMatch = 1.0
    private var handoff = false
    private val tick = object : Runnable {
        override fun run() {
            wait = 0
            runCatching { update() }.onFailure { reset() }
            handler.postDelayed(this, if (wait > 0) wait else if (autoMixActive || incoming != null) 35 else 180)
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
        pick(remaining)
        if (picking?.isActive == true) return
        val currentUri = primary.currentMediaItem?.localConfiguration?.uri
        val nextUri = primary.getMediaItemAt(next).localConfiguration?.uri
        if (remaining in 0..80_000 && currentUri != null && nextUri != null && analyzedPair != (currentUri to nextUri)) {
            cancelAnalysis()
            analyzedPair = currentUri to nextUri
            analysis = analysisScope.launch {
                val both = analyzer.measure(currentUri, true, model) to analyzer.measure(nextUri, false, model)
                val keys = model?.let { listOf(analyzer.tone(currentUri, it), analyzer.tone(nextUri, it)) }.orEmpty().filterNotNull().filter { it.known }
                clash = keys.size == 2 && !keys[0].key!!.near(keys[1].key!!)
                // Too late for a new plan: the next track is already coming in.
                if (!autoMixActive) { edges = both; plan = null }
            }
        }
        val position = primary.currentPosition
        if (!autoMixActive) {
            val nextDuration = primary.currentTimeline.getWindow(next, androidx.media3.common.Timeline.Window()).durationMs
            var wanted = plan ?: planMix(duration, nextDuration, edges, model, clash)
            // Someone moved the slider past the beginning: the tracks still fade into each other.
            if (wanted.matched && position > wanted.start + 300) wanted = planMix(duration, nextDuration, edges, null)
            if (incoming != null && wanted != plan) {
                // The next track was made ready for another beginning.
                reset()
                transitionAttempted = false
            }
            plan = wanted
        }
        val mix = plan ?: return
        if (!autoMixActive && position < mix.start - 5000 || remaining < 0) {
            reset()
            return
        }
        if (incoming == null && transitionAttempted) return
        val secondary = incoming ?: run {
            transitionAttempted = true
            index = next
            incomingBass = BassCut().apply { if (mix.matched) amount = 1f }
            SharedPlayerHolder.newPlayer(context, false, incomingBass).also {
                incoming = it
                it.volume = 0f
                it.setMediaItem(primary.getMediaItemAt(next), mix.cue)
                it.setPlaybackSpeed(mix.speed)
                it.prepare()
            }
        }
        if (next != index || secondary.playerError != null) {
            reset()
            return
        }
        if (!autoMixActive) {
            if (remaining < 550 || secondary.playbackState != Player.STATE_READY) return
            val early = mix.start - position
            if (early > 5) { wait = early.coerceAtMost(35); return }
            baseVolume = primary.volume
            val outgoingRms = edges?.first?.rms
            val incomingRms = edges?.second?.rms
            levelMatch = if (outgoingRms != null && incomingRms != null && outgoingRms > .005 && incomingRms > .005) {
                (outgoingRms / incomingRms).coerceIn(.70, 1.35)
            } else 1.0
            // With beats to match the count goes from the beat, not from the moment the timer fired.
            start = if (mix.matched) mix.start else position
            checkAt = position + 450
            nudgeUntil = 0
            autoMixActive = true
            secondary.play()
        }
        if (!secondary.isPlaying) {
            if (remaining < 240) reset()
            return
        }
        val length = if (mix.matched) mix.overlap else (mix.start + mix.overlap - start).coerceAtMost(duration - start - 180)
        val fraction = ((position - start).toDouble() / length.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        if (mix.matched) {
            keepTogether(secondary, mix, position, fraction)
        }
        val quarter = PI / 2
        val style = mix.style
        val faders = style?.at(fraction)
        if (faders != null) {
            outgoingBass.amount = (1 - faders.outBass).toFloat()
            incomingBass.amount = (1 - faders.inBass).toFloat()
        }
        val fadeOut = faders?.out ?: cos(fraction * quarter)
        val fadeIn = (faders?.into ?: sin(fraction * quarter)) * (1.0 + (levelMatch - 1.0) * (1.0 - fraction))
        // Two tracks at once are louder than one. A plain fade never exceeds the volume of the player; when the beats are
        // matched only one bass is left, so a little more is safe.
        val headroom = (fadeOut + fadeIn).coerceAtLeast(1.0).let { if (style != null) it.pow(.8) else it }
        primary.volume = (baseVolume * fadeOut / headroom).toFloat()
        secondary.volume = (baseVolume * fadeIn / headroom).toFloat()
        if (fraction >= 1.0) {
            val target = secondary.currentPosition
            handoff = true
            try {
                // The ending track is silent by now, and the next one must have its bass from the first sample.
                outgoingBass.amount = 0f
                primary.seekTo(next, target)
                // Keep the prebuffered decoder playing while the session decoder seeks.
                handler.postDelayed(handoffTick, 35)
            } catch (error: RuntimeException) {
                reset()
            }
        }
    }

    /**
     * Puts the most fitting song of the queue next: the same key, as fast or faster. Songs are measured one by one while
     * the current one plays, and the queue changes once, at the latest a minute and a half before the end.
     */
    private fun pick(remaining: Long) {
        val network = model ?: return
        val current = primary.currentMediaItem ?: return
        if (pickedFor == current.mediaId || autoMixActive || !prefs.getBoolean("pick", true)) return
        pickedFor = current.mediaId
        picking?.cancel()
        // Too late to change anything calmly, or the listener has chosen the next song.
        if (remaining < 45_000 || primary.getMediaItemAt(primary.nextMediaItemIndex).mediaId in SharedPlayerHolder.chosen) return
        val first = primary.currentMediaItemIndex + 1
        val songs = (first until minOf(primary.mediaItemCount, first + 60)).map { primary.getMediaItemAt(it) }.filter { it.mediaId != current.mediaId }
        if (songs.size < 2) return
        // Only while there is time: the edges of the pair are to be measured after that.
        val until = android.os.SystemClock.elapsedRealtime() + remaining - 85_000
        val tones = arrayOfNulls<TrackTone>(songs.size)
        picking = analysisScope.launch {
            val now = analyzer.tone(current.localConfiguration?.uri ?: return@launch, network)?.takeIf { it.known } ?: return@launch
            for ((i, song) in songs.withIndex()) {
                if (i > 1 && android.os.SystemClock.elapsedRealtime() > until) break
                tones[i] = song.localConfiguration?.uri?.let { analyzer.tone(it, network) }
            }
            val best = songs[pickNext(now, tones.toList(), network) ?: return@launch].mediaId
            // The queue could have changed meanwhile.
            val place = primary.currentMediaItemIndex + 1
            if (primary.currentMediaItem?.mediaId != current.mediaId || primary.shuffleModeEnabled || autoMixActive || ExternalPlaybackSession.active || !prefs.getBoolean("enabled", false) ||
                place >= primary.mediaItemCount || primary.getMediaItemAt(place).mediaId in SharedPlayerHolder.chosen) return@launch
            val from = (place until primary.mediaItemCount).firstOrNull { primary.getMediaItemAt(it).mediaId == best } ?: return@launch
            if (from != place) primary.moveMediaItem(from, place)
        }
    }

    /** Players do not start at once, and never equally late. While the next track is still quiet it is hurried or held back. */
    private fun keepTogether(secondary: ExoPlayer, mix: MixPlan, position: Long, fraction: Double) {
        // At the end the next track returns to its own tempo in small steps.
        val calm = if (fraction < .8) mix.speed else mix.speed + (1f - mix.speed) * (((fraction - .8) * 5 * 6).toInt() / 6f).coerceIn(0f, 1f)
        if (position < nudgeUntil) return
        if (position >= checkAt && fraction < .6) {
            checkAt = position + 1600
            val late = mixDrift(secondary.currentPosition, position, start, mix)
            if (kotlin.math.abs(late) > 12) {
                val push = (late / 700.0).coerceIn(-.05, .05)
                nudgeUntil = position + (late / push).toLong()
                checkAt = nudgeUntil + 900
                secondary.setPlaybackSpeed((mix.speed * (1 + push)).toFloat())
                return
            }
        }
        if (kotlin.math.abs(secondary.playbackParameters.speed - calm) > .0005f) secondary.setPlaybackSpeed(calm)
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
        outgoingBass.amount = 0f
        autoMixActive = false
    }

    private fun cancelAnalysis() {
        analysis?.cancel()
        analysis = null
        analyzedPair = null
        edges = null
        plan = null
    }

    fun close() {
        analysisScope.cancel()
        handler.removeCallbacks(tick)
        primary.removeListener(this)
        audioManager?.unregisterAudioDeviceCallback(devices)
        reset()
    }
}
