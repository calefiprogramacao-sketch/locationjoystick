package com.locationjoystick.feature.widget.impl

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.data.DebugStats
import com.locationjoystick.core.designsystem.ActivityState
import com.locationjoystick.core.designsystem.LjIcons
import com.locationjoystick.core.designsystem.LjPillShape
import com.locationjoystick.core.designsystem.LjSpacing
import com.locationjoystick.core.designsystem.LjTheme
import com.locationjoystick.core.designsystem.UiConstants
import com.locationjoystick.core.designsystem.activityState
import com.locationjoystick.core.designsystem.component.etaContentDescription
import com.locationjoystick.core.designsystem.component.etaLabel
import com.locationjoystick.core.designsystem.component.rememberStopConfirm
import com.locationjoystick.core.designsystem.component.routeProgressStopContentDescription
import com.locationjoystick.core.designsystem.component.speedProfileLabel
import com.locationjoystick.core.designsystem.ljSuccessColor
import com.locationjoystick.core.designsystem.ljWarningColor
import com.locationjoystick.core.designsystem.tabular
import com.locationjoystick.core.model.ActiveMode
import com.locationjoystick.core.model.AppFeature
import com.locationjoystick.core.model.ClassicCompactLockPosition
import com.locationjoystick.core.model.GuidedPath
import com.locationjoystick.core.model.MockMode
import com.locationjoystick.core.model.MovementState
import com.locationjoystick.core.model.ReconnectStatus
import com.locationjoystick.core.model.RouteProgress
import com.locationjoystick.core.model.SpeedUnit
import com.locationjoystick.core.model.isActive
import com.locationjoystick.core.model.isPaused
import com.locationjoystick.feature.joystick.impl.JoystickInput
import com.locationjoystick.feature.joystick.impl.JoystickPadMetrics
import com.locationjoystick.feature.joystick.impl.JoystickView
import kotlin.math.sqrt
import com.locationjoystick.core.designsystem.R as DesignR

private const val COMPACT_BUTTON_SLOT_BASE_DP = 30f
private const val COMPACT_ICON_BASE_DP = 17f

// Clear space between the ring and each corner button, so a tap on a button cannot land on the stick.
private const val COMPACT_CORNER_BUTTON_GAP_BASE_DP = 1f
private const val COMPACT_ROW_SPACING_BASE_DP = 3f
private const val COMPACT_VERTICAL_GAP_BASE_DP = 2f
private const val COMPACT_PROGRESS_PILL_HEIGHT_BASE_DP = 26f
private const val COMPACT_PROGRESS_PILL_MIN_WIDTH_BASE_DP = 46f
private const val COMPACT_SPEED_PILL_MIN_WIDTH_BASE_DP = 36f
private const val COMPACT_PROGRESS_FONT_BASE_SP = 12f
private const val COMPACT_SPEED_VALUE_FONT_BASE_SP = 11f
private const val COMPACT_SPEED_UNIT_FONT_BASE_SP = 7.5f
private const val COMPACT_BUTTON_BG_ALPHA = 0.58f
private const val COMPACT_SELECTED_BG_ALPHA = 0.88f
private const val COMPACT_BORDER_ALPHA = 0.45f
private const val COMPACT_DISABLED_ALPHA = 0.38f

private val CornerGripBgColor = Color(0x8C141420)
private val CornerGripDotColor = Color(0xD9FFFFFF)

private data class CompactScaleMetrics(
    val scale: Float,
    val buttonSize: Dp,
    val iconSize: Dp,
    val rowSpacing: Dp,
    val verticalGap: Dp,
    val padSize: Dp,
    val ringRadius: Dp,
    /** Side of the square that holds the ring and the four corner buttons around it. */
    val padClusterSize: Dp,
    val progressPillHeight: Dp,
    val progressPillMinWidth: Dp,
    val progressHorizontalPadding: Dp,
    val speedPillMinWidth: Dp,
    val bubbleSize: Dp,
    val buttonAlpha: Float,
)

private fun compactScaleMetrics(
    scalePct: Int,
    buttonTransparencyPct: Int,
): CompactScaleMetrics {
    val clamped =
        scalePct.coerceIn(
            AppConstants.JoystickConstants.CLASSIC_COMPACT_SCALE_PCT_MIN,
            AppConstants.JoystickConstants.CLASSIC_COMPACT_SCALE_PCT_MAX,
        )
    val clampedTransparency =
        buttonTransparencyPct.coerceIn(0, AppConstants.JoystickConstants.BUTTON_TRANSPARENCY_PCT_MAX)
    val scale = clamped / 100f
    val ringRadius = AppConstants.JoystickConstants.SIZE_DP / 2f * AppConstants.JoystickConstants.RING_RADIUS_FRACTION
    val buttonRadius = COMPACT_BUTTON_SLOT_BASE_DP / 2f
    // The buttons sit on the diagonals, so their distance to the centre splits evenly between x and y.
    val cornerOffset = (ringRadius + COMPACT_CORNER_BUTTON_GAP_BASE_DP + buttonRadius) / sqrt(2f)
    return CompactScaleMetrics(
        scale = scale,
        buttonSize = (COMPACT_BUTTON_SLOT_BASE_DP * scale).dp,
        iconSize = (COMPACT_ICON_BASE_DP * scale).dp,
        rowSpacing = (COMPACT_ROW_SPACING_BASE_DP * scale).dp,
        verticalGap = (COMPACT_VERTICAL_GAP_BASE_DP * scale).dp,
        padSize = (AppConstants.JoystickConstants.SIZE_DP * scale).dp,
        ringRadius = (ringRadius * scale).dp,
        padClusterSize = ((cornerOffset + buttonRadius) * 2f * scale).dp,
        progressPillHeight = (COMPACT_PROGRESS_PILL_HEIGHT_BASE_DP * scale).dp,
        progressPillMinWidth = (COMPACT_PROGRESS_PILL_MIN_WIDTH_BASE_DP * scale).dp,
        progressHorizontalPadding = (6f * scale).dp,
        speedPillMinWidth = (COMPACT_SPEED_PILL_MIN_WIDTH_BASE_DP * scale).dp,
        bubbleSize = UiConstants.FAB_CONTAINER_SIZE * scale,
        buttonAlpha = 1f - clampedTransparency / 100f,
    )
}

internal data class ClassicCompactJoystickCallbacks(
    val onInputChanged: (JoystickInput) -> Unit,
    val onReleased: () -> Unit,
    val shouldResetOnRelease: () -> Boolean,
    val onToggleLock: () -> Unit,
    /** Direction a locked stick keeps while no finger is on it. */
    val heldInput: () -> JoystickInput? = { null },
)

