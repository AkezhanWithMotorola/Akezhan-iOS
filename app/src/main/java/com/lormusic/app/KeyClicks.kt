package com.lormusic.app

import android.content.Context
import android.media.SoundPool

/** Clicks of the keys while text is typed into a field of the app. All of them were made for LorMusic. */
internal object KeyClicks {
    enum class Key(val file: Int) { LETTER(R.raw.key_letter), DELETE(R.raw.key_delete), WIDE(R.raw.key_wide) }

    private var pool: SoundPool? = null
    private val ids = IntArray(Key.entries.size)
    private val ready = mutableSetOf<Int>()
    private var waiting = 0

    /** The key which turned [old] into [new]; null when nothing was typed, for example when only the selection moved. */
    fun key(old: String, new: String): Key? = when {
        old == new -> null
        new.length < old.length -> Key.DELETE
        new.length == old.length + 1 -> {
            // The caret may stand anywhere: the new character is where the texts part.
            val at = old.indices.firstOrNull { old[it] != new[it] } ?: old.length
            if (new[at].isWhitespace()) Key.WIDE else Key.LETTER
        }
        // A suggestion with its space, or an emoji of several characters.
        new.last().isWhitespace() && !old.endsWith(new.last()) -> Key.WIDE
        else -> Key.LETTER
    }

    /** Loads the samples ahead, so that the first key is heard too. */
    fun prepare(context: Context) {
        if (pool != null || !NoticeSwitches.of(context).keys) return
        val made = appSounds(6)
        made.setOnLoadCompleteListener { _, id, status -> 
            if (status == 0) ready += id
            // The first key was pressed before its sound had been read.
            if (status == 0 && waiting == id) { waiting = 0; made.play(id, 1f, 1f, 1, 0, 1f) }
        }
        for (key in Key.entries) ids[key.ordinal] = made.load(context.applicationContext, key.file, 1)
        pool = made
    }

    fun play(context: Context, key: Key) {
        if (!NoticeSwitches.of(context).keys || context.getSystemService(android.media.AudioManager::class.java).muted()) return
        prepare(context)
        val id = ids[key.ordinal]
        if (id in ready) pool?.play(id, 1f, 1f, 1, 0, 1f) else waiting = id
    }

    fun typed(context: Context, old: String, new: String) { key(old, new)?.let { play(context, it) } }
}
