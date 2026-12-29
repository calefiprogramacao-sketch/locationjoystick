package com.locationjoystick.app.smoke

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.onNodeWithText
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Test

/** GitHub flavor only. Verifies official GitHub self-update is hidden in this mod build. */
@HiltAndroidTest
class AppUpdateSmokeTest : BaseSmokeTest() {
    @Test
    fun app_update_card_is_hidden_in_settings() {
        composeRule.waitForIdleScreen()
        composeRule.navigateFromIdle("Settings")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("App update").assertDoesNotExist()
    }
}
