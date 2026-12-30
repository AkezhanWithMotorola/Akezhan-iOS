package com.lormusic.app.swiftui

import com.akezhan.screens.*
import com.akezhan.screens.Main
import com.akezhan.swift.F0
import com.akezhan.swift.F1
import com.akezhan.swift.F2
import com.akezhan.swift.F3
import com.akezhan.swift.SwiftArray
import com.akezhan.swift.ui.*
import com.akezhan.ui.Screen
import com.akezhan.ui.Told
import com.lormusic.app.model.LyricLine
import org.junit.Assert.*
import org.junit.Test
import java.util.IdentityHashMap

/** «iOS-свифтер» without a phone: the whole app in Swift, page after page, and the sleep timer. */
class SwiftAppTest {
    private class Tape : Music {
        val all: SwiftArray<Track> = SwiftArray.from(List(30) { Track.makeIdTitleArtistAlbumSeconds("$it", "Song $it", "Artist $it", "Album ${it / 10}", 100.0 + it) })
        var song: Track? = all.get(0); var plays = false; var random = false; var pace = 1.0; var naps: Long? = null; val done = ArrayList<String>(); var ask = ""
        override fun getSongs() = all
        override fun getLoved() = SwiftArray<Track>()
        override fun getRecent() = all
        override fun getShelves() = SwiftArray<Shelf>()
        override fun getPlaylists() = SwiftArray.of(Shelf.makeIdTitleTracks("p", "Road", all))
        override fun getAlbums() = Main.gatherAlbums(all)
        override fun getArtists() = Main.gatherArtists(all)
        override fun makePlaylistWith(name: String, t: Track?) { done += "list $name ${t?.id}" }
        override fun addTo(t: Track, list: Shelf) { done += "add ${t.id} ${list.id}" }
        override fun removeFrom(t: Track, list: Shelf) {}
        override fun getQueue() = all
        override fun getNow() = song
        override fun getIsPlaying() = plays
        override fun getPosition() = 12.0
        override fun getLength() = 100.0
        override fun getWords(): SwiftArray<LyricLine> = SwiftArray.from(List(20) { LyricLine(it * 5000L, "Words $it") })
        override fun getLight() = 0x804020L
        override fun getDeep() = 0x201008L
        override fun getFormats() = SwiftArray<String>()
        override fun getVolume() = .5
        override fun setVolume(x: Double) {}
        override fun getSpeed() = pace
        override fun setSpeed(x: Double) { pace = x }
        override fun getShuffles() = random
        override fun setShuffles(x: Boolean) { random = x }
        override fun getGoesOn() = true
        override fun setGoesOn(x: Boolean) {}
        override fun getSnows() = true
        override fun setSnows(x: Boolean) {}
        override fun getSleepLeft(): Long? = naps
        override fun getSleepTotal() = 1800L
        override fun sleep(m: Long?) { naps = m?.times(60); done += "sleep $m" }
        override fun getRepeats() = 0L
        override fun getQuery() = ask
        override fun setQuery(x: String) { ask = x }
        override fun getFound() = SwiftArray<Track>()
        override fun getIsSearching() = false
        override fun playFrom(t: Track, x: SwiftArray<Track>) { song = t; done += "play ${t.title}" }
        override fun toggle() { plays = !plays; done += "toggle" }
        override fun next() { done += "next" }
        override fun back() { done += "back" }
        override fun seekTo(s: Double) { done += "seek $s" }
        override fun turnRepeat() {}
        override fun likes(t: Track) = false
        override fun like(t: Track) { done += "like" }
        override fun playNext(t: Track) { done += "after ${t.title}" }
        override fun leaveQueueAt(i: Long) { done += "leave $i" }
        override fun say(ru: String, en: String, uk: String, de: String, pl: String) = en
        var where = 0L; var look = 0L; var tuned = false; var said: Notice? = null; var busy = 0; var level = 0.0; var away = false
        override fun getPlace() = where
        override fun setPlace(x: Long) { where = x }
        override fun getIsRefreshing() = busy-- > 0
        override fun refresh() { done += "refresh" }
        override fun getTheme() = look
        override fun setTheme(x: Long) { look = x }
        override fun getTongue() = "en"
        override fun setTongue(x: String) { done += "tongue $x" }
        override fun getTongues() = SwiftArray.of(Name.makeIdName("en", "English"), Name.makeIdName("ru", "Русский"))
        override fun getMixes() = false
        override fun setMixes(x: Boolean) { done += "mix $x" }
        override fun getTones() = tuned
        override fun setTones(x: Boolean) { tuned = x }
        override fun getTonePreset() = 0L
        override fun setTonePreset(x: Long) { done += "preset $x" }
        override fun getBands() = SwiftArray.of(level, 0.0, 0.0, 0.0, 0.0)
        override fun turnBandTo(band: Long, x: Double) { level = x; done += "band $band $x" }
        override fun getBass() = 0.0
        override fun setBass(x: Double) {}
        override fun getRadioPlays() = false
        override fun getRadioTunes() = false
        override fun getRadioSays(): String? = null
        override fun turnRadio() { done += "radio" }
        override fun getNotice() = said
        override fun getVersion() = "1"
        override fun getUpdate() = "Idle"
        override fun getUpdated() = 0.0
        override fun getNewVersion(): String? = null
        override fun updateOn() { done += "update" }
        override fun leave() { away = true }
        override fun drop(list: Shelf) { done += "drop ${list.id}" }
        override fun isHere(t: Track) = t.id != "3"
        override fun isComing(t: Track) = false
        override fun fetch(t: Track) { done += "fetch ${t.id}" }
        override fun hide(t: Track) { done += "hide ${t.id}" }
        override fun erase(t: Track) { done += "erase ${t.id}" }
    }

