package com.lormusic.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.lormusic.app.data.LiquidGeometry
import com.lormusic.app.data.queueNeighbours
import com.lormusic.app.data.swipeBlur
import com.lormusic.app.data.swipeTarget
import com.lormusic.app.model.RepeatMode
import com.lormusic.app.model.Song
import com.lormusic.app.ui.components.ShowcaseTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerMotionTest {
    private val queue = List(3) { Song("$it", "t$it", "a", "b", 1000, "u$it", it) }

    @Test fun neighboursFollowTheRepeatMode() {
        assertEquals("0" to "2", queueNeighbours(queue, queue[1], RepeatMode.OFF).let { it.first?.id to it.second?.id })
        assertNull(queueNeighbours(queue, queue[0], RepeatMode.OFF).first)
        assertNull(queueNeighbours(queue, queue[2], RepeatMode.OFF).second)
        assertEquals("2", queueNeighbours(queue, queue[0], RepeatMode.ALL).first?.id)
        assertEquals("0", queueNeighbours(queue, queue[2], RepeatMode.ALL).second?.id)
        assertEquals(null to null, queueNeighbours(queue.take(1), queue[0], RepeatMode.ALL))
    }

    @Test fun shortSwipeReturnsLongOrFastOneChangesTheTrack() {
        assertEquals(0, swipeTarget(-.1f, 0f))
        assertEquals(1, swipeTarget(-.4f, 0f))
        assertEquals(1, swipeTarget(-.1f, -3f))
        assertEquals(-1, swipeTarget(.4f, 0f))
        assertEquals("thrown back", 0, swipeTarget(-.4f, 3f))
    }

    @Test fun blurDoesNotJumpWhenTheCentreMovesToTheNextCover() {
        assertEquals(0f, swipeBlur(0f), 0f)
        assertEquals(1f, swipeBlur(.5f), 0f)
        for (i in -9..-1) assertEquals(swipeBlur(i / 10f), swipeBlur(i / 10f + 1f), 1e-4f)
    }

    @Test fun coverLandsExactlyOnBothEnds() {
        val small = Rect(Offset(20f, 1500f), Size(88f, 88f))
        val large = Rect(Offset(50f, 300f), Size(700f, 700f))
        assertEquals(small, LiquidGeometry.flight(small, large, 0f))
        assertEquals(large, LiquidGeometry.flight(small, large, 1f))
    }

    @Test fun phoneSpinsInFacesTheViewerAndSpinsOut() {
        val run = ShowcaseTimeline(4)
        assertEquals(0f, run.pose(0f).scale, 0f)
        assertEquals(-540f, run.pose(0f).turn, 1f)
        val standing = run.pose(ShowcaseTimeline.ENTER + 1f)
        assertEquals(1f, standing.scale, .001f)
        assertTrue(kotlin.math.abs(standing.turn) <= 13f)
        assertEquals(3, run.slide(run.exitAt + .5f))
        val end = run.exitAt + ShowcaseTimeline.EXIT
        assertEquals(0f, run.pose(end).scale, .001f)
        assertFalse(run.over(end - .1f)); assertTrue(run.over(end + .01f))
        run.skip(3f)
        assertEquals(3f, run.exitAt, 0f)
        assertEquals("the picture stays while leaving", 0, run.slide(3.5f))
    }
}
