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

    @Test fun `a song at another tempo only when nothing is close`() {
        assertEquals(0, pickNext(tone(100.0), listOf(tone(90.0), tone(128.0), tone(140.0)), model))
        assertEquals(2, pickNext(tone(100.0), listOf(tone(90.0), tone(128.0), tone(103.0)), model))
    }

    @Test fun `nothing is chosen by guesses`() {
        assertNull(pickNext(tone(124.0), listOf(tone(null), null), model))
        assertNull(pickNext(tone(null), listOf(tone(124.0)), model))
    }

    @Test fun `when no beats fit the nearest tempo follows`() {
        assertEquals(1, pickNext(tone(124.0), listOf(tone(150.0), tone(136.0, tonic = 1), tone(90.0)), model))
        // Twice as fast is the same beat.
        assertEquals(2, pickNext(tone(100.0), listOf(tone(130.0), tone(145.0, tonic = 1), tone(224.0, tonic = 1)), model))
        assertEquals(1, pickNext(tone(124.0), listOf(tone(160.0), tone(110.0)), model))
        assertTrue(together(tone(124.0), tone(126.0))); assertTrue(together(tone(70.0), tone(141.0)))
        assertFalse(together(tone(104.0), tone(120.0))); assertFalse(together(tone(124.0), tone(124.0, tonic = 1))); assertFalse(together(tone(124.0), tone(null)))
    }

    @Test fun `without the same key a neighbour whose beats fit`() {
        val now = tone(124.0)
        // E minor is a step from A minor, C sharp minor is far away.
        assertEquals(2, pickNext(now, listOf(tone(124.0, tonic = 1), tone(124.0, sure = .3), tone(126.0, tonic = 4)), model))
        assertEquals(1, pickNext(now, listOf(tone(150.0), tone(126.0, tonic = 4)), model))
        assertEquals(1, pickNext(now, listOf(tone(150.0), tone(126.0, sure = .3)), model))
        assertEquals(1, pickNext(now, listOf(tone(124.0, tonic = 1), tone(126.0, sure = .3)), model))
    }

    @Test fun `of two equal songs the one which sounds alike`() {
        fun song(bpm: Double, vararg style: Float) = TrackTone(bpm, Key(9, true), .9, style)
        val now = song(124.0, 1f, 0f)
        assertEquals(1, pickNext(now, listOf(song(124.0, 0f, 1f), song(124.0, .8f, .6f), song(124.0, -1f, 0f)), model))
        // The tempo still comes first.
        assertEquals(0, pickNext(now, listOf(song(124.0, 0f, 1f), song(130.0, 1f, 0f)), model))
    }

    @Test fun `of two equal songs the one in the same mood`() {
        fun song(vararg mood: Float) = TrackTone(124.0, Key(9, true), .9, floatArrayOf(1f, 0f), mood)
        assertEquals(1, pickNext(song(.8f, .7f, .8f), listOf(song(.3f, .4f, .4f), song(.75f, .7f, .8f)), model))
    }

    @Test fun `the app computes what was trained`() {
        val check = JSONObject(File("../tools/automix/check.json").readText()); val key = check.getJSONObject("key")
        val chances = model.key.chances(key.getJSONArray("sheet").let { s -> Array(s.length()) { s.getJSONArray(it).floats() } })
        for (i in 0..23) assertEquals(key.getJSONArray("chances").getDouble(i), chances[i], .003)
        val phrases = check.getJSONObject("phrases")
        fun beats(name: String) = Beats(0.0, 500.0, phrases.getJSONArray(name).let { a -> Array(a.length()) { i -> a.getJSONArray(i).let { r -> DoubleArray(r.length()) { r.getDouble(it) } } } })
        val first = model.phrases.first(beats("looks"), beats("between"))
        for (i in 0..7) assertEquals(phrases.getJSONArray("first").getDouble(i), first[i], .003)
        val news = model.phrases.plain(beats("looks").looks, 0)
        for (i in 1 until news.size) assertEquals("bar $i", phrases.getJSONArray("news").getDouble(i), news[i], .003)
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
        for (tone in listOf(tone(124.03), TrackTone(null, null, 0.0), TrackTone(90.0, Key(1, false), .7, floatArrayOf(.25f, -.5f), floatArrayOf(.5f, .7f, .2f)))) TrackTone.load(tone.save())!!.let { assertEquals(tone.bpm, it.bpm); assertEquals(tone.key, it.key); assertEquals(tone.sure, it.sure, 0.0); assertArrayEquals(tone.style, it.style, 0f); assertArrayEquals(tone.mood, it.mood, 0f) }
        assertNull(TrackTone.load(null)); assertNull(TrackTone.load("nonsense"))
    }

    @Test fun `the queue on screen follows`() {
        assertEquals(listOf("a", "c", "b"), inOrder(listOf("a", "b", "c"), listOf("a", "c", "b")) { it })
        assertEquals(listOf("a", "b"), inOrder(listOf("a", "b"), listOf("a", "x")) { it })
        assertEquals(listOf("a", "b", "a"), inOrder(listOf("a", "a", "b"), listOf("a", "b", "a")) { it })
        // A recommended song came in between; what nobody knows changes nothing.
        assertEquals(listOf("a", "r", "b"), inOrder(listOf("a", "b"), listOf("a", "r", "b"), { it.takeIf { id -> id == "r" } }) { it })
        assertEquals(listOf("a", "b"), inOrder(listOf("a", "b"), listOf("a", "x", "b"), { null }) { it })
        assertEquals(listOf("a", "b", "c"), inOrder(listOf("a", "b", "c"), listOf("a", "c"), { null }) { it })
    }
}
