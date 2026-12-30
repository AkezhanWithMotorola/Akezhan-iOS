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
import com.lormusic.app.model.Song
import org.junit.Assert.*
import org.junit.Test
import java.util.IdentityHashMap

/** The interface in Swift without a phone: a sheet of paper which writes down what is drawn, letters which are all half as wide as high. */
class SwiftEngineTest {
    internal class Sheet : Paper {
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

    internal class Desk : Phone {
        var time = 100.0; val asked = IdentityHashMap<Any, F0<Void>>(); var typing: F3<String, Long, Long, Void>? = null; var finished: F0<Void>? = null; var kept = 0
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
        override fun keep() { kept++ }
        override fun open(url: String) {}
        override fun type(text: String, from: Long, to: Long, secret: Boolean, changed: F3<String, Long, Long, Void>, done: F0<Void>) { typing = changed; finished = done }
        override fun quiet() { typing = null }
        override fun copy(text: String) {}
        override fun copied() = ""
        override fun later(f: F0<Void>) { f.call() }
        override fun word(name: String) = name
        override fun say(aloud: String) {}
    }

    private val songs = List(30) { Song("$it", "Song $it", "Artist ${it % 6}", "Album", 100_000, "", it) }
    private val desk = Desk().also { Phones.phone = it }; private val done = ArrayList<String>(); private var shut = 0
    private lateinit var screen: Screen
    private var sheet = Sheet()
    private fun open(v: View, dark: Boolean = false) { screen = Screen.make(v, dark, F0 { shut++; null }); screen.resize(400.0, 860.0, 30.0, 16.0, 0.0, dark); go(40) }

    private fun go(n: Int) = repeat(n) { desk.time += 1 / 60.0; desk.asked.values.toList().forEach { it.call() }; sheet = Sheet(); screen.frame(sheet); assertEquals("every save has its restore", 0, sheet.deep) }
    private fun touch(x: Double, y: Double, dx: Double = 0.0, dy: Double = 0.0, frames: Int = 10) { screen.touch(0, x, y, desk.time); go(1); if (dx != 0.0 || dy != 0.0) for (i in 1..frames) { screen.touch(1, x + dx * i / frames, y + dy * i / frames, desk.time); go(1) }; screen.touch(2, x + dx, y + dy, desk.time); go(2) }
    private fun all(): List<Told> = screen.elements().toList()
    private fun find(label: String) = all().firstOrNull { it.label == label } ?: all().firstOrNull { label in it.label } ?: error("no $label in ${all().map { it.label }}")
    private fun press(label: String) = find(label).let { touch(it.x + it.w / 2, it.y + it.h / 2) }

    private fun text(label: String) = find(label).let { it.y + it.h / 2 }

    // ---- questions ----

    private val ask = Ask.make().apply { setConfirm(F0 { done += "yes"; null }); setLeave(F0 { done += "no"; null }) }
    private fun question(title: String = "Delete?", yes: String = "Delete", no: String? = "Cancel", red: Boolean = false, ready: Boolean = true, busy: Boolean = false, vararg items: AskItem) { ask.tell(title, "It is gone then", yes, no, red, ready, busy, SwiftArray.from(items.toList())); if (!::screen.isInitialized) open(AskScreen.makeAsk(ask)); go(20) }

    @Test fun `a question stands in the middle and says what was pressed`() {
        question(red = true); for (w in listOf("Delete?", "It is gone then", "Delete", "Cancel")) assertTrue(w, w in sheet.words)
        assertEquals("side by side", find("Delete").y, find("Cancel").y, .5); assertEquals("in the middle", 430.0, (find("Delete?").y + find("Delete").let { it.y + it.h }) / 2, 30.0)
        press("Delete"); press("Cancel"); assertEquals(listOf("yes", "no"), done)
    }

    @Test fun `long names of buttons stand one above the other`() { question(yes = "Repair all of them now", no = "Later"); assertTrue(find("Later").y > find("Repair").y + 40) }

    @Test fun `beside the card it is left, on the card nothing happens`() {
        question(); touch(200.0, text("It is gone")); assertTrue(done.isEmpty()); touch(200.0, 60.0); assertEquals(listOf("no"), done)
    }

    @Test fun `an answer which may not be given yet does nothing`() {
        question(ready = false); press("Delete"); assertTrue(done.isEmpty()); question(busy = true); press("Delete"); assertTrue(done.isEmpty()); question(); press("Delete"); assertEquals(listOf("yes"), done)
    }

