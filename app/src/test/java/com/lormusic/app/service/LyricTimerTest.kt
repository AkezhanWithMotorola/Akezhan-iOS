package com.lormusic.app.service

import com.lormusic.app.model.LyricLine
import org.junit.Assert.*
import org.junit.Test

class LyricTimerTest {
    private fun letters(s: String) = "aienoutsrmkldghybpwcvjzf'qx".let { all -> s.map { all.indexOf(it) + 4 } }
    private fun String.spelled() = lettersOf(this).map { "aienoutsrmkldghybpwcvjzf'qx"[it - 4] }.joinToString("")

    /** What the aligner would say of [sung]: every letter of it is heard for a moment at its time. */
    private fun heard(seconds: Int, vararg sung: Pair<String, Double>): FloatArray {
        val all = FloatArray(seconds * 50 * LyricTimer.LETTERS) { if (it % LyricTimer.LETTERS == 0) -.05f else -7f }
        for ((word, at) in sung) letters(word).forEachIndexed { i, letter -> val t = (at * 50).toInt() + i * 4; all[t * LyricTimer.LETTERS] = -4f; all[t * LyricTimer.LETTERS + letter] = -.1f }
        return all
    }

    @Test fun `words of lines without times`() {
        val sound = heard(30, "hello" to 5.0, "world" to 6.0, "yeah" to 9.0, "good" to 12.0, "night" to 13.5)
        val lines = lay(sound, listOf(LyricLine(content = "[Verse]"), LyricLine(content = "Hello, world!"), LyricLine(content = "Good night")))!!
        assertEquals(listOf("Hello,", "world!"), lines[1].timedSpans.map { lines[1].content.substring(it.start, it.end) })
        assertEquals(listOf(5000L, 6000L), lines[1].timedSpans.map { it.timeMs })
        // The "yeah" nobody wrote down moves nothing.
        assertEquals(listOf(12000L, 13500L), lines[2].timedSpans.map { it.timeMs })
        assertEquals(5000L, lines[1].timeStampMs); assertEquals(12000L, lines[2].timeStampMs); assertTrue(lines[0].timeStampMs in 1..4999)
        // A word ends before the next begins, and does not go on through a rest.
        for (span in lines.flatMap { it.timedSpans }) assertTrue(span.endTimeMs!! > span.timeMs)
        assertTrue(lines[1].timedSpans[1].endTimeMs!! < 7500)
    }

    @Test fun `a line is looked for around its time`() {
        // The same words twice: the times of the lines tell which.
        val sound = heard(40, "love" to 4.0, "you" to 5.0, "love" to 20.0, "you" to 21.0)
        val line = lay(sound, listOf(LyricLine(timeStampMs = 20_400, content = "Love you")))!!.single()
        assertEquals(20_000L, line.timeStampMs); assertEquals(listOf(20_000L, 21_000L), line.timedSpans.map { it.timeMs })
    }

    @Test fun `other words are told from the right ones`() {
        val sound = heard(40, "somebody" to 4.0, "told" to 6.0, "me" to 7.0, "you" to 8.0, "had" to 9.0)
        assertNull(lay(sound, listOf(LyricLine(content = "Quizzical jazz fjord vexing"), LyricLine(content = "Kapow zigzag"))))
        assertNull(lay(sound, listOf(LyricLine(content = "[Instrumental]")))); assertNull(lay(sound, listOf(LyricLine(content = "word ".repeat(2000)))))
    }

    @Test fun `lyrics which are late as a whole are put right`() {
        val words = listOf("somebody", "told", "me", "good", "night", "world"); val at = listOf(5.0, 9.0, 12.0, 17.0, 21.0, 26.0)
        val sound = heard(40, *words.zip(at).toTypedArray())
        val late = words.zip(at).mapIndexed { i, (w, t) -> LyricLine((t * 1000).toLong() + 1500 + i % 3 * 100, w) }
        assertEquals(at.map { (it * 1000).toLong() }, layClose(sound, late)!!.map { it.timeStampMs })
        // Of another song, or with too few lines to tell: nothing is touched.
        assertNull(layClose(sound, listOf("quizzical", "jazz", "fjord", "vexing", "kapow", "zigzag").mapIndexed { i, w -> LyricLine((at[i] * 1000).toLong() + i % 2 * 1900, w) }))
        assertNull(layClose(sound, late.take(3)))
    }

    @Test fun `every script is written as uroman does`() {
        assertEquals(listOf("obem", "sesh", "eshche", "zhuldyz", "suiemin", "moi", "ss", "oeuvre", "nandu", "don't"), listOf("Объём", "съешь", "ещё", "жұлдыз", "сүйемін", "мой", "ß", "œuvre", "ñandú", "Don’t").map { it.spelled() })
        assertEquals("", "2024".spelled()); assertEquals("", "—".spelled())
        // Signs which are not sung belong to the word before them.
        val line = LyricLine(content = "Раз — два, 3!")
        assertEquals(listOf("Раз —", "два, 3!"), line.words().map { line.content.substring(it.start, it.end) })
    }

    @Test fun `is remembered as it was`() {
        val lines = listOf(LyricLine(1500, "Да \"нет\"", timedSpans = listOf(com.lormusic.app.model.LyricSpan(0, 2, 1500, 1700), com.lormusic.app.model.LyricSpan(3, 8, 1800))), LyricLine(1501, "Yes", isTranslation = true))
        assertEquals(lines, com.lormusic.app.data.LyricWords.linesOf(com.lormusic.app.data.LyricWords.textOf(lines)))
    }
}
