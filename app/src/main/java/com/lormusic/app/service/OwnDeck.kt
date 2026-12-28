package com.lormusic.app.service

import android.content.Context
import android.media.AudioDeviceInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.akezhan.media.Address
import com.akezhan.media.Bus
import com.akezhan.media.Decoder
import com.akezhan.media.FileSource
import com.akezhan.media.Item
import com.akezhan.media.NetSource
import com.akezhan.media.Phase
import com.akezhan.media.PhoneDecoder
import com.akezhan.media.PhoneSpeaker
import com.akezhan.media.Track
import com.akezhan.phone.Focus
import com.akezhan.phone.Sounds
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.lormusic.app.data.SoundCloudRepository
import com.lormusic.app.data.YouTubeMusicRepository
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Opens what an address stands for; null for what the player of the app leaves to Media3 at once. The answer itself is asked for on the thread of the decoder. */
internal fun interface Opener { fun open(item: MediaItem): Opened? }
/** @param stop ends what [make] may be waiting for. @param net whether it comes over the network. */
internal class Opened(val net: Boolean, val stop: () -> Unit, val make: () -> Decoder)

/** Files and other apps through the kernel, songs of the services over the network. */
internal class PhoneOpener(context: Context) : Opener {
    private val app = context.applicationContext
    override fun open(item: MediaItem): Opened? {
        val local = item.localConfiguration ?: return null; val uri = local.uri
        // A playlist of small pieces: Media3 puts them together.
        if (local.mimeType == MimeTypes.APPLICATION_M3U8 || uri.scheme == "yt-hls" || uri.scheme != "sc" && uri.path?.endsWith(".m3u8") == true) return null
        return when (uri.scheme) {
            null, "file" -> uri.path?.let { p -> Opened(false, {}) { PhoneDecoder.make(FileSource.makePath(p)) } }
            "content" -> Opened(false, {}) { PhoneDecoder.make(FileSource.makeNumberName(Sounds.file(app, uri.toString()), "content")) }
            "http", "https", "yt", "sc" -> {
                var net: NetSource? = null; var stopped = false; val lock = Any()
                Opened(true, { synchronized(lock) { stopped = true; net }?.close() }) {
                    var asked = 0
                    val source = NetSource.makePathFind(File(app.cacheDir, "bus-${number.incrementAndGet()}.part").path) { Address.makeUrlAgent(find(uri, asked++ > 0), YouTubeMusicRepository.ANDROID_USER_AGENT) }
                    synchronized(lock) { net = source; if (stopped) source.close() }
                    runCatching { PhoneDecoder.make(source) }.onFailure { source.close() }.getOrThrow()
                }
            }
            else -> null
        }
    }

    private fun find(uri: Uri, again: Boolean): String = when (uri.scheme) {
        "yt" -> { if (again) YouTubeMusicRepository.forgetStream(uri.toString().removePrefix("yt://")); YouTubeMusicRepository.resolveStreamUriForExoPlayer(uri).toString() }
        // Most songs there can be had as one file, too; the others go to Media3.
        "sc" -> SoundCloudRepository.resolveStreamUriForExoPlayer(Uri.parse("sc://" + uri.schemeSpecificPart.removePrefix("//").substringBefore("."))).toString()
        else -> uri.toString()
    }
    private companion object { val number = AtomicInteger() }
}

/**
 * The player of the app: the queue is here, the sound is made by the bus in src/main/media, which is Swift. What it cannot read, or what breaks, goes to [spare], a player of Media3 which is made
 * only then; so a song is never lost, and [Rescue] hears of the same errors as before. Main thread only.
 * @param focus asks for the right to be heard and obeys the phone; the second deck of a mix does not.
 */
