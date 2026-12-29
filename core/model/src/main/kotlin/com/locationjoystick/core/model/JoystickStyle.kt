package com.locationjoystick.core.model

enum class JoystickStyle {
    FLOATING,
    CLASSIC_COMPACT,
    ;

    companion object {
        fun fromName(name: String?): JoystickStyle = entries.firstOrNull { it.name == name } ?: FLOATING
    }
}
