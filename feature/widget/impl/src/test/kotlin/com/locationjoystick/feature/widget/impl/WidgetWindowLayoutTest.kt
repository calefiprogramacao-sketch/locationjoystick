package com.locationjoystick.feature.widget.impl

import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The overlay window asks for its next size and place right after recomposition, before Android lays it out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WidgetWindowLayoutTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private data class Layout(
        val width: Int,
        val height: Int,
        val padTop: Int,
    )

    @Test
    fun `the early layout already has the final size and joystick place`() {
        var tall by mutableStateOf(false)
        var padTop = -1
        val early = mutableListOf<Layout>()
        lateinit var view: View
        composeRule.runOnUiThread {
            val root =
                ComposeView(composeRule.activity).apply {
                    setContent {
                        val showStrip = tall
                        Column {
                            if (showStrip) Box(Modifier.size(80.dp, 30.dp))
                            Box(Modifier.size(50.dp).onGloballyPositioned { padTop = it.positionInRoot().y.toInt() })
                        }
                        SideEffect {
                            if (isAttachedToWindow && isLayoutRequested) {
                                layOutEarly(1000, 1000)
                                early += Layout(width, height, padTop)
                            }
                        }
                    }
                }
            view = root
            composeRule.activity.setContentView(FrameLayout(composeRule.activity).apply { addView(root, WRAP_CONTENT, WRAP_CONTENT) })
        }
        composeRule.waitForIdle()
        val before = Layout(view.width, view.height, padTop)
        early.clear()

        tall = true
        composeRule.waitForIdle()

        val after = Layout(view.width, view.height, padTop)
        assertTrue("$before $after", after.height > before.height && after.width > before.width && after.padTop > before.padTop)
        assertEquals(listOf(after), early)
    }
}
