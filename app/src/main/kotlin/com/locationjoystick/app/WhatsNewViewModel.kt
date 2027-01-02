package com.locationjoystick.app

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.common.util.installedVersionName
import com.locationjoystick.core.common.util.modBuildNumber
import com.locationjoystick.core.data.SettingsRepository
import com.locationjoystick.core.data.WhatsNewEntry
import com.locationjoystick.core.data.WhatsNewRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WhatsNewOlderBuild(
    val build: Int,
    val groups: List<WhatsNewCategoryGroup>,
)

sealed interface WhatsNewLoadState {
    data object Loading : WhatsNewLoadState

    data class Loaded(
        val groups: List<WhatsNewCategoryGroup>,
        val olderBuilds: List<WhatsNewOlderBuild> = emptyList(),
    ) : WhatsNewLoadState

    data object Failed : WhatsNewLoadState
}

data class WhatsNewScopeGroup(
    val scope: String,
    val entries: List<WhatsNewEntry>,
)

data class WhatsNewCategoryGroup(
    val category: String,
    val scopeGroups: List<WhatsNewScopeGroup>,
)

/** feat before fix, empty categories omitted; scopes alphabetical within a category. */
fun groupWhatsNewEntries(entries: List<WhatsNewEntry>): List<WhatsNewCategoryGroup> {
    val byCategory = entries.groupBy { it.category }
    return listOf("feat", "fix").mapNotNull { category ->
        val inCategory = byCategory[category].orEmpty()
        if (inCategory.isEmpty()) {
            null
        } else {
            WhatsNewCategoryGroup(
                category = category,
                scopeGroups =
                    inCategory
                        .groupBy { it.scope }
                        .toSortedMap()
                        .map { (scope, scopeEntries) -> WhatsNewScopeGroup(scope, scopeEntries) },
            )
        }
    }
}

/** Drives the app-level "What's New" badge (see docs/features/whats-new.md). */
@HiltViewModel
class WhatsNewViewModel
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val settingsRepository: SettingsRepository,
        private val whatsNewRepository: WhatsNewRepository,
    ) : ViewModel() {
        private val installedVersion = installedVersionName(context)
        private val forkBuild: Int? = modBuildNumber(installedVersion)
        private val trackingVersion: String = if (forkBuild != null) installedVersion else AppConstants.AppInfo.VERSION_NAME

        val dialogVersion: String = forkBuild?.toString() ?: AppConstants.AppInfo.VERSION_NAME

        val changelogUrl: String =
            if (forkBuild != null) {
                AppConstants.AppInfo.GITHUB_RELEASES_URL
            } else {
                AppConstants.AppInfo.CHANGELOG_URL
            }

        private val hasNotesForCurrentBuild: Flow<Boolean> =
            if (forkBuild == null) {
                flowOf(true)
            } else {
                flow { emit(whatsNewRepository.fetchModBuilds()?.any { it.build == forkBuild } == true) }
            }

        val hasUnseenUpdate: StateFlow<Boolean> =
            combine(
                settingsRepository.getWhatsNewLastSeenVersion(),
                hasNotesForCurrentBuild,
            ) { lastSeen, hasNotes ->
                lastSeen != trackingVersion && hasNotes
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = false,
            )

        private val _loadState = MutableStateFlow<WhatsNewLoadState>(WhatsNewLoadState.Loading)
        val loadState: StateFlow<WhatsNewLoadState> = _loadState.asStateFlow()

        /** Tapping the badge is the acknowledgment — reviewing the fetched content further is optional. */
        fun markSeen() {
            viewModelScope.launch {
                settingsRepository.setWhatsNewLastSeenVersion(trackingVersion)
            }
        }

        fun loadEntries() {
            _loadState.value = WhatsNewLoadState.Loading
            viewModelScope.launch {
                _loadState.value =
                    if (forkBuild != null) {
                        loadForkEntries(forkBuild)
                    } else {
                        val entries = whatsNewRepository.fetchEntries(AppConstants.AppInfo.VERSION_NAME)
                        if (entries != null) {
                            WhatsNewLoadState.Loaded(groupWhatsNewEntries(entries))
                        } else {
                            WhatsNewLoadState.Failed
                        }
                    }
            }
        }

        private suspend fun loadForkEntries(currentBuild: Int): WhatsNewLoadState {
            val builds = whatsNewRepository.fetchModBuilds() ?: return WhatsNewLoadState.Failed
            val eligible = builds.filter { it.build <= currentBuild }.sortedByDescending { it.build }
            val current = eligible.firstOrNull { it.build == currentBuild } ?: return WhatsNewLoadState.Failed
            val older =
                eligible
                    .filter { it.build < currentBuild }
                    .map { WhatsNewOlderBuild(it.build, groupWhatsNewEntries(it.entries)) }
            return WhatsNewLoadState.Loaded(groupWhatsNewEntries(current.entries), older)
        }
    }
