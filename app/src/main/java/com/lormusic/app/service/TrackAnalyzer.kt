package com.lormusic.app.service

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.sqrt

internal data class TrackEdge(val rms: Double, val edgeRms: Double, val beatMs: Int?, val sound: EdgeSound? = null)

/** Decode just one edge of a locally accessible file. No scanning occurs on the playback thread. */
internal class TrackAnalyzer(private val context: Context) {
    private val cache = android.util.LruCache<String, TrackEdge>(64)

    suspend fun measure(uri: Uri, ending: Boolean): TrackEdge? = withContext(Dispatchers.IO) {
        if (uri.scheme != "file" && uri.scheme != "content") return@withContext null
        val stamp = if (uri.scheme == "file") uri.path?.let { java.io.File(it).lastModified() } else null
        val key = "$uri:$stamp:$ending"
        cache.get(key)?.let { return@withContext it }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@withContext null
            val format = extractor.getTrackFormat(track)
            if (ending && !format.containsKey(MediaFormat.KEY_DURATION)) return@withContext null
            val end = if (ending) format.getLong(MediaFormat.KEY_DURATION) else 30_000_000L
            val start = if (ending) (end - 45_000_000L).coerceAtLeast(0) else 0
            extractor.selectTrack(track)
            extractor.seekTo(start, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return@withContext null)
            try {
                decoder.configure(format, null, null, 0)
                decoder.start()
                var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                // Loudness of every five milliseconds, whole and of the bass alone.
                val most = if (ending) 9000 else 6000
                val energy = FloatArray(most)
                val bass = FloatArray(most)
                var count = 0
                var begins = -1L
                var squared = 0.0
                var deep = 0.0
                var low = 0.0
                var samples = 0
                var endOfInput = false
                val info = MediaCodec.BufferInfo()
                val deadline = android.os.SystemClock.elapsedRealtime() + 12_000
                while (count < most && android.os.SystemClock.elapsedRealtime() < deadline) {
                    currentCoroutineContext().ensureActive()
                    val input = if (endOfInput) -1 else decoder.dequeueInputBuffer(5000)
                    if (input >= 0) {
                        val buffer = checkNotNull(decoder.getInputBuffer(input))
                        val timestamp = extractor.sampleTime
                        val length = if (timestamp in 0..end) extractor.readSampleData(buffer, 0) else -1
                        endOfInput = length < 0
                        decoder.queueInputBuffer(input, 0, length.coerceAtLeast(0), timestamp.coerceAtLeast(0),
                            if (endOfInput) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if (!endOfInput) extractor.advance()
                    }
                    val output = decoder.dequeueOutputBuffer(info, 5000)
                    if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val pcm = decoder.outputFormat
                        sampleRate = pcm.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = pcm.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (pcm.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            pcm.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) return@withContext null
                    } else if (output >= 0) {
                        val buffer = decoder.getOutputBuffer(output)
                        if (buffer != null && info.presentationTimeUs >= start && info.size >= 2) {
                            buffer.order(ByteOrder.nativeOrder())
                            buffer.limit(info.offset + info.size)
                            buffer.position(info.offset)
                            if (begins < 0) begins = info.presentationTimeUs
                            val step = 1 - kotlin.math.exp(-2 * Math.PI * 150 / sampleRate)
                            while (buffer.remaining() >= 2 * channels && count < most) {
                                var value = 0.0
                                repeat(channels) { value += buffer.short / 32768.0 }
                                value /= channels
                                low += (value - low) * step
                                squared += value * value
                                deep += low * low
                                // The remainder is kept, or the beats would drift from their times.
                                if (++samples >= ((count + 1L) * sampleRate / 200 - count.toLong() * sampleRate / 200)) {
                                    energy[count] = sqrt(squared / samples).toFloat()
                                    bass[count++] = sqrt(deep / samples).toFloat()
                                    squared = 0.0
                                    deep = 0.0
                                    samples = 0
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(output, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
                currentCoroutineContext().ensureActive()
                if (count < 400) return@withContext null
                // Twelve seconds at the very edge, in steps of twenty milliseconds.
                val near = if (ending) (count - 2400).coerceAtLeast(0) else 0
                val frames = (near until minOf(count, near + 2400) - 3 step 4).map { i -> sqrt((0..3).sumOf { energy[i + it].toDouble() * energy[i + it] } / 4) }
                val first = begins / 1000.0
                val rms = energy.take(count).average()
                fun sounds(i: Int) = (i until minOf(i + 10, count)).sumOf { energy[it].toDouble() } / 10 > maxOf(.003, rms * .08)
                val from = (0 until count step 10).firstOrNull(::sounds) ?: 0
                val until = (0 until count step 10).lastOrNull(::sounds)?.plus(10) ?: count
                val sound = EdgeSound(findTempo(energy.copyOf(count), bass.copyOf(count), 5.0, first), (first + from * 5).toLong(), (first + until * 5).toLong())
                val edge = if (ending) frames.takeLast(40) else frames.take(40)
                TrackEdge(frames.average(), edge.average(), beatPeriod(frames), sound).also { cache.put(key, it) }
            } finally {
                decoder.release()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        }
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
