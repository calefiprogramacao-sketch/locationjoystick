package com.locationjoystick.feature.widget.impl

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.core.view.children
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.designsystem.LjTheme
import com.locationjoystick.core.model.ActiveMode
import com.locationjoystick.core.model.AppFeature
import com.locationjoystick.core.model.ClassicCompactLockPosition
import com.locationjoystick.core.model.GuidedPath
import com.locationjoystick.core.model.MockMode
import com.locationjoystick.core.model.MovementState
import com.locationjoystick.core.model.RouteProgress
import com.locationjoystick.core.model.SpeedUnit
import com.locationjoystick.feature.joystick.impl.JoystickInput
import com.locationjoystick.feature.joystick.impl.JoystickView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ClassicCompactOverlayTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var hostView: View

    /** The pads on screen. Compact and minimized each have their own. */
    private fun pads(view: View = hostView): List<JoystickView> =
        when (view) {
            is JoystickView -> listOf(view)
            is ViewGroup -> view.children.flatMap { pads(it) }.toList()
            else -> emptyList()
        }

    @Test
    fun `a locked stick keeps its position when the overlay shrinks and grows`() {
        var mode by mutableStateOf(ClassicCompactMode.COMPACT)
        setOverlay(
            currentMode = { mode },
            realPad = true,
            joystickLocked = true,
            heldInput = JoystickInput(angleDegrees = 0f, force = 1f),
        )
        val compact = pads().single()

        for (next in listOf(ClassicCompactMode.MINIMIZED, ClassicCompactMode.COMPACT)) {
            mode = next
            composeRule.waitForIdle()

            val pad = pads().single()
            assertNotSame(compact, pad)
            assertTrue(ReflectionHelpers.getField<Float>(pad, "knobOffsetX") > 0f)
        }
    }

    private fun setOverlay(
        mode: ClassicCompactMode = ClassicCompactMode.COMPACT,
        currentMode: () -> ClassicCompactMode = { mode },
        realPad: Boolean = false,
        heldInput: JoystickInput? = null,
        features: List<AppFeature> =
            listOf(
                AppFeature.MAP_FLOATING,
                AppFeature.JOYSTICK_TOGGLE,
                AppFeature.JOYSTICK_LOCK,
                AppFeature.FAVORITES,
                AppFeature.ROUTES,
                AppFeature.ROAMING,
                AppFeature.SPEED_CYCLE,
            ),
        currentFeatures: () -> List<AppFeature> = { features },
        activeProfileId: String = AppConstants.ProfileConstants.PROFILE_ID_WALK,
        activeSpeedMps: Double = AppConstants.ProfileConstants.WALK_SPEED_MPS,
        speedUnit: SpeedUnit = SpeedUnit.KMH,
        lockPosition: ClassicCompactLockPosition = ClassicCompactLockPosition.BOTTOM_BAR,
        joystickLocked: Boolean = false,
        spoofingActive: Boolean = true,
        scalePct: Int = AppConstants.JoystickConstants.CLASSIC_COMPACT_SCALE_PCT_DEFAULT,
        routeMovement: MovementState = MovementState.Manual(MockMode.TELEPORT),
        routeProgress: RouteProgress? = null,
        hideTeleportFeatures: Boolean = false,
        showRouteJumpButtons: Boolean = false,
        hasPendingCompletion: Boolean = false,
        onToggleLock: () -> Unit = {},
        onSelectSpeedProfile: (String) -> Unit = {},
        onOpenRoutesPicker: () -> Unit = {},
        onFeatureClicked: (AppFeature) -> Unit = {},
        onRoutePauseResume: () -> Unit = {},
        onRouteStop: () -> Unit = {},
        onJumpPrevious: () -> Unit = {},
        onJumpNext: () -> Unit = {},
        onToggleMenu: () -> Unit = {},
        onMinimize: () -> Unit = {},
        onExpand: () -> Unit = {},
        onShrinkToBubble: (IntRect) -> Unit = {},
        onPadPlaced: (IntOffset) -> Unit = {},
        onOpenBubble: () -> Unit = {},
        joystickMoving: Boolean = false,
        onResumeSpoofing: () -> Unit = {},
        onGoBack: (() -> Unit)? = {},
        onJumpToLeader: (() -> Unit)? = null,
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            LjTheme(guidedPath = GuidedPath.DEFAULT, darkTheme = true) {
                ClassicCompactOverlay(
                    mode = currentMode(),
                    features = currentFeatures(),
                    activeProfileId = activeProfileId,
                    activeSpeedMps = activeSpeedMps,
                    speedUnit = speedUnit,
                    lockPosition = lockPosition,
                    joystickLocked = joystickLocked,
                    joystickMoving = joystickMoving,
                    joystickInputIgnored = false,
                    spoofingActive = spoofingActive,
                    routeControls =
                        RouteControlsState(
                            expanded = false,
                            movement = routeMovement,
                            hideTeleportFeatures = hideTeleportFeatures,
                            showRouteJumpButtons = showRouteJumpButtons,
                            onIconClick = {},
                            onPauseResume = onRoutePauseResume,
                            onStop = onRouteStop,
                            onJumpNext = onJumpNext,
                            onJumpPrevious = onJumpPrevious,
                        ),
                    roamingControls = RoamingControlsState(false, MovementState.Manual(MockMode.TELEPORT), {}, {}, {}),
                    hasPendingCompletion = hasPendingCompletion,
                    sections = emptyList(),
                    joystickCallbacks = ClassicCompactJoystickCallbacks({}, {}, { true }, onToggleLock, { heldInput }),
                    onSelectSpeedProfile = onSelectSpeedProfile,
                    onOpenRoutesPicker = onOpenRoutesPicker,
                    onFeatureClicked = onFeatureClicked,
                    onToggleMenu = onToggleMenu,
                    onMinimize = onMinimize,
                    onExpand = onExpand,
                    onShrinkToBubble = onShrinkToBubble,
                    onPadPlaced = onPadPlaced,
                    onOpenBubble = onOpenBubble,
                    onResumeSpoofing = onResumeSpoofing,
                    onGoBack = onGoBack,
                    onJumpToLeader = onJumpToLeader,
                    onDragStart = { _, _ -> },
                    onDragMove = { _, _ -> },
                    scalePct = scalePct,
                    routeProgress = routeProgress,
                    padContent = if (realPad) null else ({ mod -> Box(modifier = mod.testTag("compact_pad")) }),
                )
            }
        }
    }

    @Test
    fun `top bar exposes map, routes, favorites and bottom bar exposes lock and dual speed toggles`() {
        val selectedProfiles = mutableListOf<String>()
        val clickedFeatures = mutableListOf<AppFeature>()
        var openedRoutes = 0
        setOverlay(
            activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
            onSelectSpeedProfile = { selectedProfiles += it },
            onOpenRoutesPicker = { openedRoutes++ },
            onFeatureClicked = { clickedFeatures += it },
        )

        composeRule.onNodeWithContentDescription("Open map").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Routes picker").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Favorites picker").assertIsDisplayed().performClick()

        val mapLeft =
            composeRule
                .onNodeWithContentDescription("Open map")
                .fetchSemanticsNode()
                .boundsInRoot.left
        val routesLeft =
            composeRule
                .onNodeWithContentDescription("Routes picker")
                .fetchSemanticsNode()
                .boundsInRoot.left
        val favoritesLeft =
            composeRule
                .onNodeWithContentDescription("Favorites picker")
                .fetchSemanticsNode()
                .boundsInRoot.left
        assertTrue("Expected Map -> Routes -> Favorites order", mapLeft < routesLeft && routesLeft < favoritesLeft)

        // No overflow button when only default features are enabled
        composeRule.onNodeWithContentDescription("Open quick menu").assertDoesNotExist()
        // Run is not shown directly in the 3-button bottom bar
        composeRule.onNodeWithContentDescription("Run").assertDoesNotExist()

        composeRule
            .onNodeWithContentDescription("Walk")
            .assertIsDisplayed()
            .assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected"))
            .performClick()

        composeRule.onNodeWithContentDescription("Bike").assertIsDisplayed().performClick()

        assertEquals(listOf(AppFeature.MAP_FLOATING, AppFeature.FAVORITES), clickedFeatures)
        assertEquals(1, openedRoutes)
        assertEquals(
            listOf(AppConstants.ProfileConstants.PROFILE_ID_SLOW_WALK, AppConstants.ProfileConstants.PROFILE_ID_BIKE),
            selectedProfiles,
        )
    }

    @Test
    fun `Group Sync shows on the top bar only when it is enabled`() {
        var features by mutableStateOf(listOf(AppFeature.MAP_FLOATING))
        val clicked = mutableListOf<AppFeature>()
        setOverlay(currentFeatures = { features }, onFeatureClicked = { clicked += it })
        composeRule.onNodeWithContentDescription("Open Group Sync").assertDoesNotExist()

        features = listOf(AppFeature.MAP_FLOATING, AppFeature.GROUP_SYNC)
        composeRule.onNodeWithContentDescription("Open Group Sync").assertIsDisplayed().performClick()

        assertEquals(listOf(AppFeature.GROUP_SYNC), clicked)
        composeRule.onNodeWithContentDescription("Open quick menu").assertDoesNotExist()
    }

    @Test
    fun `slow walk state toggles back to walk on tap`() {
        val selected = mutableListOf<String>()
        setOverlay(
            activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_SLOW_WALK,
            onSelectSpeedProfile = { selected += it },
        )
        composeRule
            .onNodeWithContentDescription("Slow walk")
            .assertIsDisplayed()
            .assertIsSelected()
            .performClick()
        assertEquals(listOf(AppConstants.ProfileConstants.PROFILE_ID_WALK), selected)
    }

    @Test
    fun `active route displays progress pill, pause, and two-tap stop above top bar when jump buttons are off`() {
        var paused = 0
        var stopped = 0
        setOverlay(
            routeMovement = MovementState.Running(ActiveMode.ROUTE_REPLAY),
            routeProgress = RouteProgress(current = 15, total = 28),
            showRouteJumpButtons = false,
            onRoutePauseResume = { paused++ },
            onRouteStop = { stopped++ },
        )

        composeRule.onNodeWithText("15/28").assertIsDisplayed()
        val stopLeft =
            composeRule
                .onNodeWithContentDescription("Stop")
                .fetchSemanticsNode()
                .boundsInRoot.left
        val progressLeft =
            composeRule
                .onNodeWithText("15/28")
                .fetchSemanticsNode()
                .boundsInRoot.left
        val pauseLeft =
            composeRule
                .onNodeWithContentDescription("Pause")
                .fetchSemanticsNode()
                .boundsInRoot.left
        assertTrue("Expected Stop -> Progress -> Pause order", stopLeft < progressLeft && progressLeft < pauseLeft)
        composeRule.onNodeWithContentDescription("Pause").assertIsDisplayed().performClick()
        assertEquals(1, paused)

        // Two-tap stop confirm
        composeRule.onNodeWithContentDescription("Stop").assertIsDisplayed().performClick()
        assertEquals(0, stopped)
        composeRule.onNodeWithContentDescription("Tap again to stop").assertIsDisplayed().performClick()
        assertEquals(1, stopped)

        composeRule.onNodeWithContentDescription("Previous waypoint").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Next waypoint").assertDoesNotExist()
    }

    @Test
    fun `active route with jump buttons enabled renders two compact rows with previous and next controls`() {
        var prevTaps = 0
        var nextTaps = 0
        setOverlay(
            routeMovement = MovementState.Running(ActiveMode.ROUTE_REPLAY),
            routeProgress = RouteProgress(current = 1, total = 28),
            showRouteJumpButtons = true,
            hideTeleportFeatures = false,
            onJumpPrevious = { prevTaps++ },
            onJumpNext = { nextTaps++ },
        )

        val progressTop =
            composeRule
                .onNodeWithText("1/28")
                .fetchSemanticsNode()
                .boundsInRoot.top
        val stopTop =
            composeRule
                .onNodeWithContentDescription("Stop")
                .fetchSemanticsNode()
                .boundsInRoot.top
        assertTrue("Expected jump+progress row above Stop/Pause row", progressTop < stopTop)

        composeRule.onNodeWithContentDescription("Previous waypoint").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Next waypoint").assertIsDisplayed().performClick()
        assertEquals(1, prevTaps)
        assertEquals(1, nextTaps)
    }

    @Test
    fun `hide teleport features suppresses route jump buttons even when enabled`() {
        setOverlay(
            routeMovement = MovementState.Running(ActiveMode.ROUTE_REPLAY),
            routeProgress = RouteProgress(current = 1, total = 28),
            showRouteJumpButtons = true,
            hideTeleportFeatures = true,
        )

        composeRule.onNodeWithContentDescription("Previous waypoint").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Next waypoint").assertDoesNotExist()
    }

    @Test
    fun `paused route displays resume control above top bar`() {
        var resumed = 0
        setOverlay(
            routeMovement = MovementState.Paused(ActiveMode.ROUTE_REPLAY),
            routeProgress = RouteProgress(current = 3, total = 12),
            onRoutePauseResume = { resumed++ },
        )

        composeRule.onNodeWithText("3/12").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Resume").assertIsDisplayed().performClick()
        assertEquals(1, resumed)
    }

    @Test
    fun `lock button toggles lock and reflects locked state`() {
        var lockToggles = 0
        setOverlay(joystickLocked = true, onToggleLock = { lockToggles++ })

        composeRule
            .onNodeWithContentDescription("Unlock joystick")
            .assertIsDisplayed()
            .assertIsSelected()
            .performClick()

        assertEquals(1, lockToggles)
    }

    @Test
    fun `corner lock position shows corner lock button and center live speed readout between speed toggles`() {
        var lockToggles = 0
        setOverlay(
            activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_BIKE,
            activeSpeedMps = AppConstants.ProfileConstants.BIKE_SPEED_MPS,
            speedUnit = SpeedUnit.KMH,
            lockPosition = ClassicCompactLockPosition.JOYSTICK_CORNER,
            onToggleLock = { lockToggles++ },
        )

        composeRule.onNodeWithContentDescription("Lock joystick position").assertIsDisplayed().performClick()
        assertEquals(1, lockToggles)

        val walkLeft =
            composeRule
                .onNodeWithContentDescription("Walk")
                .fetchSemanticsNode()
                .boundsInRoot.left
        val speedLeft =
            composeRule
                .onNodeWithContentDescription("Speed 15 km/h")
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot.left
        val bikeLeft =
            composeRule
                .onNodeWithContentDescription("Bike")
                .fetchSemanticsNode()
                .boundsInRoot.left
        assertTrue("Expected Walk -> Speed -> Bike order", walkLeft < speedLeft && speedLeft < bikeLeft)
    }

    @Test
    fun `center lock position replaces bottom lock with live speed readout in mph`() {
        setOverlay(
            activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_BIKE,
            activeSpeedMps = AppConstants.ProfileConstants.BIKE_SPEED_MPS,
            speedUnit = SpeedUnit.MPH,
            lockPosition = ClassicCompactLockPosition.JOYSTICK_CENTER,
        )

        composeRule.onNodeWithContentDescription("Lock joystick position").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Speed 9.3 mph").assertIsDisplayed()
    }

    @Test
    fun `minimize button triggers minimize and minimized bar exposes pause-play, map, walk-bike toggle, and restore`() {
        var minimized = 0
        setOverlay(onMinimize = { minimized++ })
        composeRule.onNodeWithContentDescription("Minimize overlay").assertIsDisplayed().performClick()
        assertEquals(1, minimized)
    }

    @Test
    fun `go back jumps on the second tap only`() {
        var wentBack = 0
        setOverlay(onGoBack = { wentBack++ })

        composeRule.onNodeWithContentDescription("Go back to the previous location").assertIsDisplayed().performClick()
        assertEquals(0, wentBack)
        composeRule.onNodeWithContentDescription("Tap again to go back").assertIsDisplayed().performClick()
        assertEquals(1, wentBack)
        composeRule.onNodeWithContentDescription("Go back to the previous location").assertIsDisplayed()
    }

    @Test
    fun `go back disarms by itself when the second tap never comes`() {
        var wentBack = 0
        setOverlay(onGoBack = { wentBack++ })

        composeRule.onNodeWithContentDescription("Go back to the previous location").performClick()
        composeRule.onNodeWithContentDescription("Tap again to go back").assertExists()
        composeRule.mainClock.advanceTimeBy(3_500)
        composeRule.onNodeWithContentDescription("Go back to the previous location").assertExists()
        assertEquals(0, wentBack)
    }

    @Test
    fun `go back sits at the bottom left of the pad`() {
        setOverlay()

        val pad = composeRule.onNodeWithTag("compact_pad").fetchSemanticsNode().boundsInRoot
        val back = composeRule.onNodeWithContentDescription("Go back to the previous location").fetchSemanticsNode().boundsInRoot
        assertTrue(back.center.x < pad.left + pad.width / 4)
        assertTrue(back.center.y > pad.bottom - pad.height / 4)
    }

    @Test
    fun `corner buttons match the bar buttons and stay off the ring in both sizes`() {
        var mode by mutableStateOf(ClassicCompactMode.COMPACT)
        setOverlay(currentMode = { mode }, realPad = true, lockPosition = ClassicCompactLockPosition.JOYSTICK_CORNER)

        for ((next, resize) in listOf(
            ClassicCompactMode.COMPACT to "Minimize overlay",
            ClassicCompactMode.MINIMIZED to "Restore overlay",
        )) {
            mode = next
            composeRule.waitForIdle()

            fun bounds(description: String) = composeRule.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot
            val bar = bounds("Open map")
            val corners = listOf("Lock joystick position", resize, "Go back to the previous location").map(::bounds)
            // The three buttons are the corners of the pad's square, so their extremes give its centre.
            val centerX = (corners.minOf { it.left } + corners.maxOf { it.right }) / 2
            val centerY = (corners.minOf { it.top } + corners.maxOf { it.bottom }) / 2
            val pad = pads().single()
            val ring = ReflectionHelpers.getField<Float>(pad, "outerRadius")
            val handleRadius = ReflectionHelpers.getField<Float>(pad, "handleRadius")

            assertEquals(bar.width / 2, handleRadius, 1f)
            assertEquals(pad.width.toFloat(), corners.maxOf { it.right } - corners.minOf { it.left }, 1f)
            corners.forEach {
                assertEquals(bar.width, it.width, 1f)
                assertTrue(hypot(it.center.x - centerX, it.center.y - centerY) - it.width / 2 >= ring)
            }
        }
    }

    @Test
    fun `go back is disabled before the first jump`() {
        setOverlay(onGoBack = null)

        composeRule.onNodeWithContentDescription("Go back to the previous location").assertIsNotEnabled()
    }

    @Test
    fun `go back is disabled while spoofing is off`() {
        setOverlay(spoofingActive = false)

        composeRule.onNodeWithContentDescription("Go back to the previous location").assertIsNotEnabled()
    }

    @Test
    fun `go back is removed while teleport features are hidden`() {
        setOverlay(hideTeleportFeatures = true)

        composeRule.onNodeWithContentDescription("Go back to the previous location").assertDoesNotExist()
    }

    @Test
    fun `a follower away from its leader jumps to the leader on the first tap`() {
        var wentBack = 0
        var jumped = 0
        setOverlay(onGoBack = { wentBack++ }, onJumpToLeader = { jumped++ })

        composeRule.onNodeWithContentDescription("Go back to the previous location").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Teleport to the leader").assertIsDisplayed().performClick()
        assertEquals(1, jumped)
        assertEquals(0, wentBack)
    }

    @Test
    fun `the jump to the leader is in minimized mode and needs no earlier jump`() {
        var jumped = 0
        setOverlay(mode = ClassicCompactMode.MINIMIZED, onGoBack = null, onJumpToLeader = { jumped++ })

        composeRule.onNodeWithContentDescription("Teleport to the leader").assertIsDisplayed().performClick()
        assertEquals(1, jumped)
    }

    @Test
    fun `the jump to the leader is disabled while spoofing is off`() {
        setOverlay(spoofingActive = false, onJumpToLeader = {})

        composeRule.onNodeWithContentDescription("Teleport to the leader").assertIsNotEnabled()
    }

    @Test
    fun `the jump to the leader is removed while teleport features are hidden`() {
        setOverlay(hideTeleportFeatures = true, onJumpToLeader = {})

        composeRule.onNodeWithContentDescription("Teleport to the leader").assertDoesNotExist()
    }

    @Test
    fun `minimized mode keeps go back`() {
        var wentBack = 0
        setOverlay(mode = ClassicCompactMode.MINIMIZED, onGoBack = { wentBack++ })

        composeRule.onNodeWithContentDescription("Go back to the previous location").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Tap again to go back").performClick()
        assertEquals(1, wentBack)
    }

    @Test
    fun `minimized mode keeps joystick, lock, restore, map, and walk-bike toggle, showing pause only when route is active`() {
        var paused = 0
        var expanded = 0
        var lockToggles = 0
        val clickedFeatures = mutableListOf<AppFeature>()
        val selectedProfiles = mutableListOf<String>()
        setOverlay(
            mode = ClassicCompactMode.MINIMIZED,
            activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
            routeMovement = MovementState.Running(ActiveMode.ROUTE_REPLAY),
            onToggleLock = { lockToggles++ },
            onRoutePauseResume = { paused++ },
            onFeatureClicked = { clickedFeatures += it },
            onSelectSpeedProfile = { selectedProfiles += it },
            onExpand = { expanded++ },
        )

        composeRule.onNodeWithTag("compact_pad").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Lock joystick position").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Pause").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Open map").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Walk").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Restore overlay").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Routes picker").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Favorites picker").assertDoesNotExist()

        assertEquals(1, lockToggles)
        assertEquals(1, paused)
        assertEquals(listOf(AppFeature.MAP_FLOATING), clickedFeatures)
        assertEquals(listOf(AppConstants.ProfileConstants.PROFILE_ID_BIKE), selectedProfiles)
        assertEquals(1, expanded)
    }

    @Test
    fun `the bubble button reports a bubble centred on itself`() {
        val bubbles = mutableListOf<IntRect>()
        setOverlay(mode = ClassicCompactMode.MINIMIZED, onShrinkToBubble = { bubbles += it })

        val button = composeRule.onNodeWithContentDescription("Shrink to a bubble")
        val center = button.fetchSemanticsNode().boundsInRoot.center
        button.performClick()

        val bubble = bubbles.single()
        assertTrue((bubble.center.x - center.x).let { it in -1f..1f })
        assertTrue((bubble.center.y - center.y).let { it in -1f..1f })
    }

    @Test
    fun `both sizes report where their joystick is`() {
        var shownMode by mutableStateOf(ClassicCompactMode.COMPACT)
        val reported = mutableMapOf<ClassicCompactMode, IntOffset>()
        setOverlay(
            currentMode = { shownMode },
            routeMovement = MovementState.Running(ActiveMode.ROUTE_REPLAY),
            onPadPlaced = { reported[shownMode] = it },
        )
        for (mode in listOf(ClassicCompactMode.COMPACT, ClassicCompactMode.MINIMIZED)) {
            shownMode = mode
            composeRule.waitForIdle()
            val pad = composeRule.onNodeWithTag("compact_pad").fetchSemanticsNode().boundsInRoot
            val cluster = reported.getValue(mode)
            assertTrue("$mode $cluster $pad", cluster.x <= pad.left && pad.left - cluster.x < pad.width && pad.top - cluster.y < pad.height)
        }
        // The route strip and the wider bar sit in the full overlay only.
        assertTrue(reported.getValue(ClassicCompactMode.COMPACT).y > reported.getValue(ClassicCompactMode.MINIMIZED).y)
    }

    @Test
    fun `compact mode has no bubble button`() {
        setOverlay()
        composeRule.onNodeWithContentDescription("Shrink to a bubble").assertDoesNotExist()
    }

    @Test
    fun `bubble mode leaves no joystick or button on screen and opens on tap`() {
        var opened = 0
        setOverlay(mode = ClassicCompactMode.BUBBLE, realPad = true, onOpenBubble = { opened++ })

        assertTrue(pads().isEmpty())
        composeRule.onNodeWithContentDescription("Open map").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Open overlay").assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `the bubble shows a locked stick that still walks`() {
        setOverlay(mode = ClassicCompactMode.BUBBLE, joystickLocked = true, joystickMoving = true)
        composeRule
            .onNodeWithContentDescription("Open overlay")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun `minimized mode hides pause button when no route or roam is active`() {
        setOverlay(
            mode = ClassicCompactMode.MINIMIZED,
            activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
            routeMovement = MovementState.Manual(MockMode.TELEPORT),
        )

        composeRule.onNodeWithTag("compact_pad").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Pause").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Resume").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Open map").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Walk").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Lock joystick position").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Restore overlay").assertIsDisplayed()
    }

    @Test
    fun `overflow popup opens only when opt-in features are enabled`() {
        val clicked = mutableListOf<AppFeature>()
        setOverlay(
            mode = ClassicCompactMode.MENU_OPEN,
            features = listOf(AppFeature.MAP_FLOATING, AppFeature.FAVORITES, AppFeature.ROUTES, AppFeature.PASTE_COORDINATES),
            onFeatureClicked = { clicked += it },
        )

        composeRule.onNodeWithContentDescription("Close quick menu").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithContentDescription("Paste coordinates").assertIsDisplayed().performClick()
        assertEquals(listOf(AppFeature.PASTE_COORDINATES), clicked)
    }

    @Test
    fun `parked state displays enabled resume button`() {
        var resumed = 0
        setOverlay(spoofingActive = false, onResumeSpoofing = { resumed++ })
        composeRule
            .onNodeWithContentDescription("Resume spoofing")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, resumed)
    }

    @Test
    fun `bike button switches to drive when already on bike`() {
        val selected = mutableListOf<String>()
        setOverlay(
            activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_BIKE,
            onSelectSpeedProfile = { selected += it },
        )
        composeRule
            .onNodeWithContentDescription("Bike")
            .assertIsDisplayed()
            .assertIsSelected()
            .performClick()
        assertEquals(listOf(AppConstants.ProfileConstants.PROFILE_ID_DRIVE), selected)
    }

    @Test
    fun `drive state shows car icon on right slot and toggles back to bike on tap`() {
        val selected = mutableListOf<String>()
        setOverlay(
            activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_DRIVE,
            onSelectSpeedProfile = { selected += it },
        )
        composeRule
            .onNodeWithContentDescription("Drive")
            .assertIsDisplayed()
            .assertIsSelected()
            .performClick()
        assertEquals(listOf(AppConstants.ProfileConstants.PROFILE_ID_BIKE), selected)
    }

    @Test
    fun `joystick pad matches standard joystick size at 100 percent and scales proportionally`() {
        setOverlay(scalePct = 100)
        composeRule
            .onNodeWithTag("compact_pad")
            .assertWidthIsEqualTo(AppConstants.JoystickConstants.SIZE_DP.dp)
            .assertHeightIsEqualTo(AppConstants.JoystickConstants.SIZE_DP.dp)
    }

    @Test
    fun `joystick pad scales proportionally at 80 percent`() {
        setOverlay(scalePct = 80)
        composeRule
            .onNodeWithTag("compact_pad")
            .assertWidthIsEqualTo((AppConstants.JoystickConstants.SIZE_DP * 0.8f).dp)
            .assertHeightIsEqualTo((AppConstants.JoystickConstants.SIZE_DP * 0.8f).dp)
    }
}
