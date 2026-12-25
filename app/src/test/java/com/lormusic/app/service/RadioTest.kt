package com.lormusic.app.service

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class RadioTest {
    private fun bare(text: String) = text.replace("+", "")

    @Test fun `numbers are said as words`() {
        assertEquals("сто двадцать восемь", bare(RadioWords.number(128)))
        assertEquals("тысяча девятьсот восемьдесят четыре", bare(RadioWords.number(1984)))
        assertEquals("две тысячи одиннадцать", bare(RadioWords.number(2011)))
        assertEquals("двадцать одна", bare(RadioWords.number(21, true)))
        assertEquals("ноль", bare(RadioWords.number(0)))
        assertEquals(listOf("удар", "удара", "ударов", "ударов", "удар"), listOf(1, 3, 5, 12, 121).map { RadioWords.plural(it, "удар", "удара", "ударов") })
    }

    @Test fun `names in other letters are written as they sound`() {
        assertEquals("дэдди ишьюс", bare(RadioWords.spell("Daddy Issues")))
        assertEquals("зэ нейборхуд", bare(RadioWords.spell("The Neighbourhood")))
        assertEquals("восе на мира", bare(RadioWords.spell("VOCÊ NA MIRA")))
        assertEquals("би ти эс", RadioWords.spell("BTS").trim())
        assertEquals("кайрат нуртас", RadioWords.spell("Қайрат Нұртас"))
        assertEquals("двадцать один", bare(RadioWords.spell("21")).trim())
        assertEquals("тэйк ми хоум", bare(RadioWords.spell("Take Me Home")))
    }

    @Test fun `nobody reads what is only for the eyes`() {
        assertEquals("Blinding Lights", RadioWords.clean("Blinding Lights (Official Video) [4K]"))
        assertEquals("Song", RadioWords.clean("Song (feat. Someone Else)"))
        assertEquals("Song", RadioWords.clean("Song ft. Someone Else"))
        assertEquals("my track", RadioWords.clean("my_track.mp3"))
        assertEquals("BLAH! (LYKYOR Remix)", RadioWords.clean("BLAH! (LYKYOR Remix)"))
        assertFalse(RadioWords.speakable("<unknown>")); assertFalse(RadioWords.speakable("Неизвестный исполнитель")); assertFalse(RadioWords.speakable("夜に駆ける")); assertFalse(RadioWords.speakable("!!!"))
        assertTrue(RadioWords.speakable("Қара бала")); assertTrue(RadioWords.speakable("Beyoncé"))
    }

    @Test fun `every line can be read by the network and on the screen`() {
        val songs = listOf(OnAir("Daddy Issues", "The Neighbourhood", 85.0), OnAir("Группа крови", "Кино", 126.0), OnAir("VOCÊ NA MIRA (Slowed)", "MC Test & DJ 2", 104.0), OnAir("夜", "<unknown>", null))
        val random = Random(3); val said = mutableListOf<Line>()
        repeat(400) { i ->
            val a = songs[i % 4]; val b = songs[(i / 4 + 1 + i) % 4]
            val (_, line) = RadioWords.between(Host.entries[i % 2], a, b, i % 24, i * 7 % 60, random); said += line
            said += RadioWords.greeting(Host.entries[i % 2], songs[i % 3], i % 24, 0, random)
        }
        for (line in said) {
            assertTrue(line.spoken, line.spoken.matches(Regex("[а-яё+.,!? ]{10,400}")))
            // A stress stands before a vowel, and only there.
            assertFalse(line.spoken, line.spoken.contains(Regex("\\+(?![аеёиоуыэюя])")))
            assertFalse(line.shown, line.shown.contains('+') || line.shown.contains('{') || line.shown.contains("夜"))
        }
        File(System.getProperty("java.io.tmpdir"), "radio-lines.txt").writeText(said.distinctBy { it.shown }.joinToString("\n") { "${it.host.voice}|${it.spoken}|${it.shown}" })
    }

    @Test fun `the same pattern is not used twice`() {
        val a = OnAir("One", "First", 120.0); val b = OnAir("Two", "Second", 128.0); val random = Random(1); var last: String? = null
        repeat(300) { val (way, _) = RadioWords.between(Host.ALIYA, a, b, 12, 5, random, last); assertNotEquals(last, way); last = way }
    }

    private fun edge(begins: Double, seconds: Int, sings: (Double) -> Boolean) = EdgeSound(null, begins.toLong(), begins.toLong() + seconds * 1000L, begins = begins,
        voice = FloatArray((seconds * 1000 / VOICE_MS).toInt()) { if (sings(begins + it * VOICE_MS)) 1f else 0f })
    private val mix = MixPlan(180_000, 4_000, 8_000, 1f, MixModel(JSONObject(File("src/main/assets/${MixModel.FILE}").readText())).styles.first { it.name == "takeover" })

    @Test fun `a host speaks where nobody sings`() {
        // The first song sings until 170 s, the next one from 18 s of it on, which is 194 s of the first one.
        val out = edge(100_000.0, 110) { it < 170_000 }; val next = edge(0.0, 60) { it > 18_000 }
        val moment = talkMoment(9_000, mix, out, next)
        assertTrue("$moment", moment.here >= 169_500 && moment.here + 9_000 <= 194_600)
        assertEquals(moment.here - 180_000 + 4_000, moment.there)
    }

    @Test fun `without a quiet place it is near the change`() {
        val moment = talkMoment(6_000, mix, edge(100_000.0, 110) { true }, edge(0.0, 60) { true })
        assertTrue("$moment", moment.here in 168_000..194_000)
        // The slider was moved: what is over is over.
        assertTrue(talkMoment(6_000, mix, null, null, 185_000).here >= 185_000)
    }

    @Test fun `the voice of the studio is even and never too loud`() {
        val rate = 16000
        val raw = FloatArray(rate * 4) { i -> if (i < rate || i > rate * 3) 0f else ((if (i < rate * 2) .05 else .7) * sin(2 * PI * 300 * i / rate)).toFloat() }
        val out = studio(raw, rate)
        assertTrue(out.size < rate * 2.4); assertTrue(out.maxOf { abs(it) } <= .89f)
        fun rms(from: Int, to: Int) = kotlin.math.sqrt((from until to).sumOf { out[it].toDouble() * out[it] } / (to - from))
        // 23 dB apart before.
        assertTrue(rms(rate * 5 / 4, rate * 7 / 4) / rms(rate / 4, rate * 3 / 4) < 9)
        assertEquals(0, studio(FloatArray(1000), rate).size)
    }

    @Test fun `the host speaks`() {
        RadioVoice(File("src/main/assets/${RadioVoice.FILE}").readBytes()).use { voice ->
            val words = RadioWords.letters("В эф+ире Р+адио Акеж+ана!")
            for (host in Host.entries) {
                val sound = voice.say(words, host.voice)!!
                assertTrue("${sound.size}", sound.size in RadioVoice.RATE..RadioVoice.RATE * 5)
                assertTrue(sound.maxOf { abs(it) } > .1f)
            }
            assertNull(voice.say("", 0))
            TalkModel(File("src/main/assets/${TalkModel.FILE}").readBytes()).use { ear ->
                val speech = voice.say(RadioWords.letters("Это не п+есня, а дл+инный расск+аз о том, как мы +ездили на д+ачу и сл+ушали м+узыку весь в+ечер."), 1)!!
                assertTrue("${ear.hear(speech)}", TalkModel.isTalk(ear.hear(speech)))
            }
        }
    }

    @Test fun `the clips are there and are named rightly`() {
        val clips = Clip.load(File("src/main/assets/radio/clips.json").readText())
        for (clip in clips) assertTrue(clip.file, File("src/main/assets/radio/${clip.file}").length() > 2000)
        for (kind in listOf("open", "ident", "sweep")) assertTrue(kind, clips.count { it.kind == kind } >= 2)
        for (host in Host.entries) assertTrue(host.title, clips.count { it.kind == "words" && it.host == host && it.text.isNotBlank() } >= 5)
    }

    @Test fun `YouTube Music tells what is like a song`() {
        val json = JSONObject("""{"contents":{"x":[{"playlistPanelVideoRenderer":{"videoId":"abcdefghijk","title":{"runs":[{"text":"Reflections"}]},"longBylineText":{"runs":[{"text":"The Neighbourhood"},{"text":" • "},{"text":"Album"},{"text":" • "},{"text":"2018"}]},"lengthText":{"runs":[{"text":"4:05"}]},"thumbnail":{"thumbnails":[{"url":"https://a/1"},{"url":"https://a/2"}]}}},{"playlistPanelVideoRenderer":{"title":{"runs":[{"text":"broken"}]}}}]}}""")
        val song = com.lormusic.app.data.YouTubeMusicRepository.radioSongs(json).single()
        assertEquals(listOf("yt_v_abcdefghijk", "Reflections", "The Neighbourhood", "Album", "2018", "https://a/2"), listOf(song.id, song.title, song.artist, song.album, song.year, song.albumArtUri))
        assertEquals(245_000L, song.durationMs)
    }
}
