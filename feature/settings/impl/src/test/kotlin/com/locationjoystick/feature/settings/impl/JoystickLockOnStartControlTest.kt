package com.locationjoystick.feature.settings.impl

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.locationjoystick.core.model.JoystickLockOnStart
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class JoystickLockOnStartControlTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `shows the saved choice and reports a new one`() {
        val picked = mutableListOf<JoystickLockOnStart>()
        composeRule.setContent { JoystickLockOnStartControl(selected = JoystickLockOnStart.OFF, onSelect = { picked += it }) }

        composeRule.onNodeWithText("Always off").assertIsSelected()
        composeRule.onNodeWithText("Remember last").assertIsNotSelected().performClick()
        composeRule.onNodeWithText("Always on").performClick()

        assertEquals(listOf(JoystickLockOnStart.LAST, JoystickLockOnStart.ON), picked)
    }
}
