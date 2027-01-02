package com.locationjoystick.feature.widget.impl

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.cancel
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import com.locationjoystick.core.designsystem.ActivityState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WidgetBubbleTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    private fun setBubble(
        activity: ActivityState = ActivityState.IDLE,
        transparencyPct: Int = 0,
    ) {
        composeRule.setContent {
            WidgetBubble(
                contentDescription = "bubble",
                hasPendingCompletion = false,
                onTap = { events += "tap" },
                onDragStart = { _, _ -> events += "start" },
                onDragMove = { _, _ -> events += "move" },
                activity = activity,
                transparencyPct = transparencyPct,
            )
        }
    }

    @Test
    fun `a touch that barely moves is a tap`() {
        setBubble()
        composeRule.onNodeWithContentDescription("bubble").performTouchInput {
            down(center)
            moveBy(Offset(1f, 1f))
            up()
        }
        assertEquals(listOf("tap"), events)
    }

    @Test
    fun `a drag moves the window and is not a tap`() {
        setBubble()
        composeRule.onNodeWithContentDescription("bubble").performTouchInput {
            down(center)
            moveBy(Offset(200f, 0f))
            moveBy(Offset(10f, 0f))
            up()
        }
        assertEquals(listOf("start", "move", "move"), events)
    }

    @Test
    fun `a cancelled touch does nothing`() {
        setBubble()
        composeRule.onNodeWithContentDescription("bubble").performTouchInput {
            down(center)
            cancel()
        }
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `a see-through bubble still takes taps`() {
        setBubble(transparencyPct = 80)
        composeRule.onNodeWithContentDescription("bubble").performTouchInput {
            down(center)
            up()
        }
        assertEquals(listOf("tap"), events)
    }

    @Test
    fun `a moving bubble says so`() {
        setBubble(ActivityState.MOVING)
        composeRule
            .onNodeWithContentDescription("bubble")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
    }
}
