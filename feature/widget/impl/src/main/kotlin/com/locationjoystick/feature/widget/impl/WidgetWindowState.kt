package com.locationjoystick.feature.widget.impl

import com.locationjoystick.core.model.ClassicCompactSize
import com.locationjoystick.core.model.OverlayPosition
import com.locationjoystick.core.model.WidgetPlacement

/**
 * What the widget window shows and where. The bubble has its own position, and [overlay] stays the place
 * the overlay opens at, so a round trip through the bubble never shifts the overlay.
 */
internal data class WidgetWindowState(
    val mode: ClassicCompactMode,
    val overlay: OverlayPosition? = null,
    val bubble: OverlayPosition? = null,
)

/** Where the window belongs now. Null until the user first moves it. */
internal val WidgetWindowState.windowPosition: OverlayPosition?
    get() = if (mode == ClassicCompactMode.BUBBLE) bubble ?: overlay else overlay

/** The user dragged the window. Dragging the bubble takes the overlay along, so it opens near the bubble. */
internal fun WidgetWindowState.dragged(
    from: OverlayPosition,
    to: OverlayPosition,
): WidgetWindowState {
    if (mode != ClassicCompactMode.BUBBLE) return copy(overlay = to)
    val home = overlay ?: from
    return copy(overlay = OverlayPosition(home.x + to.x - from.x, home.y + to.y - from.y), bubble = to)
}

internal fun WidgetPlacement.toWindowState(): WidgetWindowState =
    WidgetWindowState(
        mode =
            when (size) {
                ClassicCompactSize.COMPACT -> ClassicCompactMode.COMPACT
                ClassicCompactSize.MINIMIZED -> ClassicCompactMode.MINIMIZED
                ClassicCompactSize.BUBBLE -> ClassicCompactMode.BUBBLE
            },
        overlay = overlay,
        bubble = bubble,
    )

/** An open menu is not worth restoring, so it is stored as the overlay behind it. */
internal fun WidgetWindowState.toPlacement(): WidgetPlacement =
    WidgetPlacement(
        size =
            when (mode) {
                ClassicCompactMode.COMPACT, ClassicCompactMode.MENU_OPEN -> ClassicCompactSize.COMPACT
                ClassicCompactMode.MINIMIZED -> ClassicCompactSize.MINIMIZED
                ClassicCompactMode.BUBBLE -> ClassicCompactSize.BUBBLE
            },
        overlay = overlay,
        bubble = bubble,
    )
