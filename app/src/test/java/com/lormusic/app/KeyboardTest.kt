package com.lormusic.app

import com.lormusic.app.browser.*
import com.lormusic.app.keyboard.*
import org.junit.Assert.*
import org.junit.Test

class KeyboardTest {
    @Test fun everyKeyboardFitsAndNoTwoKeysTouch() {
        for (kind in Kind.entries) for (tongue in Tongue.entries) for (page in Page.entries) for (width in listOf(320f, 402f, 860f)) {
            val rows = rows(kind, page, tongue, false, "x"); val all = places(rows, width, 13f, 5f, 6f, 55.5f, 45f)
            assertEquals(rows.sumOf { it.keys.size }, all.size)
            for (p in all) { val what = "$kind $tongue $page $width ${p.key} ${p.box}"; assertTrue(what, p.box.left >= 4.9f && p.box.right <= width - 4.9f && p.box.width > 14f) }
            for (r in all.groupBy { it.row }.values) r.zipWithNext { a, b -> assertEquals(6f, b.box.left - a.box.right, .1f) }
        }
    }
    @Test fun everyLetterOfALanguageCanBeWritten() {
        fun all(t: Tongue) = rows(Kind.TEXT, Page.LETTERS, t, false, "").flatMap { it.keys }.filterIsInstance<Key.Letter>().flatMap { listOf(it.text) + it.more.map(Char::toString) }.toSet()
        for ((t, letters) in listOf(Tongue.RU to "абвгдеёжзийклмнопрстуфхцчшщъыьэюя", Tongue.KK to "аәбвгғдеёжзийкқлмнңоөпрстуұүфхһцчшщъыіьэюя", Tongue.UK to "абвгґдеєжзиіїйклмнопрстуфхцчшщьюя", Tongue.DE to "abcdefghijklmnopqrstuvwxyzäöüß", Tongue.PL to "aąbcćdeęfghijklłmnńoópqrsśtuvwxyzźż", Tongue.EN to "abcdefghijklmnopqrstuvwxyz"))
            for (c in letters) assertTrue("$t $c", c.toString() in all(t))
        // An address is never written in Russian letters.
        assertTrue(rows(Kind.URL, Page.LETTERS, Tongue.RU, false, "").flatMap { it.keys }.any { it is Key.Letter && it.text == "q" })
        assertEquals("Я", (rows(Kind.TEXT, Page.LETTERS, Tongue.RU, true, "")[2].keys[1] as Key.Letter).text)
    }
    @Test fun capitalsAndFullStops() {
        for (b in listOf("", "Привет. ", "Да! ", "a\n", "  ")) assertTrue(b, capital(b)); for (b in listOf("a", "Привет ", "3.", "v2.")) assertFalse(b, capital(b))
        assertTrue(fullStop("слово ")); assertFalse(fullStop("слово")); assertFalse(fullStop("слово. ")); assertFalse(fullStop(" "))
    }
    @Test fun wordsAreOfferedInTheCaseInWhichTheyAreWritten() {
        val words = listOf("привет", "пример", "природа", "как", "молоко")
        assertEquals(listOf("Привет", "Пример", "Природа"), Suggest.three(words, emptyList(), "Ну. При")); assertEquals("ПРИВЕТ", Suggest.three(words, emptyList(), "ПРИ")[0])
        assertEquals(listOf("молоко"), Suggest.three(words, emptyList(), "малоко")); assertTrue("Земфира" in Suggest.three(words, listOf("Земфира"), "зе").map { it.replaceFirstChar(Char::uppercase) })
        assertTrue(Suggest.near("првиет", "привет")); assertTrue(Suggest.near("прввет", "привет")); assertTrue(Suggest.near("приет", "привет")); assertFalse(Suggest.near("привет", "привет")); assertFalse(Suggest.near("пока", "привет"))
        assertEquals(listOf("gmail.com"), mails("me@gm")); assertTrue(mails("me").isEmpty())
    }
    @Test fun oneSignIsTakenAwayAtOnce() { assertEquals(1, lastSign("аб")); assertEquals(2, lastSign("a\uD83D\uDE00")); assertEquals(0, lastSign("")); assertEquals(2, lastSign("e\u0301")) }

    @Test fun onlyAddressesOfTheWebAreOpened() {
        assertEquals("https://figma.com", addressOf(" figma.com ")); assertEquals("https://a.kz/x?y=1", addressOf("https://a.kz/x?y=1")); assertEquals("https://сайт.рф", addressOf("сайт.рф"))
        for (bad in listOf("javascript:alert(1)", "file:///etc/hosts", "intent://x#Intent;end", "какая погода", "content://a")) assertTrue(bad, addressOf(bad).startsWith("https://www.google.com/search?q="))
        assertEquals("music.youtube.com", siteOf("https://music.youtube.com/watch?v=1")); assertEquals("figma.com", siteOf("https://www.figma.com/x")); assertEquals("", siteOf("about:blank"))
    }
    @Test fun fieldsOfAPageGetTheirKeys() {
        fun kind(t: String, m: String = "", a: String = "") = kindOf(Field.read("""{"t":"$t","m":"$m","a":"$a","p":false,"n":true,"l":false,"b":"x"}""")!!)
        assertEquals(Kind.PASSWORD, kind("password")); assertEquals(Kind.EMAIL, kind("email")); assertEquals(Kind.EMAIL, kind("text", a = "username webauthn identifier")); assertEquals(Kind.PHONE, kind("tel")); assertEquals(Kind.NUMBER, kind("text", "numeric")); assertEquals(Kind.SEARCH, kind("search")); assertEquals(Kind.TEXT, kind("text"))
        assertNull(Field.read("")); assertNull(Field.read("{")); assertNull(Moment.read("nonsense"))
        assertEquals("\"a\\\"b\\u2028\"", quoted("a\"b\u2028"))
    }
}