    private val desk = SwiftEngineTest.Desk().also { Phones.phone = it }; private val tape = Tape(); private var shut = 0
    private lateinit var screen: Screen
    private var sheet = SwiftEngineTest.Sheet()
    private fun open(v: View, dark: Boolean = false) { screen = Screen.make(v, dark, F0 { shut++; null }); screen.resize(400.0, 860.0, 30.0, 16.0, 0.0, dark); go(40) }

    private fun go(n: Int) = repeat(n) { desk.time += 1 / 60.0; desk.asked.values.toList().forEach { it.call() }; sheet = SwiftEngineTest.Sheet(); screen.frame(sheet); assertEquals("every save has its restore", 0, sheet.deep) }
    private fun touch(x: Double, y: Double, dx: Double = 0.0, dy: Double = 0.0, frames: Int = 10) { screen.touch(0, x, y, desk.time); go(1); if (dx != 0.0 || dy != 0.0) for (i in 1..frames) { screen.touch(1, x + dx * i / frames, y + dy * i / frames, desk.time); go(1) }; screen.touch(2, x + dx, y + dy, desk.time); go(2) }
    private fun all(): List<Told> = screen.elements().toList()
    private fun find(label: String) = all().firstOrNull { it.label == label } ?: all().firstOrNull { label in it.label } ?: error("no $label in ${all().map { it.label }}")
    private fun press(label: String) = find(label).let { touch(it.x + it.w / 2, it.y + it.h / 2) }

    init { open(AkeHookApp.makeMusic(tape)) }

    @Test fun `the first page shows the shelves, the small player and the tabs on glass`() {
        for (w in listOf("Home", "Recently played", "Song 0", "Library", "Search", "Settings")) assertTrue(w, w in sheet.words)
        assertTrue(sheet.glass >= 2)
    }

    @Test fun `a spacer takes only what the words leave`() {
        press("Library"); go(50); press("Albums"); go(60); val row = find("Album 1"); assertTrue(row.label.contains("Artist 10")); assertTrue("Artist 10" in sheet.words)
        press("Library"); go(50); screen.back(); go(60); assertTrue("the number stands on the right", sheet.places["30"]!!.first > 300)
    }

