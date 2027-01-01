package com.locationjoystick.core.common.util

import android.content.Context
import android.content.pm.PackageManager
import com.locationjoystick.core.common.constants.AppConstants

/**
 * The version of the APK on this phone. Read from the system, not from a constant: the build sets the fork's
 * version from outside, so a constant went stale and every build showed the same number.
 */
fun installedVersionName(context: Context): String =
    try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } ?: AppConstants.AppInfo.VERSION_NAME
