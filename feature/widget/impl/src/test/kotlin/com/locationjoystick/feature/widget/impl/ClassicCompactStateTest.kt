package com.locationjoystick.feature.widget.impl

import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.model.AppFeature
import com.locationjoystick.core.model.MockMode
import com.locationjoystick.core.model.RouteProgress
import com.locationjoystick.core.model.SpeedUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClassicCompactStateTest {
    @Test
    fun `toggleMenu from COMPACT yields MENU_OPEN`() {
        assertEquals(ClassicCompactMode.MENU_OPEN, ClassicCompactMode.COMPACT.toggleMenu())
    }

    @Test
    fun `toggleMenu from MENU_OPEN yields COMPACT`() {
        assertEquals(ClassicCompactMode.COMPACT, ClassicCompactMode.MENU_OPEN.toggleMenu())
    }

    @Test
    fun `toggleMenu from MINIMIZED is rejected`() {
        assertNull(ClassicCompactMode.MINIMIZED.toggleMenu())
    }

    @Test
    fun `closeMenu from MENU_OPEN yields COMPACT`() {
        assertEquals(ClassicCompactMode.COMPACT, ClassicCompactMode.MENU_OPEN.closeMenu())
    }

    @Test
    fun `closeMenu from COMPACT and MINIMIZED is rejected`() {
        assertNull(ClassicCompactMode.COMPACT.closeMenu())
        assertNull(ClassicCompactMode.MINIMIZED.closeMenu())
    }

    @Test
    fun `minimize from COMPACT and MENU_OPEN yields MINIMIZED`() {
        assertEquals(ClassicCompactMode.MINIMIZED, ClassicCompactMode.COMPACT.minimize())
        assertEquals(ClassicCompactMode.MINIMIZED, ClassicCompactMode.MENU_OPEN.minimize())
    }

    @Test
    fun `minimize from MINIMIZED is rejected`() {
        assertNull(ClassicCompactMode.MINIMIZED.minimize())
    }

    @Test
    fun `expand from MINIMIZED yields COMPACT`() {
        assertEquals(ClassicCompactMode.COMPACT, ClassicCompactMode.MINIMIZED.expand())
    }

    @Test
    fun `expand from COMPACT and MENU_OPEN is rejected`() {
        assertNull(ClassicCompactMode.COMPACT.expand())
        assertNull(ClassicCompactMode.MENU_OPEN.expand())
    }

    @Test
    fun `shrinkToBubble works from MINIMIZED only`() {
        assertEquals(ClassicCompactMode.BUBBLE, ClassicCompactMode.MINIMIZED.shrinkToBubble())
        assertNull(ClassicCompactMode.COMPACT.shrinkToBubble())
        assertNull(ClassicCompactMode.MENU_OPEN.shrinkToBubble())
        assertNull(ClassicCompactMode.BUBBLE.shrinkToBubble())
    }

    @Test
    fun `openBubble goes back to MINIMIZED and is rejected elsewhere`() {
        assertEquals(ClassicCompactMode.MINIMIZED, ClassicCompactMode.BUBBLE.openBubble())
        assertNull(ClassicCompactMode.COMPACT.openBubble())
        assertNull(ClassicCompactMode.MENU_OPEN.openBubble())
        assertNull(ClassicCompactMode.MINIMIZED.openBubble())
    }

    @Test
    fun `BUBBLE rejects every other transition`() {
        assertNull(ClassicCompactMode.BUBBLE.toggleMenu())
        assertNull(ClassicCompactMode.BUBBLE.closeMenu())
        assertNull(ClassicCompactMode.BUBBLE.minimize())
        assertNull(ClassicCompactMode.BUBBLE.expand())
    }

    @Test
    fun `reset goes to COMPACT from any other mode`() {
        assertEquals(ClassicCompactMode.COMPACT, ClassicCompactMode.MENU_OPEN.reset())
        assertEquals(ClassicCompactMode.COMPACT, ClassicCompactMode.MINIMIZED.reset())
        assertEquals(ClassicCompactMode.COMPACT, ClassicCompactMode.BUBBLE.reset())
        assertNull(ClassicCompactMode.COMPACT.reset())
    }

    @Test
    fun `classicCompactOverflowFeatures keeps only opt-in overflow items`() {
        val input =
            listOf(
                AppFeature.MAP_FLOATING,
                AppFeature.JOYSTICK_TOGGLE,
                AppFeature.JOYSTICK_LOCK,
                AppFeature.FAVORITES,
                AppFeature.ROUTES,
                AppFeature.ROAMING,
                AppFeature.SPEED_CYCLE,
                AppFeature.PASTE_COORDINATES,
                AppFeature.CAPTURE_COORDINATES,
                AppFeature.GROUP_SYNC,
            )
        assertEquals(
            listOf(AppFeature.PASTE_COORDINATES, AppFeature.CAPTURE_COORDINATES),
            classicCompactOverflowFeatures(input),
        )
    }

    @Test
    fun `bottom speed slots toggle walk with slow walk and bike with drive`() {
        val onWalk = classicCompactSpeedSlots(AppConstants.ProfileConstants.PROFILE_ID_WALK)
        assertEquals(
            listOf(
                ClassicCompactSpeedSlot(
                    displayProfileId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
                    targetProfileId = AppConstants.ProfileConstants.PROFILE_ID_SLOW_WALK,
                    selected = true,
                ),
                ClassicCompactSpeedSlot(
                    displayProfileId = AppConstants.ProfileConstants.PROFILE_ID_BIKE,
                    targetProfileId = AppConstants.ProfileConstants.PROFILE_ID_BIKE,
                    selected = false,
                ),
            ),
            onWalk,
        )

        val onSlowWalk = classicCompactSpeedSlots(AppConstants.ProfileConstants.PROFILE_ID_SLOW_WALK)
        assertEquals(
            ClassicCompactSpeedSlot(
                displayProfileId = AppConstants.ProfileConstants.PROFILE_ID_SLOW_WALK,
                targetProfileId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
                selected = true,
            ),
            onSlowWalk[0],
        )

        val onBike = classicCompactSpeedSlots(AppConstants.ProfileConstants.PROFILE_ID_BIKE)
        assertEquals(
            listOf(
                ClassicCompactSpeedSlot(
                    displayProfileId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
                    targetProfileId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
                    selected = false,
                ),
                ClassicCompactSpeedSlot(
                    displayProfileId = AppConstants.ProfileConstants.PROFILE_ID_BIKE,
                    targetProfileId = AppConstants.ProfileConstants.PROFILE_ID_DRIVE,
                    selected = true,
                ),
            ),
            onBike,
        )

        val onDrive = classicCompactSpeedSlots(AppConstants.ProfileConstants.PROFILE_ID_DRIVE)
        assertEquals(
            ClassicCompactSpeedSlot(
                displayProfileId = AppConstants.ProfileConstants.PROFILE_ID_DRIVE,
                targetProfileId = AppConstants.ProfileConstants.PROFILE_ID_BIKE,
                selected = true,
            ),
            onDrive[1],
        )

        val onRun = classicCompactSpeedSlots(AppConstants.ProfileConstants.PROFILE_ID_RUN)
        assertEquals(false, onRun[0].selected)
        assertEquals(false, onRun[1].selected)
    }

    @Test
    fun `minimized speed toggle alternates directly between walk and bike`() {
        assertEquals(
            AppConstants.ProfileConstants.PROFILE_ID_BIKE,
            classicCompactMinimizedNextSpeedProfile(AppConstants.ProfileConstants.PROFILE_ID_WALK),
        )
        assertEquals(
            AppConstants.ProfileConstants.PROFILE_ID_WALK,
            classicCompactMinimizedNextSpeedProfile(AppConstants.ProfileConstants.PROFILE_ID_BIKE),
        )
        assertEquals(
            AppConstants.ProfileConstants.PROFILE_ID_WALK,
            classicCompactMinimizedNextSpeedProfile(AppConstants.ProfileConstants.PROFILE_ID_DRIVE),
        )
    }

    @Test
    fun `formatClassicCompactSpeedValue formats kmh and mph cleanly`() {
        assertEquals("2.0", formatClassicCompactSpeedValue(AppConstants.ProfileConstants.WALK_SPEED_MPS, SpeedUnit.KMH))
        assertEquals("15", formatClassicCompactSpeedValue(AppConstants.ProfileConstants.BIKE_SPEED_MPS, SpeedUnit.KMH))
        assertEquals("54", formatClassicCompactSpeedValue(AppConstants.ProfileConstants.DRIVE_SPEED_MPS, SpeedUnit.KMH))
        assertEquals("9.3", formatClassicCompactSpeedValue(AppConstants.ProfileConstants.BIKE_SPEED_MPS, SpeedUnit.MPH))
    }

    @Test
    fun `resolveClassicCompactRouteProgress prefers live progress and falls back during approach walk`() {
        val live = RouteProgress(current = 15, total = 28)
        assertEquals(
            live,
            resolveClassicCompactRouteProgress(
                mode = MockMode.ROUTE_REPLAY,
                routeProgress = live,
                activeRouteWaypointCount = 28,
                routeTraceCount = 120,
            ),
        )

        assertEquals(
            RouteProgress(current = 1, total = 28),
            resolveClassicCompactRouteProgress(
                mode = MockMode.ROUTE_REPLAY,
                routeProgress = null,
                activeRouteWaypointCount = 28,
                routeTraceCount = 120,
            ),
        )

        assertEquals(
            RouteProgress(current = 1, total = 5),
            resolveClassicCompactRouteProgress(
                mode = MockMode.ROUTE_REPLAY,
                routeProgress = null,
                activeRouteWaypointCount = null,
                routeTraceCount = 5,
            ),
        )

        assertNull(
            resolveClassicCompactRouteProgress(
                mode = MockMode.WALK_TO,
                routeProgress = live,
                activeRouteWaypointCount = 28,
                routeTraceCount = 28,
            ),
        )

        assertNull(
            resolveClassicCompactRouteProgress(
                mode = MockMode.ROUTE_REPLAY,
                routeProgress = null,
                activeRouteWaypointCount = 1,
                routeTraceCount = 1,
            ),
        )
    }
}