    @Test fun `what is written, switched and chosen is told at once`() {
        var name = ""; var on = false; var service = "One"; val chosen = arrayListOf("1"); val list = SwiftArray.from(songs)
        fun show() = question(items = arrayOf(Items.field("Name", name) { name = it; done += it }, Items.turn("Both", on) { on = !on }, Items.choice("", listOf("One", "Two"), service) { service = it }, Items.songs("Songs", list, chosen) { if (!chosen.remove(it)) chosen.add(it) }, Items.button("Get a key") { done += "key" }))
        show(); press("Name"); go(3); desk.typing!!.call("Night", 5L, 5L); show(); assertTrue("Night" in sheet.words); assertEquals("Night", name)
        press("Both"); show(); assertTrue(on); assertEquals("on", all().first { it.role == "switch" }.state); press("Two"); show(); assertEquals("Two", service)
        press("Song 2"); press("Song 1"); assertEquals(listOf("2"), chosen); press("Get a key"); assertEquals(listOf("Night", "key"), done)
    }

    @Test fun `a password is not to be read`() { question(items = arrayOf(Items.field("Key", "secret", secret = true) {})); assertFalse("secret" in sheet.words); assertTrue("••••••" in sheet.words); assertTrue(all().none { "secret" in it.state }) }

    @Test fun `the last key of the keyboard answers`() {
        question(items = arrayOf(Items.field("Name", "x") {})); press("Name"); go(3); desk.finished!!.call(); assertEquals(listOf("yes"), done)
    }

    @Test fun `what is higher than the screen can be rolled`() {
        question(items = Array(20) { Items.button("Choice $it") {} }); val before = find("Choice 9").y; touch(200.0, 600.0, 0.0, -300.0); go(90); assertTrue(find("Choice 9").y < before - 200); assertTrue(done.isEmpty())
    }

    // ---- the shelf ----

    private val model = ForYou.make().apply {
        language = com.lormusic.app.model.StringsEn; setPlay(F2 { m, i -> done += "play ${m.title} $i"; null }); setMore(F1 { done += "more ${it.title}"; null }); setRefresh(F0 { done += "again"; null })
        mixes = SwiftArray.of(Mix.makeIdTitleSongs("a", "First", SwiftArray.from(songs.take(12))), Mix.makeIdTitleSongs("b", "Second", SwiftArray.from(songs.drop(12))))
    }

    @Test fun `the card in front says which songs lie under it`() {
        open(ForYouView.makeModel(model)); assertTrue("Song 0" in sheet.words); assertEquals("Artist 0, Artist 1, Artist 2, Artist 3", model.front!!.names)
        press("Second"); go(60); assertTrue("Song 12" in sheet.words); assertFalse("Song 0" in sheet.words); press("Song 13"); touch(300.0, text("Second"), -200.0); go(60); press("Play: Second"); assertEquals(listOf("play Second 1", "play Second 0"), done)
    }

    @Test fun `the shelf rolls to the side, keeps the finger and leaves it alone when it goes up`() {
        open(ForYouView.makeModel(model)); val before = find("Song 1").x; val y = find("Song 1").y + 20; touch(300.0, y, 0.0, -200.0); go(30); assertEquals(0, desk.kept); assertEquals(before, find("Song 1").x, .1)
        touch(300.0, y, -200.0); go(60); assertEquals(1, desk.kept); assertTrue(all().none { it.label.startsWith("Song 1,") && it.x >= before }); assertTrue(done.isEmpty())
    }

    @Test fun `a long press asks for more, the arrow for other songs`() {
        open(ForYouView.makeModel(model)); val s = find("Song 1"); screen.touch(0, s.x + 30, s.y + 30, desk.time); go(40); screen.touch(2, s.x + 30, s.y + 30, desk.time); go(3); assertEquals(listOf("more Song 1"), done); press("Choose again"); assertEquals("again", done.last())
    }

    @Test fun `while it looks for songs it says so`() { model.mixes = SwiftArray(); model.isFilling = true; open(ForYouView.makeModel(model)); assertTrue(sheet.words.any { it.startsWith("Looking for music") }) }

    @Test fun `the one who comes first`() { for ((all, one) in listOf("A feat. B" to "A", "A, C" to "A", "Simon & Garfunkel" to "Simon", "Alex" to "Alex", "AC/DC" to "AC/DC")) assertEquals(one, Main.leader(all)) }
}
