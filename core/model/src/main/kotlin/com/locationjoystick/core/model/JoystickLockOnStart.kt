package com.locationjoystick.core.model

/** Whether the joystick lock is on when a spoofing session starts. */
enum class JoystickLockOnStart {
    OFF,
    ON,

    /** As the user left it in the last session. */
    LAST,
    ;

    companion object {
        fun fromName(name: String?): JoystickLockOnStart = entries.firstOrNull { it.name == name } ?: OFF
    }
}
