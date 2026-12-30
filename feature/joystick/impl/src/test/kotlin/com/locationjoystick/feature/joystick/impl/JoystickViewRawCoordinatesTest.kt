package com.locationjoystick.feature.joystick.impl

import android.os.SystemClock
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class JoystickViewRawCoordinatesTest {
    private fun newLaidOutView(): JoystickView {
        val view = JoystickView(RuntimeEnvironment.getApplication())
        view.layout(0, 0, 300, 300)
        return view
    }

    private fun drag(
        view: JoystickView,
        moveX: Float,
        moveY: Float,
    ): Pair<Float, Float> {
        var captured: Pair<Float, Float>? = null
        view.onDragHandleMoved = { x, y -> captured = Pair(x, y) }

        val downTime = SystemClock.uptimeMillis()
        // (40f, 40f) is inside the drawn move handle, so it registers as a drag.
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 40f, 40f, 0)
        view.dispatchTouchEvent(down)
        down.recycle()

        val move = MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, moveX, moveY, 0)
        view.dispatchTouchEvent(move)
        move.recycle()

        return requireNotNull(captured) { "onDragHandleMoved was not invoked" }
    }

    @Test
    @Config(sdk = [29])
    fun `rawX rawY on API 29+ use MotionEvent getRawX getRawY`() {
        val view = newLaidOutView()
        val (x, y) = drag(view, moveX = 50f, moveY = 60f)
        // Unattached view: getLocationOnScreen() is (0,0), so both the native getRawX/getRawY
        // path (API 29+) and the manual offset-based fallback below API 29 must agree with the
        // event's own local coordinates here. This test's ceiling: it cannot exercise a real
        // non-zero screen offset (that needs an attached window) — it pins that both code paths
        // choose the correct pointer index and don't crash across the SDK boundary, not the
        // offset arithmetic itself.
        assertEquals(50f, x, 0f)
        assertEquals(60f, y, 0f)
    }

    @Test
    @Config(sdk = [28])
    fun `rawX rawY below API 29 derive from getLocationOnScreen plus local coordinates`() {
        val view = newLaidOutView()
        val (x, y) = drag(view, moveX = 50f, moveY = 60f)
        assertEquals(50f, x, 0f)
        assertEquals(60f, y, 0f)
    }

    @Test
    @Config(sdk = [29])
    fun `corner touch does nothing when showMoveHandle is false`() {
        val view = newLaidOutView()
        view.showMoveHandle = false
        var dragged = false
        var steered = false
        view.onDragHandleDown = { _, _ -> dragged = true }
        view.onDragHandleMoved = { _, _ -> dragged = true }
        view.onInputChanged = { steered = true }

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 40f, 40f, 0)
        view.dispatchTouchEvent(down)
        down.recycle()

        assertEquals(false, dragged)
        assertEquals(false, steered)
    }

    @Test
    @Config(sdk = [29])
    fun `the whole move handle drags when the pad keeps it outside the ring`() {
        val view = JoystickView(RuntimeEnvironment.getApplication())
        // Handle centre (50, 50) with radius 50; the ring ends 150 px from the centre (200, 200).
        view.padMetrics = JoystickPadMetrics(ringRadius = 150f, handleRadius = 50f)
        view.layout(0, 0, 400, 400)
        var drags = 0
        var steered = false
        view.onDragHandleDown = { _, _ -> drags++ }
        view.onInputChanged = { steered = true }

        val touches = listOf(50f to 50f, 84f to 84f, 5f to 50f, 50f to 5f)
        for ((x, y) in touches) {
            val now = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(now, now, action, x, y, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
            }
        }

        assertEquals(touches.size, drags)
        assertEquals(false, steered)
    }

    @Test
    @Config(sdk = [29])
    fun `quick tap on center knob toggles lock without emitting joystick input when showCenterLockIcon is true`() {
        val view = newLaidOutView()
        view.showCenterLockIcon = true
        var centerTaps = 0
        var steered = false
        view.onCenterTap = { centerTaps++ }
        view.onInputChanged = { steered = true }

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 150f, 150f, 0)
        val up = MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_UP, 151f, 151f, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()

        assertEquals(1, centerTaps)
        assertEquals(false, steered)
    }

    @Test
    @Config(sdk = [29])
    fun `dragging from center knob past touchSlop steers joystick without toggling lock`() {
        val view = newLaidOutView()
        view.showCenterLockIcon = true
        var centerTaps = 0
        var steered = false
        view.onCenterTap = { centerTaps++ }
        view.onInputChanged = { if (it.force > 0f) steered = true }

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 150f, 150f, 0)
        val move = MotionEvent.obtain(downTime, downTime + 20, MotionEvent.ACTION_MOVE, 260f, 150f, 0)
        val up = MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_UP, 260f, 150f, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(move)
        view.dispatchTouchEvent(up)
        down.recycle()
        move.recycle()
        up.recycle()

        assertEquals(0, centerTaps)
        assertEquals(true, steered)
    }
}
