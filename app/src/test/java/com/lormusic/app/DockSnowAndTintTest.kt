package com.lormusic.app

import com.lormusic.app.data.GlassTint
import com.lormusic.app.data.SnowField
import com.lormusic.app.model.*
import org.junit.Assert.*
import org.junit.Test

class DockSnowAndTintTest {
    @Test
    fun looksGetDenserAndUnknownValuesFallBack() {
        for (light in listOf(false, true)) for (strength in listOf(0f, .15f, 1f)) {
            val alphas = GlassTint.entries.map { it.surfaceAlpha(light, strength) }
            assertEquals(alphas.sorted().distinct(), alphas)
            assertTrue(alphas.all { it in 0f..1f })
        }
        GlassTint.entries.forEach { assertEquals(it, GlassTint.fromCode(it.code)) }
        assertEquals(GlassTint.DEFAULT, GlassTint.fromCode(null))
        assertEquals(GlassTint.DEFAULT, GlassTint.fromCode("future"))
    }

    @Test
    fun flakesFallAndStayInsideTheirTravel() {
        val flakes = SnowField.create(280f)
        assertEquals(SnowField.count(280f), flakes.size)
        flakes.forEach { flake ->
            var time = 0f
            while (time < 60f) {
                assertTrue(flake.y(time, 64f) in -flake.radius..64f + flake.radius)
                assertTrue(flake.x(time, 280f) in -6f..286f)
                time += .5f
            }
        }
        assertTrue(SnowField.create(0f).isNotEmpty())
    }

    @Test
    fun settingsAreTranslated() {
        val keys = listOf("glassTint", "glassTintClear", "glassTintDefault", "glassTintTinted", "dockSnow", "dockSnowDesc")
        for (strings in listOf(StringsRu, StringsEn, StringsUk, StringsPl, StringsDe))
            keys.forEach { assertTrue(strings.betaText(it).isNotBlank()) }
    }
}
