package com.lormusic.app.service

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Not a check: writes down what the app hears of a folder of music, for tools/automix/teach.py. Runs only when AUTOMIX_MUSIC names the folder. */
class TeachDump {
    @Test fun dump() {
        val folder = System.getenv("AUTOMIX_MUSIC"); assumeTrue(folder != null)
        val out = File(System.getenv("AUTOMIX_OUT")!!).apply { mkdirs() }
        // name.RATE.raw: mono, 16 bits.
        File(folder!!).listFiles { f -> f.name.endsWith(".raw") }!!.toList().parallelStream().forEach { file ->
            val target = File(out, file.name.removeSuffix(".raw") + ".json")
            if (target.exists()) return@forEach
            val rate = file.name.split('.').let { it[it.size - 2] }.toInt()
            val x = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val length = x.remaining()
            fun hear(from: Int, seconds: Int) = Ear(rate, seconds, true).also { ear -> var i = from; while (i < length && !ear.full) ear.hear(x.get(i++) / 32768.0) }
            fun Double.short() = Math.round(this * 1000) / 1000.0
            fun numbers(all: DoubleArray) = JSONArray().also { a -> all.forEach { a.put(it.short()) } }
            val said = JSONObject().put("length", length * 1000.0 / rate)
            for ((name, from) in listOf("begin" to 0, "end" to (length - 60 * rate).coerceAtLeast(0))) {
                val begins = from * 1000.0 / rate; val ear = hear(from, 60); val edge = edgeOf(ear, begins, name == "end") ?: continue
                val tempo = edge.sound?.tempo ?: continue; val beats = ear.beats(tempo, begins) ?: continue
                said.put(name, JSONObject().put("first", beats.first.short()).put("period", beats.period).put("bar", tempo.bar.short()).put("strength", tempo.strength.short())
                    .put("between", JSONArray().also { a -> ear.beats(Tempo(tempo.period, tempo.bar + tempo.period / 2), begins)?.looks?.forEach { a.put(numbers(it)) } })
                    .put("from", edge.sound.from).put("until", edge.sound.until).put("looks", JSONArray().also { a -> beats.looks.forEach { a.put(numbers(it)) } }))
            }
            val middle = hear((length / 2 - 20 * rate).coerceAtLeast(0), 40)
            middle.colour(middle.tempo(0.0))?.let { said.put("colour", numbers(it)) }
            target.writeText(said.toString())
        }
    }
}
