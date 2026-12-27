package com.lormusic.app

import androidx.compose.ui.graphics.Color
import com.lormusic.app.data.*
import com.lormusic.app.model.Song
import com.lormusic.app.service.Shelf
import com.lormusic.app.service.Suggestions
import com.lormusic.app.service.Taste
import com.lormusic.app.ui.components.ArtistColours
import com.lormusic.app.ui.components.ranked
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Release210Test {
    private fun song(title: String, artist: String, local: Boolean = false, id: String = "$artist-$title-$local") = Song(id, title, artist, "", 1000, "u", 1, isLocal = local)

    @Test fun `a row takes what several name first, one copy of each song, and nobody fills it`() {
        val a = List(6) { song("A$it", "One") } + song("Both", "Two"); val b = listOf(song("X", "Three"), song("Both", "Two", true), song("Heard", "Four"))
        val row = Suggestions.blend(listOf(1f to a, 1f to b), setOf(SameSong.plain("Four") + "|" + SameSong.plain("Heard")))
        assertEquals("Both", row[0].title); assertTrue("the one on the phone", row[0].isLocal); assertEquals(row.size, row.distinctBy { it.title }.size)
        assertEquals(2, row.count { it.artist == "One" }); assertTrue(row.none { it.title == "Heard" }); assertTrue(row.zipWithNext().none { (x, y) -> x.artist == y.artist && x.artist == "One" && row.any { it.artist == "Three" } && row.indexOf(y) < 3 })
        assertTrue(Suggestions.blend(emptyList(), emptySet()).isEmpty())
    }
    @Test fun `five songs by five people stand for the taste`() {
        val seeds = Suggestions.seeds(listOf(Taste("a", "One", 1f), Taste("b", "One, Two", .9f), Taste("c", "", 2f), Taste("d", "<unknown>", 2f)) + List(9) { Taste("t$it", "P$it", .5f - it / 100f) })
        assertEquals(listOf("One", "P0", "P1", "P2", "P3"), seeds.map { it.artist })
    }
    @Test fun `rows are kept`() {
        val shelves = listOf(Shelf(Shelf.Kind.YOURS, "", listOf(song("Песня \"1\"", "Кто"))), Shelf(Shelf.Kind.LIKE, "Повод", listOf(song("b", "c", true))))
        val back = Suggestions.read(Suggestions.write(shelves)); assertEquals(shelves.map { it.kind to it.about }, back.map { it.kind to it.about }); assertEquals(shelves.flatMap { s -> s.songs.map { Triple(it.id, it.title, it.artist) } }, back.flatMap { s -> s.songs.map { Triple(it.id, it.title, it.artist) } })
    }
    @Test fun `ListenBrainz - the right song and what is like it`() {
        val found = """[{"recording_name":"Other","artist_credit_name":"Muse","recording_mbid":"1"},{"recording_name":"Uprising","artist_credit_name":"Muse","recording_mbid":"2"}]"""
        assertEquals("2", ListenBrainz.first(found, "Muse", "Uprising")); assertNull(ListenBrainz.first(found, "Muse", "Starlight")); assertNull(ListenBrainz.first("<html>", "a", "b"))
        val likes = ListenBrainz.likes("""[{"recording_name":"T","artist_credit_name":"A","release_name":null,"caa_id":5,"caa_release_mbid":"r","score":9,"reference_mbid":"2","recording_mbid":"3"},{"recording_name":null,"artist_credit_name":"A"}]""")
        assertEquals(1, likes.size); assertEquals("", likes[0].album); assertEquals("https://coverartarchive.org/release/r/5-500.jpg", likes[0].cover); assertTrue(ListenBrainz.likes("no").isEmpty())
    }
    @Test fun `the page of an artist`() {
        assertEquals("7", ArtistPages.choose("""{"results":[{"artistName":"Muse Tribute","artistId":1},{"artistName":"MUSE","artistId":7}]}""", "Muse")); assertNull(ArtistPages.choose("{}", "Muse"))
        val data = """[{"data":{"sections":[{"id":"x","itemKind":"artistDetailHeader","items":[{"title":"Muse","keyColor":"ff0000","bio":"Rock &amp; <i>roll</i>.","artistLogo":{"dictionary":{"url":"https://is1-ssl.mzstatic.com/a/{w}x{h}{c}.{f}","width":400,"height":100}}}]},
            {"id":"a.marker.TopSongs","itemKind":"trackLockup","items":[{"title":"Uprising","subtitleLinks":[{"title":"The Resistance"}],"showExplicitBadge":false}]},
            {"id":"a.marker.SimilarArtists","itemKind":"x","items":[{"id":"9","title":"Placebo"},{"id":"8","title":""}]}]}}]"""
        val page = ArtistPages.inPage("""<p><script type="application/json" id="serialized-server-data">$data</script>""", "7", "https://music.apple.com/us/artist/-/7")!!
        assertEquals("Muse", page.name); assertEquals("Rock & roll.", page.about); assertEquals(0xFFFF0000.toInt(), page.colour); assertEquals(listOf("Uprising"), page.tops.map { it.title }); assertEquals(listOf("Placebo"), page.friends.map { it.name })
        val back = ArtistPages.read(JSONObject(ArtistPages.write(page).toString())); assertEquals(ArtistPages.write(page).toString(), ArtistPages.write(back).toString())
        assertNull(ArtistPages.inPage("<html></html>", "7", "")); assertEquals("", ArtistPages.about("Listen to music by Muse on Apple Music.")); assertTrue(ArtistPages.about("She told Apple Music. " + "x".repeat(300)).startsWith("She told"))
    }
    @Test fun `top songs go first and keep their data, nothing is lost`() {
        val mine = listOf(song("Starlight", "Muse"), song("Demo", "Muse"), song("Uprising", "Muse")); val rows = ranked(mine, listOf(AppleTop("Uprising", "The Resistance", "2009", false), AppleTop("Absent", "", "", false), AppleTop("Starlight", "B", "2006", false)))
        assertEquals(listOf("Uprising", "Starlight", "Demo"), rows.map { it.first.title }); assertEquals("2009", rows[0].second?.year); assertNull(rows[2].second)
    }
    @Test fun `colours of the page can be read`() {
        for (c in listOf(Color.Black, Color.Red, Color(0xFF101060), Color.White)) { val ground = ArtistColours.ground(IntArray(9) { 0xFF336699.toInt() }); assertTrue("$c", ArtistColours.contrast(ArtistColours.accent(c, ground), ground) >= 3.5f) }
        assertEquals(ArtistColours.ground, ArtistColours.ground(IntArray(0)))
    }
    @Test fun `the sign of a notice`() {
        for ((text, sign) in mapOf("Не удалось скачать" to Toasts.Sign.ERROR, "Ошибка сети" to Toasts.Sign.ERROR, "Download failed" to Toasts.Sign.ERROR, "Добавлено в избранное" to Toasts.Sign.HEART, "Скопировано" to Toasts.Sign.DONE)) assertEquals(text, sign, Toasts.signOf(text))
    }
    @Test fun `only whole pages open from Lorraine`() {
        assertTrue(isPage("html", "<b>x</b>")); assertTrue(isPage("", "<!DOCTYPE html><p>")); assertTrue(isPage("xml", "<html lang=\"ru\">")); assertFalse(isPage("kotlin", "val html = 1")); assertFalse(isPage("html", " "))
    }
}
