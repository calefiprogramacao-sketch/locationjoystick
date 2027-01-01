package com.locationjoystick.feature.settings.api

import androidx.navigation.NavController
import androidx.navigation.NavOptions

const val SETTINGS_ROUTE = "settings"

/** Settings opened straight on Menus > Capture (the Capture screen sends users here until setup is done). */
const val SETTINGS_CAPTURE_ROUTE = "settings/capture"

/** Settings opened straight on App update (the Home badge sends users here). */
const val SETTINGS_APP_UPDATE_ROUTE = "settings/app-update"

/** The [SettingsExtension] that installs a new release. Only the GitHub build has it. */
const val APP_UPDATE_EXTENSION_ID = "app_update"

fun NavController.navigateToSettings(navOptions: NavOptions? = null) {
    navigate(SETTINGS_ROUTE, navOptions)
}