/**
 * Transparent compact overlay modeled after the classic floating joystick:
 * - Active activity strip (above top bar, shown while a route, walk, or roam is active):
 *   Stop | progress pill (`current/total` or ETA) | Pause/Resume, or a two-row compact strip with
 *   `« current/total »` above `Stop | Pause` when route jump buttons are enabled.
 * - Top bar: 3 centered icons — Map, Routes, Favorites (+ opt-in Group Sync, + overflow if opt-in extras are on)
 * - Center: embedded analog [JoystickView] with its native 6-dot move grip at top-left, optional
 *   Lock button at top-right (or center padlock tap on the knob), a minimize button at
 *   bottom-right, and a two-tap Go back button at bottom-left. All four sit outside the ring.
 * - Bottom bar: Lock + Walk/Slow Walk + Bike/Drive, or Walk/Slow Walk + live speed readout +
 *   Bike/Drive when Lock is placed on the joystick corner or center.
 * - Minimized mode: transparent minimal overlay keeping the circular joystick with its 6-dot move
 *   grip, Lock control, and Restore corner button, topped by Map + Walk/Bike (plus Pause/Play only
 *   when a route, walk, or roam is active) and the button that shrinks it to the bubble.
 * - Bubble mode: only [WidgetBubble].
 */
@Composable
internal fun ClassicCompactOverlay(
    mode: ClassicCompactMode,
    features: List<AppFeature>,
    activeProfileId: String,
    activeSpeedMps: Double = AppConstants.ProfileConstants.WALK_SPEED_MPS,
    speedUnit: SpeedUnit = SpeedUnit.KMH,
    lockPosition: ClassicCompactLockPosition = ClassicCompactLockPosition.BOTTOM_BAR,
    joystickLocked: Boolean,
    joystickMoving: Boolean,
    joystickInputIgnored: Boolean,
    spoofingActive: Boolean,
    routeControls: RouteControlsState,
    roamingControls: RoamingControlsState,
    hasPendingCompletion: Boolean,
    sections: List<WidgetPanelSection>,
    joystickCallbacks: ClassicCompactJoystickCallbacks,
    onSelectSpeedProfile: (String) -> Unit,
    onOpenRoutesPicker: () -> Unit,
    onFeatureClicked: (AppFeature) -> Unit,
    onToggleMenu: () -> Unit,
    onMinimize: () -> Unit = {},
    onExpand: () -> Unit = {},
    onShrinkToBubble: (bubbleInWindow: IntRect) -> Unit = {},
    onOpenBubble: () -> Unit = {},
    onResumeSpoofing: () -> Unit,
    onGoBack: (() -> Unit)? = null,
    onJumpToLeader: (() -> Unit)? = null,
    onDragStart: (rawX: Float, rawY: Float) -> Unit,
    onDragMove: (rawX: Float, rawY: Float) -> Unit,
    onPadPlaced: (padInWindow: IntOffset) -> Unit = {},
    scalePct: Int = AppConstants.JoystickConstants.CLASSIC_COMPACT_SCALE_PCT_DEFAULT,
    buttonTransparencyPct: Int = 0,
    debugStats: DebugStats? = null,
    reconnectStatus: ReconnectStatus? = null,
    reconnectEnabled: Boolean = false,
    routeProgress: RouteProgress? = null,
    etaSeconds: Long? = null,
    padContent: (@Composable (Modifier) -> Unit)? = null,
) {
    val overflowFeatures = remember(features) { classicCompactOverflowFeatures(features) }
    val showOverflowButton = overflowFeatures.isNotEmpty() || sections.isNotEmpty()
    val metrics = remember(scalePct, buttonTransparencyPct) { compactScaleMetrics(scalePct, buttonTransparencyPct) }
    val altitudeSection = sections.filterIsInstance<WidgetPanelSection.AltitudeOverride>().firstOrNull()
    val isAltitudeExpanded = altitudeSection?.expanded == true

    if (mode == ClassicCompactMode.BUBBLE) {
        val routeActive = routeControlsActive(routeControls.movement.mode)
        val roamingActive = roamingControls.movement.isActive(MockMode.ROAMING)
        WidgetBubble(
            contentDescription = stringResource(R.string.classic_compact_open_bubble_cd),
            hasPendingCompletion = hasPendingCompletion,
            onTap = onOpenBubble,
            onDragStart = onDragStart,
            onDragMove = onDragMove,
            size = metrics.bubbleSize,
            activity =
                activityState(
                    active = spoofingActive && (joystickMoving || routeActive || roamingActive),
                    paused =
                        (routeActive && routeControls.movement.isPaused) ||
                            (roamingActive && roamingControls.movement.isPaused),
                ),
            transparencyPct = buttonTransparencyPct,
        )
        return
    }

    if (mode == ClassicCompactMode.MINIMIZED) {
        Box {
            ClassicCompactMinimizedBody(
                metrics = metrics,
                activeProfileId = activeProfileId,
                lockPosition = lockPosition,
                joystickLocked = joystickLocked,
                joystickMoving = joystickMoving,
                joystickInputIgnored = joystickInputIgnored,
                spoofingActive = spoofingActive,
                routeControls = routeControls,
                roamingControls = roamingControls,
                joystickCallbacks = joystickCallbacks,
                onSelectSpeedProfile = onSelectSpeedProfile,
                onOpenMap = { onFeatureClicked(AppFeature.MAP_FLOATING) },
                onResumeSpoofing = onResumeSpoofing,
                onGoBack = onGoBack,
                onJumpToLeader = onJumpToLeader,
                onExpand = onExpand,
                onShrinkToBubble = onShrinkToBubble,
                onDragStart = onDragStart,
                onDragMove = onDragMove,
                onPadPlaced = onPadPlaced,
                padContent = padContent,
            )
            if (spoofingActive && debugStats != null) {
                WidgetSidePopup(visible = true) {
                    DebugStatsPanel(debugStats, reconnectStatus, reconnectEnabled)
                }
            }
        }
        return
    }

    Box {
        Box {
            ClassicCompactBody(
                menuOpen = mode == ClassicCompactMode.MENU_OPEN,
                metrics = metrics,
                showMapShortcut = AppFeature.MAP_FLOATING in features,
                showFavoritesShortcut = AppFeature.FAVORITES in features,
                showRoutesShortcut = AppFeature.ROUTES in features,
                showGroupShortcut = AppFeature.GROUP_SYNC in features,
                showOverflowButton = showOverflowButton,
                activeProfileId = activeProfileId,
                activeSpeedMps = activeSpeedMps,
                speedUnit = speedUnit,
                lockPosition = lockPosition,
                joystickLocked = joystickLocked,
                joystickMoving = joystickMoving,
                joystickInputIgnored = joystickInputIgnored,
                spoofingActive = spoofingActive,
                routeControls = routeControls,
                roamingControls = roamingControls,
                hasPendingCompletion = hasPendingCompletion,
                joystickCallbacks = joystickCallbacks,
                onSelectSpeedProfile = onSelectSpeedProfile,
                onOpenRoutesPicker = onOpenRoutesPicker,
                onFeatureClicked = onFeatureClicked,
                onToggleMenu = onToggleMenu,
                onMinimize = onMinimize,
                onResumeSpoofing = onResumeSpoofing,
                onGoBack = onGoBack,
                onJumpToLeader = onJumpToLeader,
                onDragStart = onDragStart,
                onDragMove = onDragMove,
                onPadPlaced = onPadPlaced,
                routeProgress = routeProgress,
                etaSeconds = etaSeconds,
                padContent = padContent,
            )

            // Anchored to the full overlay so the optional overflow popup opens flush beside its edge.
            WidgetSidePopup(visible = mode == ClassicCompactMode.MENU_OPEN && showOverflowButton, focusable = isAltitudeExpanded) {
                ClassicCompactOverflowPopup(
                    // Open menu stays solid so its actions remain readable.
                    metrics = metrics.copy(buttonAlpha = 1f),
                    features = overflowFeatures,
                    spoofingActive = spoofingActive,
                    sections = sections,
                    onFeatureClicked = onFeatureClicked,
                )
            }
        }

        // Sibling popup on the root overlay window (never nested inside the overflow sub-panel).
        if (spoofingActive && debugStats != null) {
            WidgetSidePopup(visible = true) {
                DebugStatsPanel(debugStats, reconnectStatus, reconnectEnabled)
            }
        }
    }
}

