package com.lormusic.app.service

import android.content.Context
import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.akezhan.media.FileSource
import com.akezhan.media.Film
import com.akezhan.phone.Focus
import com.akezhan.phone.Sounds

/** One video from the phone. The player in Swift shows it; what that one cannot read goes to Media3. [changed] is called on the main thread. */
internal class Show(context: Context, private val uri: Uri, at: Long, own: Boolean, private val changed: () -> Unit) {
    private val app = context.applicationContext
    private var film: Film? = null
    private var exo: ExoPlayer? = null
    private var view: TextureView? = null
    private var surface: Surface? = null
    private var gone = false
    private var hushed = false
    private var bound = false
    private var last = at
    var wanted = false; private set
    var aspect = 16f / 9; private set
    var failed = false; private set
    private val ears = Focus(app) { code -> told(code.toInt()); null }

    init { if (own) begin(at) else lend() }

    private fun begin(at: Long) {
        val bus = OwnDeck.bus(app).first
        film = runCatching { Film.makeAtBus({ if (uri.scheme == "content") FileSource.makeNumberName(Sounds.file(app, uri.toString()), "content") else FileSource.makePath(uri.path!!) }, at / 1000.0, bus) }.getOrNull()
        film?.setChanged { look(); null } ?: lend()
    }

    private fun look() {
        val f = film ?: return
        if (f.trouble != null) { android.util.Log.w("Show", "Media3 goes on: ${f.trouble}"); last = position; film = null; ears.leave(); f.closeThen { if (!gone) lend(); null }; return }
        if (f.width > 0 && f.height > 0) aspect = f.width.toFloat() / f.height
        // It has come to its end.
        if (wanted && !hushed && !f.wanted) { wanted = false; ears.leave() }
        changed()
    }

    private fun lend() {
        val e = ExoPlayer.Builder(app).build(); exo = e
        e.setAudioAttributes(AudioAttributes.DEFAULT, true)
        e.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = changed()
            override fun onVideoSizeChanged(size: VideoSize) { if (size.width > 0 && size.height > 0) { aspect = size.width * size.pixelWidthHeightRatio / size.height; changed() } }
            override fun onPlayerError(error: PlaybackException) { failed = true; changed() }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) wanted = false }
            override fun onPlayWhenReadyChanged(on: Boolean, why: Int) { wanted = on }
        })
        view?.let(::bind)
        e.setMediaItem(MediaItem.fromUri(uri), last); e.playWhenReady = wanted; e.prepare(); changed()
    }

    /** Where it is drawn. */
    fun attach(v: TextureView) { view = v; bind(v) }
    private fun bind(v: TextureView) {
        exo?.let { v.surfaceTextureListener = null; it.setVideoTextureView(v); return }
        bound = true
        v.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) = draw(t)
            override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = Unit
            override fun onSurfaceTextureUpdated(t: SurfaceTexture) = Unit
            override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { draw(null); return true }
        }
        if (v.isAvailable) v.surfaceTexture?.let(::draw)
    }
    private fun draw(t: SurfaceTexture?) { surface?.release(); surface = t?.let(::Surface); film?.showOn(surface) }

    private fun told(code: Int) {
        val f = film ?: return
        when (code) {
            1 -> { f.volume(1.0); if (hushed) { hushed = false; if (wanted) f.play() } }
            0 -> { hushed = true; f.pause() }
            -2 -> f.volume(.2)
            else -> pause()
        }
        changed()
    }

    val playing: Boolean get() = film?.isPlaying ?: exo?.isPlaying ?: false
    val position: Long get() = film?.let { (it.position * 1000).toLong() } ?: exo?.currentPosition ?: last
    val duration: Long get() = film?.let { (it.duration * 1000).toLong() } ?: exo?.duration?.coerceAtLeast(0) ?: 0

    fun play() {
        film?.let { if (ears.ask()) { wanted = true; hushed = false; it.play() }; return }
        wanted = true; exo?.let { if (it.playbackState == Player.STATE_ENDED) it.seekTo(0); it.play() }
    }
    fun pause() { wanted = false; hushed = false; film?.let { ears.leave(); it.pause(); return }; exo?.pause() }
    fun seekTo(ms: Long) { film?.let { it.seek(ms / 1000.0); return }; exo?.let { it.seekTo(ms); return }; last = ms }
    fun release() {
        gone = true; ears.leave(); view?.takeIf { bound }?.surfaceTextureListener = null
        val s = surface; surface = null
        film?.closeThen { s?.release(); null } ?: s?.release(); film = null; exo?.release(); exo = null
    }
}
