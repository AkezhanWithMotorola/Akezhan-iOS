package com.lormusic.app.service

import android.content.Context
import android.media.AudioDeviceInfo
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Gets the sound of a track, one channel, a value at a time. */
internal interface Listener {
    val full: Boolean
    fun hear(value: Double)
    /** Both sides, for whoever wants them. */
    fun hear(left: Double, right: Double) = hear((left + right) / 2)
}

/** What was heard of a track. @property begins where the hearing began, in milliseconds of the recording. @property whole whether all of it was heard. */
internal class Heard<T : Listener>(val ear: T, val begins: Double, val whole: Boolean = true)

/**
 * Listens to [seconds] of a track without playing them, as fast as they can be decoded. The player does it, so this works for whatever the
 * player can play, from the network too, and the times are the same as those of the track when it plays.
 * @param from where to begin, in milliseconds.
 */
@UnstableApi
internal suspend fun hear(context: Context, item: MediaItem, seconds: Int, from: Long): Heard<Ear>? = hear(context, item, from) { rate -> Ear(rate, seconds, true, true) }

/** The same for any [listener]; it is asked for when the rate of the sound is known. */
@UnstableApi
internal suspend fun <T : Listener> hear(context: Context, item: MediaItem, from: Long, listener: (Int) -> T): Heard<T>? = withContext(Dispatchers.Main.immediate) {
    val done = CompletableDeferred<Boolean>()
    val sink = EarSink(listener, from.toDouble()) { done.complete(true) }
    val player = ExoPlayer.Builder(context.applicationContext, object : DefaultRenderersFactory(context.applicationContext) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink = sink
    }).setMediaSourceFactory(SharedPlayerHolder.sources(context.applicationContext)).build()
    val whole = try {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { done.complete(false) }
            override fun onPlaybackStateChanged(playbackState: Int) { if (playbackState == Player.STATE_ENDED) done.complete(true) }
        })
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        player.setMediaItem(item, from.coerceAtLeast(0))
        player.prepare()
        player.play()
        withTimeoutOrNull(90_000) { done.await() } ?: false
    } finally {
        // After this nothing is written into the ear any more.
        player.release()
    }
    sink.heard(whole)
}

/** Takes all sound at once and gives it to an ear instead of a speaker. */
@UnstableApi
private class EarSink<T : Listener>(private val make: (Int) -> T, private val from: Double, private val full: () -> Unit) : AudioSink {
    private var ear: T? = null
    private var begins = 0.0
    private var offset = 0L
    private var rate = 44100
    private var channels = 2
    private var position = AudioSink.CURRENT_POSITION_NOT_SET
    private var ended = false
    private var parameters = PlaybackParameters.DEFAULT

    @Synchronized fun heard(whole: Boolean) = ear?.let { Heard(it, begins, whole) }

    override fun setListener(listener: AudioSink.Listener) = Unit
    override fun supportsFormat(format: Format) = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED
    override fun getFormatSupport(format: Format) = if (format.sampleMimeType == androidx.media3.common.MimeTypes.AUDIO_RAW && format.pcmEncoding == C.ENCODING_PCM_16BIT)
        AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY else AudioSink.SINK_FORMAT_UNSUPPORTED
    override fun getCurrentPositionUs(sourceEnded: Boolean) = position
    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) { offset = outputStreamOffsetUs }

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        if (inputFormat.pcmEncoding != C.ENCODING_PCM_16BIT || ear != null && inputFormat.sampleRate != rate) throw AudioSink.ConfigurationException("Only 16 bit", inputFormat)
        rate = inputFormat.sampleRate; channels = inputFormat.channelCount
    }

    @Synchronized override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val sound = buffer.order(ByteOrder.nativeOrder())
        val listener = ear ?: make(rate).also { ear = it; begins = ((presentationTimeUs - offset) / 1000.0).let { t -> if (kotlin.math.abs(t - from) < 2000) t else from } }
        while (sound.remaining() >= 2 * channels) {
            if (channels == 2) { val left = sound.short / 32768.0; listener.hear(left, sound.short / 32768.0); continue }
            var value = 0.0
            repeat(channels) { value += sound.short / 32768.0 }
            listener.hear(value / channels)
        }
        buffer.position(buffer.limit())
        position = presentationTimeUs
        if (listener.full) full()
        return true
    }

    override fun playToEndOfStream() { ended = true }
    override fun isEnded() = ended
    override fun hasPendingData() = !ended && ear != null
    override fun flush() { ended = false; position = AudioSink.CURRENT_POSITION_NOT_SET }
    override fun reset() = flush()
    override fun play() = Unit
    override fun pause() = Unit
    override fun handleDiscontinuity() = Unit
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) { parameters = playbackParameters }
    override fun getPlaybackParameters() = parameters
    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) = Unit
    override fun getSkipSilenceEnabled() = false
    override fun setAudioAttributes(audioAttributes: AudioAttributes) = Unit
    override fun getAudioAttributes(): AudioAttributes? = null
    override fun setAudioSessionId(audioSessionId: Int) = Unit
    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = Unit
    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) = Unit
    override fun enableTunnelingV21() = Unit
    override fun disableTunneling() = Unit
    override fun setVolume(volume: Float) = Unit
}
