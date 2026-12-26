package com.lormusic.app.service

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The voices of the hosts: Kokoro in Russian (https://huggingface.co/zaakirio/kokoro-ru, OpenRAIL), with its weights in 8 bits. It needs some 300 MB of memory while it
 * speaks, so it is opened for one thing to say and closed again. @param network the file as it lies in the app, not on the heap.
 */
internal class RadioVoice(network: ByteBuffer) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { it.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4)); environment.createSession(network, it) }
    private val letters = session.metadata.customMetadata.getValue("letters")

    /** [sounds] as [Speech.write] writes them, as sound of [RATE] samples a second. Null when there is nothing to say. */
    fun say(sounds: String, host: Long): FloatArray? {
        val known = sounds.map { letters.indexOf(it).toLong() }.filter { it > 0 }.take(LONGEST)
        if (known.size < 2) return null
        val ids = LongArray(known.size + 2).also { for ((i, id) in known.withIndex()) it[i + 1] = id }
        return OnnxTensor.createTensor(environment, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { input ->
            OnnxTensor.createTensor(environment, LongBuffer.wrap(longArrayOf(host)), longArrayOf(1)).use { who ->
                session.run(mapOf("input_ids" to input, "host" to who), setOf("waveform")).use { out ->
                    (out[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) }
                }
            }
        }
    }

    override fun close() = session.close()

    companion object {
        const val RATE = 24000
        const val FILE = "radio/voice.onnx"
        private const val LONGEST = 500
    }
}

/** A voice as it sounds from a studio: no rumble, clear, evenly loud and never too loud. Silence at both ends is cut off. @param air how much brighter it becomes, in dB. */
internal fun studio(voice: FloatArray, rate: Int, air: Double = 0.0): FloatArray {
    val loudest = voice.maxOfOrNull { abs(it) } ?: return voice
    if (loudest < 1e-4f) return FloatArray(0)
    val first = voice.indexOfFirst { abs(it) > loudest * .02f }; val last = voice.indexOfLast { abs(it) > loudest * .02f }
    val sound = DoubleArray(minOf(last + rate / 5, voice.size) - max(0, first - rate / 50)) { voice[max(0, first - rate / 50) + it].toDouble() }
    filter(sound, high(90.0, rate)); filter(sound, bell(220.0, 2.0, .9, rate)); filter(sound, bell(3200.0, 4.0, .8, rate))
    if (air > 0) filter(sound, shelf(5500.0, air, rate))
    // The compressor: what is louder than the threshold grows only a third as much.
    val rms = sqrt(sound.filter { abs(it) > loudest * .03 }.ifEmpty { sound.toList() }.sumOf { it * it } / sound.size.coerceAtLeast(1))
    val limit = rms * .9; val up = exp(-1.0 / (rate * .004)); val down = exp(-1.0 / (rate * .12)); var level = 0.0
    for (i in sound.indices) {
        val now = abs(sound[i]) * 1.4; level = now + (level - now) * (if (now > level) up else down)
        if (level > limit) sound[i] *= (level / limit).pow(-.6)
    }
    val spoken = sound.filter { abs(it) > 1e-3 }
    val gain = LOUD_VOICE / sqrt(spoken.sumOf { it * it } / spoken.size.coerceAtLeast(1)).coerceAtLeast(1e-5)
    val fade = rate / 100
    return FloatArray(sound.size) { i ->
        val x = sound[i] * gain
        // Round corners instead of cut ones.
        val soft = if (abs(x) < .6) x else (if (x > 0) 1 else -1) * (.6 + .28 * kotlin.math.tanh((abs(x) - .6) / .28))
        (soft * minOf(1.0, i / fade.toDouble(), (sound.size - 1 - i) / fade.toDouble())).toFloat()
    }
}
private const val LOUD_VOICE = .16

private fun filter(x: DoubleArray, k: DoubleArray) {
    var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
    for (i in x.indices) { val now = x[i]; val y = k[0] * now + k[1] * x1 + k[2] * x2 - k[3] * y1 - k[4] * y2; x2 = x1; x1 = now; y2 = y1; y1 = y; x[i] = y }
}
private fun high(hz: Double, rate: Int): DoubleArray {
    val w = 2 * PI * hz / rate; val a = sin(w) / 1.414; val c = cos(w); val n = 1 + a
    return doubleArrayOf((1 + c) / 2 / n, -(1 + c) / n, (1 + c) / 2 / n, -2 * c / n, (1 - a) / n)
}
private fun bell(hz: Double, db: Double, q: Double, rate: Int): DoubleArray {
    val g = 10.0.pow(db / 40); val w = 2 * PI * hz / rate; val a = sin(w) / (2 * q); val c = cos(w); val n = 1 + a / g
    return doubleArrayOf((1 + a * g) / n, -2 * c / n, (1 - a * g) / n, -2 * c / n, (1 - a / g) / n)
}

/** Everything above [hz] is [db] louder. */
private fun shelf(hz: Double, db: Double, rate: Int): DoubleArray {
    val g = 10.0.pow(db / 40); val w = 2 * PI * hz / rate; val c = cos(w); val b = 2 * sqrt(g) * sin(w) / 1.414; val n = (g + 1) - (g - 1) * c + b
    return doubleArrayOf(g * ((g + 1) + (g - 1) * c + b) / n, -2 * g * ((g - 1) + (g + 1) * c) / n, g * ((g + 1) + (g - 1) * c - b) / n, 2 * ((g - 1) - (g + 1) * c) / n, ((g + 1) - (g - 1) * c - b) / n)
}

/** Writes one channel of 16 bits. */
internal fun writeWave(file: File, sound: FloatArray, rate: Int) {
    val bytes = ByteBuffer.allocate(44 + sound.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    bytes.put("RIFF".toByteArray()).putInt(36 + sound.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        .put("data".toByteArray()).putInt(sound.size * 2)
    for (x in sound) bytes.putShort((x.coerceIn(-1f, 1f) * 32767).toInt().toShort())
    file.parentFile?.mkdirs(); file.writeBytes(bytes.array())
}

/**
 * Tells music from talk with YAMNet (Google, Apache 2.0, https://huggingface.co/jafet21/yamnetonnx): the radio does not play voice messages, lessons and audio books
 * which lie among the songs.
 */
internal class TalkModel(bytes: ByteArray) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { it.setIntraOpNumThreads(1); environment.createSession(bytes, it) }
    private var closed = false

    /** How likely it is talk and how likely music, 0 to 1. @param sound at 16000 samples a second. */
    @Synchronized fun hear(sound: FloatArray): Pair<Double, Double> = if (closed) 0.0 to 1.0 else OnnxTensor.createTensor(environment, FloatBuffer.wrap(sound), longArrayOf(sound.size.toLong())).use { input ->
        session.run(mapOf("waveform" to input), setOf("output_0")).use { out ->
            val tensor = out[0] as OnnxTensor; val rows = tensor.info.shape[0].toInt(); val all = tensor.floatBuffer
            var talk = 0.0; var music = 0.0
            for (i in 0 until rows) { talk += all[i * CLASSES + TALK]; music += all[i * CLASSES + MUSIC] }
            talk / rows to music / rows
        }
    }
    @Synchronized override fun close() { if (!closed) { closed = true; session.close() } }

    companion object {
        const val FILE = "radio/yamnet.onnx"
        private const val CLASSES = 521
        private const val TALK = 0
        private const val MUSIC = 132
        fun isTalk(heard: Pair<Double, Double>) = heard.first > .5 && heard.second < .25
    }
}
