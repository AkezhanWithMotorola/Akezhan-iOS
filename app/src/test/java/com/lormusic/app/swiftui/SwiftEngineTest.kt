package com.lormusic.app.swiftui

import com.akezhan.screens.AkeHookApp
import com.akezhan.screens.Line
import com.akezhan.screens.Main
import com.akezhan.screens.Music
import com.akezhan.screens.Shelf
import com.akezhan.screens.Track
import com.akezhan.swift.F0
import com.akezhan.swift.F3
import com.akezhan.swift.SwiftArray
import com.akezhan.swift.ui.*
import com.akezhan.ui.Screen
import com.akezhan.ui.Told
import org.junit.Assert.*
import org.junit.Test
import java.util.IdentityHashMap

/** The interface in Swift without a phone: a sheet of paper which writes down what is drawn, letters which are all half as wide as high. */
class SwiftEngineTest {
    private class Sheet : Paper {
        val words = ArrayList<String>(); var small = false; private val at = ArrayDeque<Triple<Double, Double, Double>>(); private var x = 0.0; private var y = 0.0; private var z = 1.0; var deep = 0
        val places = HashMap<String, Pair<Double, Double>>(); var glass = 0
        override fun save() { at.addLast(Triple(x, y, z)); deep++ }
        override fun layer(x: Double, y: Double, w: Double, h: Double, alpha: Double) = save()
        override fun restore() { val (a, b, c) = at.removeLast(); x = a; y = b; z = c; deep-- }
        override fun move(x: Double, y: Double) { this.x += x * z; this.y += y * z }
        override fun zoom(x: Double, y: Double) { z *= x }
        override fun turn(degrees: Double) {}
        override fun clip(x: Double, y: Double, w: Double, h: Double) {}
        override fun clipTo(t: Trace) {}
        override fun sees(x: Double, y: Double, w: Double, h: Double) = true
        override fun box(x: Double, y: Double, w: Double, h: Double, colour: Long) {}
        override fun fill(t: Trace, colour: Long) {}
        override fun stroke(t: Trace, colour: Long, width: Double, from: Double, to: Double) {}
        override fun shade(t: Trace, colours: Wholes, places: Reals, ax: Double, ay: Double, bx: Double, by: Double) {}
        override fun glow(t: Trace, colours: Wholes, places: Reals, x: Double, y: Double, r: Double) {}
        override fun write(text: String, from: Long, to: Long, x: Double, y: Double, face: Face, colour: Long) { val s = text.substring(from.toInt(), to.toInt()); words += s; places[s] = this.x + x to this.y + y }
        override fun pixels(p: Pixels, x: Double, y: Double, w: Double, h: Double, alpha: Double) { glass++ }
        override fun picture(p: Picture, x: Double, y: Double, w: Double, h: Double, alpha: Double) {}
        override fun small() = small
        override fun x() = x
        override fun y() = y
    }

    private class Desk : Phone {
        var time = 100.0; val asked = IdentityHashMap<Any, F0<Void>>(); var typing: F3<String, Long, Long, Void>? = null
        override fun second() = time
        override fun width(text: String, from: Long, to: Long, face: Face) = (to - from) * face.size * .5
        override fun steps(text: String, face: Face) = Reals(text.length.toLong()).also { it.at.fill(face.size * .5) }
        override fun up(face: Face) = face.size * .95
        override fun down(face: Face) = face.size * .25
        /** Nothing is watched here: every frame everything is read anew. */
        override fun watch(who: Any, stale: F0<Void>, body: F0<Void>) { asked[who] = stale; body.call() }
        override fun forget(who: Any) { asked.remove(who) }
        override fun nap(seconds: Double) {}
        override fun wake() {}
        override fun picture(name: String, side: Double, ready: F0<Void>): Picture? = null
        override fun paint(p: Pixels, scale: Double, x: Double, y: Double) = Sheet().also { it.small = true }
        override fun dry(p: Pixels) {}
        override fun buzz(kind: String) {}
        override fun open(url: String) {}
        override fun type(text: String, from: Long, to: Long, secret: Boolean, changed: F3<String, Long, Long, Void>, done: F0<Void>) { typing = changed }
        override fun quiet() { typing = null }
        override fun copy(text: String) {}
        override fun copied() = ""
        override fun later(f: F0<Void>) { f.call() }
        override fun word(name: String) = name
        override fun say(aloud: String) {}
    }

