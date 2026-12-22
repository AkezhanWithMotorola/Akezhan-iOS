package com.lormusic.app

import com.lormusic.app.data.Box4
import com.lormusic.app.data.LiquidGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LiquidGeometryTest {
    private val card = Box4(16f, 300f, 200f, 484f)

    @Test fun morphStartsAtTheCardAndEndsAtTheWindow() {
        assertEquals(card, LiquidGeometry.morph(card, 400f, 800f, 0f, 14f))
        val end = LiquidGeometry.morph(card, 400f, 800f, 1f, 14f)
        for ((want, got) in listOf(0f to end.left, 0f to end.top, 400f to end.right, 800f to end.bottom)) assertEquals(want, got, .01f)
    }

    @Test fun morphNeverJumpsOrTurnsInsideOut() {
        val corners = listOf(card, Box4(4f, 20f, 48f, 100f), Box4(350f, 700f, 398f, 796f))
        for (from in corners) {
            var last = from
            for (i in 1..200) {
                val now = LiquidGeometry.morph(from, 400f, 800f, i / 200f, 14f)
                assertTrue(now.width > 0f && now.height > 0f)
                listOf(now.left - last.left, now.top - last.top, now.right - last.right, now.bottom - last.bottom)
                    .forEach { assertTrue("step $i from $from: $it", abs(it) < 16f) }
                last = now
            }
        }
    }

    @Test fun edgesPushGlassAway() {
        val moved = LiquidGeometry.pushOffEdges(Box4(2f, 100f, 52f, 150f), 400f, 800f, 14f)
        assertEquals(Box4(14f, 100f, 64f, 150f), moved)
        val wide = LiquidGeometry.pushOffEdges(Box4(-5f, 760f, 405f, 799f), 400f, 800f, 14f)
        assertEquals(Box4(14f, 747f, 386f, 786f), wide)
    }

    @Test fun iconMeltsIntoTheCamera() {
        fun at(p: Float) = LiquidGeometry.melt(p, 200f, 190f, 112f, 200f, 20f, 15f)
        assertEquals(112f, at(0f).size, 0f)
        assertEquals(0f, at(0f).neck, 0f)
        assertEquals(0f, at(1f).size, .01f)
        assertEquals(0f, at(1f).dropRadius, .01f)
        assertEquals(20f, at(1f).centerY, .01f)
        for (i in 1..100) assertTrue(at(i / 100f).size <= at((i - 1) / 100f).size)
    }
}