@Composable
private fun ClassicCompactBody(
    menuOpen: Boolean,
    metrics: CompactScaleMetrics,
    showMapShortcut: Boolean,
    showFavoritesShortcut: Boolean,
    showRoutesShortcut: Boolean,
    showGroupShortcut: Boolean,
    showOverflowButton: Boolean,
    activeProfileId: String,
    activeSpeedMps: Double,
    speedUnit: SpeedUnit,
    lockPosition: ClassicCompactLockPosition,
    joystickLocked: Boolean,
    joystickMoving: Boolean,
    joystickInputIgnored: Boolean,
    spoofingActive: Boolean,
    routeControls: RouteControlsState,
    roamingControls: RoamingControlsState,
    hasPendingCompletion: Boolean,
    joystickCallbacks: ClassicCompactJoystickCallbacks,
    onSelectSpeedProfile: (String) -> Unit,
    onOpenRoutesPicker: () -> Unit,
    onFeatureClicked: (AppFeature) -> Unit,
    onToggleMenu: () -> Unit,
    onMinimize: () -> Unit,
    onResumeSpoofing: () -> Unit,
    onGoBack: (() -> Unit)?,
    onJumpToLeader: (() -> Unit)?,
    onDragStart: (rawX: Float, rawY: Float) -> Unit,
    onDragMove: (rawX: Float, rawY: Float) -> Unit,
    onPadPlaced: (padInWindow: IntOffset) -> Unit,
    routeProgress: RouteProgress?,
    etaSeconds: Long?,
    padContent: (@Composable (Modifier) -> Unit)?,
) {
    val routeActive = routeControlsActive(routeControls.movement.mode)
    val roamingActive = roamingControls.movement.isActive(MockMode.ROAMING)
    val routeState = activityState(routeActive, routeControls.movement.isPaused)
    val lockTint =
        when {
            joystickLocked && joystickMoving -> ljSuccessColor()
            joystickLocked -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }

    // Transparent outer container so the game or map remains visible around the circular joystick.
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(metrics.verticalGap),
        modifier = Modifier.padding(metrics.verticalGap),
    ) {
        // Active route or roaming quick bar above the top toolbar
        if (spoofingActive && (routeActive || roamingActive)) {
            val isRouteReplay = routeControls.movement.mode == MockMode.ROUTE_REPLAY
            val isPaused = if (routeActive) routeControls.movement.isPaused else roamingControls.movement.isPaused
            val onPauseResume = if (routeActive) routeControls.onPauseResume else roamingControls.onPauseResume
            val onStop = if (routeActive) routeControls.onStop else roamingControls.onStop
            ActiveMovementTopStrip(
                metrics = metrics,
                isRouteReplay = isRouteReplay,
                isRoaming = roamingActive && !routeActive,
                isPaused = isPaused,
                showJumpButtons = isRouteReplay && routeControls.showRouteJumpButtons && !routeControls.hideTeleportFeatures,
                routeProgress = routeProgress,
                etaSeconds = etaSeconds,
                onPauseResume = onPauseResume,
                onStop = onStop,
                onJumpPrevious = routeControls.onJumpPrevious,
                onJumpNext = routeControls.onJumpNext,
            )
        }

        // Top bar: 3 centered icons — Map, Routes, Favorites (+ opt-in Group Sync, + optional overflow)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.rowSpacing),
        ) {
            if (showMapShortcut) {
                CompactBarIconButton(
                    icon = LjIcons.Map,
                    contentDescription = stringResource(R.string.widget_feature_open_map_cd),
                    tint = MaterialTheme.colorScheme.onSurface,
                    metrics = metrics,
                    enabled = spoofingActive,
                    onClick = { onFeatureClicked(AppFeature.MAP_FLOATING) },
                )
            }

            if (showRoutesShortcut) {
                Box {
                    CompactBarIconButton(
                        icon = LjIcons.Route,
                        contentDescription = stringResource(R.string.widget_panel_routes_picker_cd),
                        tint = compactActivityTint(routeState),
                        metrics = metrics,
                        stateDescription = activityStateDescription(routeState),
                        selected = routeActive,
                        enabled = spoofingActive,
                        onClick = onOpenRoutesPicker,
                    )
                    if (hasPendingCompletion) {
                        val completionCd = stringResource(R.string.widget_panel_completion_pending_cd)
                        Box(
                            modifier =
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .size((7f * metrics.scale).dp)
                                    .background(MaterialTheme.colorScheme.error, CircleShape)
                                    .semantics { contentDescription = completionCd },
                        )
                    }
                }
            }

            if (showFavoritesShortcut) {
                CompactBarIconButton(
                    icon = LjIcons.Favorite,
                    contentDescription = stringResource(R.string.widget_feature_favorites_cd),
                    tint = MaterialTheme.colorScheme.onSurface,
                    metrics = metrics,
                    enabled = spoofingActive,
                    onClick = { onFeatureClicked(AppFeature.FAVORITES) },
                )
            }

            if (showGroupShortcut) {
                CompactBarIconButton(
                    icon = LjIcons.Groups,
                    contentDescription = AppFeature.GROUP_SYNC.toContentDescription(),
                    tint = MaterialTheme.colorScheme.onSurface,
                    metrics = metrics,
                    enabled = spoofingActive,
                    onClick = { onFeatureClicked(AppFeature.GROUP_SYNC) },
                )
            }

            if (showOverflowButton) {
                CompactBarIconButton(
                    icon = LjIcons.MoreVert,
                    contentDescription =
                        stringResource(
                            if (menuOpen) R.string.classic_compact_menu_close_cd else R.string.classic_compact_menu_open_cd,
                        ),
                    tint = if (menuOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    metrics = metrics,
                    selected = menuOpen,
                    onClick = onToggleMenu,
                )
            }
        }

        // Center: embedded circular analog joystick with top-left 6-dot move grip, optional
        // top-right lock button, and bottom-right minimize button.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(metrics.padClusterSize).onGloballyPositioned { onPadPlaced(it.positionInRoot().round()) },
        ) {
            if (padContent != null) {
                padContent(Modifier.size(metrics.padSize))
            } else {
                EmbeddedJoystickPad(
                    isLocked = joystickLocked,
                    inputIgnored = joystickInputIgnored || !spoofingActive,
                    showCenterLockIcon = lockPosition == ClassicCompactLockPosition.JOYSTICK_CENTER,
                    callbacks = joystickCallbacks,
                    onDragStart = onDragStart,
                    onDragMove = onDragMove,
                    metrics = metrics,
                )
            }
            if (lockPosition == ClassicCompactLockPosition.JOYSTICK_CORNER) {
                CompactCornerButton(
                    icon = if (joystickLocked) LjIcons.Lock else LjIcons.LockOpen,
                    contentDescription =
                        stringResource(
                            if (joystickLocked) R.string.classic_compact_unlock_joystick_cd else R.string.widget_feature_lock_joystick_cd,
                        ),
                    tint = lockTint,
                    metrics = metrics,
                    selected = joystickLocked,
                    enabled = spoofingActive,
                    onClick = joystickCallbacks.onToggleLock,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
            CompactCornerButton(
                icon = LjIcons.CloseFullscreen,
                contentDescription = stringResource(R.string.classic_compact_minimize_cd),
                tint = CornerGripDotColor,
                metrics = metrics,
                onClick = onMinimize,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
            if (!routeControls.hideTeleportFeatures) {
                CompactGoBackButton(
                    metrics = metrics,
                    spoofingActive = spoofingActive,
                    onGoBack = onGoBack,
                    onJumpToLeader = onJumpToLeader,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
            if (!spoofingActive) {
                val resumeSize = (UiConstants.FAB_CONTAINER_SIZE.value * metrics.scale).dp
                val resumeIconSize = (UiConstants.FAB_ICON_SIZE.value * metrics.scale).dp
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(resumeSize)
                            .clip(LjPillShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .border(1.dp, MaterialTheme.colorScheme.primary, LjPillShape)
                            .clickable(onClick = onResumeSpoofing),
                ) {
                    Icon(
                        imageVector = LjIcons.PlayArrow,
                        contentDescription = stringResource(R.string.widget_panel_resume_spoofing_cd),
                        tint = ljSuccessColor(),
                        modifier = Modifier.size(resumeIconSize),
                    )
                }
            }
        }

        // Bottom bar: either [Lock | Walk/Slow | Bike/Drive] or [Walk/Slow | Speed | Bike/Drive]
        val selectedStateDesc = stringResource(R.string.classic_compact_speed_selected)
        val speedSlots = remember(activeProfileId) { classicCompactSpeedSlots(activeProfileId) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.rowSpacing),
        ) {
            if (lockPosition == ClassicCompactLockPosition.BOTTOM_BAR) {
                CompactBarIconButton(
                    icon = if (joystickLocked) LjIcons.Lock else LjIcons.LockOpen,
                    contentDescription =
                        stringResource(
                            if (joystickLocked) R.string.classic_compact_unlock_joystick_cd else R.string.widget_feature_lock_joystick_cd,
                        ),
                    tint = lockTint,
                    metrics = metrics,
                    selected = joystickLocked,
                    enabled = spoofingActive,
                    onClick = joystickCallbacks.onToggleLock,
                )
                speedSlots.forEach { slot ->
                    CompactSpeedSlotButton(
                        slot = slot,
                        metrics = metrics,
                        selectedStateDesc = selectedStateDesc,
                        enabled = spoofingActive,
                        onSelectSpeedProfile = onSelectSpeedProfile,
                    )
                }
            } else {
                CompactSpeedSlotButton(
                    slot = speedSlots[0],
                    metrics = metrics,
                    selectedStateDesc = selectedStateDesc,
                    enabled = spoofingActive,
                    onSelectSpeedProfile = onSelectSpeedProfile,
                )
                CompactSpeedReadoutPill(
                    speedMetersPerSecond = activeSpeedMps,
                    speedUnit = speedUnit,
                    metrics = metrics,
                )
                CompactSpeedSlotButton(
                    slot = speedSlots[1],
                    metrics = metrics,
                    selectedStateDesc = selectedStateDesc,
                    enabled = spoofingActive,
                    onSelectSpeedProfile = onSelectSpeedProfile,
                )
            }
        }
    }
}

@Composable
private fun CompactSpeedSlotButton(
    slot: ClassicCompactSpeedSlot,
    metrics: CompactScaleMetrics,
    selectedStateDesc: String,
    enabled: Boolean,
    onSelectSpeedProfile: (String) -> Unit,
) {
    CompactBarIconButton(
        icon = speedProfileIcon(slot.displayProfileId),
        contentDescription = speedProfileLabel(slot.displayProfileId),
        tint = if (slot.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        metrics = metrics,
        selected = slot.selected,
        stateDescription = if (slot.selected) selectedStateDesc else null,
        enabled = enabled,
        onClick = { onSelectSpeedProfile(slot.targetProfileId) },
    )
}

@Composable
private fun CompactSpeedReadoutPill(
    speedMetersPerSecond: Double,
    speedUnit: SpeedUnit,
    metrics: CompactScaleMetrics,
) {
    val valueText = remember(speedMetersPerSecond, speedUnit) { formatClassicCompactSpeedValue(speedMetersPerSecond, speedUnit) }
    val unitText =
        stringResource(
            if (speedUnit == SpeedUnit.KMH) R.string.classic_compact_unit_kmh else R.string.classic_compact_unit_mph,
        )
    val speedCd =
        stringResource(
            if (speedUnit == SpeedUnit.KMH) R.string.classic_compact_speed_kmh_cd else R.string.classic_compact_speed_mph_cd,
            valueText,
        )
    val valueStyle =
        MaterialTheme.typography.labelMedium
            .tabular()
            .copy(
                fontSize = (COMPACT_SPEED_VALUE_FONT_BASE_SP * metrics.scale).coerceIn(8.5f, 14f).sp,
                lineHeight = (COMPACT_SPEED_VALUE_FONT_BASE_SP * metrics.scale).coerceIn(8.5f, 14f).sp,
                fontWeight = FontWeight.SemiBold,
            )
    val unitStyle =
        MaterialTheme.typography.labelSmall.copy(
            fontSize = (COMPACT_SPEED_UNIT_FONT_BASE_SP * metrics.scale).coerceIn(6.5f, 10f).sp,
            lineHeight = (COMPACT_SPEED_UNIT_FONT_BASE_SP * metrics.scale).coerceIn(6.5f, 10f).sp,
        )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier =
            Modifier
                .height(metrics.buttonSize)
                .defaultMinSize(minWidth = metrics.speedPillMinWidth)
                .alpha(metrics.buttonAlpha)
                .clip(LjPillShape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = COMPACT_SELECTED_BG_ALPHA))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = COMPACT_BORDER_ALPHA), LjPillShape)
                .padding(horizontal = (5f * metrics.scale).dp)
                .semantics(mergeDescendants = true) { contentDescription = speedCd },
    ) {
        Text(
            text = valueText,
            color = MaterialTheme.colorScheme.onSurface,
            style = valueStyle,
            softWrap = false,
            maxLines = 1,
        )
        Text(
            text = unitText,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = unitStyle,
            softWrap = false,
            maxLines = 1,
        )
    }
}

