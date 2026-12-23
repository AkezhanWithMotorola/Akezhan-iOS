package com.lormusic.app

import com.lormusic.app.service.LevelTimeline
import com.lormusic.app.service.Spectrum
import com.lormusic.app.ui.components.TypedLetters
import com.lormusic.app.ui.components.editOf
import com.lormusic.app.ui.components.gather
import com.lormusic.app.ui.components.risingPieces
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class MotionTest {
    private fun tone(hertz: Double, volume: Double = .5) = FloatArray(Spectrum.SIZE) { (volume * sin(2 * PI * hertz * it / 44100)).toFloat() }
    private fun peak(bands: FloatArray) = bands.indices.maxByOrNull { bands[it] }!!

    @Test fun `bass moves the first bars and treble the last`() {
        val low = peak(Spectrum().bands(tone(60.0), 44100))
        val middle = peak(Spectrum().bands(tone(900.0), 44100))
        val high = peak(Spectrum().bands(tone(9000.0), 44100))
        assertTrue("$low $middle $high", low < 5 && middle in 10..15 && high > 20)
    }

    @Test fun `silence is still and a quiet song is not`() {
        assertTrue(Spectrum().bands(FloatArray(Spectrum.SIZE), 44100).all { it == 0f })
        val quiet = Spectrum()
        assertTrue(quiet.bands(tone(440.0, .03), 44100).max() > .5f)
    }

    private fun level(value: Float) = FloatArray(Spectrum.BANDS) { value }

    @Test fun `bars show what is heard and not what is decoded`() {
        val line = LevelTimeline()
        line.playing(true, 1000)
        line.add(level(.1f), 100, 1000); line.add(level(.2f), 100, 1001); line.add(level(.3f), 100, 1002)
        assertEquals(.1f, line.at(1050)[0], 0f)
        assertEquals(.2f, line.at(1150)[0], 0f)
        line.playing(false, 1160)
        assertEquals(0f, line.at(1500)[0], 0f)
        line.playing(true, 5000)
        assertEquals(.2f, line.at(5010)[0], 0f)
        assertEquals(.3f, line.at(5045)[0], 0f)
        assertEquals(0f, line.at(5000 + 1_000_000_000L)[0], 0f)
    }

    @Test fun `sound prepared before the first play waits for it`() {
        val line = LevelTimeline()
        line.add(level(.4f), 100, 2000); line.add(level(.6f), 100, 2001)
        line.playing(true, 9000)
        assertEquals(.4f, line.at(9050)[0], 0f)
        assertEquals(.6f, line.at(9150)[0], 0f)
        line.clear(); line.add(level(.9f), 100, 9200)
        assertEquals(.9f, line.at(9201)[0], 0f)
    }

    @Test fun `bands are gathered into any number of bars`() {
        assertArrayEquals(floatArrayOf(1f, 3f), gather(floatArrayOf(0f, 2f, 3f, 3f), 2), 0f)
        for (count in 1..40) assertEquals(count, gather(level(.5f), count).onEach { assertEquals(.5f, it, .001f) }.size)
    }

    @Test fun `letters rise one by one and long texts in groups`() {
        assertArrayEquals(intArrayOf(1, 2, 3), risingPieces("abc"))
        assertArrayEquals(intArrayOf(1, 3), risingPieces("a😀"))
        val long = "word ".repeat(600)
        val ends = risingPieces(long)
        assertTrue(ends.size <= 180); assertEquals(long.length, ends.last())
        assertEquals(0, risingPieces("").size)
    }

    @Test fun `only typed letters move`() {
        assertEquals(Triple(4, 1, 0), editOf("hell", "hello").let { Triple(it.from, it.added, it.removed) })
        assertEquals(Triple(1, 0, 1), editOf("abc", "ac").let { Triple(it.from, it.added, it.removed) })
        val typed = TypedLetters()
        assertTrue(typed.changed("saved text").isEmpty())
        assertEquals(listOf(10 to 11), typed.changed("saved text!").map { it.from to it.to })
        typed.changed("A saved text!")
        assertEquals(listOf(12 to 13, 0 to 1, 1 to 2), typed.letters.map { it.from to it.to })
        typed.changed("")
        assertTrue(typed.letters.isEmpty())
    }
}
