package com.locationjoystick.core.designsystem.component

import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.locationjoystick.core.common.constants.AppConstants

/**
 * The version of the APK on this phone. Read from the system, not from a constant: the build sets the fork's
 * version from outside, so a constant went stale and every build showed the same number.
 */
@Composable
fun installedVersionName(): String {
    val context = LocalContext.current
    return remember(context) {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } ?: AppConstants.AppInfo.VERSION_NAME
    }
}
