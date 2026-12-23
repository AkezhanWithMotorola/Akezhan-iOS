package com.lormusic.app

import com.lormusic.app.ui.components.ScreenShape
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenShapeTest {
    @Test fun `the layout follows the window`() {
        assertEquals(ScreenShape.TALL, ScreenShape.of(400, 860))
        assertEquals(ScreenShape.LOW, ScreenShape.of(860, 400))
        assertEquals(ScreenShape.TALL, ScreenShape.of(800, 1280))
        assertEquals(ScreenShape.DESK, ScreenShape.of(1280, 800))
        // Two apps side by side on a tablet, and an unfolded phone.
        assertEquals(ScreenShape.TALL, ScreenShape.of(640, 800))
        assertEquals(ScreenShape.WIDE, ScreenShape.of(840, 640))
    }
}
