package com.lormusic.app.service

import com.lormusic.app.model.LyricLine
import com.lormusic.app.model.Song
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** The desk of the radio: what it says, what it builds, and how that is laid between two songs. */
class RadioDeskTest {
    private fun tone(ms: Int, hz: Double = 220.0, gain: Double = .4) = Sound(FloatArray(ms * STUDIO / 1000) { (gain * sin(2 * PI * hz * it / STUDIO)).toFloat() })

    @Test fun `names stand after ot as they should`() {
        for ((name, said) in mapOf("Виктор Цой" to "Виктора Цоя", "Баста" to "Басты", "Анна Асти" to "Анны Асти", "Дима Билан" to "Димы Билана", "Кино" to "Кино", "Григорий Лепс" to "Григория Лепса", "Земфира" to "Земфиры",
            "Полина Гагарина" to "Полины Гагариной", "Ирина Аллегрова" to "Ирины Аллегровой", "Димаш Кудайберген" to "Димаша Кудайбергена", "The Neighbourhood" to "The Neighbourhood", "Oliver Tree" to "Oliver Tree"))
            assertEquals(said, RadioNames.of(name, false))
        assertEquals("+Оливера Tree", RadioNames.of("Oliver Tree", true)); assertEquals("Miyagi & Эндшпиль", RadioNames.of("Miyagi & Эндшпиль", true))
    }

    @Test fun `every song is announced with its name and its artist`() {
        val random = Random(2); val song = OnAir("Life Goes On", "Oliver Tree", 80.0, 12)
        repeat(60) { i ->
            val host = Host.entries[i % 2]
            for (line in listOf(RadioWords.name(host, song, random)!!.second, RadioWords.story(host, song, random)!!, RadioWords.order(host, song, random)!!)) {
                assertTrue(line.shown, "Life Goes On" in line.shown && "Oliver Tree" in line.shown); assertFalse(line.shown, line.shown.contains(Regex("[{}+]")))
                assertTrue(line.spoken, "life goes on" in line.spoken && line.spoken.matches(Regex("[а-яёa-z'+.,!?:«»—() -]{10,400}")))
            }
        }
        assertNull(RadioWords.name(Host.ALIYA, OnAir("夜に駆ける", "x", null), random)); assertNull(RadioWords.story(Host.ALIYA, OnAir("A", "B", null, 2), random))
        assertTrue(RadioWords.coming(Host.TIMUR, listOf(song, OnAir("Группа крови", "Кино", null)), random)!!.shown.contains("Oliver Tree, Кино"))
        assertNull(RadioWords.written(Host.ALIYA, "см. https://a.b/c и ещё")); assertEquals("Дальше Life Goes On!", RadioWords.written(Host.ALIYA, "**Дальше** Life Goes On!")!!.shown)
    }

    @Test fun `a request is understood without a model, too`() {
        assertEquals("Кукла колдуна", RadioDirector.wish("Привет, поставь, пожалуйста, песню «Кукла колдуна»!")); assertEquals("Life Goes On Oliver Tree", RadioDirector.wish("включи Life Goes On Oliver Tree"))
        assertEquals(.1f, RadioDirector.moodOf("что-нибудь грустное")!![1]); assertEquals(1f, RadioDirector.moodOf("хочу танцевать")!![2]); assertNull(RadioDirector.moodOf("Кино Группа крови"))
        assertEquals("a", RadioDirector.objectIn("Вот: {\"title\":\"a\"} — готово")!!.getString("title")); assertNull(RadioDirector.objectIn("нет"))
    }

    @Test fun `every effect leaves the words`() {
        val voice = Sound(FloatArray(STUDIO) { (.35 * sin(2 * PI * 200 * it / STUDIO) * sin(PI * it / STUDIO)).toFloat() })
        for (effect in VoiceEffect.entries) for (beat in listOf(350.0, 500.0, 700.0)) {
            val (sound, late) = VoiceEffects.on(voice, effect, beat); val top = sound.sides.maxOf { side -> side.maxOf { abs(it) } }
            assertTrue("$effect $top", top in .1f..1.6f && sound.sides.all { side -> side.all { it.isFinite() } })
            assertTrue("$effect", late in 0.0..2500.0 && sound.ms >= voice.ms * .8)
            // Where the voice is said to begin there is a voice.
            assertTrue("$effect", sound.part(late + 300, late + 700).loudness() > .05)
        }
    }

