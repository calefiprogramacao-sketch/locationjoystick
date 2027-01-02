package com.locationjoystick.feature.widget.impl

import android.content.Intent
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntRect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.common.util.etaSeconds
import com.locationjoystick.core.data.CaptureCoordinatesRepository
import com.locationjoystick.core.data.FavoriteRepository
import com.locationjoystick.core.data.LocationRepository
import com.locationjoystick.core.data.RouteRepository
import com.locationjoystick.core.data.SettingsRepository
import com.locationjoystick.core.designsystem.LjTheme
import com.locationjoystick.core.location.AutoFitCoordinator
import com.locationjoystick.core.location.MapController
import com.locationjoystick.core.location.MockLocationService
import com.locationjoystick.core.location.ScreenCaptureSource
import com.locationjoystick.core.location.mockMode
import com.locationjoystick.core.model.AppFeature
import com.locationjoystick.core.model.ClassicCompactLockPosition
import com.locationjoystick.core.model.FavoriteLocation
import com.locationjoystick.core.model.GuidedPath
import com.locationjoystick.core.model.JoystickStyle
import com.locationjoystick.core.model.LatLng
import com.locationjoystick.core.model.MockLocationState
import com.locationjoystick.core.model.MockMode
import com.locationjoystick.core.model.MovementState
import com.locationjoystick.core.model.OverlayPosition
import com.locationjoystick.core.model.RoamingDefaults
import com.locationjoystick.core.model.RouteStartConfig
import com.locationjoystick.core.model.SpeedUnit
import com.locationjoystick.core.model.ThemeMode
import com.locationjoystick.core.model.isPaused
import com.locationjoystick.core.model.isRoutePlaying
import com.locationjoystick.core.model.shouldIgnoreJoystickInput
import com.locationjoystick.core.overlay.OverlayService
import com.locationjoystick.core.overlay.OverlayServiceHelper
import com.locationjoystick.feature.joystick.impl.JoystickOverlayService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import android.view.WindowManager as AndroidWindowManager

/** Where the window and the finger were when a drag began. */
private data class WindowDrag(
    val window: OverlayPosition,
    val rawX: Float,
    val rawY: Float,
)

/** Keys for the panel's independent expand/collapse StateFlows, held by [PanelExpandFlows]. */
private enum class PanelExpandKey { ROUTE, ROAMING, ALTITUDE }

/**
 * Holds one collapsed/expanded [MutableStateFlow] per [PanelExpandKey], replacing five
 * near-identical fields that each tracked one panel section's expand state independently.
 */
private class PanelExpandFlows {
    private val flows: Map<PanelExpandKey, MutableStateFlow<Boolean>> =
        PanelExpandKey.entries.associateWith { MutableStateFlow(false) }

    fun flow(key: PanelExpandKey): StateFlow<Boolean> = flows.getValue(key)

    fun toggle(key: PanelExpandKey) {
        val f = flows.getValue(key)
        f.value = !f.value
    }

    fun collapse(key: PanelExpandKey) {
        flows.getValue(key).value = false
    }

    fun collapseAll() {
        flows.values.forEach { it.value = false }
    }
}

/**
 * Floating widget overlay service.
 *
 * Displays a compact FAB that expands to a panel with quick-access controls:
 * - Joystick toggle and lock
 * - Routes list with replay controls
 * - Favorites list with teleport buttons
 * - Speed profile switcher
 *
 * The widget is configured via [AppFeature] items stored in DataStore.
 * Each feature can be enabled/disabled independently in Settings.
 *
 * Lifecycle:
 * - Starts collapsed (FAB only)
 * - Tap expands to full panel
 * - Drag to reposition (persisted via WindowManager params)
 *
 * Requires SYSTEM_ALERT_WINDOW permission (enforced by [OverlayService]).
 *
 * @see AppFeature for available features
 * @see SettingsRepository.getWidgetFeatures for configuration
 */
