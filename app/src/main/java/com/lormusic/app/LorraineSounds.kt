package com.lormusic.app

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/** Short sounds of the assistant. All of them were made for LorMusic. */
internal class LorraineSounds(context: Context) {
    enum class Cue(val file: Int) {
        OPEN(R.raw.lorraine_open), THINK(R.raw.lorraine_think), DONE(R.raw.lorraine_done), ANSWER(R.raw.lorraine_answer)
    }

    private val switches = NoticeSwitches.of(context)
    private val ringer = context.getSystemService(android.media.AudioManager::class.java)
    private val hands = android.os.Handler(android.os.Looper.getMainLooper())
    private val pool = appSounds(4)
    private val ids = Cue.entries.associateWith { pool.load(context, it.file, 1) }
    private val ready = mutableSetOf<Int>()
    private var waiting: Cue? = null
    private var thinking = 0
    private val playing = mutableListOf<Int>()

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            if (status == 0) ready += id
            waiting?.takeIf { ids[it] == id }?.let { waiting = null; play(it) }
        }
    }

    fun play(cue: Cue) {
        if (!switches.sounds || ringer.muted()) return
        val id = ids.getValue(cue)
        if (id !in ready) { waiting = cue; return }
        val stream = pool.play(id, 1f, 1f, 1, if (cue == Cue.THINK) -1 else 0, 1f)
        if (cue == Cue.THINK) { quiet(); thinking = stream } else { if (playing.size > 3) playing.removeAt(0); playing += stream }
    }

    /** Ends the loop played while the assistant thinks. */
    fun quiet() {
        if (waiting == Cue.THINK) waiting = null
        val stream = thinking
        thinking = 0
        if (stream == 0) return
        // A loop cut in the middle of a wave would crack.
        for (i in 1..5) hands.postDelayed({ if (i < 5) pool.setVolume(stream, 1f - i / 5f, 1f - i / 5f) else pool.stop(stream) }, i * 25L)
    }

    /** Silence at once: the microphone is about to listen. */
    fun hush() { waiting = null; quiet(); playing.forEach(pool::stop); playing.clear() }

    fun release() { hands.removeCallbacksAndMessages(null); pool.release() }
}

/**
 * Sounds of the app go with the volume of the music. As system sounds they were silent on every phone which is set to
 * vibrate, and that is most of them.
 */
internal fun appSounds(streams: Int): SoundPool = SoundPool.Builder().setMaxStreams(streams).setAudioAttributes(AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()

/** Only "silent" is a wish for silence; "vibrate" is how phones are usually carried. */
internal fun android.media.AudioManager?.muted() = this?.ringerMode == android.media.AudioManager.RINGER_MODE_SILENT
