package com.locationjoystick.app.privacy

import org.junit.Assert.assertFalse
import org.junit.Test

class AppUpdateSettingsExtensionTest {
    @Test
    fun `app update settings card is disabled in mod build`() {
        assertFalse(AppUpdateSettingsExtension().isAvailable)
    }
}
