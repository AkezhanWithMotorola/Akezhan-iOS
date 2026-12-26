package com.lormusic.app.service

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** What the listener has chosen for the sound: the players ask for it while they play, the settings change it. */
internal object SoundTuning {
    @Volatile var effect = EffectChoice(); private set
    @Volatile var highs = false; private set
    @Volatile private var model: HighsModel? = null
    @Volatile private var prefs: SharedPreferences? = null
    private var app: Context? = null

    @Synchronized fun start(context: Context) {
        if (prefs != null) return
        app = context.applicationContext
        val saved = context.applicationContext.getSharedPreferences("sound", Context.MODE_PRIVATE)
        effect = EffectChoice(Effect.entries.firstOrNull { it.name == saved.getString("effect", null) } ?: Effect.NONE,
            saved.getFloat("amount", .5f).coerceIn(0f, 1f), saved.getFloat("size", .5f).coerceIn(0f, 1f))
        highs = saved.getBoolean("highs", false)
        prefs = saved
        if (highs) load()
    }

    fun choose(choice: EffectChoice) {
        effect = choice
        prefs?.edit()?.putString("effect", choice.effect.name)?.putFloat("amount", choice.amount)?.putFloat("size", choice.size)?.apply()
    }

    fun giveHighs(on: Boolean) {
        highs = on
        prefs?.edit()?.putBoolean("highs", on)?.apply()
        if (on) load()
    }

    /** Null until it is read: the sound never waits for it. */
    fun model(): HighsModel? = model

    private fun load() {
        val context = app ?: return
        if (model != null) return
        kotlin.concurrent.thread(name = "highs") {
            runCatching { model = HighsModel(JSONObject(context.assets.open(HighsModel.FILE).bufferedReader().use { it.readText() })) }
                .onFailure { android.util.Log.w("Sound", "No highs", it) }
        }
    }
}