@AndroidEntryPoint
class FloatingWidgetService :
    OverlayService(),
    LifecycleOwner,
    SavedStateRegistryOwner {
    companion object {
        private const val TAG = "FloatingWidgetService"
        private const val PLACEMENT_SAVE_DELAY_MS = 300L
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val exceptionHandler =
        CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "FloatingWidgetService coroutine crashed", throwable)
        }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main + exceptionHandler)
    private val overlayHelper = OverlayServiceHelper(TAG)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    @Inject lateinit var locationRepository: LocationRepository

    @Inject lateinit var settingsRepository: SettingsRepository

    @Inject lateinit var mapController: MapController

    @Inject lateinit var screenCaptureSource: ScreenCaptureSource

    @Inject lateinit var autoFit: AutoFitCoordinator

    @Inject lateinit var captureCoordinatesRepository: CaptureCoordinatesRepository

    @Inject lateinit var favoriteRepository: FavoriteRepository

    @Inject lateinit var routeRepository: RouteRepository

    private var composeView: ComposeView? = null

    // Joystick state
    private val joystickVisibleFlow = MutableStateFlow(false)
    private val joystickLockedFlow = MutableStateFlow(false)
    private val activeProfileIdFlow = MutableStateFlow("walk")
    private val activeSpeedMpsFlow = MutableStateFlow(AppConstants.ProfileConstants.WALK_SPEED_MPS)

    // The bar reads the published state so a follower's bar shows the leader's activity.
    private val barMovement by lazy { mapController.sharedState.map { it.movement }.distinctUntilChanged() }
    private val barMockLocationState by lazy { mapController.sharedState.map { it.mockLocationState }.distinctUntilChanged() }
    private val barRouteProgress by lazy { mapController.sharedState.map { it.routeProgress }.distinctUntilChanged() }
    private val barEtaSeconds by lazy {
        combine(locationRepository.remainingMeters, locationRepository.reportedSpeedMps, ::etaSeconds).distinctUntilChanged()
    }
    private val profilesFlow = MutableStateFlow<List<com.locationjoystick.core.model.SpeedProfile>>(emptyList())

    // One expand/collapse StateFlow per panel section (route, roaming, paste/capture,
    // altitude override), keyed by PanelExpandKey.
    private val panelExpand = PanelExpandFlows()

    // Master panel expand/collapse (standard widget mode)
    private val isPanelExpandedFlow = MutableStateFlow(false)

    // What the window shows and where. Null until the stored placement is read: the overlay stays empty
    // until then, so it never flashes at the wrong size or place.
    private val windowStateFlow = MutableStateFlow<WidgetWindowState?>(null)

    // Red dot badge — set when a route/walk completes, cleared when panel is opened
    private val pendingCompletionFlow = MutableStateFlow(false)

    private var windowDrag: WindowDrag? = null

    // The window may not be where windowStateFlow wants it. Checked before each draw, because asking the
    // system for the screen bounds on every frame is not free.
    private var placementStale = false

    // The mode of the content on screen. It trails windowStateFlow until the next recomposition.
    private var shownMode: ClassicCompactMode? = null

    // Catches a resize that settleWindow did not see. Skips the draw after a move, so no frame shows the old place.
    private val placeBeforeDraw = ViewTreeObserver.OnPreDrawListener { !(placementStale && placeWindow()) }

    private lateinit var serviceBinder: WidgetServiceBinder
    private lateinit var panelPresenter: WidgetPanelPresenter
    private lateinit var tapToWalk: TapToWalkController

    private val mockLocationService: MockLocationService?
        get() = serviceBinder.mockLocationService

    private val joystickService: JoystickOverlayService?
        get() = serviceBinder.joystickService

    override fun onCreate() {
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        super.onCreate()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        overlayHelper.registerOverlayVisibilityReceiver(this, this)
        serviceBinder =
            WidgetServiceBinder(
                context = this,
                serviceScope = serviceScope,
                overlayHelper = overlayHelper,
                joystickVisibleFlow = joystickVisibleFlow,
                joystickLockedFlow = joystickLockedFlow,
            )
        panelPresenter =
            WidgetPanelPresenter(
                context = this,
                windowManager = windowManager,
                lifecycleOwner = this,
                savedStateRegistryOwner = this,
                serviceScope = serviceScope,
                mapController = mapController,
                callbacks = panelCallbacks,
                settingsRepository = settingsRepository,
                captureRepository = captureCoordinatesRepository,
                favoriteRepository = favoriteRepository,
                routeRepository = routeRepository,
                walkAiming = autoFit.aiming,
            )
        tapToWalk =
            TapToWalkController(
                context = this,
                windowManager = windowManager,
                lifecycleOwner = this,
                savedStateRegistryOwner = this,
                scope = lifecycleScope,
                settingsRepository = settingsRepository,
                locationRepository = locationRepository,
                mapController = mapController,
                walkFit = autoFit.walkFit,
                onWalkStart = autoFit::startWalk,
                onShowDisclosure = ::showAccessibilityDisclosure,
            )
        serviceBinder.bind()
        if (isSpoofingActive()) {
            serviceBinder.bindJoystick()
        }
        lifecycleScope.launch {
            locationRepository.mockLocationState.collect { state ->
                when (state) {
                    MockLocationState.IDLE, MockLocationState.ERROR -> {
                        serviceBinder.unbindJoystick()
                        panelPresenter.hidePanelView()
                        tapToWalk.dismiss()
                        panelExpand.collapseAll()
                        transitionClassicMode { it.closeMenu() }
                    }

                    MockLocationState.RUNNING, MockLocationState.PAUSED -> {
                        serviceBinder.bindJoystick()
                    }
                }
            }
        }
        lifecycleScope.launch {
            settingsRepository.getActiveSpeedProfile().collect { profile ->
                activeProfileIdFlow.value = profile.id
                activeSpeedMpsFlow.value = profile.speedMetersPerSecond
            }
        }
        lifecycleScope.launch {
            settingsRepository.getEnabledSpeedProfiles().collect { profiles ->
                profilesFlow.value = profiles
            }
        }
        lifecycleScope.launch {
            windowStateFlow.filterNotNull().map { it.toPlacement() }.distinctUntilChanged().collectLatest { placement ->
                // A drag changes the position many times a second. Store only where it ends.
                delay(PLACEMENT_SAVE_DELAY_MS)
                settingsRepository.setWidgetPlacement(placement)
            }
        }
        lifecycleScope.launch {
            windowStateFlow.value = settingsRepository.getWidgetPlacement().first().toWindowState(defaultPosition())
            settingsRepository.getJoystickStyle().distinctUntilChanged().collect { style ->
                if (style == JoystickStyle.CLASSIC_COMPACT) {
                    isPanelExpandedFlow.value = false
                    joystickService?.hideJoystick()
                }
                panelExpand.collapseAll()
            }
        }
        lifecycleScope.launch {
            mapController.sharedState.map { it.mockMode }.distinctUntilChanged().collect { mode ->
                if (!routeControlsActive(mode)) panelExpand.collapse(PanelExpandKey.ROUTE)
                if (mode != MockMode.ROAMING) panelExpand.collapse(PanelExpandKey.ROAMING)
            }
        }
        lifecycleScope.launch {
            mapController.routingErrors.collect { msg ->
                Toast.makeText(this@FloatingWidgetService, msg, Toast.LENGTH_SHORT).show()
            }
        }
        lifecycleScope.launch {
            mapController.leaderUnavailableEvents.collect {
                Toast.makeText(this@FloatingWidgetService, R.string.classic_compact_leader_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
        lifecycleScope.launch {
            mapController.completionMessages.collect {
                pendingCompletionFlow.value = true
            }
        }
        // The FAB overlay window is FLAG_NOT_FOCUSABLE by design (never steal keyboard focus
        // from the foreground app), but that also blocks the altitude override field from ever
        // taking IME focus — so no keyboard appears and the field can't actually be typed into.
        // Borrow focus only while that field is expanded, per the same fix already applied to
        // the map panel's search field (mapPanelLayoutParams).
        lifecycleScope.launch {
            panelExpand.flow(PanelExpandKey.ALTITUDE).collect { expanded -> setOverlayFocusable(expanded) }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        mapController.stopWalk()
        serviceScope.cancel()
        panelPresenter.hidePanelView()
        tapToWalk.dismiss()
        // Tear down the FAB composition so the Recomposer and any captured state holders are
        // released. The base OverlayService.onDestroy() removes the view from the WindowManager.
        composeView?.disposeComposition()
        composeView = null
        overlayHelper.cleanupOverlayBindings(this)
        serviceBinder.unbind()
        super.onDestroy()
    }

    private fun defaultPosition(): OverlayPosition {
        val insets = safeOverlayInsets()
        val (_, screenH) = screenSize()
        return OverlayPosition(insets.left, (screenH * 0.4f).toInt().coerceAtLeast(insets.top))
    }

    override fun getWindowManagerParams(view: View): AndroidWindowManager.LayoutParams {
        val position = windowStateFlow.value?.windowPosition ?: defaultPosition()
        return AndroidWindowManager
            .LayoutParams(
                AndroidWindowManager.LayoutParams.WRAP_CONTENT,
                AndroidWindowManager.LayoutParams.WRAP_CONTENT,
                AndroidWindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                AndroidWindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    AndroidWindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                android.graphics.PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.START or Gravity.TOP
                x = position.x
                y = position.y
            }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        placeWindow()
        panelPresenter.onScreenSizeChanged()
    }

    override fun createOverlayView(): View {
        val view =
            ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@FloatingWidgetService)
                setViewTreeSavedStateRegistryOwner(this@FloatingWidgetService)
                addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                    val widthChanged = (right - left) != (oldRight - oldLeft)
                    val heightChanged = (bottom - top) != (oldBottom - oldTop)
                    if (widthChanged || heightChanged) placementStale = true
                }
                addOnAttachStateChangeListener(
                    object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnPreDrawListener(placeBeforeDraw)

                        override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnPreDrawListener(placeBeforeDraw)
                    },
                )
            }
        composeView = view

        view.setContent {
            val features by settingsRepository.getWidgetFeatures().collectAsStateWithLifecycle(initialValue = emptyList())
            val joystickStyle by settingsRepository.getJoystickStyle().collectAsStateWithLifecycle(initialValue = null)
            val classicCompactScalePct by settingsRepository.getClassicCompactScalePct().collectAsStateWithLifecycle(
                initialValue = AppConstants.JoystickConstants.CLASSIC_COMPACT_SCALE_PCT_DEFAULT,
            )
            val buttonTransparencyPct by settingsRepository.getButtonTransparencyPct().collectAsStateWithLifecycle(
                initialValue = AppConstants.JoystickConstants.BUTTON_TRANSPARENCY_PCT_DEFAULT,
            )
            val classicCompactLockPosition by settingsRepository.getClassicCompactLockPosition().collectAsStateWithLifecycle(
                initialValue = ClassicCompactLockPosition.BOTTOM_BAR,
            )
            val speedUnit by settingsRepository.getSpeedUnit().collectAsStateWithLifecycle(
                initialValue = SpeedUnit.KMH,
            )
            val windowState by windowStateFlow.collectAsStateWithLifecycle()
            val joystickLocked by joystickLockedFlow.collectAsStateWithLifecycle()
            val activeProfileId by activeProfileIdFlow.collectAsStateWithLifecycle()
            val activeSpeedMps by activeSpeedMpsFlow.collectAsStateWithLifecycle()
            val sharedState by mapController.sharedState.collectAsStateWithLifecycle()
            val activeRouteId by locationRepository.activeRouteId.collectAsStateWithLifecycle()
            val localRouteProgress by locationRepository.routeProgress.collectAsStateWithLifecycle()
            val movement by barMovement.collectAsStateWithLifecycle(initialValue = MovementState.Manual(MockMode.TELEPORT))
            val currentMode = movement.mode
            val mockLocationState by barMockLocationState.collectAsStateWithLifecycle(initialValue = MockLocationState.IDLE)
            val routeExpanded by panelExpand.flow(PanelExpandKey.ROUTE).collectAsStateWithLifecycle()
            val roamingExpanded by panelExpand.flow(PanelExpandKey.ROAMING).collectAsStateWithLifecycle()
            val isPanelExpanded by isPanelExpandedFlow.collectAsStateWithLifecycle()
            val hasPendingCompletion by pendingCompletionFlow.collectAsStateWithLifecycle()
            val isTapToWalkEnabled by tapToWalk.visible.collectAsStateWithLifecycle(initialValue = false)
            val isTapToWalkActive by tapToWalk.isActive.collectAsStateWithLifecycle()
            val hideTeleportFeatures by settingsRepository.getHideTeleportFeatures().collectAsStateWithLifecycle(initialValue = false)
            val jumpOrigin by settingsRepository.getJumpOrigin().collectAsStateWithLifecycle(initialValue = null)
            val offersLeaderJump by mapController.offersLeaderJump.collectAsStateWithLifecycle(initialValue = false)
            val showRouteJumpButtons by settingsRepository.getShowRouteJumpButtons().collectAsStateWithLifecycle(
                initialValue = AppConstants.ProfileConstants.SHOW_ROUTE_JUMP_BUTTONS_DEFAULT,
            )
            val isAltitudeOverrideButtonVisible by
                settingsRepository.getAltitudeOverrideButtonEnabled().collectAsStateWithLifecycle(initialValue = false)
            val isPauseResumeButtonVisible by
                settingsRepository.getPauseResumeButtonEnabled().collectAsStateWithLifecycle(initialValue = false)
            val isAltitudeExpanded by panelExpand.flow(PanelExpandKey.ALTITUDE).collectAsStateWithLifecycle()
            val reportedAltitudeMeters by locationRepository.reportedAltitudeMeters.collectAsStateWithLifecycle(initialValue = null)
            val debugStatsEnabled by settingsRepository.getDebugStatsEnabled().collectAsStateWithLifecycle(initialValue = false)
            val debugStats by locationRepository.debugStats.collectAsStateWithLifecycle(initialValue = null)
            val reconnectStatus by screenCaptureSource.reconnectStatus.collectAsStateWithLifecycle()
            val reconnectEnabled by settingsRepository.getEffectiveReconnect().collectAsStateWithLifecycle(initialValue = false)
            val routeProgress by barRouteProgress.collectAsStateWithLifecycle(initialValue = null)
            val etaSeconds by barEtaSeconds.collectAsStateWithLifecycle(initialValue = null)

            val themeMode by settingsRepository.getThemeMode().collectAsStateWithLifecycle(
                initialValue = ThemeMode.DARK,
            )
            val guidedPath by settingsRepository.getGuidedPath().collectAsStateWithLifecycle(initialValue = GuidedPath.DEFAULT)
            val hideCooldownHints by settingsRepository.getHideCooldownHints().collectAsStateWithLifecycle(initialValue = false)
            LjTheme(guidedPath = guidedPath, darkTheme = themeMode == ThemeMode.DARK, hideCooldownHints = hideCooldownHints) {
                val routeControls =
                    RouteControlsState(
                        expanded = routeExpanded,
                        movement = movement,
                        hideTeleportFeatures = hideTeleportFeatures,
                        showRouteJumpButtons = showRouteJumpButtons,
                        onIconClick = { onRouteIconClicked() },
                        onPauseResume = { onRoutePauseResumeClicked() },
                        onStop = { onRouteStopClicked() },
                        onJumpNext = { mapController.jumpToNextWaypoint() },
                        onJumpPrevious = { mapController.jumpToPreviousWaypoint() },
                    )

                val roamingControls =
                    RoamingControlsState(
                        expanded = roamingExpanded,
                        movement = movement,
                        onIconClick = { onRoamingIconClicked() },
                        onPauseResume = { onRoamingPauseResumeClicked() },
                        onStop = { onRoamingStopClicked() },
                    )

                val masterToggle =
                    MasterToggleState(
                        spoofingActive = mockLocationState != MockLocationState.IDLE,
                        onToggle = {
                            if (!isPanelExpandedFlow.value) pendingCompletionFlow.value = false
                            isPanelExpandedFlow.value = !isPanelExpandedFlow.value
                        },
                    )

                val sections =
                    buildList {
                        if (isTapToWalkEnabled) {
                            add(
                                WidgetPanelSection
                                    .TapToWalk(active = isTapToWalkActive, onClick = {
                                        onTapToWalkClicked()
                                    }),
                            )
                        }
                        if (isAltitudeOverrideButtonVisible) {
                            add(
                                WidgetPanelSection.AltitudeOverride(
                                    expanded = isAltitudeExpanded,
                                    prefillMeters =
                                        reportedAltitudeMeters ?: AppConstants.RealismConstants.DEFAULT_ALTITUDE_METERS,
                                    onClick = { panelExpand.toggle(PanelExpandKey.ALTITUDE) },
                                    onConfirm = { onConfirmAltitude(it) },
                                ),
                            )
                        }
                        // Parked keeps it shown even if switched off meanwhile: it is the only way back.
                        if (isPauseResumeButtonVisible || !masterToggle.spoofingActive) {
                            add(
                                WidgetPanelSection.PauseResume(
                                    parked = !masterToggle.spoofingActive,
                                    onClick = {
                                        if (masterToggle.spoofingActive) parkSpoofingKeepWidget() else mapController.startSpoofing()
                                    },
                                ),
                            )
                        }
                    }

                val classicCompactMode = windowState?.mode ?: return@LjTheme
                // Every state that can resize the overlay is read in this scope, so this runs after each such change.
                SideEffect { settleWindow(classicCompactMode) }
                when (joystickStyle) {
                    null -> {}

                    JoystickStyle.FLOATING -> {
                        // Here and not where the style is read: the joystick must be gone, or it reports its place again.
                        DisposableEffect(Unit) {
                            transitionWindow { it.leftClassicCompact() }
                            onDispose {}
                        }
                        WidgetPanel(
                            features = features,
                            joystickLocked = joystickLocked,
                            joystickMoving = joystickMoving(currentMode),
                            activeProfileId = activeProfileId,
                            routeControls = routeControls,
                            roamingControls = roamingControls,
                            joystickInputIgnored = shouldIgnoreJoystickInput(movement),
                            roamingStartIgnored = isRoutePlaying(currentMode, mockLocationState),
                            isPanelExpanded = isPanelExpanded,
                            hasPendingCompletion = hasPendingCompletion,
                            masterToggle = masterToggle,
                            onFeatureClicked = { feature -> onFeatureButtonClicked(feature) },
                            sections = sections,
                            debugStats = if (debugStatsEnabled) debugStats else null,
                            reconnectStatus = reconnectStatus,
                            reconnectEnabled = reconnectEnabled,
                            routeProgress = routeProgress,
                            etaSeconds = etaSeconds,
                            onDragStart = ::startWindowDrag,
                            onDragMove = ::moveWindowDrag,
                            buttonTransparencyPct = buttonTransparencyPct,
                        )
                    }

                    JoystickStyle.CLASSIC_COMPACT -> {
                        val activeRouteWaypointCount =
                            activeRouteId?.let { id ->
                                sharedState.routes
                                    .firstOrNull { it.id == id }
                                    ?.waypoints
                                    ?.size
                            }
                        val classicRouteProgress =
                            resolveClassicCompactRouteProgress(
                                mode = currentMode,
                                routeProgress = routeProgress ?: localRouteProgress,
                                activeRouteWaypointCount = activeRouteWaypointCount,
                                routeTraceCount = sharedState.routeTrace?.size,
                            )
                        ClassicCompactOverlay(
                            mode = classicCompactMode,
                            features = features,
                            activeProfileId = activeProfileId,
                            activeSpeedMps = activeSpeedMps,
                            speedUnit = speedUnit,
                            lockPosition = classicCompactLockPosition,
                            joystickLocked = joystickLocked,
                            joystickMoving = joystickMoving(currentMode),
                            joystickInputIgnored = shouldIgnoreJoystickInput(movement),
                            spoofingActive = masterToggle.spoofingActive,
                            routeControls = routeControls,
                            roamingControls = roamingControls,
                            hasPendingCompletion = hasPendingCompletion,
                            sections = sections,
                            joystickCallbacks =
                                ClassicCompactJoystickCallbacks(
                                    onInputChanged = { input -> joystickService?.handleJoystickInput(input) },
                                    onReleased = { joystickService?.handleJoystickReleased() },
                                    shouldResetOnRelease = { !joystickLockedFlow.value },
                                    onToggleLock = { toggleClassicCompactLock() },
                                    heldInput = { joystickService?.heldInput },
                                ),
                            onSelectSpeedProfile = { profileId -> selectSpeedProfile(profileId) },
                            onOpenRoutesPicker = {
                                if (isSpoofingActive()) {
                                    pendingCompletionFlow.value = false
                                    panelExpand.collapseAll()
                                    transitionClassicMode { it.closeMenu() }
                                    panelPresenter.showRoutesFloatingView()
                                }
                            },
                            onFeatureClicked = { feature -> onClassicFeatureClicked(feature) },
                            onToggleMenu = {
                                if (windowStateFlow.value?.mode == ClassicCompactMode.MENU_OPEN) {
                                    panelExpand.collapseAll()
                                }
                                transitionClassicMode { it.toggleMenu() }
                            },
                            onMinimize = {
                                panelExpand.collapseAll()
                                transitionClassicMode { it.minimize() }
                            },
                            onExpand = { transitionClassicMode { it.expand() } },
                            onShrinkToBubble = ::shrinkToBubble,
                            onOpenBubble = ::openBubble,
                            onResumeSpoofing = { mapController.startSpoofing() },
                            onGoBack = jumpOrigin?.let { origin -> { mapController.teleportTo(origin) } },
                            onJumpToLeader = if (offersLeaderJump) ({ mapController.jumpToLeader() }) else null,
                            onDragStart = ::startWindowDrag,
                            onDragMove = ::moveWindowDrag,
                            onPadPlaced = { pad -> transitionWindow { it.padDrawnAt(OverlayPosition(pad.x, pad.y)) } },
                            scalePct = classicCompactScalePct,
                            buttonTransparencyPct = buttonTransparencyPct,
                            debugStats = if (debugStatsEnabled) debugStats else null,
                            reconnectStatus = reconnectStatus,
                            reconnectEnabled = reconnectEnabled,
                            routeProgress = classicRouteProgress,
                            etaSeconds = etaSeconds,
                        )
                    }
                }
            }
        }

        return view
    }

    private fun parkSpoofingKeepWidget() {
        // Unbind before the mock-GPS service stops the joystick, otherwise BIND_AUTO_CREATE
        // would restart the overlay while the widget stays on screen.
        serviceBinder.unbindJoystick()
        panelPresenter.hidePanelView()
        tapToWalk.dismiss()
        mapController.parkSpoofingKeepWidget()
    }

    private fun isSpoofingActive(): Boolean {
        val state = locationRepository.mockLocationState.value
        return state != MockLocationState.IDLE && state != MockLocationState.ERROR
    }

    private fun onFeatureButtonClicked(feature: AppFeature) {
        if (!isSpoofingActive()) return
        when (feature) {
            AppFeature.JOYSTICK_TOGGLE -> {
                toggleJoystick()
            }

            AppFeature.JOYSTICK_LOCK -> {
                toggleJoystickLock()
            }

            AppFeature.ROUTES -> {
                onRouteIconClicked()
            }

            AppFeature.FAVORITES -> {
                panelPresenter.showFavoritesFloatingView()
            }

            AppFeature.SPEED_CYCLE -> {
                cycleSpeedProfile()
            }

            AppFeature.MAP_FLOATING -> {
                panelPresenter.showMapFloatingView()
            }

            AppFeature.PASTE_COORDINATES -> {
                panelPresenter.showPasteCoordinatesFloatingView()
            }

            AppFeature.ROAMING -> {
                onRoamingIconClicked()
            }

            AppFeature.CAPTURE_COORDINATES -> {
                openAppScreen(AppConstants.ServiceConstants.EXTRA_NAVIGATE_TO_CAPTURE)
            }

            AppFeature.GROUP_SYNC -> {
                openAppScreen(AppConstants.ServiceConstants.EXTRA_NAVIGATE_TO_GROUP)
            }

            AppFeature.SEARCH, AppFeature.DRAW_LINE -> {}
        }
    }

    private fun transitionWindow(next: (WidgetWindowState) -> WidgetWindowState?) {
        val before = windowStateFlow.value?.windowPosition
        windowStateFlow.update { current ->
            current?.let(next) ?: current.also { Log.w(TAG, "ignored widget window transition from ${it?.mode}") }
        }
        if (windowStateFlow.value?.windowPosition != before) placementStale = true
    }

    /**
     * Runs after the content changed and before Android lays out the frame. It finds the new size early, so the
     * window gets its new size and place together and never shows one without the other.
     */
    private fun settleWindow(mode: ClassicCompactMode) {
        shownMode = mode
        val view = overlayView ?: return
        if (!view.isAttachedToWindow) return
        if (view.isLayoutRequested) {
            val (screenWidth, screenHeight) = screenSize()
            view.layOutEarly(screenWidth, screenHeight)
        }
        if (placementStale) placeWindow()
    }

    private fun placeWindow(): Boolean {
        val state = windowStateFlow.value ?: return false
        // The next size is decided but not drawn. A move now would show the old content at the new place.
        if (state.mode != shownMode) return false
        placementStale = false
        return updateOverlayPosition(state.windowPosition.x, state.windowPosition.y)
    }

    private fun transitionClassicMode(next: (ClassicCompactMode) -> ClassicCompactMode?) =
        transitionWindow { state -> next(state.mode)?.let { state.copy(mode = it) } }

    private fun currentWindowPosition(): OverlayPosition? = currentParams?.let { OverlayPosition(it.x, it.y) }

    private fun startWindowDrag(
        rawX: Float,
        rawY: Float,
    ) {
        windowDrag = currentWindowPosition()?.let { WindowDrag(it, rawX, rawY) }
    }

    private fun moveWindowDrag(
        rawX: Float,
        rawY: Float,
    ) {
        val drag = windowDrag ?: return
        val from = currentWindowPosition() ?: return
        updateOverlayPosition(drag.window.x + (rawX - drag.rawX).toInt(), drag.window.y + (rawY - drag.rawY).toInt())
        val to = currentWindowPosition() ?: return
        transitionWindow { it.dragged(from, to) }
        placementStale = false
    }

    private fun shrinkToBubble(bubbleInWindow: IntRect) {
        val window = currentWindowPosition() ?: return
        panelExpand.collapseAll()
        transitionWindow { it.shrunkToBubble(window, OverlayPosition(bubbleInWindow.left, bubbleInWindow.top)) }
    }

    private fun openBubble() {
        pendingCompletionFlow.value = false
        transitionClassicMode { it.openBubble() }
    }

    private fun onClassicFeatureClicked(feature: AppFeature) {
        if (feature != AppFeature.ROUTES && feature != AppFeature.ROAMING) {
            panelExpand.collapseAll()
            transitionClassicMode { it.closeMenu() }
        }
        onFeatureButtonClicked(feature)
    }

    private fun selectSpeedProfile(profileId: String) {
        if (!isSpoofingActive()) return
        serviceScope.launch { settingsRepository.setActiveProfileId(profileId) }
        Log.d(TAG, "Selected speed profile: $profileId")
    }

    private fun toggleClassicCompactLock() {
        if (!isSpoofingActive()) return
        val svc = joystickService ?: return
        try {
            val nextLocked = !svc.isLocked.value
            svc.setIsLocked(nextLocked)
            joystickLockedFlow.value = nextLocked
            Log.d(TAG, "Toggled classic compact joystick lock to: $nextLocked")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle classic compact lock", e)
        }
    }

    private fun openAppScreen(navigateExtra: String) {
        isPanelExpandedFlow.value = false
        transitionClassicMode { it.closeMenu() }
        panelPresenter.hidePanelView()
        try {
            startActivity(
                Intent().apply {
                    setClassName(packageName, "com.locationjoystick.app.MainActivity")
                    putExtra(navigateExtra, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open the app with $navigateExtra", e)
        }
    }

    private fun onRoamingIconClicked() {
        if (!isSpoofingActive()) return
        if (mapController.sharedState.value.mockMode == MockMode.ROAMING) {
            panelExpand.toggle(PanelExpandKey.ROAMING)
        } else {
            transitionClassicMode { it.closeMenu() }
            panelPresenter.showRoamingFloatingView()
        }
    }

    private fun onRoamingPauseResumeClicked() {
        if (mapController.sharedState.value.movement
                .isPaused(MockMode.ROAMING)
        ) {
            mapController.resumeRoaming()
        } else {
            mapController.pauseRoaming()
        }
    }

    private fun onRoamingStopClicked() {
        panelExpand.collapse(PanelExpandKey.ROAMING)
        mapController.stopRoaming()
    }

    private fun onTapToWalkClicked() {
        if (!isSpoofingActive()) return
        transitionClassicMode { it.closeMenu() }
        tapToWalk.onClicked()
    }

    private fun showAccessibilityDisclosure() {
        panelPresenter.hidePanelView()
        isPanelExpandedFlow.value = false
        try {
            startActivity(
                Intent().apply {
                    setClassName(packageName, "com.locationjoystick.app.MainActivity")
                    putExtra(AppConstants.ServiceConstants.EXTRA_SHOW_ACCESSIBILITY_DISCLOSURE, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open accessibility disclosure", e)
        }
    }

    private fun onRouteIconClicked() {
        if (!isSpoofingActive()) return
        val mode = mapController.sharedState.value.mockMode
        if (routeControlsActive(mode)) {
            panelExpand.toggle(PanelExpandKey.ROUTE)
        } else {
            transitionClassicMode { it.closeMenu() }
            panelPresenter.showRoutesFloatingView()
        }
    }

    private fun onRoutePauseResumeClicked() {
        when (mapController.sharedState.value.mockMode) {
            MockMode.WALK_TO -> {
                if (mapController.sharedState.value.movement.isPaused(
                        MockMode.WALK_TO,
                    )
                ) {
                    mapController.resumeWalk()
                } else {
                    mapController.pauseWalk()
                }
            }

            MockMode.ROUTE_REPLAY -> {
                if (mapController.sharedState.value.mockLocationState == MockLocationState.PAUSED) {
                    mapController.resumeRouteReplay()
                } else {
                    mapController.pauseRouteReplay()
                }
            }

            else -> {}
        }
    }

    private fun onRouteStopClicked() {
        panelExpand.collapse(PanelExpandKey.ROUTE)
        when (mapController.sharedState.value.mockMode) {
            MockMode.WALK_TO -> mapController.stopWalk()
            else -> mapController.stopRouteReplay()
        }
    }

    private fun onConfirmAltitude(meters: Double) {
        lifecycleScope.launch { settingsRepository.setBaseAltitudeOverride(meters) }
        panelExpand.collapse(PanelExpandKey.ALTITUDE)
    }

    private fun setOverlayFocusable(focusable: Boolean) {
        val params = currentParams ?: return
        val view = overlayView ?: return
        params.flags =
            if (focusable) {
                params.flags and AndroidWindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            } else {
                params.flags or AndroidWindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
        if (view.isAttachedToWindow) {
            try {
                windowManager.updateViewLayout(view, params)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update overlay focusability", e)
            }
        }
    }

    private fun toggleJoystick() {
        val svc = joystickService
        if (svc == null) {
            Log.w(TAG, "Joystick overlay not bound — starting it shown")
            startJoystickOverlayShown()
            return
        }
        try {
            if (widgetJoystickEyeShowsOverlay(svc.isOverlayVisible)) {
                svc.showJoystick()
            } else {
                svc.hideJoystick()
            }
            joystickVisibleFlow.value = svc.isOverlayVisible
            Log.d(TAG, "Toggled joystick overlay visibility to: ${svc.isOverlayVisible}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle joystick overlay", e)
        }
    }

    private fun startJoystickOverlayShown() {
        val intent =
            Intent().apply {
                setClassName(packageName, AppConstants.ServiceConstants.JOYSTICK_SERVICE_CLASS)
                putExtra(AppConstants.ServiceConstants.EXTRA_SHOW_OVERLAY, true)
            }
        try {
            startService(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start joystick overlay", e)
        }
    }

    private fun toggleJoystickLock() {
        val svc = joystickService
        if (svc != null) {
            try {
                val result = widgetJoystickLockResult(svc.isOverlayVisible, svc.isLocked.value)
                if (result.showOverlay) {
                    svc.showJoystick()
                }
                svc.setIsLocked(result.locked)
                joystickLockedFlow.value = result.locked
                Log.d(TAG, "Toggled joystick lock to: ${result.locked}")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to toggle lock", e)
            }
        } else {
            Log.w(TAG, "Joystick overlay not bound — starting it shown")
            startJoystickOverlayShown()
        }
    }

    private fun cycleSpeedProfile() {
        val profiles = profilesFlow.value
        if (profiles.isEmpty()) {
            Log.w(TAG, "cycleSpeedProfile: no profiles available, skipping")
            return
        }
        val activeId = activeProfileIdFlow.value
        val currentIndex = profiles.indexOfFirst { it.id == activeId }
        if (currentIndex == -1) {
            Log.w(TAG, "cycleSpeedProfile: active profile not found in list, resetting to first")
        }
        val nextIndex = (currentIndex + 1) % profiles.size
        serviceScope.launch { settingsRepository.setActiveProfileId(profiles[nextIndex].id) }
        Log.d(TAG, "Cycled speed profile to: ${profiles[nextIndex].id}")
    }

    private val panelCallbacks =
        object : WidgetPanelPresenter.Callbacks {
            override fun teleportToFavorite(favorite: FavoriteLocation) = mapController.teleportTo(favorite.position)

            override fun startWalkToFavorite(favorite: FavoriteLocation) = mapController.walkTo(favorite.position)

            override fun startWalkViaRoadsToFavorite(favorite: FavoriteLocation) = mapController.walkViaRoads(favorite.position)

            override fun startRouteReplayWithMode(
                routeId: String,
                config: RouteStartConfig,
            ) = mapController.startRouteReplay(routeId, config)

            override fun teleport(pos: LatLng) = mapController.teleportTo(pos)

            override fun walkTo(pos: LatLng) = mapController.walkTo(pos)

            override fun walkViaRoads(pos: LatLng) = mapController.walkViaRoads(pos)

            override fun stopRouteAndTeleport(pos: LatLng) = mapController.stopRouteAndTeleport(pos)

            override fun stopRouteAndWalkTo(pos: LatLng) {
                mapController.stopRouteOnly()
                mapController.walkTo(pos)
            }

            override fun finishRouteAndWalkTo(pos: LatLng) = mapController.appendWaypointToRoute(pos)

            override fun addEphemeralWaypoint(
                pos: LatLng,
                followRoads: Boolean,
            ) = mapController.addEphemeralWaypoint(pos, followRoads)

            override fun startRoamingWith(
                defaults: RoamingDefaults,
                plannedWaypoints: List<LatLng>?,
            ) {
                val pos =
                    mapController.sharedState.value.currentPosition ?: run {
                        Log.w(TAG, "Cannot start roaming: no current position")
                        return
                    }
                mapController.startRoaming(defaults, pos, plannedWaypoints)
            }

            override fun openGroupSync() = openAppScreen(AppConstants.ServiceConstants.EXTRA_NAVIGATE_TO_GROUP)

            override fun saveCurrentLocation(name: String) = mapController.saveCurrentLocation(name)

            override fun saveFavorite(
                name: String,
                position: LatLng,
            ) = mapController.saveFavorite(name, position)
        }
}
