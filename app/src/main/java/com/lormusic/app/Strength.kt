package com.lormusic.app

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** What the phone can do, and whether anybody looks at the app. Nothing is left out on a weak phone: the same pictures are drawn, but not more often and not finer than one can see. */
internal object Strength {
    /** Little memory, or few and slow cores. */
    var weak = false; private set

    private val shown = MutableStateFlow(true)
    /** Whether a page of the app is on the screen. */
    val visible: StateFlow<Boolean> get() = shown

    fun watch(app: Application) {
        val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memory = ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) }.totalMem
        weak = isWeak(manager?.isLowRamDevice == true, memory, Runtime.getRuntime().availableProcessors())
        shown.value = false
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var count = 0
            override fun onActivityStarted(a: Activity) { count++; shown.value = true }
            override fun onActivityStopped(a: Activity) { count = (count - 1).coerceAtLeast(0); shown.value = count > 0 }
            override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
            override fun onActivityResumed(a: Activity) = Unit
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }

    /** @param memory in bytes; a phone sold with 4 GB reports about 3.6. */
    internal fun isWeak(low: Boolean, memory: Long, cores: Int) = low || memory in 1..3_900_000_000L || cores <= 4

    /** Between two pictures of something that only drifts: sixty a second are enough on any screen, thirty on a weak phone. */
    suspend fun breathe() = delay(if (weak) 24 else 10)

    /** Waits for [milliseconds], or in the background for [away], unless somebody opens the app before. */
    suspend fun pause(milliseconds: Long, away: Long) { if (shown.value) delay(milliseconds) else withTimeoutOrNull(away) { shown.first { it } } }
}