    @Test fun `the network for the effects knows all of them`() {
        val file = File("src/main/assets/${EffectModel.FILE}"); org.junit.Assume.assumeTrue(file.exists())
        val model = EffectModel(JSONObject(file.readText())); val seen = HashSet<VoiceEffect>(); val random = Random(1); var last: VoiceEffect? = null
        for (kind in EffectModel.Kind.entries) for (bpm in listOf(70.0, 124.0, 174.0, null)) repeat(30) {
            val tone = bpm?.let { TrackTone(it, Key(9, true), .8, null, floatArrayOf(.8f, .5f, .7f)) }
            model.choose(tone, kind, 1.5, random, last).also { e -> assertNotEquals(last, e); seen += e; last = e }
        }
        assertTrue("$seen", seen.size >= 4)
    }

    @Test fun `sounds are stretched and written`() {
        val sound = tone(2000); assertEquals(1600.0, sound.stretched(1.25).ms, 40.0); assertEquals(2000.0, sound.stretched(1.0, 1.1892).ms, 40.0)
        fun crossings(s: Sound) = (Sound.at(500.0) until Sound.at(1500.0)).count { s.left[it] <= 0 && s.left[it + 1] > 0 }
        assertEquals(262.0, crossings(sound.stretched(1.0, 1.1892)).toDouble(), 4.0)
        assertEquals(1000.0, Reel(3000.0).apply { put(tone(1000), 0.0) }.mixed().until(.03), 60.0)
        val file = File.createTempFile("radio", ".wav"); sound.write(file); val head = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN); file.delete()
        assertEquals(sound.size * 4 + 44, head.capacity()); assertEquals(STUDIO, head.getInt(24)); assertEquals(sound.size * 4, head.getInt(40))
    }

    @Test fun `the music goes down for the voice and comes back`() {
        val reel = Reel(6000.0); reel.put(tone(6000), 0.0); reel.duck(tone(1500, 500.0), 2000.0, .3); val sound = reel.mixed(); val whole = tone(1000).loudness()
        assertEquals(1.0, sound.part(0.0, 1500.0).loudness() / whole, .02); assertEquals(.3, sound.part(2300.0, 3300.0).loudness() / whole, .03); assertEquals(1.0, sound.part(5500.0, 5900.0).loudness() / whole, .05)
    }

    @Test fun `the best moment is the loud one which comes back`() {
        // 120 beats a minute, 100 seconds; the chorus at 30 and at 66 s.
        val seconds = 100; val frames = seconds * 50; fun chorus(t: Double) = t in 30.0..46.0 || t in 66.0..82.0
        val sound = FloatArray(seconds * WIDE) { val t = it / WIDE.toDouble(); ((if (chorus(t)) .5 else .2) * sin(2 * PI * (if (chorus(t)) 440 + 110 * (t.toInt() % 4) else 150 + 13 * (t.toInt() % 7)) * t)).toFloat() }
        val sounds = Sounds(FloatArray(frames) { if (it % 25 == 0) 4f else -6f }, FloatArray(frames) { if (it % 100 == 0) 4f else -6f }, FloatArray(frames / 8) { val t = it * VOICE_MS / 1000; if (chorus(t) || t in 14.0..28.0) .9f else .02f }, FloatArray(4), FloatArray(3))
        val spots = spotsOf(sound, melOf(sound), sounds)
        assertTrue("${spots.best.map { it.from }}", chorus(spots.best[0].from / 1000 + .1)); assertEquals(0.0, (spots.best[0].from + 20) % 2000, 60.0); assertEquals(500.0, spots.best[0].beat!!, 8.0)
        for (spot in spots.best) assertTrue("${spot.length}", spot.length in 4300.0..7600.0)
        // Bars to speak over are found where nobody sings.
        val calm = spots.calm!!; assertTrue("${calm.from}", !chorus(calm.from / 1000 + 1) && calm.from / 1000 !in 13.0..28.0)
        val again = Spots.load(spots.save())!!; assertEquals(spots.best.map { it.from }, again.best.map { it.from }); assertEquals(calm.length, again.calm!!.length, 1e-6)
    }

    private fun edge(from: Long, until: Long, strong: Long? = null) = TrackEdge(.1, .1, 500, EdgeSound(Tempo(500.0, 200.0), from, until, strong = strong ?: until))
    private fun piece(lead: Long, tail: Long, length: Long) = Break(Song("radio_break_1", "", "", "", length, "", 0), lead, tail, length, emptyList())

    @Test fun `a piece of radio comes in on a bar and hands over on its last hit`() {
        val into = planBreak(200_000, null, piece(900, 1500, 12_000), edge(0, 199_000, 180_000) to null, 100_000)
        assertEquals(0.0, (into.start + 900 - 200) % 2000.0, 2.0); assertTrue("${into.start}", into.start in 176_000..182_000); assertEquals(0L, into.cue)
        // The slider was moved: later, but still on a bar and before the end.
        val late = planBreak(200_000, null, piece(900, 1500, 12_000), edge(0, 199_000, 180_000) to null, 190_000); assertTrue("${late.start}", late.start >= 190_000 && late.start + late.overlap <= 200_000)
        val out = planBreak(12_000, piece(900, 1500, 12_000), null, null to edge(700, 200_000), 3000); assertEquals(10_500L, out.start); assertEquals(700L, out.cue)
        // Both are as loud as they are.
        assertEquals("break-out", out.style!!.name)
    }

    @Test fun `what lies in the app is complete`() {
        val clips = Piece.load(File("src/main/assets/radio/clips.json").readText(), ""); for (c in clips) assertTrue(c.file, File("src/main/assets/radio/${c.file}").length() > 2000)
        for (host in Host.entries) {
            assertTrue(clips.count { it.kind == "words" && it.host == host && it.text.isNotBlank() } >= 5)
            assertTrue(clips.filter { it.kind == "call" && it.host == host }.map { it.say }.containsAll(listOf("next", "following", "desk", "soon", "hit", "new")))
            assertEquals(setOf("morning", "day", "evening", "night"), clips.filter { it.kind == "greeting" && it.host == host }.map { it.say }.toSet())
        }
        // The name is sung in every key, for slow and for quick songs.
        assertEquals((0..11).toList(), clips.filter { it.kind == "name" }.groupBy { it.key!!.tonic }.filter { it.value.size == 2 }.keys.sorted())
        val own = Piece.load(File("src/main/assets/radio/sounds/own.json").readText(), "sounds/")
        for (kind in listOf("dtmf", "riser", "reverse", "hit", "whoosh", "bed", "glitch")) assertTrue(kind, own.any { it.kind == kind })
        for (p in own) { assertTrue(p.file, File("src/main/assets/radio/${p.file}").length() > 1000); assertTrue(p.file, p.hit <= p.ms); if (p.kind == "bed") assertNotNull(p.file, p.bpm) }
        // Dialled four times as fast: 2.26 seconds before.
        assertTrue(own.first { it.kind == "dtmf" }.ms in 480.0..700.0)
    }

    @Test fun `lyrics of another edition are put where they are sung`() {
        val all = "aienoutsrmkldghybpwcvjzf'qx"; val songs = listOf("hello world", "this is mine", "over again", "never lonely", "good night", "bright summer").mapIndexed { i, s -> s to 10.0 + i * 5 }
        val heard = FloatArray(60 * 50 * LyricTimer.LETTERS) { if (it % LyricTimer.LETTERS == 0) -.1f else -6f }
        for ((line, at) in songs) { var t = (at * 50).toInt(); for (c in line) { if (c != ' ') { heard[t * LyricTimer.LETTERS] = -2.5f; heard[t * LyricTimer.LETTERS + all.indexOf(c) + 4] = -.4f }; t += 5 } }
        // All of them 1.6 seconds late, and each a bit differently.
        val lines = songs.mapIndexed { i, (line, at) -> LyricLine(timeStampMs = (at * 1000).toLong() + 1600 + (i % 3 - 1) * 200, content = line) }
        for ((line, song) in layClose(heard, lines)!!.zip(songs)) { assertEquals(song.second * 1000, line.timeStampMs.toDouble(), 41.0); assertEquals(line.content.split(' ').size, line.timedSpans.size) }
        assertNull(layClose(heard, lines.take(2)))
    }

    /** Something like a voice which slides from [from] to [to] half tones. */
    private fun voice(ms: Int, from: Double, to: Double): FloatArray {
        val rate = RadioVoice.RATE; var turn = 0.0; val size = ms * rate / 1000
        return FloatArray(size) { i -> turn += 2 * PI * 440 * Math.pow(2.0, (from + (to - from) * i / size - 69) / 12) / rate; ((1..8).sumOf { sin(turn * it) / it } * .2).toFloat() }
    }
    private fun off(heights: DoubleArray, vararg notes: Int) = heights.filter { !it.isNaN() }.map { h -> notes.minOf { abs(((h - it + 6) % 12 + 12) % 12 - 6) } }.average()

    @Test fun `a voice is heard as high as it is`() {
        for (note in listOf(45.0, 52.0, 57.5, 64.0)) { val h = VoiceTune.heights(voice(600, note, note), RadioVoice.RATE).filter { !it.isNaN() }; assertTrue("$note ${h.average()}", h.size > 80 && abs(h.average() - note) < .2) }
        assertTrue(VoiceTune.heights(FloatArray(12000), RadioVoice.RATE).all { it.isNaN() })
    }

    @Test fun `a voice goes along the notes of both songs`() {
        val said = voice(1600, 53.3, 58.6); val c = intArrayOf(0, 2, 4, 5, 7, 9, 11); val fis = c.map { (it + 6) % 12 }.toIntArray()
        val here = VoiceTune.sung(said, RadioVoice.RATE, 1.0, Key(0, false)); val heights = VoiceTune.heights(here, RadioVoice.RATE)
        assertTrue("${off(heights, *c)}", off(heights, *c) < .17); assertTrue(off(VoiceTune.heights(said, RadioVoice.RATE), *c) > .24)
        // It ends in the key of the next song.
        val both = VoiceTune.heights(VoiceTune.sung(said, RadioVoice.RATE, 1.0, Key(0, false), Key(6, false)) { if (it < 800) 0.0 else 1.0 }, RadioVoice.RATE)
        assertTrue(off(both.copyOfRange(10, 150), *c) < .2); assertTrue(off(both.copyOfRange(175, both.size - 5), *fis) < .2)
        // As long as it should be, no louder, and without a key as high as before.
        val quick = VoiceTune.sung(said, RadioVoice.RATE, 1.1, null); assertEquals(said.size / 1.1, quick.size.toDouble(), 2.0); assertTrue(quick.maxOf { abs(it) } < said.maxOf { abs(it) } * 1.25f)
        assertEquals(VoiceTune.heights(said, RadioVoice.RATE).filter { !it.isNaN() }.average(), VoiceTune.heights(quick, RadioVoice.RATE).filter { !it.isNaN() }.average(), .25)
    }

    @Test fun `every part of what is said begins on a beat`() {
        for (beat in listOf(340.0, 430.0, 500.0, 640.0)) for (parts in listOf(listOf(700.0, 1900.0), listOf(2700.0, 2500.0), listOf(2400.0, 1300.0, 1200.0, 2600.0))) {
            val beats = (-40..-1).map { it * beat }; val places = VoiceTune.lay(parts, beats)!!
            for ((i, p) in places.withIndex()) { assertTrue(p.at in beats); assertTrue(p.speed in .9..1.17); val end = p.at + parts[i] / p.speed; assertTrue("$beat $i $end", end <= (places.getOrNull(i + 1)?.at ?: 0.0)) }
            // Nobody waits long between two parts.
            assertTrue("$beat ${places[0].at}", -places[0].at < parts.sum() * 1.12 + beat * parts.size)
        }
        assertNull(VoiceTune.lay(listOf(5000.0), listOf(-1000.0, -500.0)))
    }

    @Test fun `before every sampler its song is named`() {
        val random = Random(4); val songs = List(10) { OnAir("Песня номер $it", if (it == 3) "<unknown>" else "Баста") }
        for (start in listOf(true, false)) repeat(20) {
            val said = RadioWords.samplers(Host.ALIYA, songs, start, random)!!; assertEquals(10, said.size)
            assertTrue(said.zip(songs).all { (lines, song) -> song.title in lines.last().shown && lines.size >= 2 && lines.none { l -> l.shown.contains(Regex("[{}|+]")) || l.spoken.isEmpty() } })
            assertEquals(start, said[0][0].shown == "Добро пожаловать в Радио Акежана!"); if (start) assertEquals("Начнём с пробников.", said[0][1].shown)
            // All three which were asked for are among the first ones, and nothing is said twice in a row.
            val first = said.subList(1, 4).map { it[0].shown }.toSet(); assertEquals(setOf("Дальше:", "Следующий трек, который тебя порадует, это:", "По списку следующим треком будет:"), first)
            assertTrue(said.zipWithNext().all { (a, b) -> a[0].shown != b[0].shown })
        }
        assertNull(RadioWords.samplers(Host.ALIYA, listOf(OnAir("夜に駆ける", "x")), true, random))
        assertTrue(SamplerDesk.far(500.0, Key(9, true), 250.0, Key(0, false)) < SamplerDesk.far(500.0, Key(9, true), 450.0, Key(9, true)))
    }

    @Test fun `a long reel is finished without a copy`() {
        val reel = Reel(3000.0); reel.put(tone(2500, gain = .9), 0.0); val sound = reel.finished(2000.0, 10.0, 500.0)
        assertEquals(2000.0, sound.ms, 1.0); assertTrue(sound.part(1950.0).loudness() < sound.part(500.0, 900.0).loudness() * .3); assertTrue(sound.left.all { abs(it) < .98f })
    }
}
