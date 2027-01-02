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

    // The full overlay has wider bars and a route strip on top, so its joystick sits deeper in the window.
    private val padInCompact = OverlayPosition(26, 62)
    private val padInMinimized = OverlayPosition(0, 32)
    private val compact = WidgetWindowState(ClassicCompactMode.COMPACT, overlay).padDrawnAt(padInCompact)
    private val minimized = compact.copy(mode = ClassicCompactMode.MINIMIZED).padDrawnAt(padInMinimized)

    private fun WidgetWindowState.padOnScreen() = windowPosition.let { OverlayPosition(it.x + padInWindow!!.x, it.y + padInWindow!!.y) }

    @Test
    fun `without a joystick on screen the window goes by its own corner`() {
        assertEquals(overlay, WidgetWindowState(ClassicCompactMode.COMPACT, overlay).windowPosition)
        assertEquals(overlay, WidgetWindowState(ClassicCompactMode.COMPACT, overlay, pad = OverlayPosition(1, 2)).windowPosition)
    }

    @Test
    fun `the first drawing of the joystick leaves the window where it is`() {
        assertEquals(overlay, compact.windowPosition)
    }

    @Test
    fun `the joystick stays in place when the overlay changes size`() {
        assertEquals(OverlayPosition(126, 230), minimized.windowPosition)
        assertEquals(compact.padOnScreen(), minimized.padOnScreen())
    }

    @Test
    fun `growing back returns the window to the same corner`() {
        assertEquals(overlay, minimized.copy(mode = ClassicCompactMode.COMPACT).padDrawnAt(padInCompact).windowPosition)
    }

    @Test
    fun `dragging moves the joystick with the window`() {
        val moved = compact.dragged(overlay, OverlayPosition(5, 6))
        assertEquals(OverlayPosition(5, 6), moved.windowPosition)
        assertEquals(OverlayPosition(31, 68), moved.padOnScreen())
    }

    @Test
    fun `a drag from a clamped place starts at that place`() {
        val clamped = OverlayPosition(100, 150)
        assertEquals(OverlayPosition(101, 150), compact.dragged(clamped, OverlayPosition(101, 150)).windowPosition)
    }

    @Test
    fun `the bubble opens where its button was and the joystick comes back in place`() {
        val shrunk = minimized.shrunkToBubble(minimized.windowPosition, OverlayPosition(60, -10))!!
        assertEquals(ClassicCompactMode.BUBBLE, shrunk.mode)
        assertEquals(OverlayPosition(186, 220), shrunk.windowPosition)
        assertEquals(minimized.windowPosition, shrunk.copy(mode = ClassicCompactMode.MINIMIZED).windowPosition)
    }

    @Test
    fun `only the minimized overlay shrinks to the bubble`() {
        assertNull(compact.shrunkToBubble(overlay, bubble))
    }

    @Test
    fun `dragging the bubble takes the joystick along`() {
        val shrunk = minimized.copy(mode = ClassicCompactMode.BUBBLE, bubble = bubble)
        val moved = shrunk.dragged(bubble, OverlayPosition(170, 150))
        assertEquals(OverlayPosition(170, 150), moved.windowPosition)
        assertEquals(OverlayPosition(136, 190), moved.copy(mode = ClassicCompactMode.MINIMIZED).windowPosition)
    }

    @Test
    fun `the standard style resets the size and goes by the corner`() {
        val left = minimized.leftClassicCompact()
        assertEquals(ClassicCompactMode.COMPACT, left.mode)
        assertEquals(overlay, left.windowPosition)
    }

    @Test
    fun `a drag in the standard style moves the joystick for the next visit`() {
        val moved = compact.leftClassicCompact().dragged(overlay, OverlayPosition(110, 220))
        assertEquals(OverlayPosition(136, 282), moved.pad)
    }

    @Test
    fun `an open menu is stored as compact and every other size survives a restart`() {
        assertEquals(ClassicCompactSize.COMPACT, compact.copy(mode = ClassicCompactMode.MENU_OPEN).toPlacement().size)
        for (size in ClassicCompactSize.entries) {
            val placement = WidgetPlacement(size, overlay, bubble, pad = OverlayPosition(3, 4))
            assertEquals(placement, placement.toWindowState(default = OverlayPosition(0, 0)).toPlacement())
        }
    }

    @Test
    fun `a restart while a route strip shows does not move the joystick`() {
        val withStrip = compact.padDrawnAt(OverlayPosition(26, 90))
        val restored = withStrip.toPlacement().toWindowState(default = OverlayPosition(0, 0)).padDrawnAt(padInCompact)
        assertEquals(compact.padOnScreen(), restored.padOnScreen())
    }

    @Test
    fun `a widget that was never moved starts at the default place`() {
        assertEquals(OverlayPosition(7, 8), WidgetPlacement().toWindowState(default = OverlayPosition(7, 8)).windowPosition)
    }
}
