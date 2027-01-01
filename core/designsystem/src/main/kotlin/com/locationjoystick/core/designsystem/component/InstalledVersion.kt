package com.locationjoystick.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.locationjoystick.core.common.util.installedVersionName as readInstalledVersionName

@Composable
fun installedVersionName(): String {
    val context = LocalContext.current
    return remember(context) { readInstalledVersionName(context) }
}
