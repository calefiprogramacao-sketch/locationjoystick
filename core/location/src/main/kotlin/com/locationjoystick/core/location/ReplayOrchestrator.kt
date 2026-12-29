package com.locationjoystick.core.location

import android.content.Context
import android.util.Log
import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.common.util.BearingTracker
import com.locationjoystick.core.common.util.buildPlantingReplayPath
import com.locationjoystick.core.common.util.haversineDistance
import com.locationjoystick.core.common.util.plantingRings
import com.locationjoystick.core.common.util.stitchRingsWithConnectorsAndBoundaries
import com.locationjoystick.core.common.util.stitchRingsWithoutConnectors
import com.locationjoystick.core.data.LocationRepository
import com.locationjoystick.core.data.RoamingRepository
import com.locationjoystick.core.data.RouteRepository
import com.locationjoystick.core.data.SpoofingEvent
import com.locationjoystick.core.data.WalkToEngine
import com.locationjoystick.core.model.CompletionKind
import com.locationjoystick.core.model.LatLng
import com.locationjoystick.core.model.LoopMode
import com.locationjoystick.core.model.MockLocationState
import com.locationjoystick.core.model.MockMode
import com.locationjoystick.core.model.RoamEndReason
import com.locationjoystick.core.model.RouteEndReason
import com.locationjoystick.core.model.RouteStartConfig
import com.locationjoystick.core.model.RouteType
import com.locationjoystick.core.model.Waypoint
import com.locationjoystick.core.routing.OsrmClient
import com.locationjoystick.core.routing.OsrmFailureReason
import com.locationjoystick.core.routing.RouteReplayEngine
import com.locationjoystick.core.routing.RouteReplayer
import com.locationjoystick.core.routing.RoutingErrorReporter
import com.locationjoystick.core.routing.TeleportRouteEngine
import com.locationjoystick.core.routing.osrmFailureMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "ReplayOrchestrator"

/**
 * Owns all route-replay and walk-to orchestration logic extracted from [MockLocationService].
 *
 * `followRoadsToStart` governs every leg between the route's own saved waypoints during
 * replay (see [expandWaypointsForFollowRoads]). When planting is on, those legs are
 * replaced by geometric circles around each saved stop ([expandWaypointsForPlanting]);
 * Follow roads then only applies to the connectors between rings. When teleport-between-waypoints
 * is also on, those connectors are skipped: each circle is walked fully, then replay hops to
 * the start of the next circle (the same snap as skip-to-next-stop). Planting always
 * loops (last ring back to the first ring's start) until the user stops replay.
 * The pre-replay
 * approach to the first waypoint is separate: [teleportToStart] snaps
 * there instantly; when false, the same flag also chooses a road-following walk vs a
 * straight walk.
 *
 * Communicates back to the service via lambdas:
 * - [onSpoofingEvent]: sends a transition to the repository's spoofing state machine
 * - [onPositionChange]: updates `currentLat` / `currentLon` @Volatile fields
 * - [onSpeedChange]: updates `currentSpeedMs` @Volatile field
 * - [pushLocationUpdate]: pushes a GPS tick via the test provider
 * - [startUpdateLoop]: restarts the idle update loop after replay ends
 */
