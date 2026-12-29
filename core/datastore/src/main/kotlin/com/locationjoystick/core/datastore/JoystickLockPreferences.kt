package com.locationjoystick.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.locationjoystick.core.model.JoystickLockOnStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface JoystickLockPreferences {
    fun getJoystickLockOnStart(): Flow<JoystickLockOnStart>

    suspend fun setJoystickLockOnStart(mode: JoystickLockOnStart)

    /** The lock as the last session left it. A stop does not change it. */
    fun getJoystickLastLocked(): Flow<Boolean>

    suspend fun setJoystickLastLocked(locked: Boolean)
}

internal class JoystickLockStore(
    private val dataStore: DataStore<Preferences>,
) : JoystickLockPreferences {
    override fun getJoystickLockOnStart(): Flow<JoystickLockOnStart> =
        dataStore.pref(Keys.JOYSTICK_LOCK_ON_START, "").map(JoystickLockOnStart::fromName)

    override suspend fun setJoystickLockOnStart(mode: JoystickLockOnStart) = dataStore.setPref(Keys.JOYSTICK_LOCK_ON_START, mode.name)

    override fun getJoystickLastLocked(): Flow<Boolean> = dataStore.pref(Keys.JOYSTICK_LAST_LOCKED, false)

    override suspend fun setJoystickLastLocked(locked: Boolean) = dataStore.setPref(Keys.JOYSTICK_LAST_LOCKED, locked)
}
