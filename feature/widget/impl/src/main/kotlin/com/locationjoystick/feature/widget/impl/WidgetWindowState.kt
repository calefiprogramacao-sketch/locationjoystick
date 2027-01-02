package com.locationjoystick.feature.widget.impl

import android.view.View
import com.locationjoystick.core.model.ClassicCompactSize
import com.locationjoystick.core.model.OverlayPosition
import com.locationjoystick.core.model.WidgetPlacement

/**
 * What the widget window shows and where.
 *
 * Classic compact is anchored to [pad], the joystick's place on the screen. Its window grows and shrinks
 * around the joystick, which therefore stays under the thumb when a bar appears or the overlay changes size.
 * The bubble has its own position, so a round trip through it never shifts the joystick. Positions are where
 * the user wants things. The window manager side clamps them to the screen, and the clamped value is not
 * stored, so the overlay returns to its place when the larger size that did not fit goes away.
 */
internal data class WidgetWindowState(
    val mode: ClassicCompactMode,
    /** Window corner for a layout without a joystick, and before the joystick was first drawn. */
    val overlay: OverlayPosition,
    val bubble: OverlayPosition? = null,
    val pad: OverlayPosition? = null,
    /** Where the current layout draws the joystick, measured from the window corner. */
    val padInWindow: OverlayPosition? = null,
)

private operator fun OverlayPosition.plus(other: OverlayPosition) = OverlayPosition(x + other.x, y + other.y)

private operator fun OverlayPosition.minus(other: OverlayPosition) = OverlayPosition(x - other.x, y - other.y)

/** Where the window belongs now, before it is clamped to the screen. */
internal val WidgetWindowState.windowPosition: OverlayPosition
    get() =
        when {
            mode == ClassicCompactMode.BUBBLE -> bubble ?: overlay
            pad != null && padInWindow != null -> pad - padInWindow
            else -> overlay
        }

/** The layout drew the joystick at [padInWindow]. The first time this also decides its place on the screen. */
internal fun WidgetWindowState.padDrawnAt(padInWindow: OverlayPosition): WidgetWindowState =
    copy(pad = pad ?: (overlay + padInWindow), padInWindow = padInWindow)

/** The user dragged the window. Dragging the bubble takes the overlay along, so it opens near the bubble. */
internal fun WidgetWindowState.dragged(
    from: OverlayPosition,
    to: OverlayPosition,
): WidgetWindowState {
    val moved = to - from
    return if (mode == ClassicCompactMode.BUBBLE) {
        copy(overlay = overlay + moved, pad = pad?.plus(moved), bubble = to)
    } else {
        copy(overlay = to, pad = padInWindow?.plus(to) ?: pad?.plus(moved))
    }
}

/** [window] is where the overlay is on screen, [bubbleInWindow] where the bubble goes, measured from there. */
internal fun WidgetWindowState.shrunkToBubble(
    window: OverlayPosition,
    bubbleInWindow: OverlayPosition,
): WidgetWindowState? = mode.shrinkToBubble()?.let { copy(mode = it, bubble = window + bubbleInWindow) }

/** The standard style took over the window. It draws no joystick, so the window goes by its own corner. */
internal fun WidgetWindowState.leftClassicCompact(): WidgetWindowState = copy(mode = mode.reset() ?: mode, padInWindow = null)

/** [default] is the place of an overlay that was never moved. */
internal fun WidgetPlacement.toWindowState(default: OverlayPosition): WidgetWindowState =
    WidgetWindowState(
        mode =
            when (size) {
                ClassicCompactSize.COMPACT -> ClassicCompactMode.COMPACT
                ClassicCompactSize.MINIMIZED -> ClassicCompactMode.MINIMIZED
                ClassicCompactSize.BUBBLE -> ClassicCompactMode.BUBBLE
            },
        overlay = overlay ?: default,
        bubble = bubble,
        pad = pad,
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
        pad = pad,
    )

/**
 * Gives a window's root view the size its new content wants, ahead of the frame's own layout pass. Android can
 * then apply the new size and the new position in one step.
 */
internal fun View.layOutEarly(
    maxWidth: Int,
    maxHeight: Int,
) {
    measure(
        View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
        View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST),
    )
    layout(0, 0, measuredWidth, measuredHeight)
}
