package com.locationjoystick.feature.joystick.impl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class JoystickViewMoveHandleAlphaTest {
    private fun newPad(): JoystickView {
        val view = JoystickView(RuntimeEnvironment.getApplication())
        // Handle sits at (30, 30) with radius 30; ring sits at (150, 150) with radius 90 — no overlap.
        view.padMetrics = JoystickPadMetrics(ringRadius = 90f, handleRadius = 30f)
        view.layout(0, 0, 300, 300)
        return view
    }

    private fun render(view: JoystickView): Bitmap {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    @Test
    fun `moveHandleAlpha defaults to opaque, fades the 6-dot grip only, and keeps drag working`() {
        val view = newPad()
        assertEquals(1f, view.moveHandleAlpha, 0f)
        // The first frame draws the disc a touch brighter: the shared fill paint still has its initial alpha.
        render(view)
        val solid = render(view)

        view.moveHandleAlpha = 0.25f
        val faded = render(view)

        // Move handle center (bg disc) and one of the 6 dots at (handleCx - 0.3 * handleRadius, handleCy).
        val solidBgAlpha = Color.alpha(solid.getPixel(30, 30))
        val fadedBgAlpha = Color.alpha(faded.getPixel(30, 30))
        assertTrue("Expected opaque-default grip background, got alpha=$solidBgAlpha", solidBgAlpha >= 130)
        assertEquals(solidBgAlpha * 0.25f, fadedBgAlpha.toFloat(), 4f)

        val solidDotAlpha = Color.alpha(solid.getPixel(21, 30))
        val fadedDotAlpha = Color.alpha(faded.getPixel(21, 30))
        assertTrue("Expected brighter dot pixel than grip background", solidDotAlpha > solidBgAlpha)
        assertEquals(solidDotAlpha * 0.25f, fadedDotAlpha.toFloat(), 4f)

        // The joystick itself (knob center, disc, rim) must be pixel-identical.
        assertEquals(solid.getPixel(150, 150), faded.getPixel(150, 150))
        assertEquals(solid.getPixel(150, 100), faded.getPixel(150, 100))
        assertEquals(solid.getPixel(150, 60), faded.getPixel(150, 60))

        // Dragging the faded grip still works.
        var dragged = false
        view.onDragHandleDown = { _, _ -> dragged = true }
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 30f, 30f, 0)
        view.dispatchTouchEvent(down)
        down.recycle()
        assertTrue(dragged)
    }
}
