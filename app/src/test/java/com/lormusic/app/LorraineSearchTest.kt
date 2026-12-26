package com.lormusic.app

import org.junit.Assert.*
import org.junit.Test

class LorraineSearchTest {
    @Test fun everyPageKeepsItsOwnText() {
        val found = LorraineSearch.pages("""<div><a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fa%3Fx%3D1&amp;rut=1">First &amp; <b>best</b></a></div>
            <a class="result__a" href="https://example.org/b">Second</a><a class="result__snippet" href="#">Text of <b>the</b> second &#x27;page&#39;</a>
            <a class="result__a" href="https://duckduckgo.com/y.js?ad=1">Advert</a><a class="result__snippet" href="#">Buy</a><a class="result__a" href="javascript:alert(1)">Bad</a>""")
        assertEquals(listOf("https://example.com/a?x=1", "https://example.org/b"), found.map { it.url })
        assertEquals("First & best", found[0].title); assertEquals("", found[0].text); assertEquals("Text of the second 'page'", found[1].text)
        assertEquals("[First & best](https://example.com/a?x=1)", LorraineSearch.sources(found).lines()[0])
    }
    @Test fun wikipediaHelpsOut() {
        val f = LorraineSearch.wikipedia("""{"query":{"search":[{"title":"Кино (группа)","snippet":"<span>Кино</span> &quot;рок&quot;"}]}}""", "ru").single()
        assertEquals("Кино \"рок\"", f.text); assertFalse('(' in f.url); assertTrue(LorraineSearch.wikipedia("", "ru").isEmpty())
    }
}