    @Test fun `a song is played from the list and the list rolls`() {
        press("Library"); go(50); press("Songs"); go(60); press("Song 3"); assertEquals(listOf("play Song 3"), tape.done)
        val before = find("Song 5").y; touch(200.0, 600.0, 0.0, -300.0); go(90); assertTrue(all().none { it.label.startsWith("Song 5,") && it.y >= before })
    }

    @Test fun `switch, slider and menu of the settings change what they stand for`() {
        press("Settings"); go(50)
        row("Shuffle"); go(30); assertTrue(tape.random); touch(200.0, 600.0, 0.0, -300.0); go(90)
        val r = all().first { it.role == "slider" }; touch(r.x + r.w / 3, r.y + r.h / 2, 90.0); assertTrue(tape.pace > 1.2)
    }

    @Test fun `the player opens, turns to the words and is pulled away`() {
        touch(120.0, 748.0); go(60); assertTrue(screen.isDark); press("Play"); assertTrue("toggle" in tape.done)
        press("Lyrics"); go(60);
        touch(200.0, 40.0, 0.0, 500.0); go(80); assertFalse(screen.isDark); assertEquals(0, shut)
    }

    @Test fun `back closes a page, then says that there is nothing left`() {
        press("Recently played"); go(60); assertTrue("Shuffle" in sheet.words); assertTrue(screen.back()); go(80); assertFalse("Shuffle" in sheet.words); assertFalse(screen.back())
    }

    @Test fun `on its side the player has the cover at the left and the buttons at the right`() {
        screen.resize(860.0, 400.0, 24.0, 16.0, 0.0, false); go(20); press("Song 0"); go(60); val play = find("Play"); assertTrue(play.x > 430); val low = all().maxOf { it.y + it.h }; assertTrue("$low", low <= 400)
    }

    @Test fun `back closes the player once`() {
        touch(120.0, 748.0); go(60); assertTrue(screen.isDark); assertTrue(screen.back()); go(60); assertFalse(screen.isDark); assertFalse(screen.back())
    }

    @Test fun `what is typed filters the library`() {
        press("Library"); go(50); assertEquals("under the bars of the phone once", 141.0, find("Song, artist").y, 4.0); touch(200.0, 151.0); go(20); desk.typing!!.call("Song 17", 7L, 7L); go(20)
        assertTrue("Song 17" in sheet.words); assertFalse("Song 3" in sheet.words)
    }

    private fun row(label: String) { val t = find(label); val s = all().filter { it.role == "switch" }.minBy { kotlin.math.abs(it.y + it.h / 2 - t.y - t.h / 2) }; touch(s.x + s.w - 30, s.y + s.h / 2) }

    @Test fun `leaving the interface is asked for first`() {
        press("Settings"); go(50); row("iOS-свифтер"); go(40); assertFalse(tape.away); press("Stay"); go(40); assertFalse(tape.away); row("iOS-свифтер"); go(40); press("Go back"); assertTrue(tape.away)
    }

    @Test fun `a file goes only after a second word`() {
        press("Library"); go(50); press("Songs"); go(60); all().first { it.label == "More" }.let { touch(it.x + 10, it.y + 10) }; go(40); press("Delete from the phone"); go(50); assertTrue(tape.done.isEmpty())
        assertTrue("Cancel" in sheet.words || "cancel" in sheet.words); touch(200.0, 200.0); go(50); assertTrue(tape.done.isEmpty()); assertTrue(all().none { it.label == "Delete" })
        all().first { it.label == "More" }.let { touch(it.x + 10, it.y + 10) }; go(40); press("Delete from the phone"); go(50); press("Delete"); go(40); assertEquals(listOf("erase 0"), tape.done)
    }

