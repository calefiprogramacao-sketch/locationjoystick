package com.locationjoystick.feature.widget.impl

import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.model.AppFeature
import com.locationjoystick.core.model.MockMode
import com.locationjoystick.core.model.RouteProgress
import com.locationjoystick.core.model.SpeedUnit
import java.util.Locale
import kotlin.math.roundToInt

private const val MPS_TO_KMH = 3.6
private const val MPS_TO_MPH = 2.236936

/**
 * Explicit lifecycle state of the Classic Compact overlay chrome.
 *
 * The overflow popup is only reachable from [COMPACT] when optional extra controls (such as Paste,
 * Capture, Tap to Walk, Altitude override, or Pause spoofing) are enabled in Settings. [MINIMIZED]
 * hides the bottom bar and extra shortcuts while keeping the transparent circular joystick (with
 * its corner move, lock, and restore controls) and minimal top controls (Map, Walk/Bike, and
 * Pause/Play while a route or roam is active). [BUBBLE] leaves only the round app button, so no
 * touch can reach the stick. It sits one step below [MINIMIZED] and opens back into it.
 */
internal enum class ClassicCompactMode {
    /** Compact overlay with top shortcuts, joystick pad, and bottom lock/speed bar. */
    COMPACT,

    /** Compact overlay with the optional overflow popup open beside it. */
    MENU_OPEN,

    /** Transparent minimized overlay keeping the joystick and minimal top shortcuts. */
    MINIMIZED,

    /** Only the round app button. */
    BUBBLE,
}

internal fun ClassicCompactMode.toggleMenu(): ClassicCompactMode? =
    when (this) {
        ClassicCompactMode.COMPACT -> ClassicCompactMode.MENU_OPEN
        ClassicCompactMode.MENU_OPEN -> ClassicCompactMode.COMPACT
        ClassicCompactMode.MINIMIZED, ClassicCompactMode.BUBBLE -> null
    }

internal fun ClassicCompactMode.closeMenu(): ClassicCompactMode? =
    when (this) {
        ClassicCompactMode.MENU_OPEN -> ClassicCompactMode.COMPACT
        ClassicCompactMode.COMPACT, ClassicCompactMode.MINIMIZED, ClassicCompactMode.BUBBLE -> null
    }

internal fun ClassicCompactMode.minimize(): ClassicCompactMode? =
    when (this) {
        ClassicCompactMode.COMPACT, ClassicCompactMode.MENU_OPEN -> ClassicCompactMode.MINIMIZED
        ClassicCompactMode.MINIMIZED, ClassicCompactMode.BUBBLE -> null
    }

internal fun ClassicCompactMode.expand(): ClassicCompactMode? =
    when (this) {
        ClassicCompactMode.MINIMIZED -> ClassicCompactMode.COMPACT
        ClassicCompactMode.COMPACT, ClassicCompactMode.MENU_OPEN, ClassicCompactMode.BUBBLE -> null
    }

internal fun ClassicCompactMode.shrinkToBubble(): ClassicCompactMode? =
    when (this) {
        ClassicCompactMode.MINIMIZED -> ClassicCompactMode.BUBBLE
        ClassicCompactMode.COMPACT, ClassicCompactMode.MENU_OPEN, ClassicCompactMode.BUBBLE -> null
    }

internal fun ClassicCompactMode.openBubble(): ClassicCompactMode? =
    when (this) {
        ClassicCompactMode.BUBBLE -> ClassicCompactMode.MINIMIZED
        ClassicCompactMode.COMPACT, ClassicCompactMode.MENU_OPEN, ClassicCompactMode.MINIMIZED -> null
    }

/** Leaving the Classic compact style: the next visit must show the joystick, not a shrunken overlay. */
internal fun ClassicCompactMode.reset(): ClassicCompactMode? =
    when (this) {
        ClassicCompactMode.COMPACT -> null
        ClassicCompactMode.MENU_OPEN, ClassicCompactMode.MINIMIZED, ClassicCompactMode.BUBBLE -> ClassicCompactMode.COMPACT
    }

/**
 * Optional features hosted in the Classic Compact overflow popup.
 *
 * Map, Routes, Favorites, and the opt-in Group Sync sit directly on the top bar; Lock and the two dual-speed toggles sit
 * on the bottom bar; Roaming is reachable from the floating Map shortcut. Only opt-in extras
 * appear here.
 */
