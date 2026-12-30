package com.locationjoystick.feature.map.impl

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.locationjoystick.core.data.CooldownState
import com.locationjoystick.core.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PendingTapSheetSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setSheet(inFlight: Boolean) {
        composeRule.setContent {
            PendingTapSheet(
                position = LatLng(1.0, 2.0),
                isRouteReplay = false,
                isWalkActive = true,
                cooldownState = CooldownState.Ready,
                onAction = {},
                isRoadRouteFetchInFlight = inFlight,
            )
        }
    }

    @Test
    fun `road buttons keep their label and announce loading while a route fetch runs`() {
        setSheet(inFlight = true)
        listOf("Walk via roads", "Add next point via roads").forEach { label ->
            val button = composeRule.onNodeWithText(label)
            button.assertIsNotEnabled()
            assertEquals("Finding a road route", button.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        }
    }

    private fun setRouteSheet(
        hideTeleport: Boolean,
        onAction: (MapAction) -> Unit = {},
    ) {
        composeRule.setContent {
            PendingTapSheet(
                position = LatLng(1.0, 2.0),
                isRouteReplay = true,
                isWalkActive = true,
                cooldownState = CooldownState.Ready,
                onAction = onAction,
                hideTeleportFeatures = hideTeleport,
            )
        }
    }

    @Test
    fun `a running route offers a teleport that pauses it and one that stops it`() {
        val actions = mutableListOf<MapAction>()
        setRouteSheet(hideTeleport = false) { actions += it }

        composeRule.onNodeWithText("Pause route and teleport").performClick()
        composeRule.onNodeWithText("Stop route and teleport").performClick()

        val position = LatLng(1.0, 2.0)
        assertEquals(listOf(MapAction.ConfirmTeleport(position), MapAction.StopRouteAndTeleport(position)), actions)
    }

    @Test
    fun `hide teleport removes both route teleports`() {
        setRouteSheet(hideTeleport = true)

        composeRule.onNodeWithText("Pause route and teleport").assertDoesNotExist()
        composeRule.onNodeWithText("Stop route and teleport").assertDoesNotExist()
        composeRule.onNodeWithText("Stop route and walk here").assertExists()
    }

    @Test
    fun `road buttons announce no loading state when idle`() {
        setSheet(inFlight = false)
        assertTrue(
            composeRule
                .onAllNodes(
                    SemanticsMatcher("has loading state") { it.config.getOrNull(SemanticsProperties.StateDescription) != null },
                ).fetchSemanticsNodes()
                .isEmpty(),
        )
    }
}
