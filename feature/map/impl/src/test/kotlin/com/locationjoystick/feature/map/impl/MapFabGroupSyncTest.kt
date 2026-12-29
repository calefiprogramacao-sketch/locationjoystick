package com.locationjoystick.feature.map.impl

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.locationjoystick.core.designsystem.LjTheme
import com.locationjoystick.core.model.AppFeature
import com.locationjoystick.core.model.GuidedPath
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MapFabGroupSyncTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var opened = 0
    private var state by mutableStateOf(MapUiState())

    private fun setColumn(maxHeight: Dp) {
        composeRule.setContent {
            LjTheme(guidedPath = GuidedPath.DEFAULT, darkTheme = true) {
                MapFabColumn(
                    uiState = state,
                    isFollowingCamera = true,
                    lastFollowedPosition = null,
                    onAction = {},
                    onToggleSearch = {},
                    onOpenGroupSync = { opened++ },
                    maxHeight = maxHeight,
                )
            }
        }
    }

    @Test
    fun `Group Sync shows only when it is enabled on the map`() {
        setColumn(maxHeight = 1000.dp)
        composeRule.onNodeWithContentDescription("Open Group Sync").assertDoesNotExist()

        state = state.copy(enabledMapFeatures = state.enabledMapFeatures + AppFeature.GROUP_SYNC)
        composeRule.onNodeWithContentDescription("Open Group Sync").assertIsDisplayed().performClick()

        assertEquals(1, opened)
    }

    @Test
    fun `Group Sync opens from the More menu and closes it when the buttons do not fit`() {
        state = state.copy(enabledMapFeatures = state.enabledMapFeatures + AppFeature.GROUP_SYNC)
        setColumn(maxHeight = 110.dp)
        composeRule.onNodeWithContentDescription("Open Group Sync").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("More map actions").performClick()
        composeRule.onNodeWithContentDescription("Open Group Sync").performClick()

        assertEquals(1, opened)
        composeRule.onNodeWithContentDescription("Open Group Sync").assertDoesNotExist()
    }
}
