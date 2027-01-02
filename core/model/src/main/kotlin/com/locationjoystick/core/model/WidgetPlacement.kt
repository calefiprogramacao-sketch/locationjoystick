package com.locationjoystick.core.model

/** How much of the Classic compact overlay is on screen. */
enum class ClassicCompactSize {
    COMPACT,
    MINIMIZED,
    BUBBLE,
    ;

    companion object {
        fun fromName(name: String?): ClassicCompactSize = entries.firstOrNull { it.name == name } ?: COMPACT
    }
}

/** Top-left corner of an overlay window, in screen pixels. */
data class OverlayPosition(
    val x: Int,
    val y: Int,
)

/** What the floating widget restores on its next start. A null position was never chosen by the user. */
data class WidgetPlacement(
    val size: ClassicCompactSize = ClassicCompactSize.COMPACT,
    val overlay: OverlayPosition? = null,
    val bubble: OverlayPosition? = null,
    /** Where the joystick of Classic compact sits. Its window grows and shrinks around this spot. */
    val pad: OverlayPosition? = null,
)