@Composable
private fun ClassicCompactMinimizedBody(
    metrics: CompactScaleMetrics,
    activeProfileId: String,
    lockPosition: ClassicCompactLockPosition,
    joystickLocked: Boolean,
    joystickMoving: Boolean,
    joystickInputIgnored: Boolean,
    spoofingActive: Boolean,
    routeControls: RouteControlsState,
    roamingControls: RoamingControlsState,
    joystickCallbacks: ClassicCompactJoystickCallbacks,
    onSelectSpeedProfile: (String) -> Unit,
    onOpenMap: () -> Unit,
    onResumeSpoofing: () -> Unit,
    onGoBack: (() -> Unit)?,
    onJumpToLeader: (() -> Unit)?,
    onExpand: () -> Unit,
    onShrinkToBubble: (bubbleInWindow: IntRect) -> Unit,
    onDragStart: (rawX: Float, rawY: Float) -> Unit,
    onDragMove: (rawX: Float, rawY: Float) -> Unit,
    onPadPlaced: (padInWindow: IntOffset) -> Unit,
    padContent: (@Composable (Modifier) -> Unit)?,
) {
    val routeActive = routeControlsActive(routeControls.movement.mode)
    val roamingActive = roamingControls.movement.isActive(MockMode.ROAMING)
    val movementActive = spoofingActive && (routeActive || roamingActive)
    val isPaused =
        when {
            routeActive -> routeControls.movement.isPaused
            roamingActive -> roamingControls.movement.isPaused
            else -> false
        }
    val onPauseResume: () -> Unit = if (routeActive) routeControls.onPauseResume else roamingControls.onPauseResume
    val lockTint =
        when {
            joystickLocked && joystickMoving -> ljSuccessColor()
            joystickLocked -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }

    val isBike = activeProfileId == AppConstants.ProfileConstants.PROFILE_ID_BIKE
    val isWalkOrBike = isBike || activeProfileId == AppConstants.ProfileConstants.PROFILE_ID_WALK
    val speedDisplayId =
        if (isBike) AppConstants.ProfileConstants.PROFILE_ID_BIKE else AppConstants.ProfileConstants.PROFILE_ID_WALK
    val nextProfileId = classicCompactMinimizedNextSpeedProfile(activeProfileId)

    // Same transparent layout as ClassicCompactBody, keeping only the top minimal shortcuts and
    // the circular joystick with its corner controls (6-dot move grip, lock, and restore).
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(metrics.verticalGap),
        modifier = Modifier.padding(metrics.verticalGap),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.rowSpacing),
        ) {
            if (movementActive) {
                ActivePauseResumeButton(
                    metrics = metrics,
                    isRoaming = roamingActive && !routeActive,
                    isPaused = isPaused,
                    onPauseResume = onPauseResume,
                )
            }

            CompactBarIconButton(
                icon = LjIcons.Map,
                contentDescription = stringResource(R.string.widget_feature_open_map_cd),
                tint = MaterialTheme.colorScheme.onSurface,
                metrics = metrics,
                enabled = spoofingActive,
                onClick = onOpenMap,
            )

            CompactBarIconButton(
                icon = speedProfileIcon(speedDisplayId),
                contentDescription = speedProfileLabel(speedDisplayId),
                tint = if (isWalkOrBike) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                metrics = metrics,
                selected = isWalkOrBike,
                enabled = spoofingActive,
                onClick = { onSelectSpeedProfile(nextProfileId) },
            )

            // Up here and not on a corner of the pad: all four corners are taken, and this keeps it off the ring.
            val bubbleSizePx = with(LocalDensity.current) { metrics.bubbleSize.roundToPx() }
            var buttonCenter by remember { mutableStateOf(IntOffset.Zero) }
            CompactBarIconButton(
                icon = LjIcons.CloseFullscreen,
                contentDescription = stringResource(R.string.classic_compact_shrink_to_bubble_cd),
                tint = MaterialTheme.colorScheme.onSurface,
                metrics = metrics,
                onClick = {
                    val topLeft = buttonCenter - IntOffset(bubbleSizePx / 2, bubbleSizePx / 2)
                    onShrinkToBubble(IntRect(topLeft, IntSize(bubbleSizePx, bubbleSizePx)))
                },
                modifier = Modifier.onGloballyPositioned { buttonCenter = it.boundsInRoot().center.round() },
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(metrics.padClusterSize).onGloballyPositioned { onPadPlaced(it.positionInRoot().round()) },
        ) {
            if (padContent != null) {
                padContent(Modifier.size(metrics.padSize))
            } else {
                EmbeddedJoystickPad(
                    isLocked = joystickLocked,
                    inputIgnored = joystickInputIgnored || !spoofingActive,
                    showCenterLockIcon = lockPosition == ClassicCompactLockPosition.JOYSTICK_CENTER,
                    callbacks = joystickCallbacks,
                    onDragStart = onDragStart,
                    onDragMove = onDragMove,
                    metrics = metrics,
                )
            }
            if (lockPosition != ClassicCompactLockPosition.JOYSTICK_CENTER) {
                CompactCornerButton(
                    icon = if (joystickLocked) LjIcons.Lock else LjIcons.LockOpen,
                    contentDescription =
                        stringResource(
                            if (joystickLocked) R.string.classic_compact_unlock_joystick_cd else R.string.widget_feature_lock_joystick_cd,
                        ),
                    tint = lockTint,
                    metrics = metrics,
                    selected = joystickLocked,
                    enabled = spoofingActive,
                    onClick = joystickCallbacks.onToggleLock,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
            CompactCornerButton(
                icon = LjIcons.OpenInFull,
                contentDescription = stringResource(R.string.classic_compact_expand_cd),
                tint = CornerGripDotColor,
                metrics = metrics,
                onClick = onExpand,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
            if (!routeControls.hideTeleportFeatures) {
                CompactGoBackButton(
                    metrics = metrics,
                    spoofingActive = spoofingActive,
                    onGoBack = onGoBack,
                    onJumpToLeader = onJumpToLeader,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
            if (!spoofingActive) {
                val resumeSize = (UiConstants.FAB_CONTAINER_SIZE.value * metrics.scale).dp
                val resumeIconSize = (UiConstants.FAB_ICON_SIZE.value * metrics.scale).dp
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(resumeSize)
                            .clip(LjPillShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .border(1.dp, MaterialTheme.colorScheme.primary, LjPillShape)
                            .clickable(onClick = onResumeSpoofing),
                ) {
                    Icon(
                        imageVector = LjIcons.PlayArrow,
                        contentDescription = stringResource(R.string.widget_panel_resume_spoofing_cd),
                        tint = ljSuccessColor(),
                        modifier = Modifier.size(resumeIconSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveMovementTopStrip(
    metrics: CompactScaleMetrics,
    isRouteReplay: Boolean,
    isRoaming: Boolean,
    isPaused: Boolean,
    showJumpButtons: Boolean,
    routeProgress: RouteProgress?,
    etaSeconds: Long?,
    onPauseResume: () -> Unit,
    onStop: () -> Unit,
    onJumpPrevious: () -> Unit,
    onJumpNext: () -> Unit,
) {
    val badgeBorder = if (isPaused) ljWarningColor() else ljSuccessColor()
    val badgeBg = MaterialTheme.colorScheme.surface.copy(alpha = COMPACT_SELECTED_BG_ALPHA)
    val badgeTextStyle =
        MaterialTheme.typography.labelMedium
            .tabular()
            .copy(fontSize = (COMPACT_PROGRESS_FONT_BASE_SP * metrics.scale).coerceIn(9f, 15f).sp)

    if (showJumpButtons) {
        // Two compact rows so adding « / » never widens the overlay box:
        // Row 1: « 1/28 »
        // Row 2: Stop | Pause/Resume
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(metrics.verticalGap),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.rowSpacing),
            ) {
                CompactBarIconButton(
                    icon = LjIcons.KeyboardDoubleArrowLeft,
                    contentDescription = stringResource(R.string.overlay_previous_waypoint_cd),
                    tint = MaterialTheme.colorScheme.onSurface,
                    metrics = metrics,
                    onClick = onJumpPrevious,
                )
                ActiveProgressPill(
                    metrics = metrics,
                    isRouteReplay = isRouteReplay,
                    routeProgress = routeProgress,
                    etaSeconds = etaSeconds,
                    badgeBg = badgeBg,
                    badgeBorder = badgeBorder,
                    badgeTextStyle = badgeTextStyle,
                )
                CompactBarIconButton(
                    icon = LjIcons.KeyboardDoubleArrowRight,
                    contentDescription = stringResource(R.string.overlay_next_waypoint_cd),
                    tint = MaterialTheme.colorScheme.onSurface,
                    metrics = metrics,
                    onClick = onJumpNext,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.rowSpacing),
            ) {
                ActiveStopButton(metrics = metrics, isRoaming = isRoaming, onStop = onStop)
                ActivePauseResumeButton(
                    metrics = metrics,
                    isRoaming = isRoaming,
                    isPaused = isPaused,
                    onPauseResume = onPauseResume,
                )
            }
        }
    } else {
        // Single compact row: Stop | progress pill | Pause/Resume
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.rowSpacing),
        ) {
            ActiveStopButton(metrics = metrics, isRoaming = isRoaming, onStop = onStop)
            ActiveProgressPill(
                metrics = metrics,
                isRouteReplay = isRouteReplay,
                routeProgress = routeProgress,
                etaSeconds = etaSeconds,
                badgeBg = badgeBg,
                badgeBorder = badgeBorder,
                badgeTextStyle = badgeTextStyle,
            )
            ActivePauseResumeButton(
                metrics = metrics,
                isRoaming = isRoaming,
                isPaused = isPaused,
                onPauseResume = onPauseResume,
            )
        }
    }
}

@Composable
private fun ActiveStopButton(
    metrics: CompactScaleMetrics,
    isRoaming: Boolean,
    onStop: () -> Unit,
) {
    if (isRoaming) {
        CompactBarIconButton(
            icon = LjIcons.Stop,
            contentDescription = stringResource(R.string.widget_panel_content_stop_roaming),
            tint = MaterialTheme.colorScheme.error,
            metrics = metrics,
            borderColor = MaterialTheme.colorScheme.error,
            onClick = onStop,
        )
    } else {
        val stopConfirm = rememberStopConfirm()
        CompactBarIconButton(
            icon = if (stopConfirm.armed) LjIcons.Check else LjIcons.Stop,
            contentDescription =
                stringResource(
                    if (stopConfirm.armed) DesignR.string.stop_confirm_again_cd else R.string.widget_panel_stop_cd,
                ),
            tint = if (stopConfirm.armed) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.error,
            metrics = metrics,
            containerColor = if (stopConfirm.armed) MaterialTheme.colorScheme.error else Color.Transparent,
            borderColor = MaterialTheme.colorScheme.error,
            onClick = { stopConfirm.tap(onStop) },
        )
    }
}

@Composable
private fun ActivePauseResumeButton(
    metrics: CompactScaleMetrics,
    isRoaming: Boolean,
    isPaused: Boolean,
    onPauseResume: () -> Unit,
) {
    val cd =
        if (isRoaming) {
            stringResource(if (isPaused) R.string.widget_resume_roaming else R.string.widget_pause_roaming)
        } else {
            stringResource(if (isPaused) R.string.widget_panel_resume_cd else R.string.widget_panel_pause_cd)
        }
    CompactBarIconButton(
        icon = if (isPaused) LjIcons.PlayArrow else LjIcons.Pause,
        contentDescription = cd,
        tint = if (isPaused) ljSuccessColor() else ljWarningColor(),
        metrics = metrics,
        borderColor = if (isPaused) ljSuccessColor() else ljWarningColor(),
        onClick = onPauseResume,
    )
}

@Composable
private fun ActiveProgressPill(
    metrics: CompactScaleMetrics,
    isRouteReplay: Boolean,
    routeProgress: RouteProgress?,
    etaSeconds: Long?,
    badgeBg: Color,
    badgeBorder: Color,
    badgeTextStyle: androidx.compose.ui.text.TextStyle,
) {
    if (isRouteReplay && routeProgress != null) {
        val stopCd = routeProgressStopContentDescription(routeProgress.current, routeProgress.total)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .height(metrics.progressPillHeight)
                    .defaultMinSize(minWidth = metrics.progressPillMinWidth)
                    .alpha(metrics.buttonAlpha)
                    .clip(LjPillShape)
                    .background(badgeBg)
                    .border(1.5.dp, badgeBorder, LjPillShape)
                    .padding(horizontal = metrics.progressHorizontalPadding)
                    .semantics { contentDescription = stopCd },
        ) {
            Text(
                text = routeProgress.label,
                color = MaterialTheme.colorScheme.onSurface,
                style = badgeTextStyle,
                softWrap = false,
                maxLines = 1,
            )
        }
    } else if (etaSeconds != null) {
        val etaCd = etaContentDescription(etaSeconds)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .height(metrics.progressPillHeight)
                    .defaultMinSize(minWidth = metrics.progressPillMinWidth)
                    .alpha(metrics.buttonAlpha)
                    .clip(LjPillShape)
                    .background(badgeBg)
                    .border(1.5.dp, badgeBorder, LjPillShape)
                    .padding(horizontal = metrics.progressHorizontalPadding)
                    .semantics { contentDescription = etaCd },
        ) {
            Text(
                text = etaLabel(etaSeconds),
                color = MaterialTheme.colorScheme.onSurface,
                style = badgeTextStyle,
                softWrap = false,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun EmbeddedJoystickPad(
    isLocked: Boolean,
    inputIgnored: Boolean,
    showCenterLockIcon: Boolean,
    callbacks: ClassicCompactJoystickCallbacks,
    onDragStart: (rawX: Float, rawY: Float) -> Unit,
    onDragMove: (rawX: Float, rawY: Float) -> Unit,
    metrics: CompactScaleMetrics,
) {
    val padMetrics =
        with(LocalDensity.current) {
            JoystickPadMetrics(ringRadius = metrics.ringRadius.toPx(), handleRadius = metrics.buttonSize.toPx() / 2f)
        }
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragMove by rememberUpdatedState(onDragMove)
    val currentOnToggleLock by rememberUpdatedState(callbacks.onToggleLock)
    AndroidView(
        modifier = Modifier.size(metrics.padClusterSize),
        factory = { context ->
            // Compact and minimized each build their own pad, so a new one must pick up a locked direction.
            JoystickView(context).apply {
                showMoveHandle = true
                callbacks.heldInput()?.let(::showInput)
            }
        },
        update = { view ->
            view.showMoveHandle = true
            view.padMetrics = padMetrics
            view.moveHandleAlpha = metrics.buttonAlpha
            view.isLocked = isLocked
            view.inputIgnored = inputIgnored
            view.showCenterLockIcon = showCenterLockIcon
            view.onCenterTap = if (showCenterLockIcon) ({ currentOnToggleLock() }) else null
            view.onInputChanged = callbacks.onInputChanged
            view.onReleased = callbacks.onReleased
            view.shouldResetOnRelease = callbacks.shouldResetOnRelease
            view.onDragHandleDown = { rawX, rawY -> currentOnDragStart(rawX, rawY) }
            view.onDragHandleMoved = { rawX, rawY -> currentOnDragMove(rawX, rawY) }
        },
    )
}

/**
 * Jumps to the spot before the last jump. Faded until there is one. Two taps, because a stray jump costs a wait.
 * For a follower away from its leader it goes to the leader instead, in one tap.
 */
@Composable
private fun CompactGoBackButton(
    metrics: CompactScaleMetrics,
    spoofingActive: Boolean,
    onGoBack: (() -> Unit)?,
    onJumpToLeader: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (onJumpToLeader != null) {
        CompactCornerButton(
            icon = LjIcons.Groups,
            contentDescription = stringResource(R.string.classic_compact_jump_to_leader_cd),
            tint = MaterialTheme.colorScheme.primary,
            metrics = metrics,
            enabled = spoofingActive,
            onClick = onJumpToLeader,
            modifier = modifier,
        )
        return
    }
    val confirm = rememberStopConfirm()
    CompactCornerButton(
        icon = if (confirm.armed) LjIcons.Check else LjIcons.Undo,
        contentDescription =
            stringResource(
                if (confirm.armed) R.string.classic_compact_go_back_again_cd else R.string.classic_compact_go_back_cd,
            ),
        tint = if (confirm.armed) MaterialTheme.colorScheme.onPrimary else CornerGripDotColor,
        metrics = metrics,
        containerColor = if (confirm.armed) MaterialTheme.colorScheme.primary else Color.Transparent,
        enabled = spoofingActive && onGoBack != null,
        onClick = { onGoBack?.let(confirm::tap) },
        modifier = modifier,
    )
}

@Composable
private fun CompactCornerButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    metrics: CompactScaleMetrics,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    containerColor: Color = Color.Transparent,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val resolvedContainer =
        when {
            containerColor != Color.Transparent -> containerColor
            selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = COMPACT_SELECTED_BG_ALPHA)
            else -> CornerGripBgColor
        }
    val resolvedBorder =
        if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = COMPACT_BORDER_ALPHA)
        }
    val resolvedTint =
        if (enabled) {
            tint
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = COMPACT_DISABLED_ALPHA)
        }
    // Armed two-tap confirmation passes a containerColor and stays solid as an alert.
    val effectiveAlpha = if (containerColor != Color.Transparent) 1f else metrics.buttonAlpha
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(metrics.buttonSize)
                .alpha(effectiveAlpha)
                .clip(CircleShape)
                .background(resolvedContainer)
                .border(1.dp, resolvedBorder, CircleShape)
                .semantics { this.selected = selected }
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = resolvedTint,
            modifier = Modifier.size(metrics.iconSize),
        )
    }
}

@Composable
private fun ClassicCompactOverflowPopup(
    metrics: CompactScaleMetrics,
    features: List<AppFeature>,
    spoofingActive: Boolean,
    sections: List<WidgetPanelSection>,
    onFeatureClicked: (AppFeature) -> Unit,
) {
    val inputBg = MaterialTheme.colorScheme.surface.copy(alpha = COMPACT_SELECTED_BG_ALPHA)
    val hairline = MaterialTheme.colorScheme.outlineVariant.copy(alpha = COMPACT_BORDER_ALPHA)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(metrics.rowSpacing),
        modifier = Modifier.padding(metrics.rowSpacing),
    ) {
        features.forEach { feature ->
            CompactBarIconButton(
                icon = featureIcon(feature, joystickLocked = false, activeProfileId = ""),
                contentDescription = feature.toContentDescription(),
                tint = MaterialTheme.colorScheme.onSurface,
                metrics = metrics,
                enabled = spoofingActive,
                onClick = { onFeatureClicked(feature) },
            )
        }

        sections.forEach { section ->
            when (section) {
                is WidgetPanelSection.TapToWalk -> {
                    CompactBarIconButton(
                        icon = LjIcons.MyLocation,
                        contentDescription =
                            stringResource(
                                if (section.active) {
                                    R.string.tap_to_walk_overlay_cancel_tap_to_walk_cd
                                } else {
                                    R.string.widget_panel_tap_to_walk_cd
                                },
                            ),
                        tint = if (section.active) ljSuccessColor() else MaterialTheme.colorScheme.onSurface,
                        metrics = metrics,
                        selected = section.active,
                        enabled = spoofingActive,
                        onClick = section.onClick,
                    )
                }

                is WidgetPanelSection.AltitudeOverride -> {
                    CompactBarIconButton(
                        icon = LjIcons.Terrain,
                        contentDescription = stringResource(R.string.widget_panel_altitude_override_cd),
                        tint = if (section.expanded) ljSuccessColor() else MaterialTheme.colorScheme.onSurface,
                        metrics = metrics,
                        selected = section.expanded,
                        enabled = spoofingActive,
                        onClick = section.onClick,
                    )
                    if (section.expanded) {
                        Box(
                            modifier =
                                Modifier
                                    .clip(MaterialTheme.shapes.small)
                                    .background(inputBg)
                                    .border(1.dp, hairline, MaterialTheme.shapes.small)
                                    .padding(LjSpacing.xs),
                        ) {
                            AltitudeOverrideInput(prefillMeters = section.prefillMeters, onConfirm = section.onConfirm)
                        }
                    }
                }

                is WidgetPanelSection.PauseResume -> {
                    CompactBarIconButton(
                        icon = if (section.parked) LjIcons.PlayArrow else LjIcons.Pause,
                        contentDescription =
                            stringResource(
                                if (section.parked) {
                                    R.string.widget_panel_resume_spoofing_cd
                                } else {
                                    R.string.widget_panel_pause_spoofing_cd
                                },
                            ),
                        tint = if (section.parked) ljSuccessColor() else MaterialTheme.colorScheme.onSurface,
                        metrics = metrics,
                        onClick = section.onClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun compactActivityTint(state: ActivityState): Color =
    when (state) {
        ActivityState.IDLE -> MaterialTheme.colorScheme.onSurface
        ActivityState.MOVING -> ljSuccessColor()
        ActivityState.PAUSED -> MaterialTheme.colorScheme.primary
    }

@Composable
private fun CompactBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    metrics: CompactScaleMetrics,
    onClick: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean = false,
    stateDescription: String? = null,
    containerColor: Color = Color.Transparent,
    borderColor: Color = Color.Transparent,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val resolvedContainer =
        when {
            containerColor != Color.Transparent -> containerColor
            selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = COMPACT_SELECTED_BG_ALPHA)
            else -> MaterialTheme.colorScheme.surface.copy(alpha = COMPACT_BUTTON_BG_ALPHA)
        }
    val resolvedBorder =
        when {
            borderColor != Color.Transparent -> borderColor
            containerColor != Color.Transparent -> containerColor
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = COMPACT_BORDER_ALPHA)
        }
    val borderWidth = if (borderColor != Color.Transparent) 1.5.dp else 1.dp
    val resolvedTint =
        if (enabled) {
            tint
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = COMPACT_DISABLED_ALPHA)
        }
    // Armed two-tap confirmation passes a containerColor and stays solid as an alert.
    val effectiveAlpha = if (containerColor != Color.Transparent) 1f else metrics.buttonAlpha
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(metrics.buttonSize)
                .alpha(effectiveAlpha)
                .clip(LjPillShape)
                .background(resolvedContainer)
                .border(borderWidth, resolvedBorder, LjPillShape)
                .semantics {
                    this.selected = selected
                    stateDescription?.let { this.stateDescription = it }
                }.clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                ),
    ) {
        Crossfade(
            targetState = icon,
            animationSpec = tween(150),
            label = "compactBarButtonIcon",
        ) { animatedIcon ->
            Icon(
                imageVector = animatedIcon,
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier.size(metrics.iconSize),
            )
        }
    }
}

