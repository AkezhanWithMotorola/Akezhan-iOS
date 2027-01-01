package com.lormusic.app.service

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.util.ArrayDeque
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Splits sound into [BANDS] bands from bass to treble, each between 0 and 1. */
internal class Spectrum {
    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)
    private val window = FloatArray(SIZE) { (.5 - .5 * cos(2 * PI * it / SIZE)).toFloat() }
    private var loudest = QUIET
    /** The turns of the transform, once for all: they used to be worked out forty times a second. */
    private val turnRe = FloatArray(SIZE); private val turnIm = FloatArray(SIZE)
    private val edges = FloatArray(BANDS + 1) { LOW * (HIGH / LOW).pow(it / BANDS.toFloat()) }

    init {
        var length = 2
        while (length <= SIZE) { val half = length / 2; for (k in 0 until half) { val angle = -2 * PI * k / length; turnRe[half + k] = cos(angle).toFloat(); turnIm[half + k] = sin(angle).toFloat() }; length *= 2 }
    }

    /** @param samples [SIZE] mono samples between -1 and 1. */
    fun bands(samples: FloatArray, rate: Int): FloatArray {
        for (i in 0 until SIZE) { re[i] = samples[i] * window[i]; im[i] = 0f }
        transform()
        val decibels = FloatArray(BANDS) { band ->
            val from = (edges[band] * SIZE / rate).toInt().coerceIn(1, SIZE / 2 - 1)
            val to = (edges[band + 1] * SIZE / rate).toInt().coerceIn(from, SIZE / 2 - 1)
            var top = 0f
            for (i in from..to) top = max(top, re[i] * re[i] + im[i] * im[i])
            // Treble carries less energy than bass: without the slope the right side would hardly move.
            val power = 10f * log10(top / (SIZE * SIZE / 16f) + 1e-9f)
            if (power < -78f) -200f else power + band * 1.1f
        }
        // A quiet song moves the bars as well as a loud one, but silence stays silent.
        loudest = max(max(decibels.max(), loudest - .12f), QUIET)
        return FloatArray(BANDS) { ((decibels[it] - loudest + RANGE) / RANGE).coerceIn(0f, 1f) }
    }

    private fun transform() {
        var j = 0
        for (i in 1 until SIZE) {
            var bit = SIZE shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val r = re[i]; re[i] = re[j]; re[j] = r }
        }
        var length = 2
        while (length <= SIZE) {
            val half = length / 2
            for (k in 0 until half) {
                val c = turnRe[half + k]; val s = turnIm[half + k]
                for (a in k until SIZE step length) {
                    val b = a + half
                    val r = re[b] * c - im[b] * s; val q = re[b] * s + im[b] * c
                    re[b] = re[a] - r; im[b] = im[a] - q
                    re[a] += r; im[a] += q
                }
            }
            length *= 2
        }
    }

    companion object {
        const val BANDS = 24
        const val SIZE = 1024
        private const val LOW = 45f
        private const val HIGH = 13000f
        private const val RANGE = 38f
        private const val QUIET = -45f
    }
}

/**
 * When each piece of sound will be heard. The player decodes up to a second ahead, so what passes through now is not
 * what sounds now: pieces are laid end to end on a clock which stands still during a pause.
 */
internal class LevelTimeline {
    private class Piece(var at: Long, val bands: FloatArray)
    private val pieces = ArrayDeque<Piece>()
    private var end = 0L
    private var paused: Long? = 0L
    private var shown = SILENCE

    @Synchronized fun add(bands: FloatArray, duration: Long, now: Long) {
        // Sound prepared while nothing plays: the pause of the clock begins with it.
        if (paused != null && pieces.isEmpty()) paused = now
        val at = if (paused != null && pieces.isNotEmpty()) end else max(end, now)
        end = at + duration
        pieces.addLast(Piece(at, bands))
        while (pieces.size > 400) pieces.removeFirst()
    }

