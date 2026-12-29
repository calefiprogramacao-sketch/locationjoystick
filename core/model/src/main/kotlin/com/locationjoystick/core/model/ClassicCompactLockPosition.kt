package com.locationjoystick.core.model

enum class ClassicCompactLockPosition {
    BOTTOM_BAR,
    JOYSTICK_CORNER,
    JOYSTICK_CENTER,
    ;

    companion object {
        fun fromName(name: String?): ClassicCompactLockPosition = entries.firstOrNull { it.name == name } ?: BOTTOM_BAR
    }
}
