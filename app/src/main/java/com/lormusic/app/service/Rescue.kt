package com.lormusic.app.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.lormusic.app.data.SoundCloudRepository
import com.lormusic.app.data.SoundCloudTransport
import com.lormusic.app.data.YouTubeMusicRepository

/** What is done about a song that broke off. */
internal enum class Step { OTHER_KIND, AGAIN, WAIT, SKIP, GIVE_UP }

/**
 * @param other whether the song can also be had in another form. @param gone whether the service refuses it for good. @param offline whether there was no network.
 * @param tries how often this song has already been helped. @param skipped how many songs in a row had to be left out.
 */
internal fun stepFor(stream: Boolean, other: Boolean, gone: Boolean, offline: Boolean, tries: Int, skipped: Int): Step = when {
    !stream -> Step.GIVE_UP
    other && tries < 3 -> Step.OTHER_KIND
    gone -> if (skipped < 3) Step.SKIP else Step.GIVE_UP
    // The address of a stream is only good for some minutes, and after a long pause it has to be asked for again.
    !offline && tries < 2 -> Step.AGAIN
    offline -> Step.WAIT
    else -> Step.GIVE_UP
}

/** Goes on where a stream broke off: it belongs to the player and not to the page, so it also works with the screen off. */
@OptIn(UnstableApi::class)
internal class Rescue(context: Context, private val player: ExoPlayer) : Player.Listener {
    private val network = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var song: String? = null
    private var tries = 0
    private var skipped = 0
    private var helped = 0L
    private var waiting: ConnectivityManager.NetworkCallback? = null

    override fun onMediaItemTransition(item: MediaItem?, reason: Int) { if (item?.mediaId != song) { song = item?.mediaId; tries = 0; stopWaiting() } }
    override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) { skipped = 0; stopWaiting() } }

    override fun onPlayerError(error: PlaybackException) {
        last = null
        if (ExternalPlaybackSession.active) return
        val item = player.currentMediaItem ?: return; val uri = item.localConfiguration?.uri ?: return
        if (song != item.mediaId) { song = item.mediaId; tries = 0 }
        // Help that lasted a while was good help.
        if (SystemClock.elapsedRealtime() - helped > 60_000) tries = 0
        val stream = uri.scheme in listOf("sc", "yt", "yt-hls")
        val other = otherKind(uri)
        val step = stepFor(stream, other != null, causes(error).any { it is SoundCloudTransport.NoStream && it.gone }, offline(error), tries, skipped)
        last = error to step
        tries++; helped = SystemClock.elapsedRealtime()
        when (step) {
            Step.OTHER_KIND -> {
                val at = player.currentMediaItemIndex; val position = player.currentPosition.coerceAtLeast(0)
                player.replaceMediaItem(at, item.buildUpon().setUri(other).setMimeType(if (other.toString().endsWith(".m3u8")) androidx.media3.common.MimeTypes.APPLICATION_M3U8 else null).build())
                player.seekTo(at, position); player.prepare()
            }
            Step.AGAIN -> { if (uri.scheme == "yt") YouTubeMusicRepository.forgetStream(uri.toString().removePrefix("yt://")); player.prepare() }
            Step.WAIT -> waitForNetwork()
            Step.SKIP -> { skipped++; if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare() } else last = error to Step.GIVE_UP }
            Step.GIVE_UP -> Unit
        }
    }

    private fun otherKind(uri: Uri): Uri? = when (uri.scheme) {
        "yt-hls" -> uri.buildUpon().scheme("yt").build()
        "sc" -> Uri.parse(SoundCloudRepository.playerAddress(uri.schemeSpecificPart.removePrefix("//").substringBefore("."))).takeIf { it != uri }
        else -> null
    }

    private fun waitForNetwork() {
        stopWaiting()
        val item = song
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(net: Network) { handler.postDelayed({ if (waiting === this) { stopWaiting(); if (player.playbackState == Player.STATE_IDLE && player.currentMediaItem?.mediaId == item) player.prepare() } }, 600) }
        }
        waiting = callback
        if (runCatching { network?.registerDefaultNetworkCallback(callback) }.isFailure) waiting = null
        // Whoever has gone without music for ten minutes has something else to do.
        handler.postDelayed({ if (waiting === callback) stopWaiting() }, 600_000)
    }

    private fun stopWaiting() { waiting?.let { runCatching { network?.unregisterNetworkCallback(it) } }; waiting = null }

    companion object {
        private var last: Pair<PlaybackException, Step>? = null
        /** What was done about [error]; main thread. */
        fun stepAfter(error: PlaybackException): Step = last?.takeIf { it.first === error }?.second ?: Step.GIVE_UP

        internal fun causes(error: Throwable) = generateSequence(error) { it.cause }.take(12)
        internal fun offline(error: PlaybackException) = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED || error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            causes(error).any { it is java.net.UnknownHostException || it is java.net.ConnectException || it is java.net.SocketTimeoutException }

        /** What a service refuses for good is not asked for three times more. */
        val patience: LoadErrorHandlingPolicy = object : DefaultLoadErrorHandlingPolicy() {
            override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
                if (causes(info.exception).any { it is SoundCloudTransport.NoStream }) C.TIME_UNSET else super.getRetryDelayMsFor(info)
        }
    }
}
