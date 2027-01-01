package com.locationjoystick.feature.widget.impl

import com.locationjoystick.core.model.ClassicCompactSize
import com.locationjoystick.core.model.OverlayPosition
import com.locationjoystick.core.model.WidgetPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetWindowStateTest {
    private val overlay = OverlayPosition(100, 200)
    private val bubble = OverlayPosition(160, 190)

    @Test
    fun `the window sits at the bubble only while the bubble shows`() {
        assertEquals(bubble, WidgetWindowState(ClassicCompactMode.BUBBLE, overlay, bubble).windowPosition)
        assertEquals(overlay, WidgetWindowState(ClassicCompactMode.MINIMIZED, overlay, bubble).windowPosition)
        assertNull(WidgetWindowState(ClassicCompactMode.COMPACT).windowPosition)
    }

    @Test
    fun `dragging the overlay moves the overlay only`() {
        val moved = WidgetWindowState(ClassicCompactMode.COMPACT, overlay, bubble).dragged(overlay, OverlayPosition(5, 6))
        assertEquals(WidgetWindowState(ClassicCompactMode.COMPACT, OverlayPosition(5, 6), bubble), moved)
    }

    @Test
    fun `dragging the bubble takes the overlay along`() {
        val moved = WidgetWindowState(ClassicCompactMode.BUBBLE, overlay, bubble).dragged(bubble, OverlayPosition(170, 150))
        assertEquals(WidgetWindowState(ClassicCompactMode.BUBBLE, OverlayPosition(110, 160), OverlayPosition(170, 150)), moved)
    }

    @Test
    fun `an open menu is stored as compact and every other size survives a restart`() {
        assertEquals(ClassicCompactSize.COMPACT, WidgetWindowState(ClassicCompactMode.MENU_OPEN).toPlacement().size)
        for (size in ClassicCompactSize.entries) {
            val placement = WidgetPlacement(size, overlay, bubble)
            assertEquals(placement, placement.toWindowState().toPlacement())
        }
    }
}
