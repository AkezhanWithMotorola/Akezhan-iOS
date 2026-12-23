package com.lormusic.app

import com.lormusic.app.data.LiquidGeometry
import com.lormusic.app.ui.theme.EmojiFont
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class BannerMotionTest {
    private fun at(enter: Float, leave: Float = 0f) = LiquidGeometry.banner(1080f, 90f, 200f, 36f, enter, leave)

    @Test
    fun `banner unfolds from a strip and stays on the screen`() {
        assertTrue(at(0f).width < 120f && at(0f).height < 30f)
        val rest = at(1f)
        assertEquals(36f, rest.left, .5f)
        assertEquals(1044f, rest.right, .5f)
        assertEquals(200f, rest.height, .5f)
        for (i in 0..120) for (box in listOf(at(i / 100f), at(1f, i / 120f)))
            assertTrue("$i $box", box.left >= 0f && box.right <= 1080f && box.height > 0f && box.width > 0f)
        assertTrue(at(1f, 1f).bottom < 100f)
    }

    @Test
    fun `window is straight at both ends`() {
        assertEquals(0f, LiquidGeometry.jelly(0f), .001f)
        assertEquals(0f, LiquidGeometry.jelly(1f), .001f)
        assertTrue(LiquidGeometry.jelly(.5f) in .3f..0.4f)
    }

    @Test
    fun `only fonts with color glyphs are accepted`() {
        fun font(vararg tables: String) = File.createTempFile("font", ".ttf").apply {
            deleteOnExit()
            writeBytes(byteArrayOf(0, 1, 0, 0, 0, tables.size.toByte(), 0, 0, 0, 0, 0, 0) +
                tables.flatMap { (it.toByteArray() + ByteArray(12)).toList() }.toByteArray())
        }
        assertTrue(EmojiFont.hasColorGlyphs(font("CBDT", "CBLC", "cmap")))
        assertFalse(EmojiFont.hasColorGlyphs(font("glyf", "cmap")))
        assertFalse(EmojiFont.hasColorGlyphs(File.createTempFile("text", ".ttf").apply { deleteOnExit(); writeText("not a font at all") }))
    }
}
