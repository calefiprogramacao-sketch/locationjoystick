package com.locationjoystick.core.overlay

import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val PRIVATE_FLAG_NO_MOVE_ANIMATION = 0x40

class TestOverlayService : OverlayService() {
    val params: WindowManager.LayoutParams get() = currentParams!!

    override fun createOverlayView(): View = FrameLayout(this)

    fun moveTo(
        x: Int,
        y: Int,
    ) = updateOverlayPosition(x, y)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OverlayWindowTest {
    private val service = Robolectric.setupService(TestOverlayService::class.java).apply { showOverlay() }

    @Test
    fun `the window jumps to a new place instead of sliding there`() {
        val privateFlags = WindowManager.LayoutParams::class.java.getField("privateFlags").getInt(service.params)
        assertEquals(PRIVATE_FLAG_NO_MOVE_ANIMATION, privateFlags and PRIVATE_FLAG_NO_MOVE_ANIMATION)
    }

    @Test
    fun `a move reports whether the window changed place`() {
        assertTrue(service.moveTo(40, 120))
        assertEquals(40 to 120, service.params.x to service.params.y)
        assertFalse(service.moveTo(40, 120))
    }

    @Test
    fun `a hidden overlay keeps the new place for its next show`() {
        shadowOf(Looper.getMainLooper()).idle()
        service.hideOverlay()
        assertFalse(service.moveTo(40, 120))
        assertEquals(40 to 120, service.params.x to service.params.y)
    }
}
