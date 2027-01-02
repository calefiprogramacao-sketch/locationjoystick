package com.locationjoystick.feature.widget.impl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntRect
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
import com.locationjoystick.feature.joystick.impl.JoystickView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClassicCompactTransparencyTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var hostView: View

    private fun pads(view: View = hostView): List<JoystickView> =
        when (view) {
            is JoystickView -> listOf(view)
            is ViewGroup -> view.children.flatMap { pads(it) }.toList()
            else -> emptyList()
        }

    /**
     * Draws [node]'s owning Compose root view (main overlay or popup window) onto a transparent
     * ARGB bitmap and returns the max alpha inside the inscribed ellipse of [node]'s bounds.
     * Staying inside the ellipse avoids corner pixels outside a circular button where the joystick
     * ring peeks into the square bounding box.
     */
    private fun maxAlphaInRoot(node: SemanticsNodeInteraction): Int {
        composeRule.waitForIdle()
        val semanticsNode = node.fetchSemanticsNode()
        val rootView = semanticsNode.root as View
        val bitmap = Bitmap.createBitmap(rootView.width, rootView.height, Bitmap.Config.ARGB_8888)
        rootView.draw(Canvas(bitmap))
        val bounds = semanticsNode.boundsInRoot
        val left = bounds.left.roundToInt().coerceIn(0, bitmap.width - 1)
        val top = bounds.top.roundToInt().coerceIn(0, bitmap.height - 1)
        val right = bounds.right.roundToInt().coerceIn(left + 1, bitmap.width)
        val bottom = bounds.bottom.roundToInt().coerceIn(top + 1, bitmap.height)
        return maxAlphaInEllipse(bitmap, left, top, right, bottom)
    }

    private fun maxAlphaInEllipse(
        bitmap: Bitmap,
        left: Int = 0,
        top: Int = 0,
        right: Int = bitmap.width,
        bottom: Int = bitmap.height,
    ): Int {
        val cx = (left + right) / 2f
        val cy = (top + bottom) / 2f
        val rx = ((right - left) / 2f * 0.9f).coerceAtLeast(1f)
        val ry = ((bottom - top) / 2f * 0.9f).coerceAtLeast(1f)
        var highest = 0
        for (y in top until bottom) {
            val dy = (y + 0.5f - cy) / ry
            for (x in left until right) {
                val dx = (x + 0.5f - cx) / rx
                if (dx * dx + dy * dy <= 1f) {
                    val a = Color.alpha(bitmap.getPixel(x, y))
                    if (a > highest) highest = a
                }
            }
        }
        return highest
    }

    private fun setOverlay(
        mode: () -> ClassicCompactMode = { ClassicCompactMode.COMPACT },
        transparencyPct: () -> Int = { 0 },
        realPad: Boolean = false,
        features: List<AppFeature> =
            listOf(
                AppFeature.MAP_FLOATING,
                AppFeature.FAVORITES,
                AppFeature.ROUTES,
                AppFeature.PASTE_COORDINATES,
            ),
        lockPosition: ClassicCompactLockPosition = ClassicCompactLockPosition.JOYSTICK_CORNER,
        routeMovement: MovementState = MovementState.Running(ActiveMode.ROUTE_REPLAY),
        roamingMovement: MovementState = MovementState.Manual(MockMode.TELEPORT),
        routeProgress: RouteProgress? = RouteProgress(current = 15, total = 28),
        etaSeconds: Long? = null,
        showRouteJumpButtons: Boolean = true,
        hasPendingCompletion: Boolean = false,
        onFeatureClicked: (AppFeature) -> Unit = {},
        onMinimize: () -> Unit = {},
        onExpand: () -> Unit = {},
        onGoBack: (() -> Unit)? = {},
        onRouteStop: () -> Unit = {},
    ) {
        composeRule.setContent {
            hostView = LocalView.current
            LjTheme(guidedPath = GuidedPath.DEFAULT, darkTheme = true) {
                ClassicCompactOverlay(
                    mode = mode(),
                    features = features,
                    activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_BIKE,
                    activeSpeedMps = AppConstants.ProfileConstants.BIKE_SPEED_MPS,
                    speedUnit = SpeedUnit.KMH,
                    lockPosition = lockPosition,
                    joystickLocked = false,
                    joystickMoving = false,
                    joystickInputIgnored = false,
                    spoofingActive = true,
                    routeControls =
                        RouteControlsState(
                            expanded = false,
                            movement = routeMovement,
                            hideTeleportFeatures = false,
                            showRouteJumpButtons = showRouteJumpButtons,
                            onIconClick = {},
                            onPauseResume = {},
                            onStop = onRouteStop,
                            onJumpNext = {},
                            onJumpPrevious = {},
                        ),
                    roamingControls = RoamingControlsState(false, roamingMovement, {}, {}, {}),
                    hasPendingCompletion = hasPendingCompletion,
                    sections = emptyList(),
                    joystickCallbacks = ClassicCompactJoystickCallbacks({}, {}, { true }, {}),
                    onSelectSpeedProfile = {},
                    onOpenRoutesPicker = {},
                    onFeatureClicked = onFeatureClicked,
                    onToggleMenu = {},
                    onMinimize = onMinimize,
                    onExpand = onExpand,
                    onShrinkToBubble = { _: IntRect -> },
                    onOpenBubble = {},
                    onResumeSpoofing = {},
                    onGoBack = onGoBack,
                    onDragStart = { _, _ -> },
                    onDragMove = { _, _ -> },
                    buttonTransparencyPct = transparencyPct(),
                    routeProgress = routeProgress,
                    etaSeconds = etaSeconds,
                    padContent = if (realPad) null else ({ mod -> Box(modifier = mod.testTag("compact_pad")) }),
                )
            }
        }
    }

    @Test
    fun `at zero nothing is faded, and raising transparency fades bar buttons, corner buttons, pills and grip live in full mode`() {
        var transparencyPct by mutableIntStateOf(0)
        setOverlay(transparencyPct = { transparencyPct }, realPad = true)

        val controls =
            listOf(
                "Open map" to composeRule.onNodeWithContentDescription("Open map"),
                "Previous waypoint" to composeRule.onNodeWithContentDescription("Previous waypoint"),
                "Stop" to composeRule.onNodeWithContentDescription("Stop"),
                "Pause" to composeRule.onNodeWithContentDescription("Pause"),
                "Progress pill" to composeRule.onNodeWithText("15/28"),
                "Speed pill" to composeRule.onNodeWithContentDescription("Speed 15 km/h"),
                "Lock corner" to composeRule.onNodeWithContentDescription("Lock joystick position"),
                "Minimize corner" to composeRule.onNodeWithContentDescription("Minimize overlay"),
                "Go back corner" to composeRule.onNodeWithContentDescription("Go back to the previous location"),
            )

        val solidAlphas = controls.associate { (label, node) -> label to maxAlphaInRoot(node) }
        solidAlphas.forEach { (label, alpha) ->
            assertTrue("$label should be un-faded at 0%, got alpha=$alpha", alpha >= 200)
        }
        assertEquals(1f, pads().single().moveHandleAlpha, 0f)

        // Updating transparency live recomposes metrics and fades every control proportionally.
        transparencyPct = 60
        composeRule.waitForIdle()

        controls.forEach { (label, node) ->
            val expected = solidAlphas.getValue(label) * 0.4f
            val actual = maxAlphaInRoot(node)
            assertEquals("$label alpha at 60% transparency", expected, actual.toFloat(), 12f)
        }
        assertEquals(0.4f, pads().single().moveHandleAlpha, 0.001f)
    }

    @Test
    fun `roaming top strip stop button and eta pill fade with transparency`() {
        var transparencyPct by mutableIntStateOf(0)
        setOverlay(
            transparencyPct = { transparencyPct },
            routeMovement = MovementState.Manual(MockMode.TELEPORT),
            roamingMovement = MovementState.Running(ActiveMode.ROAMING),
            routeProgress = null,
            etaSeconds = 90L,
            showRouteJumpButtons = false,
        )

        val controls =
            listOf(
                "Stop roaming" to composeRule.onNodeWithContentDescription("Stop roaming"),
                "ETA pill" to composeRule.onNodeWithText("1m 30s"),
                "Pause roaming" to composeRule.onNodeWithContentDescription("Pause roaming"),
            )
        val solidAlphas = controls.associate { (label, node) -> label to maxAlphaInRoot(node) }
        solidAlphas.forEach { (label, alpha) ->
            assertTrue("$label should be un-faded at 0%, got alpha=$alpha", alpha >= 200)
        }

        transparencyPct = 60
        composeRule.waitForIdle()

        controls.forEach { (label, node) ->
            val expected = solidAlphas.getValue(label) * 0.4f
            val actual = maxAlphaInRoot(node)
            assertEquals("$label alpha at 60% transparency", expected, actual.toFloat(), 12f)
        }
    }

    @Test
    fun `raising transparency fades bar buttons, corner buttons and grip in minimized mode`() {
        var transparencyPct by mutableIntStateOf(0)
        setOverlay(
            mode = { ClassicCompactMode.MINIMIZED },
            transparencyPct = { transparencyPct },
            realPad = true,
            lockPosition = ClassicCompactLockPosition.BOTTOM_BAR,
        )

        val controls =
            listOf(
                "Pause" to composeRule.onNodeWithContentDescription("Pause"),
                "Open map" to composeRule.onNodeWithContentDescription("Open map"),
                "Bike" to composeRule.onNodeWithContentDescription("Bike"),
                "Shrink to bubble" to composeRule.onNodeWithContentDescription("Shrink to a bubble"),
                "Lock corner" to composeRule.onNodeWithContentDescription("Lock joystick position"),
                "Restore corner" to composeRule.onNodeWithContentDescription("Restore overlay"),
                "Go back corner" to composeRule.onNodeWithContentDescription("Go back to the previous location"),
            )

        val solidAlphas = controls.associate { (label, node) -> label to maxAlphaInRoot(node) }
        solidAlphas.forEach { (label, alpha) ->
            assertTrue("$label should be un-faded at 0%, got alpha=$alpha", alpha >= 200)
        }
        assertEquals(1f, pads().single().moveHandleAlpha, 0f)

        transparencyPct = 60
        composeRule.waitForIdle()

        controls.forEach { (label, node) ->
            val expected = solidAlphas.getValue(label) * 0.4f
            val actual = maxAlphaInRoot(node)
            assertEquals("$label alpha at 60% transparency", expected, actual.toFloat(), 12f)
        }
        assertEquals(0.4f, pads().single().moveHandleAlpha, 0.001f)
    }

    @Test
    fun `armed confirm buttons, completion dot and overflow popup stay solid while overlay buttons fade`() {
        var mode by mutableStateOf(ClassicCompactMode.COMPACT)
        setOverlay(
            mode = { mode },
            transparencyPct = { 60 },
            hasPendingCompletion = true,
        )

        // Regular bar button fades.
        val mapAlpha = maxAlphaInRoot(composeRule.onNodeWithContentDescription("Open map"))
        assertTrue("Map button should be faded at 60%, got alpha=$mapAlpha", mapAlpha in 70..120)

        // Completion dot stays solid.
        val dotAlpha = maxAlphaInRoot(composeRule.onNodeWithContentDescription("Route finished"))
        assertTrue("Completion dot must stay solid, got alpha=$dotAlpha", dotAlpha >= 245)

        // Arming Stop switches to a solid confirm button.
        composeRule.onNodeWithContentDescription("Stop").performClick()
        val armedStopAlpha = maxAlphaInRoot(composeRule.onNodeWithContentDescription("Tap again to stop"))
        assertTrue("Armed Stop must stay solid, got alpha=$armedStopAlpha", armedStopAlpha >= 245)

        // Arming Go back switches to a solid confirm button.
        composeRule.onNodeWithContentDescription("Go back to the previous location").performClick()
        val armedBackAlpha = maxAlphaInRoot(composeRule.onNodeWithContentDescription("Tap again to go back"))
        assertTrue("Armed Go back must stay solid, got alpha=$armedBackAlpha", armedBackAlpha >= 245)

        // Overflow popup opens in its own window and stays solid.
        mode = ClassicCompactMode.MENU_OPEN
        composeRule.waitForIdle()
        val pasteNode = composeRule.onNodeWithContentDescription("Paste coordinates")
        val popupAlpha = maxAlphaInRoot(pasteNode)
        assertTrue("Overflow popup button must stay solid, got alpha=$popupAlpha", popupAlpha >= 245)
    }

    @Test
    fun `standard widget fades only when closed and stays solid when expanded`() {
        var expanded by mutableStateOf(false)
        composeRule.setContent {
            hostView = LocalView.current
            LjTheme(guidedPath = GuidedPath.DEFAULT, darkTheme = true) {
                WidgetPanel(
                    features = listOf(AppFeature.MAP_FLOATING),
                    joystickLocked = false,
                    joystickMoving = false,
                    activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
                    routeControls =
                        RouteControlsState(
                            expanded = false,
                            movement = MovementState.Manual(MockMode.TELEPORT),
                            hideTeleportFeatures = false,
                            showRouteJumpButtons = false,
                            onIconClick = {},
                            onPauseResume = {},
                            onStop = {},
                            onJumpNext = {},
                            onJumpPrevious = {},
                        ),
                    roamingControls = RoamingControlsState(false, MovementState.Manual(MockMode.TELEPORT), {}, {}, {}),
                    isPanelExpanded = expanded,
                    hasPendingCompletion = false,
                    masterToggle = MasterToggleState(spoofingActive = true, onToggle = {}),
                    onFeatureClicked = {},
                    sections = emptyList(),
                    onDragStart = { _, _ -> },
                    onDragMove = { _, _ -> },
                    buttonTransparencyPct = 60,
                )
            }
        }

        val closedAlpha = maxAlphaInRoot(composeRule.onNodeWithContentDescription("Expand widget"))
        assertTrue("Closed widget bubble should fade at 60%, got alpha=$closedAlpha", closedAlpha in 70..120)

        expanded = true
        composeRule.waitForIdle()
        val openBubbleAlpha = maxAlphaInRoot(composeRule.onNodeWithContentDescription("Collapse widget"))
        val openButtonAlpha = maxAlphaInRoot(composeRule.onNodeWithContentDescription("Open map"))
        assertTrue("Expanded widget bubble must stay solid, got alpha=$openBubbleAlpha", openBubbleAlpha >= 245)
        assertTrue("Expanded widget panel button must stay solid, got alpha=$openButtonAlpha", openButtonAlpha >= 245)
    }

    @Test
    fun `faded buttons keep their touch bounds and still receive taps`() {
        var mode by mutableStateOf(ClassicCompactMode.COMPACT)
        var transparencyPct by mutableIntStateOf(0)
        val clickedFeatures = mutableListOf<AppFeature>()
        var minimized = 0
        var expanded = 0
        var wentBack = 0
        setOverlay(
            mode = { mode },
            transparencyPct = { transparencyPct },
            onFeatureClicked = { clickedFeatures += it },
            onMinimize = { minimized++ },
            onExpand = { expanded++ },
            onGoBack = { wentBack++ },
        )

        val solidMapBounds = composeRule.onNodeWithContentDescription("Open map").fetchSemanticsNode().boundsInRoot
        val solidMinBounds = composeRule.onNodeWithContentDescription("Minimize overlay").fetchSemanticsNode().boundsInRoot

        transparencyPct = 80
        composeRule.waitForIdle()

        val fadedMapBounds = composeRule.onNodeWithContentDescription("Open map").fetchSemanticsNode().boundsInRoot
        val fadedMinBounds = composeRule.onNodeWithContentDescription("Minimize overlay").fetchSemanticsNode().boundsInRoot
        assertEquals(solidMapBounds, fadedMapBounds)
        assertEquals(solidMinBounds, fadedMinBounds)

        composeRule.onNodeWithContentDescription("Open map").performClick()
        composeRule.onNodeWithContentDescription("Minimize overlay").performClick()
        composeRule.onNodeWithContentDescription("Go back to the previous location").performClick()
        composeRule.onNodeWithContentDescription("Tap again to go back").performClick()

        mode = ClassicCompactMode.MINIMIZED
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Restore overlay").performClick()

        assertEquals(listOf(AppFeature.MAP_FLOATING), clickedFeatures)
        assertEquals(1, minimized)
        assertEquals(1, wentBack)
        assertEquals(1, expanded)
    }
}
