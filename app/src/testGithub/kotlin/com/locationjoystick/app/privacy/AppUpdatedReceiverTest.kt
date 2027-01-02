package com.locationjoystick.app.privacy

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import com.locationjoystick.app.MainActivity
import com.locationjoystick.core.common.util.LocaleContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class AppUpdatedReceiverTest {
    private val context = RuntimeEnvironment.getApplication()
    private val service = context.getSystemService(NotificationManager::class.java)
    private val manager = shadowOf(service)

    @Before
    fun setUp() {
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).versionName = "1.9.0_MOD_by_DDF_v17"
    }

    private fun receive(action: String) = AppUpdatedReceiver().onReceive(context, Intent(action))

    @Test
    fun `a finished update posts a notice that opens the app and goes away`() {
        receive(Intent.ACTION_MY_PACKAGE_REPLACED)

        val notice = manager.allNotifications.single()
        assertEquals("App updated (v17)", notice.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Tap to open.", notice.extras.getString(Notification.EXTRA_TEXT))
        assertTrue(notice.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertEquals("App updates", service.getNotificationChannel(notice.channelId).name)
        val target = shadowOf(notice.contentIntent).savedIntent.component
        // The copy has its own package name but keeps the class names.
        assertEquals(context.packageName, target?.packageName)
        assertEquals(MainActivity::class.java.name, target?.className)
    }

    @Test
    fun `the notice uses the language picked in the app`() {
        LocaleContextWrapper.setLanguage(context, "pt-BR")
        receive(Intent.ACTION_MY_PACKAGE_REPLACED)
        val extras = manager.allNotifications.single().extras
        assertEquals("App atualizado (v17)", extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Toque para abrir.", extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun `other broadcasts and disabled notifications post nothing`() {
        receive(Intent.ACTION_BOOT_COMPLETED)
        manager.setNotificationsEnabled(false)
        receive(Intent.ACTION_MY_PACKAGE_REPLACED)
        assertEquals(0, manager.size())
    }
}
