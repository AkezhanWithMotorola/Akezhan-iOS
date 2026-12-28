package com.lormusic.app

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import com.lormusic.app.data.*
import com.lormusic.app.model.*
import com.lormusic.app.service.PlayerMemory
import com.lormusic.app.ui.components.*
import com.akezhan.ui.LineSprings
import com.akezhan.ui.Main.held
import com.akezhan.ui.Main.wordsOf
import com.akezhan.ui.SongClock
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.exp

class Look28Test {
    @Test fun `the background swells with every beat and rests in between`() {
        val pulse = Pulse(); var beats = 0; var high = false; var low = 1f
        for (frame in 0 until 60 * 12) {
            val since = frame % 30 / 60f // 120 beats a minute
            pulse.feel(FloatArray(24) { if (it < 6) .2f + .7f * exp(-9f * since) else .3f }, 1 / 60f)
            if (frame < 240) continue
            if (pulse.beat > .5f && !high) { high = true; beats++ } else if (pulse.beat < .25f) high = false
            low = minOf(low, pulse.beat)
        }
        assertTrue("$beats", beats in 15..17); assertTrue("$low", low < .25f)
        val still = Pulse(); repeat(600) { still.feel(FloatArray(24) { .4f }, 1 / 60f) }
        assertTrue(still.beat < .1f)
    }

    /** Every hit is one of its own, also when five or eight come in a second and the bass does not sink to the ground between them. */
    @Test fun `fast beats are not one`() {
        for ((perSecond, screen) in listOf(5 to 60, 5 to 120, 7 to 60, 8 to 120)) {
            val pulse = Pulse(); var beats = 0; var high = false; var piece = FloatArray(24)
            for (frame in 0 until screen * 10) {
                // The sound comes in pieces of 23 ms.
                val t = (frame / screen.toFloat() / .0232f).toInt() * .0232f; val since = t % (1f / perSecond)
                piece = FloatArray(24) { if (it < 6) .45f + .45f * exp(-9f * since) else .3f }
                pulse.feel(piece, 1f / screen)
                if (frame < screen * 4) continue
                if (pulse.beat > .55f && !high) { high = true; beats++ } else if (pulse.beat < .38f) high = false
            }
            assertTrue("$perSecond at $screen: $beats", beats in perSecond * 6 - 2..perSecond * 6 + 2)
        }
    }

    @Test fun `lines follow each other and come to rest`() {
        val springs = LineSprings.make(8); springs.jump(200.0, 1)
        assertEquals(200.0, springs.at(5), 0.0)
        repeat(9) { springs.move(1 / 60.0) }
        assertTrue(springs.at(1) < springs.at(3) && springs.at(3) < springs.at(6))
        var frames = 0; while (springs.move(1 / 60.0)) assertTrue(++frames < 200)
        for (i in 0 until 8) assertEquals(0.0, springs.at(i.toLong()), 0.0)
    }

    @Test fun `words without times of their own share the line`() {
        val line = LyricLine(10_000, "один два три"); val words = wordsOf(line, 13_000).toList()
        assertEquals(listOf("один", "два", "три"), words.map { line.content.substring(it.start, it.end) })
        assertTrue(words.zipWithNext().all { (a, b) -> a.endTimeMs!! <= b.timeMs }); assertTrue(words.last().endTimeMs!! <= 13_000)
        // A long rest after a short line does not make it slow.
        assertTrue(wordsOf(line, 60_000).toList().last().endTimeMs!! < 13_000)
        assertTrue(held(LyricSpan(0, 4, 0, 1200))); assertFalse(held(LyricSpan(0, 4, 0, 300)))
    }

