package com.locationjoystick.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.locationjoystick.core.data.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UpdateAvailableUiState(
    val visible: Boolean,
    val latestVersion: String,
)

/**
 * Drives the home-screen "update available" badge (see docs/features/update-check.md).
 *
 * Disabled in this mod build so users are never prompted to overwrite the mod with an upstream
 * GitHub release.
 */
@HiltViewModel
class UpdateAvailableViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        val uiState: StateFlow<UpdateAvailableUiState> =
            MutableStateFlow(UpdateAvailableUiState(visible = false, latestVersion = "")).asStateFlow()

        /** Opening the release page and the dismiss "X" both acknowledge this version. */
        fun dismiss(version: String) {
            viewModelScope.launch { settingsRepository.setUpdateCheckDismissedVersion(version) }
        }
    }
