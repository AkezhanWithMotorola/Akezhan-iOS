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
import kotlin.math.abs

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
    private val outgoing = SharedPlayerHolder.sound
    private var coming = MixSound()
    private var plan: MixPlan? = null
    /** Looks for the song to follow the one which plays now. */
    private var picking: Job? = null
    private var pickedFor: String? = null
    private var clash = false
    /** The next track plays already, without being heard yet. */
    private var running = false
    private var stalledAt = 0L
    /** When to look again whether the beats fall together, and until when the next track is hurried or held back. */
    private var checkAt = 0L
    private var nudgeUntil = 0L
    private var wait = 180L
    private var baseVolume = 1f
    private var handoff = false
    /** The main player takes the next track over: where it was sent, when, how long it usually takes to begin, and when to look how far apart they are. */
    private var sentTo = 0L
    private var sentAt = 0L
    private var lag = 150L
    private var tries = 0
    private var lookAt = 0L
    private var swapAt = 0L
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

    /** A stream which tells more about itself while it loads is still the same queue. */
    private var queueChanged = false
    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) { if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) queueChanged = true }

    override fun onEvents(player: Player, events: Player.Events) {
        val queue = queueChanged
        queueChanged = false
        if (handoff) {
            if (!primary.playWhenReady || queue || events.containsAny(
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)) reset()
            return
        }
        if (queue || events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED
            )) {
            transitionAttempted = false
            cancelAnalysis()
            reset()
        } else if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && !primary.isPlaying) reset()
    }

    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
        // The listener moved the slider while the players changed places: nothing is to be put right any more.
        if (handoff && reason == Player.DISCONTINUITY_REASON_SEEK && new.positionMs != sentTo) reset()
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
        if (remaining in 0..LISTEN && currentUri != null && nextUri != null && analyzedPair != (currentUri to nextUri)) {
            cancelAnalysis()
            analyzedPair = currentUri to nextUri
            val now = primary.currentMediaItem!!; val then = primary.getMediaItemAt(next)
            analysis = analysisScope.launch {
                val both = analyzer.measure(now, duration, true, model) to analyzer.measure(then, 0, false, model)
                val keys = listOfNotNull(both.first?.sound, both.second?.sound).filter { it.key != null && it.sure >= .5 }
                clash = keys.size == 2 && !keys[0].key!!.near(keys[1].key!!)
                // Too late for a new plan: the next track is already coming in.
                if (!autoMixActive) { edges = both; plan = null }
            }
        }
        // While the tracks are still being listened to there is nothing to go by, unless the end is near.
        if (analysis?.isActive == true && remaining > 20_000) return
        val position = primary.currentPosition + outgoing.shift
        if (!autoMixActive) {
            val nextDuration = primary.currentTimeline.getWindow(next, androidx.media3.common.Timeline.Window()).durationMs
            var wanted = plan ?: planMix(duration, nextDuration, edges, model, clash, position + READY)
            // Someone moved the slider past the beginning, or the next track was not ready in time.
            if (position > wanted.start + 300 && (wanted.style != null || incoming == null)) wanted = planMix(duration, nextDuration, edges, model, clash, position + READY)
            if (incoming != null && wanted != plan) {
                // The next track was made ready for another beginning.
                reset()
                transitionAttempted = false
            }
            plan = wanted
        }
        val mix = plan ?: return
        if (!autoMixActive && position < mix.start - 12_000 || remaining < 0) {
            reset()
            return
        }
        if (incoming == null && transitionAttempted) return
        // It starts silent and early: players do not start at once, and never equally late.
        val lead = minOf(LEAD, (mix.cue / mix.speed).toLong())
        val outRms = edges?.first?.let { it.sound?.level ?: it.rms }; val inRms = edges?.second?.let { it.sound?.level ?: it.rms }
        val match = if (outRms != null && inRms != null && outRms > .005 && inRms > .005) (outRms / inRms).coerceIn(.70, 1.35) else 1.0
        val secondary = incoming ?: run {
            transitionAttempted = true
            index = next
            running = false
            coming = MixSound().apply { script = mix.next(match) }
            SharedPlayerHolder.newPlayer(context, false, coming).also {
                incoming = it
                it.volume = primary.volume
                it.setMediaItem(primary.getMediaItemAt(next), mix.cue - (lead * mix.speed).toLong())
                it.setPlaybackSpeed(mix.speed)
                it.prepare()
            }
        }
        if (next != index || secondary.playerError != null) {
            reset()
            return
        }
        if (!running) {
            if (remaining < 550 || secondary.playbackState != Player.STATE_READY) return
            val early = mix.start + mix.enter - lead - position
            if (early > 5) { wait = early.coerceAtMost(35); return }
            running = true
            // The sound of the next second is made now, so its knobs have to be known before it is heard.
            outgoing.script = mix.ending(match)
            checkAt = position + 450
            nudgeUntil = 0
            secondary.play()
        }
        if (!secondary.isPlaying) {
            // It does not play and the ending track is about to be taken away: better no transition than a hole.
            if (stalledAt == 0L) stalledAt = position
            if (remaining < 240 || position - stalledAt > 1200) reset()
            return
        }
        stalledAt = 0
        if (!autoMixActive) {
            if (position < mix.start) { if (mix.style != null) keepTogether(secondary, mix, position); return }
            baseVolume = primary.volume
            autoMixActive = true
        }
        if (mix.style != null) keepTogether(secondary, mix, position)
        if (position >= mix.start + mix.overlap || remaining < 120) {
            handoff = true
            tries = 0
            sendPrimary(secondary)
        }
    }

    /** Puts the main player, silent, where the next track is going to be when it has found the place. */
    private fun sendPrimary(secondary: ExoPlayer) {
        val shift = coming.shift
        secondary.setPlaybackSpeed(1f)
        try {
            primary.volume = 0f
            outgoing.script = null
            sentTo = (secondary.currentPosition + shift + lag).coerceAtLeast(0)
            sentAt = android.os.SystemClock.elapsedRealtime()
            lookAt = 0
            swapAt = 0
            primary.seekTo(index, sentTo)
            handler.removeCallbacks(handoffTick)
            handler.postDelayed(handoffTick, 35)
        } catch (_: RuntimeException) {
            reset()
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
        if (remaining < LISTEN || primary.getMediaItemAt(primary.nextMediaItemIndex).mediaId in SharedPlayerHolder.chosen) return
        val first = primary.currentMediaItemIndex + 1
        val songs = (first until minOf(primary.mediaItemCount, first + 60)).map { primary.getMediaItemAt(it) }.filter { it.mediaId != current.mediaId }
        if (songs.size < 2) return
        // Only while there is time: the edges of the pair are to be measured after that.
        val until = android.os.SystemClock.elapsedRealtime() + remaining - LISTEN - 5000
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

    /** Hurries the next track or holds it back until its beats fall on those of the ending one. */
    private fun keepTogether(secondary: ExoPlayer, mix: MixPlan, position: Long) {
        val fraction = (position - mix.start).toDouble() / mix.overlap
        val silent = position < mix.start + mix.enter - 300
        // At the end the next track returns to its own tempo in small steps.
        val calm = if (fraction < .88) mix.speed else mix.speed + (1f - mix.speed) * (((fraction - .88) / .12 * 6).toInt() / 6f).coerceIn(0f, 1f)
        if (position < nudgeUntil) return
        if (position >= checkAt && fraction < .8) {
            checkAt = position + 1600
            val late = mixDrift(secondary.currentPosition + coming.shift, position, mix.start, mix)
            if (abs(late) > 10) {
                // Nobody hears it yet: it can be done quickly.
                val most = if (silent) .25 else .04
                val push = (late / 500.0).coerceIn(-most, most)
                nudgeUntil = position + (late / push).toLong()
                checkAt = nudgeUntil + 900
                secondary.setPlaybackSpeed((mix.speed * (1 + push)).toFloat())
                return
            }
        }
        if (abs(secondary.playbackParameters.speed - calm) > .0005f) secondary.setPlaybackSpeed(calm)
    }

    /** The next track goes on in the second player until the main one plays the very same moment of it. */
    private val handoffTick = object : Runnable {
        override fun run() {
            if (!handoff) return
            val secondary = incoming
            val now = android.os.SystemClock.elapsedRealtime()
            if (secondary == null || !primary.playWhenReady || primary.currentMediaItemIndex != index || primary.playerError != null || secondary.playerError != null || now - sentAt > 12_000) return finish()
            if (swapAt > 0) {
                val share = ((now - swapAt) / 60f).coerceIn(0f, 1f)
                primary.volume = baseVolume * share
                secondary.volume = baseVolume * (1 - share)
                if (share >= 1f) finish() else handler.postDelayed(this, 12)
                return
            }
            if (!primary.isPlaying) lookAt = 0
            // The clock of a player is only right some time after it has begun, and a change of speed is heard only after what is in its buffer.
            else if (lookAt == 0L) lookAt = now + 400
            else if (now >= lookAt) {
                if (primary.playbackParameters.speed != 1f) { primary.setPlaybackSpeed(1f); lookAt = now + 900 }
                else {
                    val ahead = primary.currentPosition + outgoing.shift - secondary.currentPosition - coming.shift
                    if (tries == 0) lag = (lag - ahead).coerceIn(0, 1500)
                    if (abs(ahead) <= 8 || tries >= 4 || !secondary.isPlaying) swapAt = now
                    else if (abs(ahead) > 500) { tries++; return sendPrimary(secondary) }
                    else {
                        // Still silent, so it may run faster or slower for a moment.
                        tries++
                        val time = maxOf(300L, abs(ahead) * 5)
                        primary.setPlaybackSpeed(1f - ahead / time.toFloat())
                        lookAt = now + time
                    }
                }
            }
            handler.postDelayed(this, 35)
        }

        private fun finish() {
            transitionAttempted = false
            cancelAnalysis()
            reset()
        }
    }

    private fun reset() {
        handler.removeCallbacks(handoffTick)
        val changing = handoff
        handoff = false
        incoming?.release()
        incoming = null
        index = C.INDEX_UNSET
        if (autoMixActive) primary.volume = baseVolume
        if (changing && primary.playbackParameters.speed != 1f) primary.setPlaybackSpeed(1f)
        outgoing.script = null
        running = false
        stalledAt = 0
        autoMixActive = false
    }

    private fun cancelAnalysis() {
        analysis?.cancel()
        analysis = null
        analyzedPair = null
        edges = null
        plan = null
    }

    private companion object {
        /** How long before its end a track and the one after it are listened to, in milliseconds. */
        const val LISTEN = 110_000L
        /** The next track plays unheard for so long before it comes in. */
        const val LEAD = 4000L
        /** The least time to prepare another transition. */
        const val READY = 6500L
    }

    fun close() {
        analysisScope.cancel()
        handler.removeCallbacks(tick)
        primary.removeListener(this)
        audioManager?.unregisterAudioDeviceCallback(devices)
        reset()
    }
}
