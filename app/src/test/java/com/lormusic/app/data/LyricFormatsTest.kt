package com.lormusic.app.data

import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.LyricSpan
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LyricFormatsTest {
    private fun words(line: LyricLine) = line.timedSpans.map { line.content.substring(it.start, it.end) to it.timeMs }

    @Test fun `plain lrc as before`() {
        val lines = LyricFormats.lines("\uFEFF[ti:Song]\n[ar:Me]\n[00:12.5]One\n[01:02.03]Two (yes)\n[1:03]Three\n[00:20.00]\n[00:05.123]作词 : 某人\n[02:00.00]♪")
        assertEquals(listOf(12500L to "One", 62030L to "Two (yes)", 63000L to "Three", 120000L to "♪"), lines.map { it.timeStampMs to it.content })
        assertTrue(lines.last().isInstrumental); assertTrue(lines.all { it.timedSpans.isEmpty() })
        assertEquals(listOf(LyricLine(content = "[Verse 1: Me]"), LyricLine(content = "Only text")), LyricFormats.lines("[Verse 1: Me]\n\nOnly text\n"))
        assertTrue(LyricFormats.lines("").isEmpty())
    }

    @Test fun `a chorus with several times and an offset`() {
        val lines = LyricFormats.lines("[offset:+500]\n[01:10.00][00:10.00]Chorus\n[00:20.00] [00:40.00]Again")
        assertEquals(listOf(9500L to "Chorus", 19500L to "Again", 39500L to "Again", 69500L to "Chorus"), lines.map { it.timeStampMs to it.content })
    }

    @Test fun `times of words in both ways of writing`() {
        for (raw in listOf("[00:10.00]<00:10.00>Hello <00:10.50>my <00:11.00>world<00:12.00>", "[00:10.00]Hello [00:10.50]my [00:11.00]world[00:12.00]")) {
            val line = LyricFormats.lines(raw).single()
            assertEquals("Hello my world", line.content); assertEquals(listOf("Hello" to 10000L, "my" to 10500L, "world" to 11000L), words(line))
            assertEquals(listOf(10500L, 11000L, 12000L), line.timedSpans.map { it.endTimeMs })
        }
        // One mark for everything says nothing about the words.
        assertTrue(LyricFormats.lines("[00:10.00]<00:10.00>Hello my world").single().timedSpans.isEmpty())
        val twice = LyricFormats.lines("[00:10.00][00:30.00]<00:10.00>Hey <00:11.00>you"); assertEquals(listOf("Hey" to 30000L, "you" to 31000L), words(twice[1]))
    }

    @Test fun `the lines of netease`() {
        val lines = LyricFormats.lines("{\"t\":0,\"c\":[{\"tx\":\"作词: \"}]}\n[16210,3460](16210,670,0)Hello(16880,410,0) (oh)(17290,300,0) you")
        assertEquals("Hello (oh) you", lines.single().content); assertEquals(16210L, lines.single().timeStampMs)
        assertEquals(listOf("Hello" to 16210L, "(oh)" to 16880L, "you" to 17290L), words(lines.single())); assertEquals(17590L, lines.single().timedSpans.last().endTimeMs)
    }

    @Test fun `lyrics in the tags of a file`() {
        val text = byteArrayOf(3) + "eng".toByteArray() + "about".toByteArray() + byteArrayOf(0) + "[00:01.00]Да".toByteArray()
        assertEquals("[00:01.00]Да", LyricFormats.unsynced(text))
        val wide = byteArrayOf(1) + "eng".toByteArray() + byteArrayOf(-1, -2, 0, 0) + byteArrayOf(-1, -2) + "Привет".toByteArray(Charsets.UTF_16LE)
        assertEquals("Привет", LyricFormats.unsynced(wide))
        fun at(ms: Int) = byteArrayOf((ms shr 24).toByte(), (ms shr 16).toByte(), (ms shr 8).toByte(), ms.toByte())
        val head = byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(2, 1, 0)
        val whole = head + "First line".toByteArray() + byteArrayOf(0) + at(1000) + "Second one".toByteArray() + byteArrayOf(0) + at(65000)
        assertEquals(listOf(1000L to "First line", 65000L to "Second one"), LyricFormats.lines(LyricFormats.synced(whole)!!).map { it.timeStampMs to it.content })
        val sung = head + "Hel".toByteArray() + byteArrayOf(0) + at(1000) + "lo you".toByteArray() + byteArrayOf(0) + at(1500) + "\nBye ".toByteArray() + byteArrayOf(0) + at(3000) + "now".toByteArray() + byteArrayOf(0) + at(3500)
        val lines = LyricFormats.lines(LyricFormats.synced(sung)!!); assertEquals(listOf("Hello you", "Bye now"), lines.map { it.content }); assertEquals(listOf("Bye" to 3000L, "now" to 3500L), words(lines[1]))
        assertNull(LyricFormats.synced(byteArrayOf(1, 2))); assertNull(LyricFormats.unsynced(byteArrayOf()))
    }

    @Test fun `another song is told from the right one`() {
        assertTrue(SameSong.same("Numb (Official Video)", "LINKIN PARK", 187, "Numb", "Linkin Park", 185))
        assertTrue(SameSong.same("Группа крови - Remastered", "Кино", 0, "Группа крови", "КИНО", 285))
        assertTrue(SameSong.same("晴天", "周杰伦", 269, "晴天", "Jay Chou", 269))
        assertFalse(SameSong.same("Numb Little Bug", "Em Beihold", 169, "Numb", "Linkin Park", 187)); assertFalse(SameSong.same("Numb", "Linkin Park", 300, "Numb", "Linkin Park", 187))
        assertFalse(SameSong.same("Hello", "Adele", 295, "Hello", "Lionel Richie", 250)); assertFalse(SameSong.same("Numb", "Linkin Park", 187, "Numb", "Nobody", 187)); assertFalse(SameSong.same("", "", 0, "Numb", "", 0))
    }

    @Test fun `files are known by their tags or names`() {
        assertEquals("Кино" to "Пачка сигарет", LyricLibrary.songOf("whatever.lrc", "[ar: Кино]\n[ti:Пачка сигарет]\n[00:01.00]a"))
        assertEquals("Linkin Park" to "Numb", LyricLibrary.songOf("03. Linkin Park - Numb.lrc", "")); assertEquals("" to "99 Problems", LyricLibrary.songOf("99 Problems.lrc", "")); assertEquals("" to "Numb", LyricLibrary.songOf("Numb.lrc", ""))
        assertEquals("Группа", LyricLibrary.textOf("Группа".toByteArray(java.nio.charset.Charset.forName("windows-1251")))); assertEquals("Группа", LyricLibrary.textOf("Группа".toByteArray()))
    }

    @Test fun `answers of lyricsplus and youtube music`() {
        val all = JSONArray("""[{"time":1000,"duration":400,"text":"Hel"},{"time":1400,"duration":300,"text":"lo "},{"time":9,"duration":3,"text":"(ooh)"},{"time":1800,"duration":500,"text":"world"}]""")
        assertEquals(listOf(LyricSpan(0, 3, 1000, 1400), LyricSpan(3, 5, 1400, 1700), LyricSpan(6, 11, 1800, 2300)), LyricSites.syllables("Hello world", all))
        assertTrue(LyricSites.syllables("Hello world", null).isEmpty())
        val answer = JSONObject("""{"contents":{"x":[{"y":1},{"model":{"timedLyricsModel":{"lyricsData":{"timedLyricsData":[{"lyricLine":"One","cueRange":{"startTimeMilliseconds":"1500","endTimeMilliseconds":"2000"}},{"lyricLine":" ","cueRange":{"startTimeMilliseconds":"2000"}}]}}}}]}}""")
        assertEquals(listOf(LyricLine(1500, "One")), LyricSites.timed(answer)); assertTrue(LyricSites.timed(null).isEmpty())
    }
}

