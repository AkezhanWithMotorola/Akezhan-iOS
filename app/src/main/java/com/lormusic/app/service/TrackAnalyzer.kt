package com.lormusic.app.service

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.sqrt

internal data class TrackEdge(val rms: Double, val edgeRms: Double, val beatMs: Int?, val sound: EdgeSound? = null)

/** Listens to parts of tracks in advance. Nothing of it happens on the thread of the player which is heard. */
@OptIn(UnstableApi::class)
internal class TrackAnalyzer(private val context: Context) : AutoCloseable {
    /** Loaded when it is first needed, away from the main thread. Without it the simpler ways to hear a beat remain. */
    private val loaded = lazy { runCatching { SoundModel(context.assets.open(SoundModel.FILE).use { it.readBytes() }) }.onFailure { android.util.Log.w("AutoMix", "No ears", it) }.getOrNull() }
    private val ears by loaded
    /** The network which hears, for others who want to ask it. Not on the main thread: it is loaded now. */
    fun ears() = ears

    /** Not on this thread: the network may be busy for a second. */
    override fun close() { kotlin.concurrent.thread(name = "ears") { if (loaded.isInitialized()) ears?.close() } }

    private val cache = android.util.LruCache<String, TrackEdge>(64)

    /**
     * Any track, from the network too. @param length of the track, in milliseconds.
     * @param short how many seconds to listen to when there is no time for more.
     * @param early gets what can be told at once: the network takes some seconds more, and the end of the track may be near.
     */
    suspend fun measure(item: MediaItem, length: Long, ending: Boolean, model: MixModel?, short: Int? = null, early: (TrackEdge) -> Unit = {}): TrackEdge? {
        val uri = item.localConfiguration?.uri ?: return null
        val key = "${stamp(uri) ?: uri}:$ending"
        cache.get(key)?.let { return it }
        if (ending && length <= 0) return null
        val seconds = (if (ending) ENDING else BEGINNING).let { minOf(it, short ?: it) }
        val heard = hear(context, item, seconds, if (ending) (length - seconds * 1000L).coerceAtLeast(0) else 0L)?.takeIf { it.whole } ?: return null
        val quick = withContext(Dispatchers.Default) { edgeOf(heard.ear, heard.begins, ending, model) } ?: return null
        early(quick)
        return withContext(Dispatchers.Default) { ears?.let { edgeOf(heard.ear, heard.begins, ending, model, it) } ?: quick }.also { if (short == null) cache.put(key, it) }
    }

    /** Tempo and key of a whole song by forty seconds from its middle. Remembered for good: a song does not change. */
    suspend fun tone(item: MediaItem, model: MixModel): TrackTone? = withContext(Dispatchers.IO) {
        val uri = item.localConfiguration?.uri ?: return@withContext null
        val key = name(uri) ?: return@withContext null
        TrackTone.load(tones.getString(key, null))?.let { return@withContext it }
        // Nobody knows how long a stream is before it is opened. Half a minute after its beginning most songs are on their way.
        val heard = (if (remote(item)) hear(context, item, 40, 30_000)?.takeIf { it.whole && it.ear.count > 3000 } else listen(uri, 40) { (it / 2 - 20_000_000L).coerceAtLeast(0) })
            ?: return@withContext null
        val told = heard.ear.notes()?.let { model.key.tell(it) }
        // As much as the network takes at once.
        val sound = heard.ear.wide?.let { it.copyOf(minOf(it.size, 1499 * WIDE / 50)) }
        val sounds = runCatching { sound?.let { ears?.hear(it) } }.getOrNull()
        val bpm = sounds?.let { pulseOf(it, 0.0, it.beat.size * FRAME_MS) }?.let { 60_000 / it.period } ?: heard.ear.tempo(0.0)?.bpm
        TrackTone(bpm, told?.first, told?.second ?: 0.0, sounds?.style, sounds?.mood).also { tones.edit().putString(key, it.save()).apply() }
    }

    private val tones = context.getSharedPreferences("mix_tones", Context.MODE_PRIVATE)

    /** Whether [item] is loaded from the network, under a name which stays the same. */
    fun remote(item: MediaItem) = item.localConfiguration?.uri?.scheme in STREAMS
    /** Whether [tone] has the answer already. */
    fun knows(item: MediaItem) = item.localConfiguration?.uri?.let(::name)?.let(tones::contains) == true
    private fun name(uri: Uri): String? = (stamp(uri) ?: "$uri".takeIf { uri.scheme in STREAMS })?.let { "4:$it" }

