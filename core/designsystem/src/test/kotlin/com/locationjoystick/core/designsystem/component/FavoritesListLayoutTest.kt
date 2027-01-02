package com.locationjoystick.core.designsystem.component

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.locationjoystick.core.designsystem.LjTheme
import com.locationjoystick.core.model.FavoriteLocation
import com.locationjoystick.core.model.GuidedPath
import com.locationjoystick.core.model.LatLng
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FavoritesListLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setList(hideCooldownHints: Boolean = false) =
        composeRule.setContent {
            LjTheme(guidedPath = GuidedPath.DEFAULT, darkTheme = true, hideCooldownHints = hideCooldownHints) {
                FavoritesList(
                    title = null,
                    favorites = listOf(FavoriteLocation("1", "Paris", LatLng(48.8566, 2.3522), createdAt = 0L)),
                    onSelect = {},
                    enableSearch = false,
                    cooldownBadgeText = { "1.2 km away" },
                    onToggleHome = {},
                )
            }
        }

    @Test
    fun `coordinates and distance share one line`() {
        setList()
        composeRule.onNodeWithText("48.8566, 2.3522 · 1.2 km away", substring = true).assertIsDisplayed()
    }

    @Test
    fun `hidden cooldown hints leave only the coordinates`() {
        setList(hideCooldownHints = true)
        composeRule.onNodeWithText("1.2 km away", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("48.8566, 2.3522", substring = true).assertIsDisplayed()
    }

    @Test
    fun `a row is short but its button keeps the full touch size`() {
        setList()
        val row = composeRule.onNodeWithText("Paris", substring = true).getBoundsInRoot().height
        assertTrue("row height $row", row <= 64.dp)
        composeRule.onNodeWithContentDescription("Set as home").assertTouchHeightIsEqualTo(48.dp)
    }
}
