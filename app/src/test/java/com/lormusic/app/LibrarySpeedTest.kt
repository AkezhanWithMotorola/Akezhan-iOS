package com.lormusic.app

import com.lormusic.app.data.AlphaNumericComparator
import com.lormusic.app.ui.components.decodeSample
import java.math.BigInteger
import java.text.Collator
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySpeedTest {
    /** The plain comparison the fast one has to agree with: digit runs as numbers, everything else letter by letter. */
    private fun plain(a: String, b: String): Int {
        val collator = Collator.getInstance()
        val x = a.trim()
        val y = b.trim()
        if (x.isEmpty() || y.isEmpty()) return x.isNotEmpty().compareTo(y.isNotEmpty())
        val parts = Regex("\\p{Nd}+|(?s).")
        val left = parts.findAll(x).map { it.value }.toList()
        val right = parts.findAll(y).map { it.value }.toList()
        for ((p, q) in left.zip(right)) {
            val order = if (p[0].isDigit() && q[0].isDigit()) BigInteger(p).compareTo(BigInteger(q)) else collator.compare(p, q)
            if (order != 0) return order
        }
        return Integer.signum(x.length - y.length)
    }

    @Test
    fun `fast comparison keeps the order`() {
        val random = Random(7)
        val alphabet = "aAbBzéÉeёЁеЕяЯ 0123456789 -_.(!)ßñ'\"&"
        val names = List(260) { String(CharArray(random.nextInt(9)) { alphabet[random.nextInt(alphabet.length)] }) } +
            listOf("Track 2", "Track 10", "track 10", "Track 010", "99999999999999999999", "100000000000000000000", "", "  ")
        val fast = AlphaNumericComparator()
        for (a in names) for (b in names) assertEquals("«$a» and «$b»", Integer.signum(plain(a, b)), Integer.signum(fast.compare(a, b)))
    }

    @Test
    fun `covers are decoded no smaller than needed`() {
        assertEquals(4, decodeSample(3000, 3000, 420))
        assertEquals(2, decodeSample(3000, 3000, 1200))
        assertEquals(1, decodeSample(500, 500, 420))
        assertEquals(1, decodeSample(-1, -1, 420))
        for (side in 1..4000 step 7) {
            val left = side / decodeSample(side, side / 2, 420)
            assertEquals(true, left >= minOf(side, 420) && left < 840 || side < 420)
        }
    }
}