class LyricVoicesTest {
    @Test fun `signs of html are read, also when written twice`() {
        assertEquals("Special edition and your AI couldn't copy", Entities.read("Special edition and your AI couldn&#x27;t copy"))
        assertEquals("a & b 'c' \"d\" – é", Entities.read("a &amp; b &#39;c&apos; &quot;d&quot; &#8211; &eacute;")); assertEquals("it's", Entities.read("it&amp;#x27;s"))
        assertEquals("R&B; &nonsense; 5 & 6", Entities.read("R&B; &nonsense; 5 & 6"))
        val line = LyricFormats.lines("[00:01.00]<00:01.00>couldn&#x27;t <00:02.00>copy<00:03.00>").single()
        assertEquals("couldn't copy", line.content); assertEquals("copy", line.timedSpans[1].let { line.content.substring(it.start, it.end) })
        assertEquals("don't", LyricsRepository.parseTtmlToLines("""<tt><p begin="1s" end="2s">don&#x27;t</p></tt>""").single().content)
    }

    @Test fun `signs of the voices put the lines on their sides`() {
        val lines = LyricFormats.lines("[00:01.00]v1: <00:01.00>Hello <00:01.50>there<00:02.00>\n[bg: <00:01.60>oh <00:01.80>yes<00:02.20>]\n[00:03.00]v2:Hi\n[00:04.00]<00:04.00>v1:So <00:04.50>long<00:05.00>\n[00:06.00]v1000: All of us\n[00:07.00]V2 : bye")
        assertEquals(listOf("Hello there", "Hi", "So long", "All of us", "bye"), lines.map { it.content }); assertEquals(listOf(false, true, false, false, true), lines.map { it.second })
        assertEquals("oh yes", lines[0].behind?.content); assertEquals(1600L, lines[0].behind?.timeStampMs); assertEquals(4500L, lines[2].timedSpans[1].timeMs)
        // What only looks like it stays.
        assertEquals(listOf("v8 engine", "Me: hello"), LyricFormats.lines("[00:01.00]v8 engine\n[00:02.00]Me: hello").map { it.content })
        assertEquals("One", LyricFormats.lines("v1: One").single().content)
    }

    @Test fun `the files of amll`() {
        val lines = LyricsRepository.parseTtmlToLines("""<tt><head><metadata><ttm:agent type="person" xml:id="v1"/><ttm:agent type="other" xml:id="v2"/></metadata></head><body><div>
            <p begin="00:01.000" end="00:05.000" ttm:agent="v1"><span begin="00:01.000" end="00:02.000">Long</span> <span begin="00:02.000" end="00:05.000">line</span><span ttm:role="x-bg" begin="00:02.500" end="00:03.000"><span begin="00:02.500" end="00:03.000">(ooh)</span></span><span ttm:role="x-translation" xml:lang="ru">Перевод</span></p>
            <p begin="00:03.000" end="00:04.000" ttm:agent="v2"><span begin="00:03.000" end="00:04.000">Over</span></p></div></body></tt>""")
        assertEquals(listOf("Long line", "Over"), lines.map { it.content.trim() }); assertTrue(lines[1].second); assertEquals("(ooh)", lines[0].behind?.content)
        assertEquals(5000L, com.lormusic.app.ui.components.over(lines[0]))
    }
}