    private class Tape : Music {
        val all: SwiftArray<Track> = SwiftArray.from(List(30) { Track.makeIdTitleArtistAlbumSeconds("$it", "Song $it", "Artist $it", "Album ${it / 10}", 100.0 + it) })
        var song: Track? = all.get(0); var plays = false; var mixes = false; var pace = 1.0; var naps = 0L; val done = ArrayList<String>(); var ask = ""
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
        override fun getLines(): SwiftArray<Line> = SwiftArray.from(List(20) { Line.makeIdStartText(it.toLong(), it * 5.0, "Words $it") })
        override fun getLight() = 0x804020L
        override fun getDeep() = 0x201008L
        override fun getFormats() = SwiftArray<String>()
        override fun getVolume() = .5
        override fun setVolume(x: Double) {}
        override fun getSpeed() = pace
        override fun setSpeed(x: Double) { pace = x }
        override fun getShuffles() = mixes
        override fun setShuffles(x: Boolean) { mixes = x }
        override fun getGoesOn() = true
        override fun setGoesOn(x: Boolean) {}
        override fun getSnows() = true
        override fun setSnows(x: Boolean) {}
        override fun getSleep() = naps
        override fun setSleep(x: Long) { naps = x }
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
    }

    private val desk = Desk(); private val tape = Tape(); private var shut = 0
    private val screen: Screen = run { Phones.phone = desk; Screen.make(AkeHookApp.makeMusic(tape), false, F0 { shut++; null }) }
    private var sheet = Sheet()
    init { screen.resize(400.0, 860.0, 30.0, 16.0, 0.0, false); go(3) }

    private fun go(n: Int) = repeat(n) { desk.time += 1 / 60.0; desk.asked.values.toList().forEach { it.call() }; sheet = Sheet(); screen.frame(sheet); assertEquals("every save has its restore", 0, sheet.deep) }
    private fun touch(x: Double, y: Double, dx: Double = 0.0, dy: Double = 0.0, frames: Int = 10) { screen.touch(0, x, y, desk.time); go(1); if (dx != 0.0 || dy != 0.0) for (i in 1..frames) { screen.touch(1, x + dx * i / frames, y + dy * i / frames, desk.time); go(1) }; screen.touch(2, x + dx, y + dy, desk.time); go(2) }
    private fun all(): List<Told> = screen.elements().toList()
    private fun find(label: String) = all().firstOrNull { it.label == label } ?: all().firstOrNull { label in it.label } ?: error("no $label in ${all().map { it.label }}")
    private fun press(label: String) = find(label).let { touch(it.x + it.w / 2, it.y + it.h / 2) }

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
        val s = all().first { it.role == "switch" }; touch(s.x + s.w - 30, s.y + s.h / 2); go(30); assertTrue(tape.mixes); assertEquals("on", all().first { it.role == "switch" }.state)
        val r = all().first { it.role == "slider" }; touch(r.x + r.w / 3, r.y + r.h / 2, 90.0); assertTrue(tape.pace > 1.2)
        press("Sleep timer"); go(40); press("15 min"); go(40); assertEquals(15L, tape.naps); assertTrue("15 min" in sheet.words)
    }

    @Test fun `the player opens, turns to the words and is pulled away`() {
        touch(120.0, 748.0); go(60); assertTrue(screen.isDark); press("Play"); assertTrue("toggle" in tape.done)
        press("Lyrics"); go(60); assertTrue("Words 2" in sheet.words)
        touch(200.0, 40.0, 0.0, 500.0); go(80); assertFalse(screen.isDark); assertEquals(0, shut)
    }

    @Test fun `back closes a page, then says that there is nothing left`() {
        touch(100.0, 141.0); go(60); assertTrue("Shuffle" in sheet.words); assertTrue(screen.back()); go(80); assertFalse("Shuffle" in sheet.words); assertFalse(screen.back())
    }

    @Test fun `back closes the player once`() {
        touch(120.0, 748.0); go(60); assertTrue(screen.isDark); assertTrue(screen.back()); go(60); assertFalse(screen.isDark); assertFalse(screen.back())
    }

    @Test fun `what is typed filters the library`() {
        press("Library"); go(50); touch(200.0, 151.0); go(20); desk.typing!!.call("Song 17", 7L, 7L); go(20)
        assertTrue("Song 17" in sheet.words); assertFalse("Song 3" in sheet.words)
    }

    @Test fun `leaving the interface is asked for first`() {
        press("Settings"); go(50); touch(200.0, 600.0, 0.0, -300.0); go(90); press("Back to the usual"); go(40); assertEquals(0, shut); press("Close"); go(40)
        assertEquals(1, shut)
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
