package com.locationjoystick.app.privacy

import com.locationjoystick.feature.settings.api.APP_UPDATE_EXTENSION_ID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateSettingsExtensionTest {
    @Test
    fun `app update is available under the id the home badge opens`() {
        val extension = AppUpdateSettingsExtension()
        assertTrue(extension.isAvailable)
        assertEquals(APP_UPDATE_EXTENSION_ID, extension.id)
    }
}