internal class ReplayOrchestrator(
    private val context: Context,
    private val locationRepository: LocationRepository,
    private val routeRepository: RouteRepository,
    private val roamingRepository: RoamingRepository,
    private val routeReplayEngine: RouteReplayEngine,
    private val teleportRouteEngine: TeleportRouteEngine,
    private val walkToEngine: WalkToEngine,
    private val osrmClient: OsrmClient,
    private val routingErrorReporter: RoutingErrorReporter,
    private val scope: CoroutineScope,
    private val onSpoofingEvent: (SpoofingEvent) -> Boolean,
    private val onPositionChange: (lat: Double, lon: Double) -> Unit,
    private val onSpeedChange: (speedMs: Float) -> Unit,
    private val pushLocationUpdate: () -> Unit,
    private val startUpdateLoop: () -> Unit,
    private val stopUpdateLoop: () -> Unit = {},
    private val onTeleport: (prev: LatLng, pos: LatLng) -> Unit = { _, _ -> },
    private val plantingRadiusMeters: () -> Double = { AppConstants.RouteConstants.PLANTING_DEFAULT_RADIUS_METERS },
    private val planningTimeBudgetMs: Long = AppConstants.OsrmConstants.ROUTE_PLANNING_TIME_BUDGET_MS,
) {
    /** Tracks the active scope.launch job so new starts can cancel it before launching. */
    private var activeReplayJob: Job? = null

    /**
     * Which engine is driving the current replay. Set once in [handleStart]/[handleEphemeralStart],
     * read by every pause/resume/stop/jump lifecycle method so they don't need to know which
     * engine is actually running — replaces a repeated `if (isTeleportRouteActive) ... else ...`
     * at every call site.
     */
    @Volatile private var activeReplayer: RouteReplayer = routeReplayEngine

    private val lifecycle = ReplayStartLifecycle()

    private val bearingTracker = BearingTracker()

    @Volatile private var lastSpeedMs = 0f

    /**
     * Live target speed in m/s for the current replay lifecycle (planning, walk-to-start, engine
     * playback, and return-to-location). Updated by [updateSpeed] and [handleResume] so overlay
     * speed changes take effect immediately even before [routeReplayEngine] starts.
     */
    @Volatile private var activeReplaySpeedMs: Double = AppConstants.LocationConstants.DEFAULT_REPLAY_SPEED_MS

    /**
     * Cancels an in-flight [handleStart] / [handleEphemeralStart] immediately.
     *
     * Must run on the service's `onStartCommand` thread *before* `ACTION_UPDATE_POSITION`.
     * Follow-roads planning does not set [MockMode.ROUTE_REPLAY] until OSRM returns; a late
     * start would snap GPS back to the route after the user already teleported.
     */
    fun abortInFlightStart() {
        lifecycle.abort()
        activeReplayJob?.cancel()
    }

    fun handleStart(
        routeId: String,
        speedMs: Double,
        config: RouteStartConfig,
        returnPosition: LatLng? = null,
    ) {
        val previous = activeReplayJob
        val state = lifecycle.begin()
        val generation = state.generation
        activeReplaySpeedMs = speedMs
        activeReplayJob =
            scope.launch {
                previous?.cancelAndJoin()
                if (!isStartStillCurrent(generation)) return@launch
                routeReplayEngine.stop()
                teleportRouteEngine.stop()
                locationRepository.setRouteProgress(null)
                locationRepository.endRoute(RouteEndReason.REPLACED)
                val route = routeRepository.getRouteWithWaypoints(routeId).first() ?: return@launch
                if (!isStartStillCurrent(generation)) return@launch
                val isPlanted = route.plantingRadiusMeters != null
                val isPlanting = config.isPlanting || isPlanted
                if (!isPlanting && route.waypoints.size < 2) return@launch
                val orderedWaypoints = if (config.isReverse) route.waypoints.reversed() else route.waypoints
                val isLooping = isPlanting || config.loopMode != LoopMode.OFF

                if (route.routeType == RouteType.TELEPORT && !isPlanted && config.teleportBetweenWaypoints) {
                    activeReplayer = teleportRouteEngine
                    startTeleportReplayWithWaypoints(
                        state = state,
                        waypoints = orderedWaypoints,
                        isLooping = isLooping,
                        randomizeOrder = route.randomizeTeleportOrder,
                        persistMetadata = buildPersistMetadata(routeId, config.isReverse, isLooping, orderedWaypoints.map { it.position }),
                        onComplete = buildStartOnComplete(state, returnPosition),
                    )
                    return@launch
                }

                activeReplayer = routeReplayEngine
                val latLngs = orderedWaypoints.map { it.position }
                try {
                    if (config.followRoadsToStart) locationRepository.beginRoadRouteFetch()
                    val (replayWaypoints, boundaryIndices) =
                        when {
                            isPlanting ->
                                expandWaypointsForPlanting(
                                    latLngs,
                                    config.followRoadsToStart,
                                    config.teleportBetweenWaypoints,
                                    route.plantingRadiusMeters ?: plantingRadiusMeters(),
                                )
                            config.teleportBetweenWaypoints -> latLngs to null
                            config.followRoadsToStart ->
                                expandWaypointsForFollowRoads(latLngs, closeLoop = config.loopMode == LoopMode.RESTART)
                            else -> latLngs to null
                        }

                    if (!isStartStillCurrent(generation)) return@launch
                    startReplayWithWaypoints(
                        state = state,
                        teleportToStart = config.teleportToStart,
                        teleportBetweenWaypoints = config.teleportBetweenWaypoints,
                        teleportBetweenDelaySeconds = config.teleportBetweenDelaySeconds,
                        waypoints = replayWaypoints,
                        isLooping = isLooping,
                        bounceAtEnds = !isPlanting && config.loopMode == LoopMode.WALK_BACK,
                        followRoadsToStart = config.followRoadsToStart,
                        boundaryIndices = boundaryIndices,
                        persistMetadata = buildPersistMetadata(routeId, config.isReverse, isLooping, replayWaypoints),
                        onComplete = buildStartOnComplete(state, returnPosition),
                    )
                } finally {
                    if (config.followRoadsToStart) locationRepository.endRoadRouteFetch()
                }
            }
    }

    /** Shared `persistMetadata` builder for [handleStart]'s two route-type branches. */
    private fun buildPersistMetadata(
        routeId: String,
        isBackward: Boolean,
        isLooping: Boolean,
        metadataWaypoints: List<LatLng>,
    ): suspend () -> Unit =
        {
            locationRepository.setActiveRouteId(routeId)
            locationRepository.setIsReplayBackward(isBackward)
            locationRepository.setRouteWaypoints(metadataWaypoints)
            locationRepository.beginRoute(routeId, isLooping)
        }

    /** Shared `onComplete` builder for [handleStart]'s two route-type branches. */
    private fun buildStartOnComplete(
        state: ReplayStartLifecycle.Session,
        returnPosition: LatLng?,
    ): suspend () -> Unit =
        {
            locationRepository.setRouteWaypoints(null)
            locationRepository.setActiveRouteId(null)
            if (returnPosition != null) {
                lifecycle.markEngineStopped(state)
                walkToPosition(returnPosition, state = state)
            }
            completeReplay()
        }

    fun handleEphemeralStart(
        waypoints: List<LatLng>,
        speedMs: Double,
        stopIndices: List<Int>? = null,
    ) {
        val previous = activeReplayJob
        val state = lifecycle.begin()
        val generation = state.generation
        activeReplaySpeedMs = speedMs
        activeReplayJob =
            scope.launch {
                previous?.cancelAndJoin()
                if (!isStartStillCurrent(generation)) return@launch
                routeReplayEngine.stop()
                teleportRouteEngine.stop()
                locationRepository.setRouteProgress(null)
                locationRepository.endRoute(RouteEndReason.REPLACED)
                // Ephemeral (walk-here) replay has no persisted route, so it's never TELEPORT type.
                activeReplayer = routeReplayEngine
                startReplayWithWaypoints(
                    state = state,
                    waypoints = waypoints,
                    isLooping = false,
                    boundaryIndices = stopIndices,
                    persistMetadata = { locationRepository.beginRoute(routeId = null, isLooping = false) },
                )
            }
    }

    fun handleAppendWaypoint(
        pos: LatLng,
        isStop: Boolean,
    ) {
        routeReplayEngine.appendWaypoint(pos, isStop)
        publishProgress()
    }

    private suspend fun isStartStillCurrent(generation: Int): Boolean {
        kotlin.coroutines.coroutineContext.ensureActive()
        return lifecycle.isCurrent(generation)
    }

    /**
     * Propagates a live speed-profile change into the active replay (including in-flight planning
     * and walk-to-start). No-op on the engine for a teleport route — nothing moves at a "speed" —
     * but still reports 0 so speed-cycle UI doesn't show a stale value.
     */
    fun updateSpeed(speedMs: Double) {
        activeReplaySpeedMs = speedMs
        if (locationRepository.currentMode.value == MockMode.ROUTE_REPLAY) {
            reportSpeed(activeReplayer.updateSpeed(speedMs))
        }
    }

    fun handlePause() {
        lifecycle.locked {
            val mode = locationRepository.currentMode.value
            val state = lifecycle.current
            val isStarting = lifecycle.isStarting(activeReplayJob?.isActive == true)
            if (mode == MockMode.WALK_TO || (mode != MockMode.ROUTE_REPLAY && !isStarting)) return
            state?.let { lifecycle.setPaused(it, true) }
            if (state == null || state.engineStarted) activeReplayer.pause()
            locationRepository.setMockMode(MockMode.ROUTE_REPLAY)
            locationRepository.pauseReplay()
            publishProgress()
            Log.i(TAG, "Replay paused")
        }
    }

    fun handleResume(speedMs: Double) {
        lifecycle.locked {
            val state = lifecycle.current
            if (state == null && locationRepository.currentMode.value != MockMode.ROUTE_REPLAY) {
                Log.w(TAG, "ignored resume: no replay")
                return
            }
            val isStarting = lifecycle.isStarting()
            activeReplaySpeedMs = speedMs
            locationRepository.setMockMode(MockMode.ROUTE_REPLAY)
            onSpoofingEvent(SpoofingEvent.START)
            state?.let { lifecycle.setPaused(it, false) }
            // Planning and walk-to-start already have a suspended job. Resuming an empty
            // replay engine here would signal completion and discard that pending route.
            if (isStarting) {
                if (activeReplayer !== teleportRouteEngine) reportSpeed(speedMs.toFloat())
                return
            }
            if (activeReplayer !== teleportRouteEngine) {
                reportSpeed(activeReplayer.updateSpeed(speedMs))
            }
            if (activeReplayer === routeReplayEngine && routeReplayEngine.isTeleportBetweenWaypointsActive()) {
                routeReplayEngine
                    .jumpToNextWaypoint(::tickPosition) { completeReplay() }
                    ?.let(::tickPosition)
            }
            // A hop to the next stop has just set the resume position; steering is irrelevant there.
            val resumeFrom =
                locationRepository.currentPosition.value
                    .takeUnless { activeReplayer === routeReplayEngine && routeReplayEngine.isTeleportBetweenWaypointsActive() }
            activeReplayer.resume(
                onPositionUpdate = ::tickReplayPosition,
                onComplete = { completeReplay() },
                resumeFrom = resumeFrom,
            )
            publishProgress()
            Log.i(TAG, "Replay resumed at ${speedMs}m/s")
        }
    }

    private fun tickReplayPosition(pos: LatLng) {
        lifecycle.locked {
            // A tick already in flight when pause lands must not overwrite manual steering.
            if (lifecycle.current?.paused == true ||
                locationRepository.mockLocationState.value == MockLocationState.PAUSED
            ) {
                return
            }
            tickPosition(pos)
        }
    }

    fun handleJumpToNextWaypoint() = handleJumpToWaypoint(forward = true)

    fun handleJumpToPreviousWaypoint() = handleJumpToWaypoint(forward = false)

    private fun handleJumpToWaypoint(forward: Boolean) {
        if (locationRepository.currentMode.value != MockMode.ROUTE_REPLAY) return
        val onReplayComplete: () -> Unit = { completeReplay() }
        val target =
            if (forward) {
                activeReplayer.jumpToNextWaypoint(::tickPosition, onReplayComplete)
            } else {
                activeReplayer.jumpToPreviousWaypoint(::tickPosition, onReplayComplete)
            }
        target?.let(::tickPosition)
        Log.i(TAG, "Jumped to ${if (forward) "next" else "previous"} waypoint")
    }

    private fun reportSpeed(speedMs: Float) {
        lastSpeedMs = speedMs
        onSpeedChange(speedMs)
    }

    /**
     * Pushes one position tick: updates the service's reported lat/lon, the shared
     * repository state, and the test-provider location.
     */
    private fun tickPosition(pos: LatLng) {
        // Mirrors updatePositionWithVector's gate: rejects a stale tick from a replay whose async cancel hasn't landed yet.
        if (locationRepository.currentMode.value != MockMode.ROUTE_REPLAY) return
        locationRepository.currentPosition.value?.let { prev ->
            val maxStepMeters =
                lastSpeedMs * AppConstants.LocationConstants.UPDATE_INTERVAL_MS / 1000.0 +
                    AppConstants.RouteConstants.WAYPOINT_SNAP_THRESHOLD_METERS
            if (haversineDistance(prev, pos) > maxStepMeters) onTeleport(prev, pos)
        }
        onPositionChange(pos.latitude, pos.longitude)
        bearingTracker.advance(pos)?.let { locationRepository.setBearingInternal(it) }
        try {
            locationRepository.moveTo(pos)
            pushLocationUpdate()
            publishProgress()
        } catch (e: Exception) {
            Log.e(TAG, "Position update failed", e)
        }
    }

    suspend fun handleStop(reason: RouteEndReason = RouteEndReason.STOPPED) {
        abortInFlightStart()
        activeReplayJob?.cancelAndJoin()
        activeReplayJob = null
        // A walk via roads or a roam that replaced this replay already draws its own line here.
        val mode = locationRepository.currentMode.value
        if (mode != MockMode.WALK_TO && mode != MockMode.ROAMING) locationRepository.setRouteWaypoints(null)
        locationRepository.setRouteProgress(null)
        activeReplayer.stop()
        locationRepository.endRoute(reason)
        resetModeIfStillReplaying()
        locationRepository.setActiveRouteId(null)
        if (locationRepository.mockLocationState.value == MockLocationState.RUNNING) {
            startUpdateLoop()
        }
        Log.i(TAG, "Replay ended ($reason); service remains active in TELEPORT mode")
    }

    /** Stops a replay that another movement or an error takes over from. */
    suspend fun handleCancel(reason: RouteEndReason = RouteEndReason.REPLACED) = handleStop(reason)

    /**
     * Only resets mode to TELEPORT if we are still in ROUTE_REPLAY, to avoid clobbering a mode
     * set by another subsystem while `cancelAndJoin` was suspended (e.g. a new walk-to started
     * immediately after a cancel was requested — see MapController.walkTo/walkViaRoads).
     */
    private fun resetModeIfStillReplaying() {
        if (locationRepository.currentMode.value == MockMode.ROUTE_REPLAY) {
            finishReplay()
        }
    }

    private fun completeReplay() {
        // A walk can replace the replay before its cancel reaches the engine.
        if (locationRepository.currentMode.value == MockMode.WALK_TO) return
        locationRepository.endRoute(RouteEndReason.COMPLETED)
        finishReplay()
        locationRepository.emitCompletion(CompletionKind.ROUTE)
    }

    /** Shared teardown for a completed/reset replay: clear route waypoints, zero speed, go idle. */
    private fun finishReplay() {
        lifecycle.clear()
        locationRepository.setRouteWaypoints(null)
        locationRepository.setRouteProgress(null)
        locationRepository.setActiveRouteId(null)
        reportSpeed(0f)
        locationRepository.setMockMode(MockMode.TELEPORT)
        activeReplayer = routeReplayEngine
        // The replay stopped the push loop and the state stays RUNNING, so nothing else restarts it.
        if (locationRepository.mockLocationState.value == MockLocationState.RUNNING) startUpdateLoop()
    }

    /**
     * Shared setup for both [startReplayWithWaypoints] and [startTeleportReplayWithWaypoints]:
     * stop roaming if active, bail out on too few waypoints, report the starting speed, flip
     * mode/state to running, persist metadata, optionally walk to the start position (only the
     * walking engine needs this — a teleport route jumps to its first point directly), then let
     * the caller start its own engine.
     */
    private suspend fun startReplaySetup(
        state: ReplayStartLifecycle.Session,
        waypointCount: Int,
        reportedSpeedMs: Float,
        persistMetadata: (suspend () -> Unit)?,
        walkToStart: (suspend () -> Unit)?,
        startEngine: suspend () -> Unit,
    ) {
        if (locationRepository.currentMode.value == MockMode.ROAMING) roamingRepository.stopRoaming(RoamEndReason.REPLACED)
        if (waypointCount < 2) return

        reportSpeed(reportedSpeedMs)

        // Set mode BEFORE state so the state observer sees ROUTE_REPLAY and
        // correctly skips starting the background update loop. Also stop any already-running
        // idle update loop (StateFlow won't re-emit RUNNING when spoofing was already active).
        locationRepository.setMockMode(MockMode.ROUTE_REPLAY)
        stopUpdateLoop()
        persistMetadata?.invoke()
        // A pause requested while OSRM or the route lookup was pending must survive setup.
        lifecycle.locked {
            onSpoofingEvent(SpoofingEvent.START)
            if (state.paused) locationRepository.pauseReplay()
        }

        lifecycle.awaitResume(state)
        walkToStart?.invoke()

        startEngine()
    }

    private fun publishProgress() {
        locationRepository.setRouteProgress(activeReplayer.currentProgress())
        locationRepository.setRemainingMeters(activeReplayer.remainingMeters())
    }

    /**
     * Shared engine for both named-route and ephemeral replay.
     *
     * @param waypoints Ordered list of positions to replay (≥2).
     * @param speedMs Playback speed in m/s.
     * @param isLooping Whether to loop at the end.
     * @param bounceAtEnds Whether a loop walks back along the route instead of restarting.
     * @param followRoadsToStart When true, between-waypoint legs are already expanded;
     *   if [teleportToStart] is false, the walk to the first waypoint also follows roads.
     * @param teleportToStart When true, snap to the first waypoint instead of walking there.
     * @param persistMetadata If non-null, invoked before replay starts to persist route metadata.
     * @param onComplete Invoked on the service scope when the replay engine signals completion.
     */
    private suspend fun startReplayWithWaypoints(
        state: ReplayStartLifecycle.Session,
        waypoints: List<LatLng>,
        isLooping: Boolean,
        bounceAtEnds: Boolean = false,
        followRoadsToStart: Boolean = false,
        teleportToStart: Boolean = false,
        boundaryIndices: List<Int>? = null,
        teleportBetweenWaypoints: Boolean = false,
        teleportBetweenDelaySeconds: Int = AppConstants.RouteConstants.TELEPORT_BETWEEN_DEFAULT_DELAY_SECONDS,
        persistMetadata: (suspend () -> Unit)? = null,
        onComplete: suspend () -> Unit = { completeReplay() },
    ) {
        if (!isStartStillCurrent(state.generation)) return
        startReplaySetup(
            state = state,
            waypointCount = waypoints.size,
            reportedSpeedMs = activeReplaySpeedMs.toFloat(),
            persistMetadata = persistMetadata,
            walkToStart = {
                if (isStartStillCurrent(state.generation)) {
                    if (teleportToStart) {
                        lifecycle.awaitResume(state)
                        tickReplayPosition(waypoints.first())
                    } else {
                        walkToPosition(waypoints.first(), followRoadsToStart, state)
                    }
                }
            },
            startEngine = startEngine@{
                if (!isStartStillCurrent(state.generation)) return@startEngine
                lifecycle.runWhenResumed(state) {
                    lifecycle.markEngineStarted(state)
                    val engineSpeedMs = activeReplaySpeedMs
                    reportSpeed(engineSpeedMs.toFloat())
                    routeReplayEngine.start(
                        waypoints = waypoints,
                        speedMs = engineSpeedMs,
                        isLooping = isLooping,
                        onPositionUpdate = ::tickReplayPosition,
                        onComplete = { scope.launch { onComplete() } },
                        boundaryIndices = boundaryIndices,
                        teleportBetweenWaypoints = teleportBetweenWaypoints,
                        teleportBetweenDelaySeconds = teleportBetweenDelaySeconds,
                        bounceAtEnds = bounceAtEnds,
                    )
                    publishProgress()
                }
            },
        )
    }

    /**
     * Starts a teleport-route replay: same setup as [startReplayWithWaypoints] but skips
     * the walk-to-start step entirely — a teleport route jumps to its first point too, no
     * walk-to-start — and drives [teleportRouteEngine] instead of [routeReplayEngine].
     *
     * @param waypoints Ordered list of waypoints to replay (≥2), each carrying its own wait
     *   duration.
     * @param isLooping Whether to loop at the end.
     * @param persistMetadata If non-null, invoked before replay starts to persist route metadata.
     * @param onComplete Invoked on the service scope when the replay engine signals completion.
     */
    private suspend fun startTeleportReplayWithWaypoints(
        state: ReplayStartLifecycle.Session,
        waypoints: List<Waypoint>,
        isLooping: Boolean,
        randomizeOrder: Boolean = false,
        persistMetadata: (suspend () -> Unit)? = null,
        onComplete: suspend () -> Unit = { completeReplay() },
    ) {
        startReplaySetup(
            state = state,
            waypointCount = waypoints.size,
            reportedSpeedMs = 0f,
            persistMetadata = persistMetadata,
            walkToStart = null,
            startEngine = {
                lifecycle.runWhenResumed(state) {
                    lifecycle.markEngineStarted(state)
                    teleportRouteEngine.start(
                        waypoints = waypoints,
                        isLooping = isLooping,
                        randomizeOrder = randomizeOrder,
                        onPositionUpdate = ::tickReplayPosition,
                        onComplete = { scope.launch { onComplete() } },
                    )
                    publishProgress()
                }
            },
        )
    }

    /**
     * Pre-plans a road-following path between the route's own saved waypoints. The
     * fallback-count/summary-report step is shared with
     * [com.locationjoystick.core.routing.RoamingEngine.planRoadFollowingRoute] via
     * [com.locationjoystick.core.routing.RoutingErrorReporter.reportRoadFollowingFallbacks];
     * the leg-resolution loop itself is intentionally separate — this one resolves a fixed
     * waypoint list known upfront, while `RoamingEngine`'s generates waypoints dynamically
     * within a distance budget (see that method's own doc comment).
     *
     * @param closeLoop appends the road leg from the last stop back to the first, so a restarting
     *   loop never cuts a straight line. The leg adds no boundary index.
     * @return the expanded waypoint list plus the indices within it that are the route's
     *   real, named stops ("boundary indices"), so jump-to-waypoint keeps targeting real stops.
     */
    private suspend fun expandWaypointsForFollowRoads(
        waypoints: List<LatLng>,
        closeLoop: Boolean = false,
    ): Pair<List<LatLng>, List<Int>> {
        val mainLegs = waypoints.size - 1
        val legPairs =
            buildList(mainLegs + if (closeLoop) 1 else 0) {
                for (i in 0 until mainLegs) add(waypoints[i] to waypoints[i + 1])
                if (closeLoop) add(waypoints.last() to waypoints.first())
            }
        val (resolvedLegs, fallbackCount) = resolveRoadLegsBounded(legPairs)
        val expanded = mutableListOf(waypoints.first())
        val boundaryIndices = mutableListOf(0)
        for (i in resolvedLegs.indices) {
            expanded.addAll(resolvedLegs[i].drop(1))
            if (i < mainLegs) {
                boundaryIndices.add(expanded.size - 1)
            }
        }
        routingErrorReporter.reportRoadFollowingFallbacks(fallbackCount, legPairs.size)
        return expanded to boundaryIndices
    }

    /**
     * Resolves a list of `(from, to)` road legs with bounded concurrency and an overall
     * [planningTimeBudgetMs] cap so long routes or slow/unreachable OSRM servers never stall route
     * startup indefinitely. Unresolved legs fall back to straight lines and count toward the
     * returned fallback total.
     */
    private suspend fun resolveRoadLegsBounded(legPairs: List<Pair<LatLng, LatLng>>): Pair<List<List<LatLng>>, Int> {
        if (legPairs.isEmpty()) return emptyList<List<LatLng>>() to 0
        val resolved = arrayOfNulls<List<LatLng>>(legPairs.size)
        val fallbackCount = AtomicInteger(0)
        val consecutiveNetworkErrors = AtomicInteger(0)
        val shortCircuited = AtomicBoolean(false)
        val semaphore = Semaphore(AppConstants.OsrmConstants.ROUTE_PLANNING_MAX_CONCURRENCY)

        withTimeoutOrNull(planningTimeBudgetMs) {
            coroutineScope {
                legPairs
                    .mapIndexed { idx, (from, to) ->
                        async {
                            semaphore.withPermit {
                                if (shortCircuited.get()) return@withPermit
                                if (haversineDistance(from, to) < AppConstants.LocationConstants.WALK_ARRIVAL_THRESHOLD_METERS) {
                                    resolved[idx] = listOf(from, to)
                                    return@withPermit
                                }
                                var legFailed = false
                                val leg =
                                    osrmClient.resolveRoute(
                                        OsrmClient.PROFILE_FOOT,
                                        from,
                                        to,
                                        followRoads = true,
                                        onFallback = { reason ->
                                            legFailed = true
                                            fallbackCount.incrementAndGet()
                                            if (reason is OsrmFailureReason.NetworkUnavailable &&
                                                consecutiveNetworkErrors.incrementAndGet() >= 2
                                            ) {
                                                shortCircuited.set(true)
                                            }
                                        },
                                    )
                                if (!legFailed) consecutiveNetworkErrors.set(0)
                                resolved[idx] = leg
                            }
                        }
                    }.awaitAll()
            }
        }

        var unresolvedCount = 0
        val finalLegs =
            List(legPairs.size) { idx ->
                resolved[idx] ?: run {
                    unresolvedCount++
                    val (from, to) = legPairs[idx]
                    listOf(from, to)
                }
            }
        return finalLegs to (fallbackCount.get() + unresolvedCount)
    }

    /**
     * Builds a replay path of closed circles around each saved stop, without writing those
     * vertices back to the route. Circles stay geometric; when [followRoads] is true, only
     * the connectors between rings are resolved via OSRM (foot profile), matching paste
     * planting's "via roads" travel. When [teleportBetweenWaypoints] is true, connectors
     * are omitted: each ring is walked, then replay hops to the next ring start.
     */
    private suspend fun expandWaypointsForPlanting(
        centers: List<LatLng>,
        followRoads: Boolean,
        teleportBetweenWaypoints: Boolean = false,
        radius: Double,
    ): Pair<List<LatLng>, List<Int>> {
        if (teleportBetweenWaypoints) {
            return stitchRingsWithoutConnectors(plantingRings(centers, radius))
        }
        if (!followRoads) return buildPlantingReplayPath(centers, radius)
        val rings = plantingRings(centers, radius)
        if (rings.isEmpty()) return emptyList<LatLng>() to emptyList()
        if (rings.size == 1) return rings[0] to listOf(0)
        val connectorPairs = rings.zipWithNext { from, to -> from.last() to to.first() }
        val (connectors, fallbackCount) = resolveRoadLegsBounded(connectorPairs)
        routingErrorReporter.reportRoadFollowingFallbacks(fallbackCount, connectors.size)
        return stitchRingsWithConnectorsAndBoundaries(rings, connectors)
    }

    private suspend fun walkToPosition(
        target: LatLng,
        followRoads: Boolean = false,
        state: ReplayStartLifecycle.Session,
    ) {
        lifecycle.awaitResume(state)
        val startPos = locationRepository.currentPosition.value ?: return
        val onPosition: suspend (LatLng) -> Unit = { position ->
            // The tick was computed before the pause; drop it so the next one starts from the steered position.
            if (state.paused) {
                lifecycle.awaitResume(state)
            } else {
                lifecycle.runWhenResumed(state) { tickReplayPosition(position) }
            }
        }
        if (!followRoads) {
            walkToEngine.walkToOnce(startPos, target, { activeReplaySpeedMs }, onPosition)
            return
        }
        if (haversineDistance(startPos, target) < AppConstants.LocationConstants.WALK_ARRIVAL_THRESHOLD_METERS) {
            locationRepository.endRoadRouteFetch()
            return
        }
        val legs =
            osrmClient.resolveRoute(
                OsrmClient.PROFILE_FOOT,
                startPos,
                target,
                followRoads = true,
                onFallback = ::reportWalkToStartFallback,
            )
        // Clear now — the walk itself can run far longer than the OSRM time budget and must not
        // keep the UI showing a loading state.
        locationRepository.endRoadRouteFetch()
        lifecycle.awaitResume(state)
        walkToEngine.walkAlongOnce(legs, { activeReplaySpeedMs }, onPosition)
    }

    private fun reportWalkToStartFallback(reason: OsrmFailureReason) {
        routingErrorReporter.report(
            context.getString(R.string.walk_to_start_fallback_message, osrmFailureMessage(context, reason)),
        )
    }
}
