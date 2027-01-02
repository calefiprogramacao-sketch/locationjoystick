package com.locationjoystick.app

import android.app.Application
import android.content.ComponentName
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.locationjoystick.core.designsystem.LjSpacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp-mdpi")
class HomeBadgesTest {
    // An application module does not merge the test manifest into a release test, so the host activity is added here.
    @get:Rule(order = 0)
    val hostActivity =
        object : ExternalResource() {
            override fun before() {
                val app = RuntimeEnvironment.getApplication()
                shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var view: View

    private fun show(
        startWidth: Dp,
        endWidth: Dp,
        bars: Insets = Insets.NONE,
    ) {
        composeRule.setContent {
            view = LocalView.current
            Box(Modifier.fillMaxSize()) {
                HomeBadges(
                    start = { if (startWidth > 0.dp) Box(Modifier.size(startWidth, 40.dp).testTag("start")) },
                    end = { if (endWidth > 0.dp) Box(Modifier.size(endWidth, 40.dp).testTag("end")) },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
        composeRule.runOnIdle {
            // As in MainActivity. Otherwise the window shrinks for the keys and hides the fault.
            (view.context as ComponentActivity).enableEdgeToEdge()
        }
        composeRule.runOnIdle {
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.navigationBars(), bars).build()
            ViewCompat.dispatchApplyWindowInsets(view.rootView, insets)
        }
        composeRule.waitForIdle()
    }

    private fun bounds(tag: String): DpRect = composeRule.onNodeWithTag(tag).getBoundsInRoot()

    private val root get() = composeRule.onRoot().getBoundsInRoot()

    @Test
    fun `badges stay above the navigation keys, each on its side`() {
        show(startWidth = 120.dp, endWidth = 130.dp, bars = Insets.of(0, 0, 0, 48))
        assertEquals(root.height - 48.dp - LjSpacing.md, bounds("start").bottom)
        assertEquals(root.height - 48.dp - LjSpacing.md, bounds("end").bottom)
        assertEquals(LjSpacing.md, bounds("start").left)
        assertEquals(root.width - LjSpacing.md, bounds("end").right)
    }

    @Test
    fun `badges stay clear of navigation keys at the side`() {
        show(startWidth = 100.dp, endWidth = 100.dp, bars = Insets.of(0, 0, 48, 0))
        assertEquals(root.width - 48.dp - LjSpacing.md, bounds("end").right)
    }

    @Test
    fun `the update badge keeps its side when it is alone`() {
        show(startWidth = 0.dp, endWidth = 130.dp)
        assertEquals(root.width - LjSpacing.md, bounds("end").right)
    }

    @Test
    fun `badges too wide for one row stack without overlap`() {
        show(startWidth = 180.dp, endWidth = 180.dp, bars = Insets.of(0, 0, 0, 48))
        assertTrue(bounds("start").bottom <= bounds("end").top)
        assertEquals(root.height - 48.dp - LjSpacing.md, bounds("end").bottom)
    }
}