    @Synchronized fun playing(on: Boolean, now: Long) {
        val since = paused
        if (!on) { if (since == null) paused = now } else if (since != null) {
            if (pieces.isNotEmpty()) {
                pieces.forEach { it.at += now - since }
                end += now - since
            }
            paused = null
        }
    }

    /** Another place of the song: what was decoded will never be heard. */
    @Synchronized fun clear() { pieces.clear(); end = 0L }

    @Synchronized fun at(now: Long): FloatArray {
        if (paused != null) return SILENCE
        while (true) { val next = pieces.peekFirst() ?: break; if (next.at > now) break; shown = next.bands; pieces.removeFirst() }
        return if (pieces.isEmpty() && now > end + 200_000_000L) SILENCE else shown
    }

    companion object { val SILENCE = FloatArray(Spectrum.BANDS) }
}

/** The sound of the player as numbers, for everything on screen that moves with the music. */
@UnstableApi
internal object AudioLevels : TeeAudioProcessor.AudioBufferSink, Player.Listener {
    private val spectrum = Spectrum()
    private val timeline = LevelTimeline()
    private val samples = FloatArray(Spectrum.SIZE)
    private var filled = 0
    private var rate = 44100
    private var channels = 2
    private var known = false
    @Volatile private var speed = 1f

    fun now(): FloatArray = timeline.at(System.nanoTime())

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        rate = sampleRateHz; channels = channelCount; known = encoding == C.ENCODING_PCM_16BIT && sampleRateHz > 0 && channelCount > 0
        filled = 0
    }

    /** The same from the bus: pairs of values. On its thread. */
    fun heard(sound: FloatArray, frames: Int, rateHz: Int) {
        if (!com.lormusic.app.Strength.visible.value) { filled = 0; return }
        if (rate != rateHz) { rate = rateHz; filled = 0 }
        for (i in 0 until frames) {
            samples[filled++] = (sound[i * 2] + sound[i * 2 + 1]) / 2
            if (filled == samples.size) { filled = 0; timeline.add(spectrum.bands(samples, rate), (samples.size * 1e9 / rate / speed).toLong(), System.nanoTime()) }
        }
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        // Nobody sees the bars while the app is away.
        if (!known || !com.lormusic.app.Strength.visible.value) { filled = 0; return }
        val sound = buffer.asReadOnlyBuffer().order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
        while (sound.remaining() >= channels) {
            var sum = 0f
            repeat(channels) { sum += sound.get() }
            samples[filled++] = sum / channels / 32768f
            if (filled == samples.size) {
                filled = 0
                timeline.add(spectrum.bands(samples, rate), (samples.size * 1e9 / rate / speed).toLong(), System.nanoTime())
            }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) = timeline.playing(isPlaying, System.nanoTime())
    override fun onPlaybackParametersChanged(parameters: PlaybackParameters) { speed = parameters.speed.coerceAtLeast(.1f) }
    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
        if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) timeline.clear()
    }

    /** Renderers which let the sound pass by here on its way to the speaker, and [sound] change it during a transition. */
    fun renderers(context: Context, sound: MixSound, watched: Boolean) = object : DefaultRenderersFactory(context) {
        // Many phones cannot read ALAC, Dolby Digital Plus or TrueHD themselves: then a decoder which comes with the app does it.
        init { setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON) }
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            TimedSink(DefaultAudioSink.Builder(context).setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(if (watched) arrayOf(*tuned(context, sound), TeeAudioProcessor(this@AudioLevels)) else tuned(context, sound)).build(), sound)
    }

    /** First the DJ, who has to know where in the recording every piece is; then the highs, then the effect which was chosen. */
    private fun tuned(context: Context, sound: MixSound): Array<AudioProcessor> {
        SoundTuning.start(context)
        return arrayOf(sound, HighsSound(SoundTuning::model) { SoundTuning.highs }, EffectSound { SoundTuning.effect })
    }
}
