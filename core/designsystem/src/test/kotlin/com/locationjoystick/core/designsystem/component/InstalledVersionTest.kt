package com.locationjoystick.core.designsystem.component

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.locationjoystick.core.common.constants.AppConstants
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class InstalledVersionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun shownVersion(installed: String?): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).versionName = installed
        var shown = ""
        composeRule.setContent { shown = installedVersionName() }
        composeRule.waitForIdle()
        return shown
    }

    @Test
    fun `shows the version of the installed APK`() = assertEquals("9.9.9_MOD", shownVersion("9.9.9_MOD"))

    @Test
    fun `falls back to the source version when the APK carries none`() = assertEquals(AppConstants.AppInfo.VERSION_NAME, shownVersion(null))
}
