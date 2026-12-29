package com.locationjoystick.core.location

import com.locationjoystick.core.common.constants.AppConstants
import com.locationjoystick.core.data.SpoofingEvent
import com.locationjoystick.core.model.GroupState
import com.locationjoystick.core.model.LatLng
import com.locationjoystick.core.model.MockMode
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The overlay's jump to the leader: when it is offered, and what a tap sends (group-sync.md, Follower catch-up). */
@OptIn(ExperimentalCoroutinesApi::class)
class LeaderJumpTest {
    private val leader = LatLng(48.8566, 2.3522)
    private val near = LatLng(48.8567, 2.3522)
    private val far = LatLng(48.8700, 2.3522)
    private val following = GroupState.Follower("AB3X9K", "10.0.0.9", 8080, followerModeEnabled = true)
    private val steeredAway = following.copy(followerModeEnabled = false)

    @Before
    fun setUp() {
        mockkObject(MockLocationIntentBuilder)
        every { MockLocationIntentBuilder.exitFollower(any()) } returns mockk(relaxed = true)
        every { MockLocationIntentBuilder.resumeFollower(any(), any()) } returns mockk(relaxed = true)
        every { MockLocationIntentBuilder.teleportToLeader(any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        unmockkObject(MockLocationIntentBuilder)
    }

    private fun offered(
        group: GroupState = following,
        mode: MockMode = MockMode.TELEPORT,
        waits: Boolean = false,
        leader: LatLng? = null,
        self: LatLng? = far,
    ) = shouldOfferLeaderJump(group, mode, waits, leader, self)

    @Test
    fun `only a follower is offered the jump`() {
        assertFalse(offered(GroupState.None, waits = true))
        assertFalse(offered(GroupState.Leader("AB3X9K", "10.0.0.9", 8080), waits = true))
        assertTrue(offered())
    }

    @Test
    fun `a follower that steered away is offered the jump while it waits to return`() {
        assertTrue(offered(steeredAway, MockMode.JOYSTICK, waits = true))
        assertTrue(offered(steeredAway, MockMode.TELEPORT, waits = true))
    }

    @Test
    fun `a follower that turned Follow leader off is not offered the jump`() {
        assertFalse(offered(steeredAway, MockMode.JOYSTICK))
        assertFalse(offered(steeredAway, MockMode.TELEPORT))
    }

    @Test
    fun `a follower on its own walk, route or roam is not offered the jump`() {
        for (mode in listOf(MockMode.WALK_TO, MockMode.ROUTE_REPLAY, MockMode.ROAMING)) {
            assertFalse("$mode", offered(mode = mode, waits = true))
        }
    }

    @Test
    fun `a follower that walks back from far is offered the jump, a near one is not`() {
        assertTrue(offered(mode = MockMode.FOLLOWER, leader = leader, self = far))
        assertFalse(offered(mode = MockMode.FOLLOWER, leader = leader, self = near))
        assertFalse(offered(mode = MockMode.FOLLOWER, leader = null, self = far))
    }

    private fun TestScope.follower(groupState: MutableStateFlow<GroupState>): Harness {
        val harness = buildHarness(backgroundScope, mockk(relaxed = true))
        every { harness.groupRepository.groupState } returns groupState
        every { harness.groupRepository.leaderPosition } returns MutableStateFlow(null)
        harness.locationRepository.setMockMode(MockMode.FOLLOWER)
        harness.locationRepository.setPositionInternal(leader)
        harness.locationRepository.sendSpoofingEvent(SpoofingEvent.START)
        return harness
    }

    private fun Harness.steerAway(groupState: MutableStateFlow<GroupState>) {
        mapController.pauseAutomatedMovement()
        // What the repository and the service do on the takeover.
        groupState.value = steeredAway
        locationRepository.setMockMode(MockMode.JOYSTICK)
    }

    @Test
    fun `steering away offers the jump and a tap joins again on the leader`() =
        runTest(UnconfinedTestDispatcher()) {
            val groupState = MutableStateFlow<GroupState>(following)
            val harness = follower(groupState)
            assertFalse(harness.mapController.offersLeaderJump.first())

            harness.steerAway(groupState)
            assertTrue(harness.mapController.offersLeaderJump.first())
            harness.mapController.jumpToLeader()

            coVerifyOrder {
                harness.groupRepository.setFollowerModeEnabled(true)
                MockLocationIntentBuilder.resumeFollower(any(), snapToLeader = true)
            }
            verify(exactly = 0) { MockLocationIntentBuilder.teleportToLeader(any()) }
        }

    @Test
    fun `a tap ends the wait, so no second return follows`() =
        runTest(UnconfinedTestDispatcher()) {
            val groupState = MutableStateFlow<GroupState>(following)
            val harness = follower(groupState)
            harness.steerAway(groupState)

            harness.mapController.jumpToLeader()
            advanceTimeBy(AppConstants.SyncConstants.FOLLOWER_RESUME_IDLE_MS * 2)
            runCurrent()

            coVerify(exactly = 1) { harness.groupRepository.setFollowerModeEnabled(true) }
            verify(exactly = 0) { MockLocationIntentBuilder.resumeFollower(any(), snapToLeader = false) }
        }

    @Test
    fun `the wait is over once the follower returns by itself`() =
        runTest(UnconfinedTestDispatcher()) {
            val groupState = MutableStateFlow<GroupState>(following)
            val harness = follower(groupState)
            harness.steerAway(groupState)

            advanceTimeBy(AppConstants.SyncConstants.FOLLOWER_RESUME_IDLE_MS + 1_000)
            runCurrent()

            verify(exactly = 1) { MockLocationIntentBuilder.resumeFollower(any(), snapToLeader = false) }
            // The mocked repository keeps the switch off, so only the wait could still offer the jump.
            assertFalse(harness.mapController.offersLeaderJump.first())
        }

    @Test
    fun `a tap while following snaps without joining again`() =
        runTest(UnconfinedTestDispatcher()) {
            val harness = follower(MutableStateFlow(following))

            harness.mapController.jumpToLeader()

            verify(exactly = 1) { MockLocationIntentBuilder.teleportToLeader(any()) }
            coVerify(exactly = 0) { harness.groupRepository.setFollowerModeEnabled(any()) }
        }

    @Test
    fun `a tap after leaving the group does nothing`() =
        runTest(UnconfinedTestDispatcher()) {
            val groupState = MutableStateFlow<GroupState>(following)
            val harness = follower(groupState)
            harness.steerAway(groupState)
            groupState.value = GroupState.None

            assertFalse(harness.mapController.offersLeaderJump.first())
            harness.mapController.jumpToLeader()

            coVerify(exactly = 0) { harness.groupRepository.setFollowerModeEnabled(true) }
            assertEquals(MockMode.JOYSTICK, harness.locationRepository.currentMode.value)
        }
}