@OptIn(UnstableApi::class)
internal class OwnDeck(private val context: Context, private val focus: Boolean, chain: com.akezhan.media.SoundChain?, private val bus: Bus, private val opener: Opener, override val audioSessionId: Int, private val spare: () -> Deck?) :
    SimpleBasePlayer(Looper.getMainLooper()), Deck {

    private class Entry(val uid: Any, var item: MediaItem) { var duration = C.TIME_UNSET; var net = false; var data: MediaItemData? = null }

    private val handler = Handler(Looper.getMainLooper())
    private val track = Track.makeBus(bus).also { it.chain = chain; it.changed = { look(); null } }
    private val entries = ArrayList<Entry>()
    private var list: List<MediaItemData>? = emptyList()
    private var index = 0
    private var wanted = false
    private var why = PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
    private var repeat = REPEAT_MODE_OFF
    private var shuffle = false
    private var speed = PlaybackParameters.DEFAULT
    private var loud = 1f
    private var duck = 1f
    private var ready = false
    private var ended = false
    /** The phone lets nobody be heard for a moment, for example because it rings. */
    private var hushed = false
    private var error: PlaybackException? = null
    /** Where it goes on once it is prepared. */
    private var start = 0L
    private var released = false
    private var jump: Pair<Int, Long>? = null
    /** Which entry the names on the track stand for. */
    private val names = HashMap<String, Entry>()
    private var count = 0
    private var following: Entry? = null
    /** Its name on the track: a song which is repeated follows itself. */
    private var behind: String? = null
    private var other: Deck? = null
    /** Whether Media3 plays the song of this moment. */
    private var lent = false
    private var device: AudioDeviceInfo? = null
    /** The place in the song, and when it moved last. */
    private var stood = -1.0; private var since = 0L; private var stalled = false
    private val ears = if (focus) Focus(context) { code -> told(code.toInt()); null } else null

    private val tick = object : Runnable { override fun run() { if (released || !going()) return; watch(); follow(); handler.postDelayed(this, 1000) } }

    // ---- the state for whoever asks ----

    private val current get() = entries.getOrNull(index)
    private fun going() = wanted && !hushed && ready && !ended && error == null
    private fun place(): Long = when {
        !ready || error != null || current == null -> start
        lent -> other?.currentPosition ?: start
        // The next song is heard, but nobody has been told: until then this one is at its end.
        behind != null && track.id == behind -> current?.duration?.coerceAtLeast(0) ?: 0
        else -> (track.position * 1000).toLong()
    }
    private fun stage(): Int = when {
        !ready || error != null -> STATE_IDLE
        entries.isEmpty() || ended -> STATE_ENDED
        lent -> when (other?.playbackState) { STATE_READY -> STATE_READY; STATE_ENDED -> STATE_ENDED; else -> STATE_BUFFERING }
        else -> when (track.phase) { Phase.ready -> STATE_READY; Phase.over -> STATE_ENDED; else -> STATE_BUFFERING }
    }

    private fun data(e: Entry): MediaItemData = e.data ?: MediaItemData.Builder(e.uid).setMediaItem(e.item).setIsSeekable(true).setIsPlaceholder(e.duration == C.TIME_UNSET)
        .setDurationUs(if (e.duration == C.TIME_UNSET) C.TIME_UNSET else e.duration * 1000).build().also { e.data = it }

    /** The states of before a jump go on saying where it was then: whoever listens is told both places. */
    private var era = 0; private var left = 0L
    private fun leave(at: Long) { era++; left = at }

    private var last: State? = null
    override fun getState(): State {
        val b = last?.buildUpon()?.clearPositionDiscontinuity() ?: State.Builder().setAvailableCommands(COMMANDS).setAudioAttributes(MUSIC)
        if (list == null || last == null) { val l = entries.map(::data); list = l; b.setPlaylist(l) }
        val j = jump; jump = null
        if (j != null) b.setPositionDiscontinuity(j.first, j.second)
        val stage = stage()
        b.setCurrentMediaItemIndex(if (entries.isEmpty()) C.INDEX_UNSET else index.coerceIn(0, entries.lastIndex)).setPlaybackState(stage).setPlayWhenReady(wanted, why)
            .setPlaybackSuppressionReason(if (hushed && wanted) PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS else PLAYBACK_SUPPRESSION_REASON_NONE)
            .setPlayerError(error).setRepeatMode(repeat).setShuffleModeEnabled(shuffle).setPlaybackParameters(speed).setVolume(loud).setIsLoading(stage == STATE_BUFFERING)
        val mine = era
        b.setContentPositionMs(PositionSupplier { if (mine == era) place() else left })
        b.setContentBufferedPositionMs(PositionSupplier { maxOf(place(), if (lent) other?.bufferedPosition ?: 0 else (track.buffered * 1000).toLong()) })
        b.setTotalBufferedDurationMs(PositionSupplier { (if (lent) other?.totalBufferedDuration ?: 0 else ((track.buffered - track.position) * 1000).toLong()).coerceAtLeast(0) })
        return b.build().also { last = it }
    }

    override val audioFormat: Format?
        get() = when {
            !ready -> null
            lent -> other?.audioFormat
            track.sampleRate == 0L -> null
            else -> Format.Builder().setSampleMimeType(track.kind).setSampleRate(track.sampleRate.toInt()).setChannelCount(track.channels.toInt()).setAverageBitrate(if (track.bitrate > 0) track.bitrate.toInt() else Format.NO_VALUE)
                .setPcmEncoding(when (track.bits.toInt()) { 16 -> C.ENCODING_PCM_16BIT; 24 -> C.ENCODING_PCM_24BIT; 32 -> C.ENCODING_PCM_32BIT; else -> Format.NO_VALUE }).build()
        }

    // ---- what is loaded ----

    private fun named(e: Entry): Item? {
        val opened = if (broken === bus) null else opener.open(e.item)
        if (opened == null) return null
        e.net = opened.net
        return Item.makeBus("${++count}", { opened.make() }, bus).also { it.cancel = { opened.stop(); null }; names[it.id] = e }
    }

    /** Plays the song of this moment from [at] on, in milliseconds. */
    private fun load(at: Long) {
        start = at; ended = false; following = null; behind = null; names.clear(); stood = -1.0; since = 0
        val e = current
        if (!ready || error != null || e == null) { track.openAt(null, 0.0); back(); apply(); return }
        val i = named(e)
        if (i == null) lend(at) else { back(); track.openAt(i, at / 1000.0) }
        apply()
    }

    /** Media3 takes this song. */
    private fun lend(at: Long) {
        track.openAt(null, 0.0); following = null; behind = null
        val e = current ?: return
        val o = other ?: spare()?.also { made -> other = made; made.addListener(object : Player.Listener { override fun onEvents(player: Player, events: Player.Events) = look() }); device?.let(made::setPreferredAudioDevice) }
        if (o == null) { fail(null); return }
        lent = true; e.net = e.item.localConfiguration?.uri?.scheme.let { it != "file" && it != "content" && it != null }
        o.playbackParameters = speed; o.setMediaItem(e.item, at); o.prepare()
    }
    private fun back() { if (lent) { lent = false; other?.run { stop(); clearMediaItems() } } }

    private fun fail(e: PlaybackException?) {
        start = if (lent) other?.currentPosition ?: start else start
        error = e ?: PlaybackException("Nothing can play this", null, PlaybackException.ERROR_CODE_UNSPECIFIED)
        back(); track.openAt(null, 0.0); apply()
    }

    /** Hands on whether, how fast and how loud. */
    private fun apply() {
        val go = going() && stage() != STATE_ENDED
        track.volume((loud * duck).toDouble()); track.pace(speed.speed.toDouble())
        other?.let { it.volume = loud * duck; if (lent && it.playbackParameters != speed) it.playbackParameters = speed; it.playWhenReady = go && lent }
        if (go && !lent) track.play() else track.pause()
        ears?.awake(go, go && current?.net == true)
        handler.removeCallbacks(tick); if (going()) handler.postDelayed(tick, 500)
        since = 0
    }

    private fun next(from: Int): Int = when {
        entries.isEmpty() -> C.INDEX_UNSET
        repeat == REPEAT_MODE_ONE -> from
        from + 1 < entries.size -> from + 1
        repeat == REPEAT_MODE_ALL -> 0
        else -> C.INDEX_UNSET
    }

    /** The next song is opened when this one is nearly over, and at once when the queue has changed. */
    private fun follow() {
        if (!ready || lent || error != null) return
        val e = entries.getOrNull(next(index))
        val left = current?.duration?.let { if (it == C.TIME_UNSET) Long.MAX_VALUE else it - place() } ?: return
        val now = if (left > AHEAD) null else e
        if (now === following) return
        following = now
        val i = now?.let(::named); behind = i?.id
        track.follow(i)
    }

    /** Something has changed on the track or with Media3. */
    private fun look() {
        if (released) return
        var turned = false
        if (ready && error == null && current != null) {
            if (lent) {
                val o = other!!
                o.playerError?.let { fail(it); invalidateState(); return }
                if (o.playbackState == STATE_ENDED) turned = over() else if (o.duration > 0) knows(current!!, o.duration)
            } else {
                val e = names[track.id]
                val trouble = track.trouble
                if (track.isBroken) broken = bus
                if (trouble != null) {
                    android.util.Log.w("Deck", "Media3 goes on: $trouble")
                    val at = maxOf(place(), 0); lend(at); apply()
                } else {
                    // The one which followed is heard now.
                    if (e != null && behind != null && track.id == behind) { val at = entries.indexOf(e); if (at >= 0) { leave(current?.duration?.takeIf { it > 0 } ?: 0); index = at; following = null; behind = null; start = 0; jump = DISCONTINUITY_REASON_AUTO_TRANSITION to 0L; turned = true } }
                    if (track.duration > 0) current?.let { knows(it, (track.duration * 1000).toLong()) }
                    if (track.phase === Phase.over && !turned) turned = over()
                }
            }
        }
        if (turned) { apply(); follow() }
        invalidateState()
    }

    /** The song is over and nothing followed by itself. */
    private fun over(): Boolean {
        val n = next(index)
        if (n == C.INDEX_UNSET) { if (!ended) { start = place(); ended = true; ears?.awake(false, false) }; return false }
        leave(place()); index = n; jump = DISCONTINUITY_REASON_AUTO_TRANSITION to 0L; load(0); return true
    }

    private fun knows(e: Entry, ms: Long) { if (ms > 0 && e.duration != ms) { e.duration = ms; e.data = null; list = null } }

    /** A bus which says that it plays and does not move is not worth more than one which is silent. */
    private fun watch() {
        if (lent || stage() != STATE_READY || !going()) { since = 0; return }
        val p = track.position; val now = android.os.SystemClock.elapsedRealtime()
        if (p != stood || since == 0L) { stood = p; since = now; return }
        if (now - since < 6000) return
        android.util.Log.w("Deck", "The bus stands still: Media3 goes on")
        broken = bus; lend(place()); apply(); invalidateState()
    }

    // ---- the phone ----

    private fun told(code: Int) {
        when (code) {
            1 -> { duck = 1f; hushed = false }
            0 -> hushed = true
            -1 -> { hushed = false; duck = 1f; if (wanted) { wanted = false; why = PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS } }
            -2 -> duck = .2f
            -3 -> if (wanted) { wanted = false; why = PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY }
        }
        apply(); invalidateState()
    }

    override fun setPreferredAudioDevice(device: AudioDeviceInfo?) { this.device = device; (bus.speaker as? PhoneSpeaker)?.prefer(device); other?.setPreferredAudioDevice(device) }

    // ---- what is asked for ----

    private fun done(): ListenableFuture<*> = Futures.immediateVoidFuture()
    private fun entry(m: MediaItem) = Entry(Any(), m)

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        why = PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
        if (playWhenReady && ears != null && !ears.ask()) { wanted = false; why = PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS } else wanted = playWhenReady
        if (!playWhenReady) hushed = false
        apply(); return done()
    }
    override fun handlePrepare(): ListenableFuture<*> {
        if (ready && error == null) return done()
        val at = start; error = null; ready = true; load(at); return done()
    }
    override fun handleStop(): ListenableFuture<*> { start = place(); ready = false; error = null; ended = false; load(start); ears?.leave(); return done() }
    override fun handleRelease(): ListenableFuture<*> {
        released = true; handler.removeCallbacksAndMessages(null); track.close(); other?.release(); other = null; lent = false
        ears?.awake(false, false); ears?.leave(); return done()
    }
    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> { repeat = repeatMode; follow(); return done() }
    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> { shuffle = shuffleModeEnabled; return done() }
    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        speed = playbackParameters; track.pace(speed.speed.toDouble()); if (lent) other?.playbackParameters = speed; return done()
    }
    override fun handleSetVolume(volume: Float): ListenableFuture<*> { loud = volume; track.volume((loud * duck).toDouble()); other?.volume = loud * duck; return done() }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        leave(place()); entries.clear(); mediaItems.forEach { entries += entry(it) }; list = null
        index = if (startIndex == C.INDEX_UNSET) 0 else startIndex.coerceIn(0, maxOf(0, entries.lastIndex))
        load(if (startPositionMs == C.TIME_UNSET) 0 else startPositionMs); return done()
    }
    override fun handleAddMediaItems(at: Int, mediaItems: MutableList<MediaItem>): ListenableFuture<*> {
        val was = entries.isEmpty(); val finished = ended
        entries.addAll(at, mediaItems.map(::entry)); list = null
        if (was) { index = 0; load(start) } else { if (at <= index) index += mediaItems.size; if (!finished) follow() }
        return done()
    }
    override fun handleMoveMediaItems(from: Int, to: Int, newIndex: Int): ListenableFuture<*> {
        val here = current; val some = entries.subList(from, to).toList()
        entries.subList(from, to).clear(); entries.addAll(newIndex, some); list = null
        if (here != null) index = entries.indexOf(here)
        follow(); return done()
    }
    override fun handleReplaceMediaItems(from: Int, to: Int, mediaItems: MutableList<MediaItem>): ListenableFuture<*> {
        val old = entries.subList(from, to).toList()
        if (old.size == mediaItems.size && old.indices.all { old[it].item.mediaId == mediaItems[it].mediaId }) {
            // The same songs with another address or another name.
            old.forEachIndexed { i, e ->
                val moved = e.item.localConfiguration?.uri != mediaItems[i].localConfiguration?.uri
                e.item = mediaItems[i]; e.data = null
                if (moved && e === current && ready && error == null) load(place())
                if (moved && e === following) { following = null; behind = null; track.follow(null) }
            }
            list = null; follow(); return done()
        }
        handleAddMediaItems(to, mediaItems); return handleRemoveMediaItems(from, to)
    }
    override fun handleRemoveMediaItems(from: Int, to: Int): ListenableFuture<*> {
        val here = current; val was = place()
        entries.subList(from, to).clear(); list = null
        val at = entries.indexOf(here); if (at < 0) leave(was)
        if (at >= 0) { index = at; follow() } else {
            val end = from >= entries.size
            index = if (end) maxOf(0, entries.lastIndex) else from
            load(0)
            if (end && ready && entries.isNotEmpty()) { ended = true; track.pause() }
        }
        return done()
    }
    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (mediaItemIndex == C.INDEX_UNSET || entries.isEmpty()) { start = positionMs.coerceAtLeast(0); return done() }
        val to = if (positionMs == C.TIME_UNSET) 0 else positionMs.coerceAtLeast(0)
        leave(place())
        val same = mediaItemIndex == index && ready && error == null
        val limit = entries[mediaItemIndex.coerceIn(0, entries.lastIndex)].duration.let { if (it == C.TIME_UNSET) to else minOf(to, it) }
        if (same && lent) { start = limit; ended = false; other?.seekTo(limit); apply() }
        else if (same && track.trouble == null && names[track.id] === current) { start = limit; ended = false; stood = -1.0; since = 0; track.seek(limit / 1000.0); apply(); follow() }
        else if (mediaItemIndex != index && ready && error == null && behind != null && track.isNext(behind!!) && following === entries.getOrNull(mediaItemIndex) && limit == 0L) {
            // It lies ready already: it need not be opened again.
            index = mediaItemIndex; start = 0; ended = false; following = null; behind = null; track.skip(); apply(); follow()
        } else { index = mediaItemIndex.coerceIn(0, entries.lastIndex); load(limit) }
        return done()
    }

    companion object {
        /** So long before its end the next song is opened, in milliseconds. */
        private const val AHEAD = 45_000L
        /** The bus which has failed once: until the app starts anew everything goes to Media3. */
        @Volatile internal var broken: Bus? = null
        private val MUSIC = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        private val COMMANDS = Player.Commands.Builder().addAll(COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_SEEK_TO_DEFAULT_POSITION, COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_MEDIA_ITEM, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD, COMMAND_SET_SPEED_AND_PITCH, COMMAND_SET_SHUFFLE_MODE,
            COMMAND_SET_REPEAT_MODE, COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_TIMELINE, COMMAND_GET_METADATA, COMMAND_SET_MEDIA_ITEM, COMMAND_CHANGE_MEDIA_ITEMS, COMMAND_GET_AUDIO_ATTRIBUTES, COMMAND_GET_VOLUME,
            COMMAND_SET_VOLUME, COMMAND_RELEASE).build()

        private var session = 0
        /** One bus for the app, with the speaker of the phone at its end. */
        fun bus(context: Context): Pair<Bus, Int> {
            Sounds.start()
            val b = Bus.getShared()
            if (b.speaker == null) { session = Sounds.session(context.applicationContext).toInt(); b.speaker = PhoneSpeaker.makeSession(session.toLong()) }
            return b to session
        }
    }
}
