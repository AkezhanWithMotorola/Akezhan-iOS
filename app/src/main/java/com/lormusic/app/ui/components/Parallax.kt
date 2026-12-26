package com.lormusic.app.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.provider.Settings
import android.view.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import com.lormusic.app.NoticeSwitches
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.tanh

/**
 * Turns the movement of the phone into a lean of -1..1 on both axes. A lean which is held becomes the new rest
 * position after a few seconds, so the picture is straight however the phone is held.
 */
internal class TiltTracker {
    private var x = 0f
    private var y = 0f
    private var restX = Float.NaN
    private var restY = 0f

    /** Angular speeds in rad/s about the axes of the screen. */
    fun turn(aboutX: Float, aboutY: Float, seconds: Float): Offset {
        if (seconds <= 0f || seconds > .5f) return lean()
        val keep = exp(-seconds / REST)
        // The noise of a phone lying on a table must not move anything.
        x = (x + quiet(aboutY) * seconds) * keep
        y = (y + quiet(aboutX) * seconds) * keep
        return lean()
    }

    /** For phones without a gyroscope: gravity (or the accelerometer, which feels it, too) in units of g along the axes of the screen. */
    fun gravity(alongX: Float, alongY: Float, seconds: Float): Offset {
        if (restX.isNaN()) { restX = alongX; restY = alongY }
        val follow = 1f - exp(-seconds.coerceIn(0f, .5f) / REST)
        restX += (alongX - restX) * follow
        restY += (alongY - restY) * follow
        val soft = 1f - exp(-seconds.coerceIn(0f, .5f) / .12f)
        x += (restX - alongX - x) * soft
        y += (restY - alongY - y) * soft
        return lean()
    }

    private fun quiet(speed: Float) = if (abs(speed) < .015f) 0f else speed
    private fun lean() = Offset(tanh(x / FULL), tanh(y / FULL))

    private companion object {
        const val REST = 3.5f
        /** Radians after which the lean is about three quarters of the way. */
        const val FULL = .32f
    }
}

/** The lean of the phone. Read it while drawing only; it changes with every frame. */
val LocalTilt = staticCompositionLocalOf<State<Offset>?> { null }

/** Listens to the sensors while the app is on the screen and gives the lean to everything inside. */
@Composable
fun ParallaxHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val on = NoticeSwitches.of(context).parallax && remember { hasTilt(context) }
    val tilt = remember { mutableStateOf(Offset.Zero) }
    if (on) LifecycleStartEffect(context) {
        val listener = TiltListener(context, tilt)
        listener.start()
        onStopOrDispose { listener.stop(); tilt.value = Offset.Zero }
    }
    CompositionLocalProvider(LocalTilt provides if (on) tilt else null, content = content)
}

private fun sensor(manager: SensorManager) = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) ?: manager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

internal fun hasTilt(context: Context) = context.getSystemService(SensorManager::class.java)?.let(::sensor) != null

private class TiltListener(private val context: Context, private val tilt: MutableState<Offset>) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val tracker = TiltTracker()
    private var last = 0L

    fun start() {
        // Someone who removed animations or saves the battery does not want this either.
        if (Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return
        if (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) return
        manager.registerListener(this, sensor(manager) ?: return, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() = manager.unregisterListener(this)

    override fun onSensorChanged(event: SensorEvent) {
        val seconds = if (last == 0L) 0f else (event.timestamp - last) / 1e9f
        last = event.timestamp
        @Suppress("DEPRECATION")
        val turned = context.getSystemService(android.view.WindowManager::class.java).defaultDisplay.rotation
        // The axes of the sensor belong to the phone, not to the turned screen.
        val (x, y) = when (turned) {
            Surface.ROTATION_90 -> -event.values[1] to event.values[0]
            Surface.ROTATION_180 -> -event.values[0] to -event.values[1]
            Surface.ROTATION_270 -> event.values[1] to -event.values[0]
            else -> event.values[0] to event.values[1]
        }
        val next = if (event.sensor.type == Sensor.TYPE_GYROSCOPE) tracker.turn(x, y, seconds)
            else tracker.gravity(x / SensorManager.GRAVITY_EARTH, -y / SensorManager.GRAVITY_EARTH, seconds)
        // Less than a tenth of a pixel is not worth a frame.
        if ((next - tilt.value).getDistance() > .003f) tilt.value = next
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/**
 * Lifts an element over the page by [depth]: it slides that far when the phone leans. A negative depth puts it
 * behind the page, with [spare] as the scale which hides the uncovered edges.
 * @param lean degrees by which the element turns with the phone.
 */
fun Modifier.parallax(depth: Dp, spare: Float = 1f, lean: Float = 0f): Modifier = composed {
    val tilt = LocalTilt.current ?: return@composed Modifier
    graphicsLayer {
        val at = tilt.value
        translationX = at.x * depth.toPx()
        translationY = at.y * depth.toPx()
        scaleX = spare
        scaleY = spare
        if (lean != 0f) {
            rotationY = at.x * lean
            rotationX = -at.y * lean
            cameraDistance = 14f * density
        }
    }
}