@Preview(name = "Classic Compact — Dark")
@Composable
private fun ClassicCompactPreviewDark() {
    LjTheme(guidedPath = GuidedPath.DEFAULT, darkTheme = true) {
        ClassicCompactPreviewContent(routeProgress = null)
    }
}

@Preview(name = "Classic Compact — Active Route + Jump")
@Composable
private fun ClassicCompactPreviewRoute() {
    LjTheme(guidedPath = GuidedPath.DEFAULT, darkTheme = true) {
        ClassicCompactPreviewContent(
            routeProgress = RouteProgress(current = 15, total = 28),
            showRouteJumpButtons = true,
            lockPosition = ClassicCompactLockPosition.JOYSTICK_CORNER,
        )
    }
}

@Preview(name = "Classic Compact — Minimized")
@Composable
private fun ClassicCompactPreviewMinimized() {
    LjTheme(guidedPath = GuidedPath.DEFAULT, darkTheme = true) {
        ClassicCompactPreviewContent(
            mode = ClassicCompactMode.MINIMIZED,
            routeProgress = RouteProgress(current = 4, total = 10),
        )
    }
}

@Composable
private fun ClassicCompactPreviewContent(
    routeProgress: RouteProgress?,
    mode: ClassicCompactMode = ClassicCompactMode.COMPACT,
    showRouteJumpButtons: Boolean = false,
    lockPosition: ClassicCompactLockPosition = ClassicCompactLockPosition.BOTTOM_BAR,
) {
    val movement =
        if (routeProgress != null) {
            MovementState.Running(ActiveMode.ROUTE_REPLAY)
        } else {
            MovementState.Manual(MockMode.TELEPORT)
        }
    ClassicCompactOverlay(
        mode = mode,
        features = AppFeature.DEFAULT_ORDER.filter { it in AppFeature.DEFAULT_WIDGET_ENABLED },
        activeProfileId = AppConstants.ProfileConstants.PROFILE_ID_WALK,
        activeSpeedMps = AppConstants.ProfileConstants.WALK_SPEED_MPS,
        speedUnit = SpeedUnit.KMH,
        lockPosition = lockPosition,
        joystickLocked = false,
        joystickMoving = false,
        joystickInputIgnored = routeProgress != null,
        spoofingActive = true,
        routeControls =
            RouteControlsState(
                expanded = false,
                movement = movement,
                hideTeleportFeatures = false,
                showRouteJumpButtons = showRouteJumpButtons,
                onIconClick = {},
                onPauseResume = {},
                onStop = {},
                onJumpNext = {},
                onJumpPrevious = {},
            ),
        roamingControls = RoamingControlsState(false, MovementState.Manual(MockMode.TELEPORT), {}, {}, {}),
        hasPendingCompletion = false,
        sections = emptyList(),
        joystickCallbacks = ClassicCompactJoystickCallbacks({}, {}, { true }, {}),
        onSelectSpeedProfile = {},
        onOpenRoutesPicker = {},
        onFeatureClicked = {},
        onToggleMenu = {},
        onResumeSpoofing = {},
        onDragStart = { _, _ -> },
        onDragMove = { _, _ -> },
        routeProgress = routeProgress,
        padContent = { mod ->
            Box(
                modifier =
                    mod
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
            )
        },
    )
}
