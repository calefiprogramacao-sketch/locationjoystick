package com.locationjoystick.app

import android.content.Context
import android.content.pm.PackageInfo
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.data.ModBuildNotes
import com.locationjoystick.core.data.SettingsRepository
import com.locationjoystick.core.data.WhatsNewEntry
import com.locationjoystick.core.data.WhatsNewRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
class WhatsNewViewModelTest {
    private val lastSeen = MutableStateFlow("")
    private val settings = mockk<SettingsRepository>(relaxed = true)
    private val whatsNewRepo = mockk<WhatsNewRepository>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { settings.getWhatsNewLastSeenVersion() } returns lastSeen
        coEvery { settings.setWhatsNewLastSeenVersion(any()) } answers { lastSeen.value = firstArg() }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(installedVersion: String): WhatsNewViewModel {
        val context = mockk<Context>()
        every { context.packageName } returns "app"
        every { context.packageManager.getPackageInfo("app", 0) } returns PackageInfo().apply { versionName = installedVersion }
        return WhatsNewViewModel(context, settings, whatsNewRepo)
    }

    @Test
    fun `feat entries group before fix`() {
        val entries =
            listOf(
                WhatsNewEntry("fix", "General", "a fix"),
                WhatsNewEntry("feat", "General", "a feature"),
            )
        val groups = groupWhatsNewEntries(entries)
        assertEquals(listOf("feat", "fix"), groups.map { it.category })
    }

    @Test
    fun `category with zero entries is omitted entirely`() {
        val entries = listOf(WhatsNewEntry("feat", "General", "a feature"))
        val groups = groupWhatsNewEntries(entries)
        assertEquals(listOf("feat"), groups.map { it.category })
    }

    @Test
    fun `scopes within a category come out alphabetically regardless of input order`() {
        val entries =
            listOf(
                WhatsNewEntry("feat", "Roaming Mode", "z"),
                WhatsNewEntry("feat", "Floating Widget", "a"),
                WhatsNewEntry("feat", "General", "m"),
            )
        val groups = groupWhatsNewEntries(entries)
        assertEquals(
            listOf("Floating Widget", "General", "Roaming Mode"),
            groups.single().scopeGroups.map { it.scope },
        )
    }

    @Test
    fun `multiple entries for the same scope stay together in original order`() {
        val entries =
            listOf(
                WhatsNewEntry("feat", "General", "first"),
                WhatsNewEntry("feat", "General", "second"),
            )
        val groups = groupWhatsNewEntries(entries)
        assertEquals(
            listOf("first", "second"),
            groups
                .single()
                .scopeGroups
                .single()
                .entries
                .map { it.summary },
        )
    }

    @Test
    fun `unseen fork build with notes shows the badge and stores installed version on markSeen`() =
        runTest {
            coEvery { whatsNewRepo.fetchModBuilds() } returns
                listOf(ModBuildNotes(17, listOf(WhatsNewEntry("feat", "Home", "Fork news"))))
            lastSeen.value = "1.9.0_MOD_by_DDF_v16"

            val vm = viewModel("1.9.0_MOD_by_DDF_v17")
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.hasUnseenUpdate.collect {} }

            assertTrue(vm.hasUnseenUpdate.value)
            assertEquals("17", vm.dialogVersion)
            assertEquals(AppConstants.AppInfo.GITHUB_RELEASES_URL, vm.changelogUrl)

            vm.markSeen()
            assertEquals("1.9.0_MOD_by_DDF_v17", lastSeen.value)
            assertFalse(vm.hasUnseenUpdate.value)
            job.cancel()
        }

    @Test
    fun `seen fork build hides the badge`() =
        runTest {
            coEvery { whatsNewRepo.fetchModBuilds() } returns
                listOf(ModBuildNotes(17, listOf(WhatsNewEntry("feat", "Home", "Fork news"))))
            lastSeen.value = "1.9.0_MOD_by_DDF_v17"

            val vm = viewModel("1.9.0_MOD_by_DDF_v17")
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.hasUnseenUpdate.collect {} }

            coVerify(exactly = 1) { whatsNewRepo.fetchModBuilds() }
            assertFalse(vm.hasUnseenUpdate.value)
            job.cancel()
        }

    @Test
    fun `fork build without notes for this build hides the badge`() =
        runTest {
            coEvery { whatsNewRepo.fetchModBuilds() } returns
                listOf(ModBuildNotes(16, listOf(WhatsNewEntry("feat", "Home", "Old news"))))
            lastSeen.value = ""

            val vm = viewModel("1.9.0_MOD_by_DDF_v17")
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.hasUnseenUpdate.collect {} }

            coVerify(exactly = 1) { whatsNewRepo.fetchModBuilds() }
            assertFalse(vm.hasUnseenUpdate.value)
            job.cancel()
        }

    @Test
    fun `fork build loads current build first, older builds newest first, and never newer builds`() =
        runTest {
            coEvery { whatsNewRepo.fetchModBuilds() } returns
                listOf(
                    ModBuildNotes(18, listOf(WhatsNewEntry("feat", "Home", "Future"))),
                    ModBuildNotes(14, listOf(WhatsNewEntry("feat", "Settings", "Oldest"))),
                    ModBuildNotes(17, listOf(WhatsNewEntry("feat", "Home", "Current"))),
                    ModBuildNotes(16, listOf(WhatsNewEntry("fix", "Overlays", "Previous"))),
                )
            val vm = viewModel("1.9.0_MOD_by_DDF_v17")
            vm.loadEntries()

            val loaded = vm.loadState.value as WhatsNewLoadState.Loaded
            assertEquals(
                listOf("Current"),
                loaded.groups.flatMap { g -> g.scopeGroups.flatMap { s -> s.entries.map { it.summary } } },
            )
            assertEquals(listOf(16, 14), loaded.olderBuilds.map { it.build })
            assertEquals(
                listOf("Previous", "Oldest"),
                loaded.olderBuilds.flatMap { b -> b.groups.flatMap { g -> g.scopeGroups.flatMap { s -> s.entries.map { it.summary } } } },
            )
        }

    @Test
    fun `build without build number keeps upstream badge, storage, changelog link, and asset`() =
        runTest {
            val upstream = listOf(WhatsNewEntry("feat", "General", "Upstream news"))
            coEvery { whatsNewRepo.fetchEntries(AppConstants.AppInfo.VERSION_NAME) } returns upstream
            lastSeen.value = "1.8.0"

            val vm = viewModel(AppConstants.AppInfo.VERSION_NAME)
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.hasUnseenUpdate.collect {} }

            assertTrue(vm.hasUnseenUpdate.value)
            assertEquals(AppConstants.AppInfo.VERSION_NAME, vm.dialogVersion)
            assertEquals(AppConstants.AppInfo.CHANGELOG_URL, vm.changelogUrl)

            vm.loadEntries()
            val loaded = vm.loadState.value as WhatsNewLoadState.Loaded
            assertEquals(groupWhatsNewEntries(upstream), loaded.groups)
            assertTrue(loaded.olderBuilds.isEmpty())

            vm.markSeen()
            coVerify { settings.setWhatsNewLastSeenVersion(AppConstants.AppInfo.VERSION_NAME) }
            assertFalse(vm.hasUnseenUpdate.value)
            job.cancel()
        }
}
