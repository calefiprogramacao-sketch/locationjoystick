package com.locationjoystick.app

import android.content.Context
import android.content.pm.PackageInfo
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.data.SettingsRepository
import com.locationjoystick.core.data.UpdateCheckRepository
import com.locationjoystick.feature.settings.api.APP_UPDATE_EXTENSION_ID
import com.locationjoystick.feature.settings.api.SettingsExtension
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateAvailableViewModelTest {
    private val cached = MutableStateFlow("")
    private val dismissed = MutableStateFlow("")
    private val settings = mockk<SettingsRepository>(relaxed = true)
    private val updateCheck = mockk<UpdateCheckRepository>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { settings.getUpdateCheckCachedLatestVersion() } returns cached
        every { settings.getUpdateCheckDismissedVersion() } returns dismissed
        every { settings.getUpdateCheckLastCheckedAtMs() } returns flowOf(0L)
        coEvery { settings.setUpdateCheckCachedLatestVersion(any()) } answers { cached.value = firstArg() }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(
        latest: String?,
        extensions: Set<SettingsExtension> = emptySet(),
    ): UpdateAvailableViewModel {
        coEvery { updateCheck.fetchLatestVersion() } returns latest
        val context = mockk<Context>()
        every { context.packageName } returns "app"
        every { context.packageManager.getPackageInfo("app", 0) } returns PackageInfo().apply { versionName = "1.9.0_MOD_by_DDF_v14" }
        return UpdateAvailableViewModel(context, settings, updateCheck, extensions).also { it.checkForUpdate() }
    }

    @Test
    fun `a newer fork build shows the badge`() =
        runTest {
            val state = viewModel("1.9.0-mod-ddf-v15").uiState.first { it.latestVersion.isNotEmpty() }
            assertEquals(UpdateAvailableUiState(true, "1.9.0-mod-ddf-v15"), state)
        }

    @Test
    fun `the installed build shows no badge`() =
        runTest {
            assertFalse(viewModel("1.9.0-mod-ddf-v14").uiState.first { it.latestVersion.isNotEmpty() }.visible)
        }

    @Test
    fun `a dismissed build shows no badge`() =
        runTest {
            dismissed.value = "1.9.0-mod-ddf-v15"
            assertFalse(viewModel("1.9.0-mod-ddf-v15").uiState.first { it.latestVersion.isNotEmpty() }.visible)
        }

    @Test
    fun `a second look at Home right after the first asks nobody`() {
        every { settings.getUpdateCheckLastCheckedAtMs() } returns flowOf(System.currentTimeMillis())
        viewModel("1.9.0-mod-ddf-v15")
        coVerify(exactly = 0) { updateCheck.fetchLatestVersion() }
    }

    @Test
    fun `coming back to Home later asks again without a restart`() {
        val viewModel = viewModel("1.9.0-mod-ddf-v14")
        coEvery { updateCheck.fetchLatestVersion() } returns "1.9.0-mod-ddf-v15"
        every { settings.getUpdateCheckLastCheckedAtMs() } returns
            flowOf(System.currentTimeMillis() - AppConstants.UpdateCheckConstants.CHECK_INTERVAL_MS)
        viewModel.checkForUpdate()
        assertEquals("1.9.0-mod-ddf-v15", cached.value)
    }

    @Test
    fun `updates in the app only when the update screen exists`() {
        val extension = mockk<SettingsExtension>()
        every { extension.id } returns APP_UPDATE_EXTENSION_ID
        every { extension.isAvailable } returns true
        assertTrue(viewModel(null, setOf(extension)).canUpdateInApp)
        assertFalse(viewModel(null).canUpdateInApp)
    }
}
