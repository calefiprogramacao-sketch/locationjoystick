package com.locationjoystick.app

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.common.util.installedVersionName
import com.locationjoystick.core.common.util.isNewerVersion
import com.locationjoystick.core.data.SettingsRepository
import com.locationjoystick.core.data.UpdateCheckRepository
import com.locationjoystick.feature.settings.api.APP_UPDATE_EXTENSION_ID
import com.locationjoystick.feature.settings.api.SettingsExtension
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UpdateAvailableUiState(
    val visible: Boolean,
    val latestVersion: String,
)

/** Drives the home-screen "update available" badge (see docs/features/update-check.md). */
@HiltViewModel
class UpdateAvailableViewModel
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val settingsRepository: SettingsRepository,
        private val updateCheckRepository: UpdateCheckRepository,
        settingsExtensions: Set<@JvmSuppressWildcards SettingsExtension>,
    ) : ViewModel() {
        private val installedVersion = installedVersionName(context)

        val canUpdateInApp: Boolean = settingsExtensions.any { it.id == APP_UPDATE_EXTENSION_ID && it.isAvailable }

        val uiState: StateFlow<UpdateAvailableUiState> =
            combine(
                settingsRepository.getUpdateCheckCachedLatestVersion(),
                settingsRepository.getUpdateCheckDismissedVersion(),
            ) { latestVersion, dismissedVersion ->
                UpdateAvailableUiState(
                    visible =
                        latestVersion.isNotEmpty() &&
                            latestVersion != dismissedVersion &&
                            isNewerVersion(latestVersion, installedVersion),
                    latestVersion = latestVersion,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = UpdateAvailableUiState(visible = false, latestVersion = ""),
            )

        /** Call each time Home comes on screen. The activity can stay alive for days, so a check at creation is not enough. */
        fun checkForUpdate() {
            viewModelScope.launch {
                val now = System.currentTimeMillis()
                val lastCheckedAtMs = settingsRepository.getUpdateCheckLastCheckedAtMs().first()
                if (now - lastCheckedAtMs < AppConstants.UpdateCheckConstants.CHECK_INTERVAL_MS) return@launch
                // Stamped before the fetch so a failure still waits for the interval instead of retrying on every visit.
                settingsRepository.setUpdateCheckLastCheckedAtMs(now)
                val latestVersion = updateCheckRepository.fetchLatestVersion() ?: return@launch
                settingsRepository.setUpdateCheckCachedLatestVersion(latestVersion)
            }
        }

        /** Opening the release page and the dismiss "X" both acknowledge this version. */
        fun dismiss(version: String) {
            viewModelScope.launch { settingsRepository.setUpdateCheckDismissedVersion(version) }
        }
    }