    @Test fun `the clock of the lyrics runs evenly between the reports`() {
        val clock = SongClock.make(1000); var last = 1000L; var real = 1000.0
        for (i in 1..240) { real += 1000 / 60.0; if (i % 6 == 0) clock.tell(real.toLong() - i % 4 * 5); clock.move(1000 / 60.0, 1.0); assertTrue(clock.now - last in 10..24); last = clock.now }
        assertTrue("${clock.now} $real", abs(clock.now - real) < 40)
        clock.tell(90_000); clock.move(16.0, 1.0); assertTrue(clock.now in 89_990..90_040)
        // The player loads: the words wait.
        repeat(100) { clock.move(16.0, 1.0) }; assertTrue(clock.now < 90_700)
    }

    @Test fun `two singers and the choir are told apart`() {
        val ttml = """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><head><metadata><ttm:agent type="person" xml:id="v1"/><ttm:agent type="other" xml:id="v2"/></metadata></head><body><div>
            <p begin="1.000" end="3.000" ttm:agent="v1"><span begin="1.000" end="2.000">Hello</span> <span begin="2.000" end="3.000">you</span><span ttm:role="x-bg"><span begin="2.500" end="2.800">(ooh)</span></span></p>
            <p begin="4.000" end="6.000" ttm:agent="v2"><span begin="4.000" end="6.000">Answer</span></p></div></body></tt>"""
        val lines = LyricsRepository.parseTtmlToLines(ttml).filter { !it.isInstrumental && it.content.isNotBlank() }
        assertEquals(listOf("Hello you", "Answer"), lines.map { it.content }); assertEquals(listOf(false, true), lines.map { it.second })
        assertTrue(lines[0].behind!!.content.contains("ooh")); assertEquals(2500L, lines[0].behind!!.timedSpans.first().timeMs); assertNull(lines[1].behind)
        // They stay so when they are kept.
        assertEquals(lines, LyricWords.linesOf(LyricWords.textOf(lines)))
    }

    @Test fun `lyrics plus knows them, too`() {
        val lines = LyricSites.lyricsPlus(JSONArray("""[{"time":1000,"duration":2000,"text":"Hello you ooh","syllabus":[{"time":1000,"duration":500,"text":"Hello "},{"time":1500,"duration":500,"text":"you "},{"time":2000,"duration":300,"text":"(ooh)","isBackground":true}],"element":{"singer":"v1"}},
            {"time":4000,"duration":1000,"text":"Answer","syllabus":[{"time":4000,"duration":900,"text":"Answer"}],"element":{"singer":"v2"}}]"""))
        assertEquals(listOf("Hello you", "Answer"), lines.map { it.content }); assertEquals(listOf(false, true), lines.map { it.second }); assertTrue(lines[0].behind!!.content.contains("ooh"))
    }

    private fun song(id: String, title: String = "Lonely", artist: String = "Akon", album: String = "Trouble") = Song(id, title, artist, album, 236_000, "content://$id", 5, null, true, "/m/$id.mp3")

    @Test fun `the player remembers its queue`() {
        val songs = listOf(song("1"), song("2").copy(isRemoteYt = true, albumArtUri = "https://a/b.jpg", filePath = null)); val (read, from) = PlayerMemory.read(PlayerMemory.written(songs, PlaybackContext(PlaybackContextType.ALBUM, "Trouble")))
        assertEquals(songs, read); assertEquals("Trouble", from!!.title)
        // The radio is not on any more after a restart.
        assertNull(PlayerMemory.read(PlayerMemory.written(songs, PlaybackContext(PlaybackContextType.RADIO, "x"))).second)
    }

