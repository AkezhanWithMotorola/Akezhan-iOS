package com.lormusic.app

import com.lormusic.app.data.AppUpdateInfo
import com.lormusic.app.data.UpdateState
import com.lormusic.app.model.KazakhNotes
import com.lormusic.app.ui.components.TiltTracker
import com.lormusic.app.ui.components.UpdateFace
import com.lormusic.app.ui.components.spokeAlpha
import com.lormusic.app.ui.components.updateFace
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class FeelTest {
    @Test fun `each kind of key has its own click`() {
        assertEquals(KeyClicks.Key.LETTER, KeyClicks.key("", "h"))
        assertEquals(KeyClicks.Key.LETTER, KeyClicks.key("hllo", "hello"))
        assertEquals(KeyClicks.Key.WIDE, KeyClicks.key("hello", "hello "))
        assertEquals(KeyClicks.Key.WIDE, KeyClicks.key("ab", "a b"))
        assertEquals(KeyClicks.Key.WIDE, KeyClicks.key("a", "a\n"))
        assertEquals(KeyClicks.Key.DELETE, KeyClicks.key("hello", "hell"))
        assertEquals(KeyClicks.Key.DELETE, KeyClicks.key("hello", ""))
        assertEquals(KeyClicks.Key.WIDE, KeyClicks.key("hel", "hello "))
        assertEquals(KeyClicks.Key.LETTER, KeyClicks.key("a", "a😀"))
        assertNull(KeyClicks.key("same", "same"))
    }

    @Test fun `the lean follows the phone and returns to rest`() {
        val tilt = TiltTracker()
        repeat(30) { tilt.turn(0f, 1f, 1 / 60f) }
        val leaned = tilt.turn(0f, 0f, 1 / 60f)
        assertTrue(leaned.x > .6f)
        assertEquals(0f, leaned.y, .001f)
        repeat(60 * 20) { tilt.turn(0f, 0f, 1 / 60f) }
        assertEquals(0f, tilt.turn(0f, 0f, 1 / 60f).x, .02f)
    }

    @Test fun `noise and long pauses do not move the picture`() {
        val tilt = TiltTracker()
        repeat(600) { tilt.turn(.01f, -.01f, 1 / 60f) }
        assertEquals(0f, tilt.turn(5f, 5f, 3f).getDistance(), .001f)
        repeat(600) { assertTrue(tilt.turn(9f, 9f, 1 / 60f).x in -1f..1f) }
    }

    @Test fun `without a gyroscope any way of holding the phone is straight`() {
        val tilt = TiltTracker()
        assertEquals(0f, tilt.gravity(.4f, .7f, .016f).getDistance(), .001f)
        var at = tilt.gravity(.1f, .7f, .016f)
        repeat(20) { at = tilt.gravity(.1f, .7f, .016f) }
        assertTrue(at.x > .3f)
        repeat(60 * 20) { at = tilt.gravity(.1f, .7f, .016f) }
        assertEquals(0f, at.x, .02f)
    }

    @Test fun `the tail of the spinner fades`() {
        val tail = List(8) { spokeAlpha(it) }
        assertEquals(1f, tail.first(), 0f)
        assertEquals(tail.sortedDescending(), tail)
        assertEquals(.1f, tail.last(), .001f)
        assertEquals(spokeAlpha(7), spokeAlpha(-1), 0f)
    }

    @Test fun `the page of updates never promises an update it does not know`() {
        val info = AppUpdateInfo("2.0", "", "")
        assertEquals(UpdateFace.CHECKING, updateFace(UpdateState.Checking, info))
        assertEquals(UpdateFace.CURRENT, updateFace(UpdateState.UpToDate, info))
        assertEquals(UpdateFace.OFFER, updateFace(UpdateState.Available(info), info))
        assertEquals(UpdateFace.OFFER, updateFace(UpdateState.Downloading(.2f, 1, 5), info))
        assertEquals(UpdateFace.FAILED, updateFace(UpdateState.Error("x"), null))
    }

    @Test fun `night is the next three o'clock`() {
        val hour = 3_600_000L
        assertEquals(5 * hour, AppNotices.untilNight(ZonedDateTime.parse("2026-12-23T22:00:00Z")))
        assertEquals(2 * hour, AppNotices.untilNight(ZonedDateTime.parse("2026-12-23T01:00:00Z")))
        assertEquals(24 * hour, AppNotices.untilNight(ZonedDateTime.parse("2026-12-23T03:00:00Z")))
    }

    @Test fun `every kind of touch feels different`() {
        val patterns = Haptic.entries.map { kind -> kind.beats.map { Triple(it.primitive, it.strength, it.pause) } }
        assertEquals(patterns.size, patterns.toSet().size)
        assertTrue(Haptic.entries.all { kind -> kind.beats.all { it.strength in 0f..1f && it.pause >= 0 } })
    }

    @Test fun `kazakh notes keep the placeholders`() {
        for ((en, kk) in KazakhNotes) assertEquals(en, en.count { it == '%' }, kk.count { it == '%' })
    }
}
