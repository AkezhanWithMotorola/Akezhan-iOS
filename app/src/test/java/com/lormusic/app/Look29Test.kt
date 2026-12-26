package com.lormusic.app

import com.lormusic.app.data.Badge
import com.lormusic.app.data.Explicit
import com.lormusic.app.data.Verification
import com.lormusic.app.data.VerifiedUser
import com.lormusic.app.service.SIGN
import com.lormusic.app.service.named
import com.lormusic.app.ui.components.swing
import com.lormusic.app.ui.theme.mainColor
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Look29Test {
    /** Hue in degrees and saturation. */
    private fun hue(c: Int): FloatArray { val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255; return java.awt.Color.RGBtoHSB(r, g, b, null).also { it[0] *= 360f } }

    @Test fun theColorOfACoverIsWhatMostOfItsColorfulPartIs() {
        // Mostly black and white, with a red part and a smaller green one.
        val cover = IntArray(1000) { when { it < 450 -> 0xFF050505.toInt(); it < 700 -> 0xFFF8F8F8.toInt(); it < 900 -> 0xFFD02028.toInt(); else -> 0xFF20C040.toInt() } }
        val h = hue(mainColor(cover)); assertTrue("hue ${h[0]}", h[0] < 12 || h[0] > 348); assertTrue(h[1] > .4f)
        // A gray cover makes no bright color up.
        assertTrue(hue(mainColor(IntArray(500) { 0xFF777777.toInt() }))[1] < .15f)
    }

    @Test fun theSignIsPutBehindANameOnce() {
        val name = named("Song"); assertEquals("Song ${SIGN}", name); assertEquals(name, named(name)); assertNull(named(null)); assertEquals("", named(""))
    }

    @Test fun wordsMarkASongOnlyWhenTheyAreMeant() {
        fun bad(vararg l: String) = Explicit.coarse(l.asSequence())
        assertTrue(bad("What the fuck", "you motherfuckers")); assertTrue(bad("Мне похуй на всё", "это пиздец")); assertTrue(bad("ЗАЕБАЛО, блядь")); assertTrue(bad("f**k this s**t"))
        assertFalse(bad("What the fuck")); assertFalse(bad("Себе и тебе, небеса и хлеб", "застрахуй корабль, требуй потребления, погреб")); assertFalse(bad("Мен саған айтам, ебелек ебін тапты")); assertFalse(bad("Scunthorpe, shiitake, a classic cocktail"))
        Explicit.hear("look29", sequenceOf("fuck", "shit")); assertEquals(true, Explicit.known("look29"))
        // A shop knows better than the words.
        Explicit.mark("look29", false); assertEquals(false, Explicit.known("look29"))
    }

    @Test fun theUserOfTheServerIsRead() {
        val w = VerifiedUser.read(JSONObject("""{"id":"abc","name":"Ая","badge":null,"note":null,"state":"waiting","asked":5,"place":2,"waiting":3}"""))
        assertNull(w.badge); assertNull(w.note); assertEquals(VerifiedUser.State.WAITING, w.state); assertEquals(2, w.place); assertFalse(w.decides)
        val c = VerifiedUser.read(JSONObject("""{"id":"abc","name":"Ая","badge":"coauthor","note":"x","state":"done","asked":null,"place":null,"waiting":null}"""))
        assertEquals(Badge.COAUTHOR, c.badge); assertTrue(c.decides); assertNull(c.place)
        assertNull(Badge.of("king"))
    }

    @Test fun onlyASafeAddressIsTaken() {
        assertEquals("https://a.vercel.app", Verification.address(" a.vercel.app/ ")); assertEquals("https://a.vercel.app", Verification.address("https://a.vercel.app"))
        for (no in listOf("", "http://a.vercel.app", "localhost", "https://u:p@a.app", "a.app/path", "a.app?x=1", "javascript:alert(1)")) assertNull(no, Verification.address(no))
    }

    @Test fun theNoteOfTheStartBeginsAndEndsAtRest() {
        assertEquals(0f, swing(0f), .001f); assertEquals(0f, swing(1f), .001f); assertTrue((0..100).maxOf { kotlin.math.abs(swing(it / 100f)) } in 5f..13f)
    }
}
