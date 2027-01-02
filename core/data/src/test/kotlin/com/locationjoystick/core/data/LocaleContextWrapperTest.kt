package com.locationjoystick.core.data

import com.locationjoystick.core.common.util.LocaleContextWrapper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class LocaleContextWrapperTest {
    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    @Test
    @Config(sdk = [32], qualifiers = "en-rUS")
    fun `api 28-32 per-app Portuguese overrides English application context and wrap applies it`() {
        val app = RuntimeEnvironment.getApplication()
        LocaleContextWrapper.setLanguage(app, "pt-BR")

        assertTrue(LocaleContextWrapper.isPortuguese(app))
        val wrapped = LocaleContextWrapper.wrap(app)
        assertEquals(
            "pt",
            wrapped.resources.configuration.locales[0]
                .language,
        )
    }

    @Test
    @Config(sdk = [32], qualifiers = "pt-rBR")
    fun `api 28-32 per-app English overrides Portuguese system locale`() {
        val app = RuntimeEnvironment.getApplication()
        assertTrue(LocaleContextWrapper.isPortuguese(app))

        LocaleContextWrapper.setLanguage(app, "en")
        assertFalse(LocaleContextWrapper.isPortuguese(app))

        LocaleContextWrapper.setLanguage(app, null)
        assertTrue(LocaleContextWrapper.isPortuguese(app))
    }

    @Test
    @Config(sdk = [33], qualifiers = "en-rUS")
    fun `api 33+ per-app Portuguese is honoured on application context`() {
        val app = RuntimeEnvironment.getApplication()
        assertFalse(LocaleContextWrapper.isPortuguese(app))

        LocaleContextWrapper.setLanguage(app, "pt-BR")
        assertTrue(LocaleContextWrapper.isPortuguese(app))
    }

    @Test
    @Config(sdk = [33], qualifiers = "pt-rBR")
    fun `api 33+ per-app English overrides Portuguese system locale`() {
        val app = RuntimeEnvironment.getApplication()
        assertTrue(LocaleContextWrapper.isPortuguese(app))

        LocaleContextWrapper.setLanguage(app, "en")
        assertFalse(LocaleContextWrapper.isPortuguese(app))

        LocaleContextWrapper.setLanguage(app, null)
        assertTrue(LocaleContextWrapper.isPortuguese(app))
    }
}
