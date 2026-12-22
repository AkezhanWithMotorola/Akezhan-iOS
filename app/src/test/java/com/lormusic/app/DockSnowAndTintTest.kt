package com.lormusic.app

import com.lormusic.app.data.GlassTint
import com.lormusic.app.data.SnowDrift
import com.lormusic.app.data.SnowSimulation
import com.lormusic.app.model.*
import org.junit.Assert.*
import org.junit.Test

class DockSnowAndTintTest {
    @Test
    fun glassGetsDenserAlongTheSliderAndStaysInRange() {
        for (dock in listOf(false, true)) for (light in listOf(false, true)) for (strength in listOf(0f, .15f, 1f)) {
            val alphas = (0..100).map { GlassTint.of(it).body(dock).surfaceAlpha(light, strength) }
            assertEquals(alphas.sorted().distinct(), alphas)
            assertTrue(alphas.all { it in 0f..1f })
        }
        assertEquals(GlassTint.of(0), GlassTint.of(-5))
        assertEquals(GlassTint.of(100), GlassTint.of(500))
        assertEquals(GlassTint.DEFAULT, GlassTint.of(GlassTint.DEFAULT_LEVEL))
        assertEquals(.20f, GlassTint.DEFAULT.dock.surfaceAlpha(light = false, strength = 0f), .001f)
    }

    private fun simulation() = SnowSimulation().apply {
        drift("player").resize(368f, 64f); place("player", 16f, 640f)
        drift("tabs").resize(298f, 64f); place("tabs", 14f, 714f)
        resize(400f, 800f)
    }

    private fun SnowSimulation.run(seconds: Int) = repeat(seconds * 30) { step(1f / 30f) }

    @Test
    fun fallingSnowGrowsIntoBoundedDriftsOnEveryElement() {
        val snow = simulation()
        snow.run(20)
        val early = listOf("player", "tabs").map { snow.drift(it).heights.average() }
        snow.run(100)
        listOf("player", "tabs").forEachIndexed { i, name ->
            val drift = snow.drift(name)
            assertTrue("$name is still bare", drift.heights.average() > maxOf(early[i], 1.5))
            assertTrue(drift.heights.all { it in 0f..SnowDrift.MAX_DEPTH })
            assertEquals(0f, drift.heights.first(), .001f) // Nothing hangs off the rounded sides.
            assertEquals(0f, drift.heights.last(), .001f)
        }
    }

    @Test
    fun driftSurvivesTheElementLeavingAndFlakesKeepFalling() {
        val snow = simulation()
        snow.run(60)
        val depth = snow.drift("tabs").heights.average()
        snow.remove("tabs"); snow.remove("player")
        snow.run(30)
        assertEquals(depth, snow.drift("tabs").heights.average(), .001)
        assertTrue(snow.flakes.isNotEmpty() && snow.flakes.all { it.y <= 804f && it.landing == 0f })
    }

    private fun SnowSimulation.falling() = crumbs.count { it.alive }

    @Test
    fun pullingAnElementDownKnocksItsSnowOffAndTheSnowFalls() {
        val snow = simulation()
        snow.run(120)
        val before = snow.drift("tabs").heights.average()
        val other = snow.drift("player").heights.average()
        repeat(20) { snow.shake("tabs", 150f, 0f, 3f) }
        assertTrue(snow.drift("tabs").heights.average() < before * .3)
        assertEquals(other, snow.drift("player").heights.average(), .001)
        assertTrue(snow.falling() > 20)
        val start = snow.crumbs.filter { it.alive }.map { it.y }.average()
        repeat(10) { snow.step(1f / 60f) }
        assertTrue(snow.crumbs.filter { it.alive }.map { it.y }.average() > start)
        snow.run(4)
        assertEquals(0, snow.falling())
    }

    @Test
    fun sidewaysMotionAndTapsOnlyDisturbTheSnow() {
        val snow = simulation()
        snow.run(120)
        val drift = snow.drift("tabs")
        val before = drift.heights.copyOf()
        snow.tap("tabs", 150f)
        val middle = drift.heights.indices.minBy { kotlin.math.abs(drift.columnX(it) - 150f) }
        val far = drift.heights.indices.minBy { kotlin.math.abs(drift.columnX(it) - 250f) }
        assertTrue(before[middle] - drift.heights[middle] > before[far] - drift.heights[far])
        repeat(20) { snow.shake("tabs", 150f, 3f, 0f); snow.shake("tabs", 150f, -3f, 0f) }
        assertTrue(drift.heights.average() in before.average() * .1..before.average())
        assertTrue(drift.heights.indices.all { drift.heights[it] in 0f..drift.capacity(drift.columnX(it)) + .001f })
        assertTrue(snow.falling() > 0)
    }

    @Test
    fun snowSpillsWhenTheDockRisesButNotOnLayoutJumps() {
        val snow = simulation()
        snow.run(120)
        val before = snow.drift("tabs").heights.average()
        snow.place("tabs", 14f, 300f)
        assertEquals(before, snow.drift("tabs").heights.average(), .0001)
        repeat(15) { snow.place("tabs", 14f, 300f + 20f * it) }
        assertTrue(snow.drift("tabs").heights.average() < before)
        snow.shake("nothing here", 0f, 5f, 5f)
    }

    @Test
    fun emptyScreenHasNoFlakes() {
        val snow = SnowSimulation().apply { resize(0f, 0f); step(1f) }
        assertTrue(snow.flakes.isEmpty())
        assertEquals(0f, SnowDrift().height(10f), 0f)
    }

    @Test
    fun settingsAreTranslated() {
        val keys = listOf("glassLook", "glassLookDesc", "glassLookSample", "dockSnow", "dockSnowDesc")
        for (strings in listOf(StringsRu, StringsEn, StringsUk, StringsPl, StringsDe))
            keys.forEach { assertTrue(strings.betaText(it).isNotBlank()) }
    }
}
