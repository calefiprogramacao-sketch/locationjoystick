package com.locationjoystick.core.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayPositionClampTest {
    @Test
    fun `keeps overlay below status bar and display cutout at top edge`() {
        val (x, y) =
            clampOverlayPosition(
                x = 120,
                y = 0,
                viewWidth = 300,
                viewHeight = 400,
                screenWidth = 1080,
                screenHeight = 2400,
                insets = OverlayInsets(top = 110, bottom = 144),
            )
        assertEquals(120, x)
        assertEquals(110, y)
    }

    @Test
    fun `keeps overlay above navigation bar when expanded near bottom`() {
        val (x, y) =
            clampOverlayPosition(
                x = 120,
                y = 1950,
                viewWidth = 300,
                viewHeight = 520,
                screenWidth = 1080,
                screenHeight = 2400,
                insets = OverlayInsets(top = 110, bottom = 144),
            )
        assertEquals(120, x)
        assertEquals(2400 - 144 - 520, y)
    }

    @Test
    fun `respects left and right landscape cutout and navigation insets`() {
        val (leftX, _) =
            clampOverlayPosition(
                x = 0,
                y = 200,
                viewWidth = 300,
                viewHeight = 400,
                screenWidth = 2400,
                screenHeight = 1080,
                insets = OverlayInsets(left = 96, top = 48, right = 144, bottom = 48),
            )
        val (rightX, _) =
            clampOverlayPosition(
                x = 2400,
                y = 200,
                viewWidth = 300,
                viewHeight = 400,
                screenWidth = 2400,
                screenHeight = 1080,
                insets = OverlayInsets(left = 96, top = 48, right = 144, bottom = 48),
            )
        assertEquals(96, leftX)
        assertEquals(2400 - 144 - 300, rightX)
    }

    @Test
    fun `pins to top safe edge when overlay height exceeds usable height`() {
        val (_, y) =
            clampOverlayPosition(
                x = 100,
                y = 500,
                viewWidth = 300,
                viewHeight = 2300,
                screenWidth = 1080,
                screenHeight = 2400,
                insets = OverlayInsets(top = 110, bottom = 144),
            )
        assertEquals(110, y)
    }
}