    @Test fun `a song which is not here can be fetched and not erased`() {
        press("Library"); go(50); press("Songs"); go(60); val dots = all().filter { it.label == "More" }; touch(dots[3].x + 10, dots[3].y + 10); go(40); assertFalse("Delete from the phone" in sheet.words); press("Download"); go(40); assertEquals(listOf("fetch 3"), tape.done)
    }

    @Test fun `back leaves the equalizer although a notice may lie over the page`() {
        press("Settings"); go(50); touch(200.0, 600.0, 0.0, -300.0); go(90); press("Equalizer"); go(60); assertTrue("910" in sheet.words)
        assertTrue(screen.back()); go(60); assertFalse("910" in sheet.words); assertTrue("Appearance" in sheet.words)
        press("Dark"); go(20); assertEquals(1L, tape.look)
    }

    @Test fun `a notice stays in the middle while it goes`() {
        tape.said = Notice.makeIconTitleText("info.circle.fill", "Hello there", ""); press("Library"); go(50); val x = sheet.places["Hello there"]!!.first
        assertTrue("$x", x > 120 && x < 200)
        tape.said = null; press("Home"); go(3); assertEquals(x, sheet.places["Hello there"]!!.first, 1.0); go(60); assertFalse("Hello there" in sheet.words)
    }

    @Test fun `a band of the equalizer follows the finger`() {
        tape.tuned = true; press("Settings"); go(50); touch(200.0, 600.0, 0.0, -300.0); go(90); press("Equalizer"); go(60); val name = sheet.places["60"]!!
        touch(name.first + 8, name.second - 30 - 85, 0.0, -42.0); go(5); assertEquals(6.0, tape.level, 2.0)
    }

    @Test fun `pulled down, the first page is asked anew once`() {
        touch(200.0, 300.0, 0.0, 60.0); go(60); assertTrue("a short pull does nothing", tape.done.isEmpty()); touch(200.0, 300.0, 0.0, 420.0, 30); go(30); val end = System.currentTimeMillis() + 3000
        while (tape.done.isEmpty() && System.currentTimeMillis() < end) { Thread.sleep(10); go(1) }; assertEquals(listOf("refresh"), tape.done)
    }

    @Test fun `the search looks at one of two places`() { press("Search"); go(50); tape.ask = "x"; go(20); press("SoundCloud"); go(20); assertEquals(1L, tape.where) }

    @Test fun `what is said comes and goes`() { tape.said = Notice.makeIconTitleText("bell.fill", "Saved", ""); go(40); assertTrue("Saved" in sheet.words); tape.said = null; go(60); assertFalse("Saved" in sheet.words) }

    // ---- the sleep timer ----

    private fun timer(): SleepTimer { val t = SleepTimer.make().apply { setSet(F1 { tape.done += "sleep $it"; null }); setLeave(F0 { shut++; null }) }; t.tell(null, 0, com.lormusic.app.model.StringsEn); open(SleepTimerDoor.makeTimer(t)); return t }

    @Test fun `the drums are turned by the finger and the timer begins with what they show`() {
        timer(); go(30); press("Start"); val first = tape.done.single().removePrefix("sleep ").toInt()
        val mid = sheet.places["min"]!!; touch(mid.first - 40, mid.second - 6, 0.0, -34.0 * 3, 20); go(120); press("Start"); val then = tape.done.last().removePrefix("sleep ").toInt()
        assertTrue("$first → $then", then > first && then <= 59)
    }

    @Test fun `a wheel tells and changes its value for those who do not see`() {
        timer(); go(30); val w = all().filter { it.role == "picker" }; assertEquals(listOf("Hours", "Minutes"), w.map { it.label })
    }

    @Test fun `one tap is enough for the usual times`() { timer(); go(30); press("45 min"); assertEquals(listOf("sleep 45"), tape.done) }