internal fun classicCompactOverflowFeatures(features: List<AppFeature>): List<AppFeature> =
    features.filter {
        it == AppFeature.PASTE_COORDINATES || it == AppFeature.CAPTURE_COORDINATES
    }

internal data class ClassicCompactSpeedSlot(
    val displayProfileId: String,
    val targetProfileId: String,
    val selected: Boolean,
)

/**
 * Builds the two bottom-bar dual-speed slots for Classic Compact (aligned with the 3-button grid
 * alongside Lock or the live speed readout):
 *
 * 1. Walk <-> Slow Walk: tapping while neither is active selects Walk; tapping while Walk is active
 *    switches to Slow Walk; tapping while Slow Walk is active switches back to Walk.
 * 2. Bike <-> Drive: tapping while neither is active selects Bike; tapping while Bike is active
 *    switches to Drive; tapping while Drive is active switches back to Bike.
 */
internal fun classicCompactSpeedSlots(activeProfileId: String): List<ClassicCompactSpeedSlot> =
    listOf(
        dualSpeedSlot(
            primaryId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
            secondaryId = AppConstants.ProfileConstants.PROFILE_ID_SLOW_WALK,
            activeProfileId = activeProfileId,
        ),
        dualSpeedSlot(
            primaryId = AppConstants.ProfileConstants.PROFILE_ID_BIKE,
            secondaryId = AppConstants.ProfileConstants.PROFILE_ID_DRIVE,
            activeProfileId = activeProfileId,
        ),
    )

/**
 * Next profile selected by the minimized bar's Walk <-> Bike speed toggle.
 * Tapping while on Walk switches to Bike; tapping from Bike (or any other profile) selects Walk.
 */
internal fun classicCompactMinimizedNextSpeedProfile(activeProfileId: String): String =
    if (activeProfileId == AppConstants.ProfileConstants.PROFILE_ID_WALK) {
        AppConstants.ProfileConstants.PROFILE_ID_BIKE
    } else {
        AppConstants.ProfileConstants.PROFILE_ID_WALK
    }

/** Compact numeric speed string for the Classic Compact center speed readout (e.g. "2.0", "15", "54"). */
internal fun formatClassicCompactSpeedValue(
    speedMetersPerSecond: Double,
    unit: SpeedUnit,
): String {
    val converted = speedMetersPerSecond.coerceAtLeast(0.0) * if (unit == SpeedUnit.KMH) MPS_TO_KMH else MPS_TO_MPH
    val rounded = (converted * 10.0).roundToInt() / 10.0
    return if (rounded >= 10.0 && rounded % 1.0 == 0.0) {
        rounded.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

private fun dualSpeedSlot(
    primaryId: String,
    secondaryId: String,
    activeProfileId: String,
): ClassicCompactSpeedSlot {
    val isPrimary = activeProfileId == primaryId
    val isSecondary = activeProfileId == secondaryId
    return ClassicCompactSpeedSlot(
        displayProfileId = if (isSecondary) secondaryId else primaryId,
        targetProfileId = if (isPrimary) secondaryId else primaryId,
        selected = isPrimary || isSecondary,
    )
}

/**
 * Resolves the route stop counter shown between Stop and Pause/Resume in Classic Compact.
 *
 * Uses live [routeProgress] when available; while approaching the first stop (walk-to-start, before
 * the replay engine starts emitting ticks), falls back to stop `1/total` from the active route or
 * trace so the counter is visible from the moment the route starts.
 */
internal fun resolveClassicCompactRouteProgress(
    mode: MockMode,
    routeProgress: RouteProgress?,
    activeRouteWaypointCount: Int?,
    routeTraceCount: Int?,
): RouteProgress? {
    if (mode != MockMode.ROUTE_REPLAY) return null
    if (routeProgress != null) return routeProgress
    val total =
        when {
            activeRouteWaypointCount != null && activeRouteWaypointCount >= 2 -> activeRouteWaypointCount
            routeTraceCount != null && routeTraceCount >= 2 -> routeTraceCount
            else -> return null
        }
    return RouteProgress(current = 1, total = total)
}
