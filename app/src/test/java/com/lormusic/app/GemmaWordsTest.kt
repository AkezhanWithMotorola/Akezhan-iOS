package com.lormusic.app

import com.lormusic.app.service.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** The answers are those which Gemma 4 E2B gave to these tasks. */
class GemmaWordsTest {
    private val song = OnAir("Группа крови", "Кино", 120.0, 12)
    @Test fun aTaskSaysWhatTheSongIsLike() {
        assertEquals("Утро. Дальше быстрая песня: Кино — Группа крови, играла часто.", GemmaWords.task(Scene(Scene.Kind.NEXT, Host.ALIYA, 8, Scene.Tempo.FASTER, 12), song))
        assertEquals("Ночь. Дальше песня: Кино — Группа крови, звучит впервые. Её заказал слушатель.", GemmaWords.task(Scene(Scene.Kind.REQUEST, Host.TIMUR, 1, plays = 0), song))
    }
    @Test fun aThoughtGetsTheNameOfTheSong() {
        val answer = "Солнце только встало, а энергия уже зашкаливает.\n2. Жизнь — это огонь, и ты готов его зажечь.\n* «Пусть этот ритм не даст тебе ни единой паузы.»\nГруппа крови зовёт тебя вперёд.\nТьма обволакивает, и ты погружаясь в этот ритм."
        for (kind in listOf(Scene.Kind.NEXT, Scene.Kind.REQUEST, Scene.Kind.DUO)) for (host in Host.entries) for (seed in 0..20) {
            val scene = Scene(kind, host, 8, plays = 12); val lines = GemmaWords.lines(scene, song, answer, Random(seed))
            assertTrue("$kind $host $lines", lines.size in 2..3); for (l in lines) { assertTrue(l, RadioWords.fits(scene, l)); assertFalse(l, "погружаясь" in l || "2." in l || "*" in l)
                val said = RadioWords.composed(scene, l, song)!!; assertEquals(if (kind == Scene.Kind.DUO) 2 else 1, said.size); assertTrue("Группа крови" in said.last().shown) }
        }
        assertTrue(GemmaWords.lines(Scene(Scene.Kind.NEXT, Host.ALIYA, 8), song, "Sure! Here are three options:", Random(1)).isEmpty())
        assertFalse(GemmaWords.writes(Scene(Scene.Kind.LINK, Host.ALIYA, 8)))
    }
    @Test fun aPlanHasEverySongOnce() {
        assertEquals(listOf(1, 4, 7, 5, 8, 13, 10, 3, 6, 11, 14) to "ночная атмосфера, от ностальгии к танцу", GemmaWords.plan("1, 4, 7, 5, 8, 13, 1, 10, 3, 6, 11, 14, 0, 99\n\nНочная атмосфера, от ностальгии к танцу.", 18))
        assertEquals(emptyList<Int>() to null, GemmaWords.plan("", 10)); assertEquals(15, GemmaWords.number("15")); assertEquals(0, GemmaWords.number("нет"))
    }
}
