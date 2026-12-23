package com.lormusic.app.service

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

class TrackToneTest {
    private val model = MixModel(JSONObject(File("src/main/assets/${MixModel.FILE}").readText()))

    private fun tone(bpm: Double?, tonic: Int = 9, minor: Boolean = true, sure: Double = .9) = TrackTone(bpm, Key(tonic, minor), sure)

    @Test fun `the same key and the nearest tempo which is not slower`() {
        val now = tone(124.0)
        assertEquals(3, pickNext(now, listOf(tone(123.0), tone(124.0, tonic = 4), tone(128.0), tone(125.0), null), model))
        assertEquals(1, pickNext(now, listOf(tone(126.0), tone(124.0)), model))
    }

    @Test fun `a much faster song only when nothing is close`() {
        assertEquals(1, pickNext(tone(100.0), listOf(tone(90.0), tone(128.0), tone(140.0)), model))
        assertEquals(2, pickNext(tone(100.0), listOf(tone(90.0), tone(128.0), tone(103.0)), model))
    }

    @Test fun `nothing is chosen by guesses`() {
        assertNull(pickNext(tone(124.0), listOf(tone(124.0, sure = .3), tone(null), tone(124.0, minor = false)), model))
        assertNull(pickNext(tone(124.0, sure = .2), listOf(tone(124.0)), model))
        assertNull(pickNext(tone(124.0), listOf(tone(120.0), tone(100.0)), model))
    }

    @Test fun `names on the wheel`() {
        // As in the videos: B major is 1B, G sharp minor 1A, C sharp major 3B, A minor 8A, C sharp minor 12A.
        assertEquals(listOf("1B", "1A", "3B", "8A", "12A", "8B"), listOf(Key(11, false), Key(8, true), Key(1, false), Key(9, true), Key(1, true), Key(0, false)).map { it.camelot })
        assertTrue(Key(9, true).near(Key(0, false))); assertTrue(Key(9, true).near(Key(4, true))); assertFalse(Key(1, true).near(Key(9, true)))
    }

    @Test fun `hears the key of chords`() {
        for ((tonic, minor) in listOf(9 to true, 0 to false, 3 to true)) {
            val ear = Ear(44100, 20, true); val third = if (minor) 3 else 4
            // First, fourth and fifth step, with a bass.
            val chords = if (minor) listOf(0 to 3, 5 to 3, 7 to 3, 0 to 3) else listOf(0 to 4, 5 to 4, 7 to 4, 0 to 4)
            for (i in 0 until 44100 * 20) {
                val (step, up) = chords[i / 44100 / 2 % 4]; val root = 48 + tonic + step
                val value = listOf(root - 12, root, root + up, root + 7, root + 12).sumOf { n -> (1..3).sumOf { h -> sin(2 * PI * h * 440 * 2.0.pow((n - 69) / 12.0) * i / 44100) / h } }
                ear.hear(value * .06)
            }
            val (key, sure) = model.key.tell(ear.notes()!!)
            assertEquals("$tonic third $third sure $sure", Key(tonic, minor), key)
        }
    }

    @Test fun `is remembered as it was`() {
        for (tone in listOf(tone(124.03), TrackTone(null, null, 0.0))) assertEquals(tone, TrackTone.load(tone.save()))
        assertNull(TrackTone.load(null)); assertNull(TrackTone.load("nonsense"))
    }

    @Test fun `the queue on screen follows`() {
        assertEquals(listOf("a", "c", "b"), inOrder(listOf("a", "b", "c"), listOf("a", "c", "b")) { it })
        assertEquals(listOf("a", "b"), inOrder(listOf("a", "b"), listOf("a", "x")) { it })
        assertEquals(listOf("a", "b", "a"), inOrder(listOf("a", "a", "b"), listOf("a", "b", "a")) { it })
    }
}
