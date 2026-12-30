package com.locationjoystick.feature.widget.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.locationjoystick.core.data.CooldownState
import com.locationjoystick.core.model.LatLng
import com.locationjoystick.core.model.TapToWalkMove
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TapActionPanelColorTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun titleUsesThemeOnSurface() {
        val onSurface = Color(0xFF123456)
        composeRule.setContent {
            MaterialTheme(colorScheme = lightColorScheme(onSurface = onSurface)) {
                Box {
                    TapActionPanel(
                        tap = LatLng(0.0, 0.0),
                        isRouteReplay = false,
                        isEphemeralReplay = false,
                        isWalkActive = false,
                        walkStart = null,
                        walkTarget = null,
                        routeWaypoints = null,
                        cooldownForPosition = null,
                        onTeleport = {},
                        onWalkTo = {},
                        onWalkViaRoads = {},
                        onStopRouteAndTeleport = {},
                        onStopRouteAndWalkTo = {},
                        onFinishRouteAndWalkTo = {},
                        onAddEphemeralWaypoint = { _, _ -> },
                        onDismiss = {},
                        onShareOpened = {},
                    )
                }
            }
        }
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        val node = composeRule.onNodeWithText("Move to this location?")
        node
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.GetTextLayoutResult)
            ?.action
            ?.invoke(results)
        assertEquals(
            onSurface,
            results
                .single()
                .layoutInput.style.color,
        )
    }

    private fun setRoutePanel(
        hideTeleport: Boolean = false,
        onTeleport: (LatLng) -> Unit = {},
        onStopRouteAndTeleport: (LatLng) -> Unit = {},
        onDismiss: () -> Unit = {},
    ) {
        composeRule.setContent {
            MaterialTheme {
                // Shorter than the panel, like a floating map the user made small.
                Box(Modifier.size(width = 240.dp, height = 200.dp)) {
                    TapActionPanel(
                        tap = LatLng(1.0, 2.0),
                        isRouteReplay = true,
                        isEphemeralReplay = false,
                        isWalkActive = true,
                        walkStart = null,
                        walkTarget = null,
                        routeWaypoints = null,
                        cooldownForPosition = null,
                        onTeleport = onTeleport,
                        onWalkTo = {},
                        onWalkViaRoads = {},
                        onStopRouteAndTeleport = onStopRouteAndTeleport,
                        onStopRouteAndWalkTo = {},
                        onFinishRouteAndWalkTo = {},
                        onAddEphemeralWaypoint = { _, _ -> },
                        onDismiss = onDismiss,
                        onShareOpened = {},
                        hideTeleportFeatures = hideTeleport,
                    )
                }
            }
        }
    }

    @Test
    fun runningRouteOffersATeleportThatPausesItAndOneThatStopsIt() {
        val calls = mutableListOf<String>()
        setRoutePanel(
            onTeleport = { calls += "teleport" },
            onStopRouteAndTeleport = { calls += "stop" },
            onDismiss = { calls += "dismiss" },
        )

        composeRule.onNodeWithText("Pause route and teleport").performScrollTo().performClick()
        composeRule.onNodeWithText("Stop route and teleport").performScrollTo().performClick()

        assertEquals(listOf("teleport", "dismiss", "stop", "dismiss"), calls)
    }

    @Test
    fun hideTeleportRemovesBothRouteTeleports() {
        setRoutePanel(hideTeleport = true)

        composeRule.onNodeWithText("Pause route and teleport").assertDoesNotExist()
        composeRule.onNodeWithText("Stop route and teleport").assertDoesNotExist()
        composeRule.onNodeWithText("Stop route and walk here").assertExists()
    }

    @Test
    fun doNothingStaysReachableInASmallWindow() {
        var dismissed = 0
        setRoutePanel(onDismiss = { dismissed++ })

        composeRule
            .onNodeWithText("Do nothing")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        assertEquals(1, dismissed)
    }

    @Test
    fun chooserShowsOnlyTheOfferedMoves() {
        composeRule.setContent { MaterialTheme { MoveButtons(listOf(TapToWalkMove.VIA_ROADS)) {} } }
        composeRule.onNodeWithText("Walk here via roads").assertExists()
        composeRule.onNodeWithText("Walk here").assertDoesNotExist()
        composeRule.onNodeWithText("Teleport here").assertDoesNotExist()
    }

    @Test
    fun moveButtonsDrawTeleportFirst() {
        composeRule.setContent {
            MaterialTheme {
                MoveButtons(listOf(TapToWalkMove.WALK, TapToWalkMove.VIA_ROADS, TapToWalkMove.TELEPORT)) {}
            }
        }
        val teleportTop =
            composeRule
                .onNodeWithText("Teleport here")
                .fetchSemanticsNode()
                .boundsInRoot.top
        val walkTop =
            composeRule
                .onNodeWithText("Walk here")
                .fetchSemanticsNode()
                .boundsInRoot.top
        assertTrue(teleportTop < walkTop)
    }

    @Test
    fun chosenMoveLeavesDismissalToTheController() {
        val moves = mutableListOf<TapToWalkMove>()
        var dismissed = 0
        val tap = GroundTap(LatLng(0.0, 0.0), 0.0, 0.0)
        composeRule.setContent {
            MaterialTheme {
                Box {
                    TapMoveChooser(
                        chooser =
                            TapToWalkState.Choosing(
                                mockk(relaxed = true),
                                tap,
                                TapDecision.Choose(LatLng(1.0, 1.0), listOf(TapToWalkMove.WALK)),
                            ),
                        cooldownForPosition = { flowOf(CooldownState.Ready) },
                        onMove = { _, move -> moves += move },
                        onDismiss = { dismissed++ },
                    )
                }
            }
        }
        composeRule.onNodeWithText("Walk here").performClick()
        assertEquals(listOf(TapToWalkMove.WALK), moves)
        assertEquals(0, dismissed)
    }
}
