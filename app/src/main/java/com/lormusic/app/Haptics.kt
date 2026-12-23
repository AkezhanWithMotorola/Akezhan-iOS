package com.lormusic.app

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi

/**
 * What the hand should feel. Each kind is a tiny pattern of its own, so a tick of a slider, a flipped switch and
 * a finished download are told apart without looking.
 */
internal enum class Haptic(internal val beats: List<Beat>, internal val old: Int) {
    /** A step of a list, slider or dock. */
    TICK(listOf(Beat(TICK_, .45f)), HapticFeedbackConstants.CLOCK_TICK),
    /** An ordinary button. */
    TAP(listOf(Beat(CLICK_, .42f)), HapticFeedbackConstants.CONTEXT_CLICK),
    /** Play, pause and other weighty buttons. */
    FIRM(listOf(Beat(CLICK_, .9f)), HapticFeedbackConstants.VIRTUAL_KEY),
    /** Something moved to its new place: a cover, a window. */
    SNAP(listOf(Beat(TICK_, .35f), Beat(CLICK_, .62f, 38)), HapticFeedbackConstants.CONTEXT_CLICK),
    /** Something was picked up. */
    LIFT(listOf(Beat(RISE_, .5f), Beat(CLICK_, .6f, 12)), HapticFeedbackConstants.LONG_PRESS),
    ON(listOf(Beat(TICK_, .4f), Beat(CLICK_, .75f, 46)), HapticFeedbackConstants.CONTEXT_CLICK),
    OFF(listOf(Beat(CLICK_, .5f), Beat(TICK_, .25f, 46)), HapticFeedbackConstants.CLOCK_TICK),
    SUCCESS(listOf(Beat(CLICK_, .55f), Beat(CLICK_, 1f, 105)), if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK),
    WARN(listOf(Beat(CLICK_, .9f), Beat(CLICK_, .6f, 75), Beat(CLICK_, .9f, 75)), if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS);

    /** @param pause milliseconds of silence before the beat. */
    internal class Beat(val primitive: Int, val strength: Float, val pause: Int = 0)
}

// Values of VibrationEffect.Composition.PRIMITIVE_*, which older systems do not know.
private const val CLICK_ = 1
private const val RISE_ = 4
private const val TICK_ = 7

/** Plays [kind] unless haptics are off in the app or in the system. */
internal fun View.haptic(kind: Haptic) {
    if (!NoticeSwitches.of(context).haptics) return
    // From Android 13 a vibration can say that it answers a touch, and the system applies the user's settings to it.
    if (Build.VERSION.SDK_INT >= 33 && HapticEngine.play(context, kind)) return
    performHapticFeedback(kind.old)
}

@RequiresApi(33)
private object HapticEngine {
    private var vibrator: Vibrator? = null
    private var able: Boolean? = null
    private val effects = arrayOfNulls<VibrationEffect>(Haptic.entries.size)

    fun play(context: Context, kind: Haptic): Boolean {
        val motor = vibrator ?: (context.applicationContext.getSystemService(Vibrator::class.java) ?: return false).also { vibrator = it }
        val rich = able ?: motor.areAllPrimitivesSupported(Composition.PRIMITIVE_CLICK, Composition.PRIMITIVE_TICK, Composition.PRIMITIVE_QUICK_RISE).also { able = it }
        if (!rich) return false
        val effect = effects[kind.ordinal] ?: VibrationEffect.startComposition().apply {
            for (beat in kind.beats) addPrimitive(beat.primitive, beat.strength, beat.pause)
        }.compose().also { effects[kind.ordinal] = it }
        motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        return true
    }
}