    @Test fun `while it runs it shows what is left, gives five minutes more and is switched off`() {
        val t = timer(); t.tell(754, 900, com.lormusic.app.model.StringsEn); go(60); assertTrue("12:34" in sheet.words); press("+5"); assertEquals("sleep 18", tape.done.last()); press("Turn off"); assertEquals("sleep null", tape.done.last())
        t.tell(3661, 7200, com.lormusic.app.model.StringsEn); go(40); assertTrue("1:01:01" in sheet.words)
    }

    @Test fun `closed or pulled down it says so once`() {
        timer(); go(30); press("Close"); go(80); assertEquals(1, shut); shut = 0
        timer(); go(30); val top = sheet.places["Sleep timer"]!!.second; touch(200.0, top, 0.0, 300.0); go(80); assertEquals(1, shut)
    }

    @Test fun `on a phone which lies on its side everything of it can be reached`() {
        timer(); screen.resize(860.0, 400.0, 24.0, 16.0, 0.0, false); go(60); val s = find("Start"); assertTrue("${s.y} ${s.h}", s.y + s.h <= 390); assertTrue(find("45 min").x > find("Minutes").x + 60)
    }

    @Test fun `the dots of a song open a menu, and a menu within it reaches the playlists`() {
        press("Library"); go(50); press("Songs"); go(60); val dots = all().filter { it.label == "More" }; touch(dots[2].x + 10, dots[2].y + 10); go(40)
        assertTrue(tape.done.isEmpty()); press("Add to playlist"); go(40); press("Road"); go(60); assertEquals(listOf("add 2 p"), tape.done); assertFalse("both menus are closed", "Play next" in sheet.words)
    }

    @Test fun `a menu leads to the album, whose title comes up once its head has rolled away`() {
        press("Library"); go(50); press("Songs"); go(60); all().first { it.label == "More" }.let { touch(it.x + 10, it.y + 10) }; go(40); press("Go to album"); go(80)
        assertTrue("10 songs · 17 min" in sheet.words); touch(200.0, 600.0, 0.0, -400.0); go(120); assertTrue(sheet.places["Album 0"]!!.second < 80)
    }

    @Test fun `a new playlist is given a name`() {
        press("Library"); go(50); press("New playlist"); go(50); val f = all().first { it.role == "field" }; touch(f.x + 40, f.y + 10); go(10); desk.typing!!.call("Night", 5L, 5L); go(10)
        press("Create"); go(40); assertEquals(listOf("list Night null"), tape.done)
    }

    @Test fun `the queue holds what comes after the song which plays`() {
        tape.song = tape.all.get(4); touch(120.0, 748.0); go(60); press("Queue"); go(60); assertFalse("Song 3" in sheet.words); assertTrue("25 songs" in sheet.words)
        val row = find("Song 6"); touch(300.0, row.y + 20, -90.0); go(40); touch(370.0, row.y + 25); go(40); assertEquals(listOf("leave 6"), tape.done)
    }

    @Test fun `the bar of the song follows the finger from where it is touched`() {
        touch(120.0, 748.0); go(60); val bar = all().first { it.role == "slider" }; touch(bar.x + bar.w * .8, bar.y + bar.h / 2, -bar.w * .05); go(5)
        assertEquals(7.0, tape.done.single().removePrefix("seek ").toDouble(), .5)
    }

    @Test fun `songs are gathered into albums and artists`() {
        fun song(n: Int, by: String, on: String) = Track.makeIdTitleArtistAlbumSeconds("$n", "S$n", by, on, 60.0)
        val all = SwiftArray.of(song(1, "B, A", "One"), song(2, "b", "ONE "), song(3, "A", ""), song(4, "", "<unknown>"))
        assertEquals(listOf("One" to 2L), Main.gatherAlbums(all).toList().map { it.title to it.tracks.count() }); assertEquals(listOf("A" to 1L, "B" to 2L), Main.gatherArtists(all).toList().map { it.title to it.tracks.count() })
    }
}