    /** Files on the phone. */
    private fun stamp(uri: Uri): String? = when (uri.scheme) {
        "file" -> "$uri:${uri.path?.let { java.io.File(it).lastModified() }}"
        "content" -> "$uri"
        else -> null
    }

    private suspend fun listen(uri: Uri, seconds: Int, from: (Long) -> Long): Heard<Ear>? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(track)
            val length = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else -1
            val start = from(length)
            if (length < 0 && start != 0L) return null
            extractor.selectTrack(track)
            extractor.seekTo(start, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return null)
            try {
                decoder.configure(format, null, null, 0)
                decoder.start()
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var ear: Ear? = null
                var begins = 0.0
                var endOfInput = false
                val info = MediaCodec.BufferInfo()
                val deadline = android.os.SystemClock.elapsedRealtime() + 15_000
                while (ear?.full != true && android.os.SystemClock.elapsedRealtime() < deadline) {
                    currentCoroutineContext().ensureActive()
                    val input = if (endOfInput) -1 else decoder.dequeueInputBuffer(5000)
                    if (input >= 0) {
                        val buffer = checkNotNull(decoder.getInputBuffer(input))
                        val timestamp = extractor.sampleTime
                        val size = if (timestamp >= 0) extractor.readSampleData(buffer, 0) else -1
                        endOfInput = size < 0
                        decoder.queueInputBuffer(input, 0, size.coerceAtLeast(0), timestamp.coerceAtLeast(0),
                            if (endOfInput) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if (!endOfInput) extractor.advance()
                    }
                    val output = decoder.dequeueOutputBuffer(info, 5000)
                    if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val pcm = decoder.outputFormat
                        rate = pcm.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = pcm.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (pcm.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            pcm.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) return null
                    } else if (output >= 0) {
                        val buffer = decoder.getOutputBuffer(output)
                        if (buffer != null && info.presentationTimeUs >= start && info.size >= 2) {
                            buffer.order(ByteOrder.nativeOrder())
                            buffer.limit(info.offset + info.size)
                            buffer.position(info.offset)
                            val listener = ear ?: Ear(rate, seconds, true, true).also { ear = it; begins = info.presentationTimeUs / 1000.0 }
                            while (buffer.remaining() >= 2 * channels && !listener.full) {
                                var value = 0.0
                                repeat(channels) { value += buffer.short / 32768.0 }
                                listener.hear(value / channels)
                            }
                        }
                        decoder.releaseOutputBuffer(output, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
                currentCoroutineContext().ensureActive()
                return ear?.let { Heard(it, begins) }
            } finally {
                decoder.release()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } finally {
            extractor.release()
        }
    }
}

private val STREAMS = setOf("sc", "yt", "yt-hls")
/** How much of the ends of a track is listened to, in seconds. */
private const val ENDING = 110
private const val BEGINNING = 60
/** A step of [EdgeSound.loud], in milliseconds. */
internal const val LOUD = 250
/** How many steps of [Ear.bands] one value of [Sounds.voice] takes. */
private const val VOICE_STEP = 32

/** Sums up one end of a track. @param begins where [ear] began to listen, in milliseconds of the track. */
internal fun edgeOf(ear: Ear, begins: Double, ending: Boolean, model: MixModel? = null, ears: SoundModel? = null): TrackEdge? {
    val count = ear.count
    val energy = ear.bands[0]
    if (count < 400) return null
    // Twelve seconds at the very edge, in steps of twenty milliseconds.
    val near = if (ending) (count - 2400).coerceAtLeast(0) else 0
    val frames = (near until minOf(count, near + 2400) - 3 step 4).map { i -> sqrt((0..3).sumOf { energy[i + it].toDouble() * energy[i + it] } / 4) }
    val rms = energy.take(count).average()
    fun sounds(i: Int) = (i until minOf(i + 10, count)).sumOf { energy[it].toDouble() } / 10 > maxOf(.003, rms * .08)
    val from = (0 until count step 10).firstOrNull(::sounds) ?: 0
    val until = (0 until count step 10).lastOrNull(::sounds)?.plus(10) ?: count
    val step = LOUD / 5
    val loud = FloatArray(count / step) { i -> var sum = 0.0; for (j in i * step until (i + 1) * step) sum += energy[j].toDouble() * energy[j]; sqrt(sum / step).toFloat() }
    // Four seconds at a time: a kick and the silence after it are both parts of a loud song.
    val spell = minOf(16, loud.size)
    val smooth = DoubleArray(loud.size - spell + 1) { i -> (i until i + spell).sumOf { loud[it].toDouble() } / spell }
    val level = smooth.sortedArray()[(smooth.size - 1) * 8 / 10]
    // Songs die away, or go on with one instrument. The mix has to happen before that.
    val strong = if (ending) (smooth.indices.reversed().firstOrNull { smooth[it] > level * .75 }?.let { (it + spell) * step } ?: until).coerceAtMost(until) else until
    // Where the track first plays at full strength, for want of a beat to go by.
    val first = (from until count - 100).firstOrNull { i -> energy[i] > level * .5 && (i until i + 100).sumOf { energy[it].toDouble() } / 100 > level * .5 }
    // People do not play like machines: the beat is only sure to be the same near the place where it is needed.
    val part = if (ending) minOf(strong, until - leaves(begins + until * 5).toInt() / 5).coerceIn(minOf(8000, count), count) + 200 else count
    val start = if (ending) (part - 12_000).coerceAtLeast(0) else 0
    val piece = if (start == 0 && part >= count) ear else ear.part(start, part.coerceAtMost(count))
    val there = begins + start * 5
    // Only what is asked for below, from a whole step of the voice on.
    val low = start / VOICE_STEP * VOICE_STEP; val high = if (ending) minOf(count, until + 200) else minOf(count, 59 * 200)
    val sounds = ears?.let { e -> ear.wide?.let { sound -> runCatching { e.hear(sound.copyOfRange(low / 4 * 441, minOf(sound.size, high / 4 * 441))) }.getOrNull() } }
    // People may speed up in the middle of a song and still play evenly where the mix is.
    val pulse = sounds?.let { s -> val a = (start - low) * 5.0; val b = (minOf(part, count, high) - low) * 5.0
        pulseOf(s, a, b) ?: if (ending) pulseOf(s, maxOf(a, b - 30_000), b) else pulseOf(s, a, minOf(b, a + 30_000)) }
    val tempo = if (sounds == null) piece.tempo(there) else pulse?.let { Tempo(it.period, begins + low * 5 + it.bar, it.even * 9) }
    val bars = tempo?.let { if (pulse == null) model?.phrases?.hear(piece, it, there) else model?.phrases?.hear(piece, it, there, pulse.sure) }
    val key = piece.notes()?.let { model?.key?.tell(it) }
    val sound = EdgeSound(bars?.first ?: tempo, (begins + from * 5).toLong(), (begins + until * 5).toLong(), bars?.second, (begins + strong * 5).toLong(),
        loud, begins, level, first?.let { (begins + it * 5).toLong() }, key?.first, key?.second ?: 0.0,
        sounds?.let { FloatArray(low / VOICE_STEP) + it.voice }, sounds?.let { s -> peaksOf(s.down).map { it + begins + low * 5 }.toDoubleArray() })
    val edge = if (ending) frames.takeLast(40) else frames.take(40)
    return TrackEdge(frames.average(), edge.average(), beatPeriod(frames), sound)
}

private fun beatPeriod(envelope: List<Double>): Int? {
    val onset = envelope.zipWithNext { before, after -> (after - before).coerceAtLeast(0.0) }
    if (onset.sum() < .06) return null
    fun correlation(lag: Int): Double {
        var cross = 0.0
        var aa = 0.0
        var bb = 0.0
        for (i in lag until onset.size) {
            val a = onset[i]
            val b = onset[i - lag]
            cross += a * b
            aa += a * a
            bb += b * b
        }
        return if (aa * bb > 1e-10) cross / sqrt(aa * bb) else 0.0
    }
    val candidates = (16..45).map { it to correlation(it) }.sortedByDescending { it.second }
    val (lag, score) = candidates.first()
    val competitor = candidates.firstOrNull { kotlin.math.abs(it.first - lag) > 2 }?.second ?: 0.0
    return (lag * 20).takeIf { score >= .32 && score - competitor >= .07 }
}

internal fun planOverlap(duration: Long, ends: Pair<TrackEdge?, TrackEdge?>?): Long {
    val fallback = (duration / 20).coerceIn(1400, 4200)
    val outgoing = ends?.first ?: return fallback
    val incoming = ends.second ?: return fallback
    if (outgoing.rms > .01 && outgoing.edgeRms < outgoing.rms * .28) return 3000
    if (outgoing.edgeRms > .08 && incoming.edgeRms > .08) return 1500
    val beat = outgoing.beatMs ?: return fallback
    val nextBeat = incoming.beatMs ?: return fallback
    if (kotlin.math.abs(beat - nextBeat) > beat * .08) return fallback
    return (beat * 4L).coerceIn(1400, 4200)
}
