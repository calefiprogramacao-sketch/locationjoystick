package com.locationjoystick.feature.settings.impl

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.locationjoystick.core.designsystem.LjTheme
import com.locationjoystick.core.model.GuidedPath
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SettingsCaptureOtherAppsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Capture shows Teleport from other apps before the browser setup is done`() {
        val actions = mutableListOf<SettingsAction>()
        composeRule.setContent {
            LjTheme(guidedPath = GuidedPath.DEFAULT) {
                SettingsCaptureSubScreen(
                    screenState = SettingsScreenState.Loaded(SettingsUiState()),
                    onNavigateBack = {},
                    isSpoofing = false,
                    onToggleSpoofing = {},
                    onAction = { actions += it },
                    bottomBar = {},
                    snackbarHost = {},
                )
            }
        }

        composeRule
            .onNodeWithText("Teleport from other apps")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()

        assertTrue(SettingsAction.SetExternalTeleportEnabled(true) in actions)
    }

    @Test
    fun `General does not repeat the switch`() {
        composeRule.setContent {
            LjTheme(guidedPath = GuidedPath.DEFAULT) {
                SettingsGeneralSubScreen(
                    screenState = SettingsScreenState.Loaded(SettingsUiState()),
                    launchableApps = emptyList(),
                    onNavigateBack = {},
                    isSpoofing = false,
                    onToggleSpoofing = {},
                    onAction = {},
                    bottomBar = {},
                    snackbarHost = {},
                )
            }
        }

        composeRule.onNodeWithText("Hide floating widget").assertExists()
        composeRule.onNodeWithText("Teleport from other apps").assertDoesNotExist()
    }
}
