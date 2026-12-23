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
    // Sonification follows the ringer: a muted phone stays silent.
    private val pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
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
        if (!switches.sounds) return
        val id = ids.getValue(cue)
        if (id !in ready) { waiting = cue; return }
        val stream = pool.play(id, 1f, 1f, 1, if (cue == Cue.THINK) -1 else 0, 1f)
        if (cue == Cue.THINK) { quiet(); thinking = stream } else { if (playing.size > 3) playing.removeAt(0); playing += stream }
    }

    /** Ends the loop played while the assistant thinks. */
    fun quiet() {
        if (waiting == Cue.THINK) waiting = null
        if (thinking != 0) pool.stop(thinking)
        thinking = 0
    }

    /** Silence at once: the microphone is about to listen. */
    fun hush() { waiting = null; quiet(); playing.forEach(pool::stop); playing.clear() }

    fun release() = pool.release()
}
