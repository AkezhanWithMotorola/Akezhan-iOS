package com.lormusic.app.service

import android.media.AudioDeviceInfo
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/** What plays the songs: the player of the app itself, [OwnDeck], or the one of Media3, [ExoDeck]. Everybody else in the app sees no difference. */
@OptIn(UnstableApi::class)
interface Deck : Player {
    /** The number under which the equalizer of the phone finds the sound. */
    val audioSessionId: Int
    /** What the song is made of. */
    val audioFormat: Format?
    fun setPreferredAudioDevice(device: AudioDeviceInfo?)
}

/** Media3 as it is. */
@OptIn(UnstableApi::class)
internal class ExoDeck(private val exo: ExoPlayer) : ForwardingPlayer(exo), Deck {
    override val audioSessionId get() = exo.audioSessionId
    override val audioFormat get() = exo.audioFormat
    override fun setPreferredAudioDevice(device: AudioDeviceInfo?) = exo.setPreferredAudioDevice(device)
}
