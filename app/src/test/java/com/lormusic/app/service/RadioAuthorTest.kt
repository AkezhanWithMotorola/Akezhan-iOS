package com.lormusic.app.service

import com.lormusic.app.service.Scene.Kind
import com.lormusic.app.service.Scene.Tempo
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import kotlin.random.Random

class RadioAuthorTest {
    private fun scene(kind: Kind, host: Host = Host.ALIYA, plays: Int = 1) = Scene(kind, host, 20, Tempo.EVEN, plays)

    @Test fun `the pace is told from the beats`() {
        assertEquals(Tempo.FASTER, Scene.tempo(100.0, 120.0)); assertEquals(Tempo.SLOWER, Scene.tempo(120.0, 100.0)); assertEquals(Tempo.EVEN, Scene.tempo(70.0, 140.0)); assertEquals(Tempo.EVEN, Scene.tempo(null, 140.0))
        assertEquals(listOf("next", "timur", "ночь", "ровно", "часто"), Scene(Kind.NEXT, Host.TIMUR, 2, plays = 9).marks)
    }

    @Test fun `what makes no sense is not said`() {
        val next = scene(Kind.NEXT)
        assertTrue(RadioWords.fits(next, "Сейчас будет громко. {b}, {o}."))
        for (bad in listOf("Сейчас будет громко.", "{b} и ещё раз {b}.", "{b}, {o}, {a}.", "Hello, {b}.", "{b}, {o}", "очень тихо. {b}.", "{b}, ты слушал её {n}.", "Ты сам выбрал {b}.", "Вот {b} | {o}.", "{x} и {b}.", "Передаю эфир: {a}, {b},  песня,  от.", "Мы считаем песни. рой себе {b}, {o}.")) assertFalse(bad, RadioWords.fits(next, bad))
        assertFalse(RadioWords.fits(next, "Её включали {n}: {b}.")); assertTrue(RadioWords.fits(scene(Kind.NEXT, plays = 12), "Её включали {n}: {b}."))
        assertTrue(RadioWords.fits(scene(Kind.LINK), "Дальше в списке:")); assertFalse(RadioWords.fits(scene(Kind.LINK), "Дальше {b}:")); assertFalse(RadioWords.fits(scene(Kind.LINK), "Дальше."))
        assertTrue(RadioWords.fits(scene(Kind.HELLO), "Добрый вечер! Это Радио Акежана. | Первым идёт:")); assertFalse(RadioWords.fits(scene(Kind.HELLO), "Добрый вечер! | Первым идёт:"))
    }

    @Test fun `he is not a she and evening is not morning`() {
        val he = scene(Kind.NEXT, Host.TIMUR); val she = scene(Kind.NEXT)
        assertFalse(RadioWords.fits(he, "Я тут подумала и решила. {b}, {o}.")); assertTrue(RadioWords.fits(she, "Я тут подумала и решила. {b}, {o}.")); assertFalse(RadioWords.fits(she, "Я обещал не болтать. {b}, {o}.")); assertTrue(RadioWords.fits(he, "Я обещал не болтать. {b}, {o}."))
        assertFalse(RadioWords.fits(scene(Kind.DUO), "Ты готова?|Я уже нашла. {b}, {o}.")); assertTrue(RadioWords.fits(scene(Kind.DUO, Host.TIMUR), "Что у нас?|Я кое-что нашла. {b}, {o}."))
        assertFalse(RadioWords.fits(scene(Kind.HELLO), "Доброе утро, это Радио Акежана!|Начинаем с этого:")); assertTrue(RadioWords.fits(scene(Kind.HELLO), "Вечер добрый, это Радио Акежана!|Начинаем с этого:"))
    }

    @Test fun `both hosts have their part`() {
        val lines = RadioWords.composed(scene(Kind.DUO), "Тимур, что там дальше? | Дальше {b}, {o}.", OnAir("Life Goes On", "Oliver Tree"))!!
        assertEquals(listOf(Host.ALIYA, Host.TIMUR), lines.map { it.host }); assertTrue(lines[1].shown, "Life Goes On" in lines[1].shown && "Oliver Tree" in lines[1].shown); assertFalse('{' in lines.joinToString { it.shown + it.spoken })
        assertNull(RadioWords.composed(scene(Kind.NEXT), "{b}, {o}.", OnAir("夜に駆ける", "YOASOBI")))
    }

    /** The network itself: most of what it writes can be said, and it does not repeat itself. */
    @Test fun `the network writes for the hosts`() {
        val folder = File("src/main/assets"); val bytes = File(folder, RadioAuthor.FILE).readBytes(); val random = Random(5); val said = ArrayList<String>(); var tried = 0; var own = 0; val began = System.nanoTime()
        RadioAuthor(ByteBuffer.allocateDirect(bytes.size).put(bytes).flip() as ByteBuffer, File(folder, RadioAuthor.WORDS).readBytes(), File(folder, RadioAuthor.TAUGHT).readBytes()).use { author ->
            for (i in 0 until 56) {
                val kind = Kind.entries[i % 7]; val scene = Scene(kind, Host.entries[i % 2], listOf(8, 13, 19, 1)[i % 4], if (kind == Kind.NEXT || kind == Kind.DUO) Tempo.entries[i / 7 % 3] else Tempo.EVEN, if (kind == Kind.NEXT || kind == Kind.DUO) listOf(1, 9, 0)[i / 7 % 3] else 1)
                tried++; val text = author.compose(scene, random, said.takeLast(6).toSet()); val new = text != null && author.new(scene, text); if (new) own++
                println("${if (text == null) "NONE" else if (new) "NEW " else "    "} ${scene.marks.joinToString(" ")}: $text"); if (text != null) { assertTrue(text, RadioWords.fits(scene, text)); said += text }
            }
        }
        println("$tried tried, ${said.size} fit, ${said.distinct().size} different, $own of its own, ${(System.nanoTime() - began) / 1_000_000 / tried} ms each")
        assertTrue("${said.size} of $tried", said.size > tried * .8); assertTrue("$own", own > tried * .4)
    }
}