    @Test fun `the right song of the shop is taken`() {
        fun row(title: String, artist: String, album: String, ms: Long, explicit: Boolean) = """{"trackName":"$title","artistName":"$artist","collectionName":"$album","trackTimeMillis":$ms,"trackExplicitness":"${if (explicit) "explicit" else "cleaned"}","collectionViewUrl":"https://music.apple.com/us/album/${album.lowercase()}/1?i=2&uo=4","collectionId":${album.hashCode()}}"""
        val answer = """{"results":[${row("Lonely", "Justin Bieber", "Justice", 149_000, false)},${row("Lonely", "Akon", "Hits", 237_000, true)},${row("Lonely", "Akon", "Trouble", 236_000, true)}]}"""
        val found = AppleMusic.choose(answer, song("1"))!!
        assertEquals("Trouble", found.album); assertTrue(found.explicit); assertEquals("https://music.apple.com/us/album/trouble/1", found.page)
        assertNull(AppleMusic.choose(answer, song("1", "Smack That"))); assertNull(AppleMusic.choose("oops", song("1")))
    }

    @Test fun `the film of an album is found in its page`() {
        val film = "https://mvod.itunes.apple.com/itunes-assets/HLSMusic1/a/b/P1_default.m3u8"
        assertEquals(film, AnimatedCovers.inPage("""<script>{"videoArtwork":{"dictionary":{"motionDetailTall":{"video":"https://mvod.itunes.apple.com/tall.m3u8"},"motionDetailSquare":{"previewFrame":{},"video":"$film"}}}}</script>"""))
        assertEquals(film, AnimatedCovers.inPage("""<amp-ambient-video class="x" src="$film"></amp-ambient-video>"""))
        assertEquals(film, AnimatedCovers.inPage("\"motionDetailSquare\":{\"video\":\"${film.replace("/", "\\u002F")}\"}"))
        assertNull(AnimatedCovers.inPage("<html>no film here</html>"))
        assertEquals(film, AnimatedCovers.inAnswer("""{"results":[{"name":"x","tall":"https://mvod.itunes.apple.com/tall.m3u8","square_url":"$film"}]}""")); assertNull(AnimatedCovers.inAnswer("""{"error":"none"}""")); assertNull(AnimatedCovers.inAnswer("<html>"))
    }

    @Test fun `only songs which are said to be explicit get the mark`() {
        assertTrue(Explicit.badge(org.json.JSONArray("""[{"musicInlineBadgeRenderer":{"icon":{"iconType":"MUSIC_EXPLICIT_BADGE"}}}]"""))); assertFalse(Explicit.badge(null)); assertFalse(Explicit.badge(org.json.JSONArray("[]")))
        assertNull(Explicit.of(song("nobody"))); Explicit.mark("known", true); assertEquals(true, Explicit.of(song("known")))
    }

    @Test fun `a cover is enlarged without seams`() {
        assertEquals(listOf(0 until 128, 128 until 256, 256 until 300), CoverUpscaler.tiles(300)); assertTrue(CoverUpscaler.wants(544, 544)); assertFalse(CoverUpscaler.wants(1200, 1200)); assertFalse(CoverUpscaler.wants(40, 40))
        val environment = OrtEnvironment.getEnvironment()
        environment.createSession(File("src/main/assets/cover/upscale.onnx").readBytes()).use { session ->
            fun draw(w: Int, h: Int, at: Int): FloatArray {
                val x = FloatArray(3 * w * h) { i -> val c = i / (w * h); val px = i % w + at; val py = i / w % h; (.5 + .4 * kotlin.math.sin(px * .21 + c) * kotlin.math.cos(py * .17 - c)).toFloat() }
                return OnnxTensor.createTensor(environment, FloatBuffer.wrap(x), longArrayOf(1, 3, h.toLong(), w.toLong())).use { t -> session.run(mapOf("x" to t)).use { r -> (r[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) } } }
            }
            // The same place, seen from two tiles which reach 16 points over it.
            val left = draw(64, 40, 0); val right = draw(64, 40, 32); assertEquals(3 * 64 * 40 * 16, left.size)
            var off = 0f; for (y in 40 until 120) off = maxOf(off, abs(left[y * 256 + 48 * 4] - right[y * 256 + 16 * 4]))
            assertTrue("$off", off < .03f); assertTrue(left.average() in .4..0.6)
        }
    }
}
