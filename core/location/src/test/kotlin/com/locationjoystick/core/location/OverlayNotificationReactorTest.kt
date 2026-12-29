package com.locationjoystick.core.location

import android.app.NotificationManager
import android.content.Context
import android.provider.Settings
import com.locationjoystick.core.data.LocationRepository
import com.locationjoystick.core.data.SettingsRepository
import com.locationjoystick.core.model.JoystickStyle
import com.locationjoystick.core.model.MockLocationState
import com.locationjoystick.core.model.MockMode
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OverlayNotificationReactorTest {
    private val context = mockk<Context>(relaxed = true)
    private val mode = MutableStateFlow(MockMode.JOYSTICK)
    private val state = MutableStateFlow(MockLocationState.RUNNING)

    @Before
    fun setUp() {
        mockkStatic("com.locationjoystick.core.location.MockLocationNotificationKt")
        mockkStatic(Settings::class)
        every { buildMockLocationNotification(any(), any(), any(), any()) } returns mockk(relaxed = true)
        every { Settings.canDrawOverlays(any()) } returns true
    }

    @After
    fun tearDown() {
        unmockkStatic("com.locationjoystick.core.location.MockLocationNotificationKt")
        unmockkStatic(Settings::class)
    }

    private fun TestScope.reactor(
        hide: Boolean,
        hideWidget: Boolean = false,
        joystickStyle: JoystickStyle = JoystickStyle.FLOATING,
    ): OverlayNotificationReactor {
        val locationRepository =
            mockk<LocationRepository> {
                every { currentMode } returns mode
                every { mockLocationState } returns state
            }
        val settings =
            mockk<SettingsRepository> {
                every { getHideForegroundNotification() } returns flowOf(hide)
                every { getHideWidgetOverlay() } returns flowOf(hideWidget)
                every { getJoystickStyle() } returns flowOf(joystickStyle)
            }
        return OverlayNotificationReactor(context, mockk<NotificationManager>(relaxed = true), locationRepository, settings)
            .also { it.observe(backgroundScope, MutableStateFlow(MockLocationState.RUNNING)) }
    }

    @Test
    fun `buildCurrent keeps the hidden channel`() =
        runTest(UnconfinedTestDispatcher()) {
            reactor(hide = true).buildCurrent()
            verify { buildMockLocationNotification(any(), false, false, true) }
        }

    @Test
    fun `buildCurrent keeps replay paused`() =
        runTest(UnconfinedTestDispatcher()) {
            mode.value = MockMode.ROUTE_REPLAY
            state.value = MockLocationState.PAUSED
            reactor(hide = false).buildCurrent()
            verify { buildMockLocationNotification(any(), true, true, false) }
        }

    @Test
    fun `classic compact starts widget overlay even when hide widget is true`() =
        runTest(UnconfinedTestDispatcher()) {
            reactor(hide = false, hideWidget = true, joystickStyle = JoystickStyle.CLASSIC_COMPACT)
            verify(atLeast = 1) { context.startService(any()) }
            verify(exactly = 0) { context.stopService(any()) }
        }

    @Test
    fun `floating style stops widget overlay when hide widget is true`() =
        runTest(UnconfinedTestDispatcher()) {
            reactor(hide = false, hideWidget = true, joystickStyle = JoystickStyle.FLOATING)
            verify(atLeast = 1) { context.stopService(any()) }
        }
}
