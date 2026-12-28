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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlin.math.abs

internal var autoMixActive by mutableStateOf(false)
    private set

/** Where in the song [song] the next mix begins and ends, in milliseconds. */
internal data class MixMark(val song: String, val start: Long, val end: Long)

/** Null as long as nobody has listened to both songs. */
internal var autoMixMark by mutableStateOf<MixMark?>(null)
    private set

internal fun autoMixPreferences(context: Context) = context.getSharedPreferences("auto_mix", Context.MODE_PRIVATE)

/** Keeps the media session on the primary player. A second decoder is used only during overlap. */
@OptIn(UnstableApi::class)
internal class AutoMixEngine(private val context: Context, private val primary: Deck) : Player.Listener {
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
    private var incoming: Deck? = null
    private var index = C.INDEX_UNSET
    private val model = MixModel.of(context)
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
    /** Where the next track was seen last, and since when: a player may say that it plays while nothing comes out of it. */
    private var seenAt = -1L
    private var movedAt = 0L
    /** Only the pieces next to the mix are listened to, because the end is near. */
    private var hurried = false
    /** How long before it is heard the next track starts. */
    private var lead = LEAD
    /** How long a player takes from being told to play until it is heard, measured whenever it matters. */
    private var slow = 60f
    private var slowKnown = false
    /** How often it was not ready in time. */
    private var failed = 0
    /** When to listen to the pair of tracks, and how often that was tried. */
    private var listenAt = 0L
    private var listened = 0
    /** When to look again whether the beats fall together, and until when the next track is hurried or held back. */
    private var checkAt = 0L
    private var nudgeUntil = 0L
    private var wait = 180L
    private var baseVolume = 1f
    /** How loud the music is while a host of the radio speaks, more than 0 up to 1. Both players follow. */
    var duck = 1f
        set(value) {
            if (value == field) return
            val change = value / field
            field = value
            primary.volume = (primary.volume * change).coerceAtMost(1f)
            incoming?.let { it.volume = (it.volume * change).coerceAtMost(1f) }
        }
    private val enabled get() = RadioStation.on || prefs.getBoolean("enabled", false)
    /** Songs which came from the recommendations one after the other. */
    private var foreign = 0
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
            // What was heard of the tracks stays right wherever the slider is moved; [update] sees when other tracks are to follow.
            transitionAttempted = false
            plan = null
            failed = 0
            reset()
        } else if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && !primary.isPlaying) reset()
    }

    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
        // The listener moved the slider while the players changed places: nothing is to be put right any more.
        if (handoff && reason == Player.DISCONTINUITY_REASON_SEEK && new.positionMs != sentTo) reset()
    }

    private fun update() {
        if (handoff) {
            if (!enabled || !primary.playWhenReady || ExternalPlaybackSession.active) reset()
            return
        }
        val duration = primary.duration
        val next = primary.nextMediaItemIndex
        if (!enabled || ExternalPlaybackSession.active ||
            primary.repeatMode == Player.REPEAT_MODE_ONE || primary.playbackParameters.speed != 1f ||
            duration < (if (Breaks.isOne(primary.currentMediaItem?.mediaId)) 3000 else 8000) || next == C.INDEX_UNSET || next == primary.currentMediaItemIndex ||
            primary.volume == 0f && !autoMixActive) {
            cancelAnalysis()
            reset()
            return
        }
        // It loads, for example because the slider was moved. What was heard of the tracks stays right.
        if (!primary.isPlaying) { reset(); return }
        val remaining = duration - primary.currentPosition
        pick(remaining)
        if (picking?.isActive == true) {
            if (remaining > LISTEN) return
            // The slider was moved near the end: no time to choose any more.
            picking?.cancel()
        }
        val currentUri = primary.currentMediaItem?.localConfiguration?.uri
        val nextUri = primary.getMediaItemAt(next).localConfiguration?.uri
        val now = android.os.SystemClock.elapsedRealtime()
        // A piece of radio knows itself how it begins and ends; only the song beside it is listened to.
        val ended = Breaks[primary.currentMediaItem?.mediaId]; val begun = Breaks[primary.getMediaItemAt(next).mediaId]
        if (currentUri != null && nextUri != null && analyzedPair != (currentUri to nextUri)) {
            cancelAnalysis()
            analyzedPair = currentUri to nextUri
            // Whoever only leafs through the queue does not load every track for nothing.
            listenAt = now + (if (ended != null || begun != null) 300 else 2500)
            listened = 0
        }
        if (remaining < HURRY && !hurried && edges == null && listened > 0 && analysis?.isActive == true) {
            // The slider was moved near the end: to listen to all of it would take until there is nothing left to mix.
            analysis?.cancel()
            listened = 0
        }
        if (analysis?.isActive != true && currentUri != null && nextUri != null && listened < 3 && edges?.let { (it.first != null || ended != null) && (it.second != null || begun != null) } != true &&
            (now >= listenAt || remaining < LISTEN && listened == 0)) {
            // Early, so that a mix is ready wherever the slider is moved.
            listened++
            listenAt = now + 15_000
            val current = primary.currentMediaItem!!; val then = primary.getMediaItemAt(next)
            hurried = remaining < HURRY
            val endOf = if (hurried) (remaining / 1000 + 20).toInt() else null
            val beginOf = if (hurried) 25 else null
            analysis = analysisScope.launch {
                // What can be told at once is enough for a mix; the network then finds the beats for certain, if there is time for it.
                var quickEnd: TrackEdge? = null; var quickBegin: TrackEdge? = null
                fun quick() { if (edges == null && (quickEnd != null || ended != null) && (quickBegin != null || begun != null)) take(quickEnd to quickBegin) }
                val ending = async { if (ended != null) null else analyzer.measure(current, duration, true, model, endOf) { quickEnd = it; quick() } }
                // One after the other while there is time, so that the phone has less to do at once
                while (ending.isActive && quickEnd == null && primary.duration - primary.currentPosition > LISTEN) delay(200)
                val both = coroutineScope { val beginning = async { if (begun != null) null else analyzer.measure(then, 0, false, model, beginOf) { quickBegin = it; quick() } }; ending.await() to beginning.await() }
                take(both)
            }
        }
        // While the tracks are still being listened to there is nothing to go by, or only a guess, unless the end is near.
        if (analysis?.isActive == true && remaining > if (ended != null) ended.tail + 4000 else if (edges == null) 9_000 else 30_000) return
        val position = primary.currentPosition + outgoing.shift
        if (!autoMixActive) {
            val nextDuration = primary.currentTimeline.getWindow(next, androidx.media3.common.Timeline.Window()).durationMs
            // A track which is loaded already needs less; one which was not ready in time gets more.
            val after = position + (if (incoming?.playbackState == Player.STATE_READY) 2500 else READY) + failed * 2500
            fun make(after: Long) = if (ended != null || begun != null) planBreak(duration, ended, begun, edges, after) else planMix(duration, nextDuration, edges, model, clash, after)
            var wanted = plan ?: make(after)
            // Someone moved the slider past the beginning, or the next track was not ready in time.
            if (!running && position > wanted.start - (if (wanted.style != null) ((if (incoming == null) LEAST else minOf(LEAST, lead)) - wanted.enter).coerceAtLeast(0) else 0) + 100 && (wanted.style != null || incoming == null)) {
                failed++
                wanted = make(after + 1000)
            }
            if (incoming != null && wanted != plan) {
                // The next track was made ready for another beginning.
                if (running || index != next || incoming?.playerError != null) { reset(); transitionAttempted = false } else aim(incoming!!, wanted, position)
            }
            plan = wanted
            // Before anything was heard it is only a guess.
            if (edges != null || remaining < 15_000) autoMixMark = MixMark(primary.currentMediaItem!!.mediaId, wanted.start, wanted.start + wanted.overlap)
        }
        val mix = plan ?: return
        if (!autoMixActive && position < mix.start - 12_000 || remaining < 0) {
            reset()
            return
        }
        if (incoming == null && transitionAttempted) return
        val secondary = incoming ?: run {
            transitionAttempted = true
            index = next
            running = false
            coming = MixSound()
            SharedPlayerHolder.newPlayer(context, false, coming).also {
                incoming = it
                it.volume = primary.volume
                it.setMediaItem(primary.getMediaItemAt(next))
                aim(it, mix, position)
                it.prepare()
            }
        }
        if (next != index || secondary.playerError != null) {
            reset()
            return
        }
        if (!running) {
            if (remaining < 550 || secondary.playbackState != Player.STATE_READY) return
            // Without a run-up it is told to begin as much earlier as it usually needs.
            val early = mix.start + mix.enter - lead - position - (if (lead < 300) slow.toLong() else 0)
            if (early > 5) { wait = early.coerceAtMost(35); return }
            // It took longer to load: what it has missed is left out.
            if (early < -200 && mix.style != null && mix.start + mix.enter - position > LEAST + 100 && lead > maxOf(LEAST, mix.enter)) { aim(secondary, mix, position); return }
            running = true
            slowKnown = false
            // The sound of the next second is made now, so its knobs have to be known before it is heard.
            outgoing.script = mix.ending(match())
            checkAt = position + 450
            nudgeUntil = 0
            seenAt = -1
            movedAt = now
            secondary.play()
        }
        val there = secondary.currentPosition
        if (there != seenAt) { seenAt = there; movedAt = now }
        if (!secondary.isPlaying || now - movedAt > 800) {
            // It does not play and the ending track is about to be taken away: better no transition than a hole.
            if (stalledAt == 0L) stalledAt = position
            if (remaining < 240 || position - stalledAt > 1200) reset()
            return
        }
        stalledAt = 0
        if (!autoMixActive) {
            if (position < mix.start) { if (mix.style != null) keepTogether(secondary, mix, position); return }
            baseVolume = primary.volume / duck
            autoMixActive = true
        }
        if (mix.style != null) keepTogether(secondary, mix, position)
        if (lead < 300 && !slowKnown && there > mix.cue + 250) { slowKnown = true; slow = (slow + ((position - mix.start - mix.enter) - (there - mix.cue) / mix.speed) * .5f).coerceIn(0f, 400f) }
        if (position >= mix.start + mix.overlap || remaining < 120) {
            handoff = true
            tries = 0
            sendPrimary(secondary)
        }
    }

    private fun take(both: Pair<TrackEdge?, TrackEdge?>) {
        // Too late for a new plan: the next track is already coming in, or is about to.
        if (autoMixActive || running || edges != null && plan?.let { it.style != null && it.start - lead - primary.currentPosition < 3000 } == true) return
        val keys = listOfNotNull(both.first?.sound, both.second?.sound).filter { it.key != null && it.sure >= .5 }
        clash = keys.size == 2 && !keys[0].key!!.near(keys[1].key!!); edges = both; plan = null
    }

    /** How much louder the next track has to be to be as loud as the ending one. */
    private fun match(): Double {
        val outRms = edges?.first?.let { it.sound?.level ?: it.rms } ?: return 1.0
        val inRms = edges?.second?.let { it.sound?.level ?: it.rms } ?: return 1.0
        return if (outRms > .005 && inRms > .005) (outRms / inRms).coerceIn(.70, 1.35) else 1.0
    }

    /**
     * Makes the next track ready for [mix]. It starts silent and early: players do not start at once, and never equally late.
     * When there is little time it starts less early; but in a drop it has to run from the beginning on.
     */
    private fun aim(secondary: Deck, mix: MixPlan, position: Long) {
        lead = minOf((mix.start + mix.enter - position - 2000).coerceIn(maxOf(LEAST, mix.enter), LEAD.coerceAtLeast(mix.enter)), (mix.cue / mix.speed).toLong())
        coming.script = mix.next(match())
        secondary.seekTo(mix.cue - (lead * mix.speed).toLong())
        secondary.setPlaybackSpeed(mix.speed)
    }

    /** Puts the main player, silent, where the next track is going to be when it has found the place. */
    private fun sendPrimary(secondary: Deck) {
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
     * the current one plays, and the queue changes once, at the latest a minute before the end.
     */
    private fun pick(remaining: Long) {
        val network = model ?: return
        val current = primary.currentMediaItem ?: return
        val remote = analyzer.remote(current)
        if (pickedFor == current.mediaId || autoMixActive || !RadioStation.on && !prefs.getBoolean("pick", true)) return
        pickedFor = current.mediaId
        picking?.cancel()
        // Too late to change anything calmly, or the listener has chosen the next song.
        if (remaining < LISTEN || Breaks.isOne(current.mediaId) || primary.getMediaItemAt(primary.nextMediaItemIndex).mediaId.let { it in SharedPlayerHolder.chosen || Breaks.isOne(it) }) return
        val first = primary.currentMediaItemIndex + 1
        val songs = (first until minOf(primary.mediaItemCount, first + 60)).map { primary.getMediaItemAt(it) }.filter { it.mediaId != current.mediaId && !Breaks.isOne(it.mediaId) }
        val more = prefs.getBoolean("recommend", true) && foreign < 2
        if (songs.size < 2 && !more) return
        // Only while there is time: the edges of the pair are to be measured after that.
        val until = android.os.SystemClock.elapsedRealtime() + remaining - LISTEN - 5000
        val tones = arrayOfNulls<TrackTone>(songs.size)
        // A song from the network is loaded for this, so only where that costs nothing, and only a few of them. What was heard is remembered.
        val free = context.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == false
        var loads = 0
        fun allowed(song: androidx.media3.common.MediaItem) = !analyzer.remote(song) || analyzer.knows(song) || free && loads++ < STREAMS
        picking = analysisScope.launch {
            // Whoever only leafs through the queue does not load anything.
            if (remote) delay(4000)
            val now = (if (allowed(current)) analyzer.tone(current, network) else null)?.takeIf { it.bpm != null } ?: return@launch
            // The slider may be moved near the end meanwhile. This is remembered.
            if (!remote) analyzer.measure(current, primary.duration, true, network)
            for ((i, song) in songs.withIndex()) {
                if (i > 1 && android.os.SystemClock.elapsedRealtime() > until) break
                if (allowed(song)) tones[i] = analyzer.tone(song, network)
            }
            val own = pickNext(now, tones.toList(), network)
            // Nothing in the queue goes with it beat to beat: something from outside may.
            val guest = if (more && (own == null || !together(now, tones[own]!!))) recommended(current, now, network, free, until) else null
            val best = guest?.id ?: songs.getOrNull(own ?: return@launch)?.mediaId ?: return@launch
            // The queue could have changed meanwhile.
            val place = primary.currentMediaItemIndex + 1
            if (primary.currentMediaItem?.mediaId != current.mediaId || primary.shuffleModeEnabled || autoMixActive || ExternalPlaybackSession.active || !enabled ||
                place >= primary.mediaItemCount || primary.getMediaItemAt(place).mediaId.let { it in SharedPlayerHolder.chosen || Breaks.isOne(it) }) return@launch
            if (guest != null) {
                foreign++
                Recommended.taken[guest.id] = guest
                primary.addMediaItem(place, guest.toMediaItem())
                return@launch
            }
            foreign = 0
            val from = (place until primary.mediaItemCount).firstOrNull { primary.getMediaItemAt(it).mediaId == best } ?: return@launch
            if (from != place) primary.moveMediaItem(from, place)
        }
    }

    /**
     * A song which is not in the queue and goes with [now] beat to beat: from the phone, and where the network costs nothing from what YouTube Music and
     * SoundCloud recommend after this one. The first good one is taken, so that no more is loaded than needed.
     */
    private suspend fun recommended(current: androidx.media3.common.MediaItem, now: TrackTone, network: MixModel, free: Boolean, until: Long): com.lormusic.app.model.Song? {
        val here = (0 until primary.mediaItemCount).map { primary.getMediaItemAt(it).mediaId }.toSet()
        val own = Recommended.library.filter { it.id !in here && it.isLocal && it.durationMs in 75_000..600_000 }.shuffled().map { it to it.toMediaItem() }.sortedByDescending { analyzer.knows(it.second) }
        // What was heard before is known at once, however many they are; of the others only some are listened to.
        val known = own.filter { analyzer.knows(it.second) }
        val tones = known.map { analyzer.tone(it.second, network) }
        pickNext(now, tones, network)?.takeIf { together(now, tones[it]!!) }?.let { return known[it].first }
        val strangers = own.drop(known.size).take(STREAMS) + (if (free) Recommended.after(current).filter { it.id !in here }.take(STREAMS).map { it to it.toMediaItem() } else emptyList())
        for ((song, item) in strangers) {
            if (android.os.SystemClock.elapsedRealtime() > until) return null
            if (analyzer.tone(item, network)?.let { together(now, it) } == true) return song
        }
        return null
    }

    /** Whether the next song is still being chosen. */
    val choosing get() = picking?.isActive == true

    /** Whether two tracks are being mixed, or are about to be: then nothing in the queue may be moved. */
    val busy get() = autoMixActive || handoff || running || incoming != null

    /** Tempo and key of a song which was listened to before. @param learn whether to listen to it now, when it costs nothing. */
    suspend fun tone(item: androidx.media3.common.MediaItem, learn: Boolean = false): TrackTone? = model?.let { if (analyzer.knows(item) || learn && (free || !analyzer.remote(item))) analyzer.tone(item, it) else null }
    fun remote(item: androidx.media3.common.MediaItem) = analyzer.remote(item)
    /** Whether the network costs nothing now. */
    val free get() = context.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == false
    /** The best moments of a song, heard with the ears of AutoMix. */
    suspend fun spots(finder: Teasers, item: androidx.media3.common.MediaItem, length: Long, part: Boolean): Spots? = finder.find(item, length, analyzer::ears, part)

    /**
     * Where a host may speak for [length] ms around the next mix, not before [after]. Null as long as there is no plan for it.
     * @param anchor a moment of what is said which belongs on the first beat of a bar, because it is sung.
     */
    fun talkAt(length: Long, after: Long, anchor: Double? = null): Moment? {
        val mix = plan ?: return null
        val best = talkMoment(length, mix, edges?.first?.sound, edges?.second?.sound, after)
        val tempo = edges?.first?.sound?.tempo?.takeIf { anchor != null } ?: return best
        // As long as the ending song is heard the beats of the next one fall on its own.
        val latest = (mix.start + mix.overlap - 4 * tempo.period * 2).coerceAtLeast(after.toDouble()); val bar = tempo.period * 4
        val wanted = minOf(best.here.toDouble(), latest) + anchor!!
        var first = tempo.bar + kotlin.math.round((wanted - tempo.bar) / bar) * bar - anchor
        while (first < after) first += bar
        return Moment(first.toLong(), best.there + (first - best.here).toLong())
    }

    /** Whether there is so little music around the next mix that a voice would stand there alone for [length] ms. */
    fun quietAt(length: Long): Boolean {
        val mix = plan ?: return false; val out = edges?.first?.sound ?: return false; val next = edges?.second?.sound ?: return false
        val at = talkMoment(length, mix, out, next, 0); val end = mix.start + mix.overlap; val span = 1000.0
        return (0 until (length / span).toInt()).map { i -> maxOf(if (at.here + i * span < end) out.loudAt(at.here + i * span, span) else 0.0, if (at.here + i * span > mix.start + mix.enter) next.loudAt(at.there + i * span, span) else 0.0) }.average() < .3
    }

    /** Hurries the next track or holds it back until its beats fall on those of the ending one. */
    private fun keepTogether(secondary: Deck, mix: MixPlan, position: Long) {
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
                primary.volume = baseVolume * share * duck
                secondary.volume = baseVolume * (1 - share) * duck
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
                    // Two decks on one bus know where they are to the sample.
                    if (abs(ahead) <= (if (primary is OwnDeck) 2 else 8) || tries >= 4 || !secondary.isPlaying) swapAt = now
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
        if (autoMixActive) primary.volume = baseVolume * duck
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
        clash = false
        failed = 0
        hurried = false
        autoMixMark = null
    }

    private companion object {
        /** So long before the end of a track the next one has to be known, and is listened to at once, in milliseconds. */
        const val LISTEN = 70_000L
        /** When less than that is left, only what is near the mix is listened to. */
        const val HURRY = 40_000L
        /** So many songs from the network are listened to for choosing the next one. */
        const val STREAMS = 8
        /** The next track plays unheard for so long before it comes in. */
        const val LEAD = 4000L
        /** The same when there is little time. */
        const val LEAST = 1300L
        /** The least time to prepare a transition. */
        const val READY = 3500L
    }

    fun close() {
        analysisScope.cancel()
        autoMixMark = null
        analyzer.close()
        handler.removeCallbacks(tick)
        primary.removeListener(this)
        audioManager?.unregisterAudioDeviceCallback(devices)
        reset()
    }
}
