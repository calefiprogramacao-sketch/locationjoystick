package com.locationjoystick.app

import com.locationjoystick.core.data.SettingsRepository
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UpdateAvailableViewModelTest {
    @Test
    fun `update available badge stays hidden in mod build`() {
        val settingsRepository = mockk<SettingsRepository>(relaxed = true)
        val viewModel = UpdateAvailableViewModel(settingsRepository)

        assertFalse(viewModel.uiState.value.visible)
        assertEquals("", viewModel.uiState.value.latestVersion)
    }
}
