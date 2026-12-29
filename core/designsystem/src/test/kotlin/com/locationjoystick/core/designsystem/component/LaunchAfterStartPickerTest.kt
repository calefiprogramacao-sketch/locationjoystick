package com.locationjoystick.core.designsystem.component

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.locationjoystick.core.common.util.HOME_SCREEN_TARGET
import com.locationjoystick.core.common.util.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LaunchAfterStartPickerTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val justClose = "Just close (go to the Home screen)"
    private val picked = mutableListOf<String?>()

    private fun setPicker(selectedPackage: String?) =
        composeRule.setContent {
            LaunchAfterStartPicker(
                apps = listOf(InstalledApp("com.example.game", "Game")),
                selectedPackage = selectedPackage,
                onSelect = { picked += it },
            )
        }

    @Test
    fun `just close is offered next to the installed apps and stores the Home target`() {
        setPicker(selectedPackage = null)

        composeRule.onNodeWithText("None").performClick()
        composeRule.onNodeWithText("Game").assertExists()
        composeRule.onNodeWithText(justClose).performClick()

        assertEquals(listOf<String?>(HOME_SCREEN_TARGET), picked)
    }

    @Test
    fun `the card names the just close choice`() {
        setPicker(selectedPackage = HOME_SCREEN_TARGET)

        composeRule.onNodeWithText(justClose).assertIsDisplayed()
    }
}
