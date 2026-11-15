package com.example.ui.viewmodel

import com.example.data.model.RouteWaypoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteMissionTest {

    @Test
    fun activeRouteMission_advancesAndCompletesWaypoints() {
        val waypoints = listOf(
            RouteWaypoint(41.5868, -93.6250),
            RouteWaypoint(41.5870, -93.6248),
            RouteWaypoint(41.5872, -93.6246)
        )
        var mission = ActiveRouteMissionState(
            routeId = "route-1",
            routeName = "North Sweep",
            waypoints = waypoints
        )

        assertEquals(0, mission.currentWaypointIndex)
        assertFalse(mission.isCompleted)

        mission = mission.advanceWaypoint()
        assertEquals(1, mission.currentWaypointIndex)
        assertTrue(0 in mission.completedWaypointIndices)
        assertFalse(mission.isCompleted)

        mission = mission.advanceWaypoint()
        assertEquals(2, mission.currentWaypointIndex)
        assertFalse(mission.isCompleted)

        mission = mission.advanceWaypoint()
        assertTrue(mission.isCompleted)
        assertEquals(setOf(0, 1, 2), mission.completedWaypointIndices)

        mission = mission.previousWaypoint()
        assertFalse(mission.isCompleted)
        assertEquals(2, mission.currentWaypointIndex)
        assertFalse(2 in mission.completedWaypointIndices)
    }

    @Test
    fun activeRouteMission_supportsPauseResumeAndEmergencyStop() {
        val waypoints = listOf(
            RouteWaypoint(41.5868, -93.6250),
            RouteWaypoint(41.5870, -93.6248)
        )
        var mission = ActiveRouteMissionState(
            routeId = "route-2",
            routeName = "South Ridge",
            waypoints = waypoints
        )
        assertEquals(MissionExecutionStatus.RUNNING, mission.status)
        assertFalse(mission.isPaused)
        assertFalse(mission.isEmergencyStopped)

        mission = mission.paused()
        assertEquals(MissionExecutionStatus.PAUSED, mission.status)
        assertTrue(mission.isPaused)

        mission = mission.resumed()
        assertEquals(MissionExecutionStatus.RUNNING, mission.status)
        assertFalse(mission.isPaused)

        mission = mission.emergencyStopped()
        assertEquals(MissionExecutionStatus.EMERGENCY_STOPPED, mission.status)
        assertTrue(mission.isEmergencyStopped)

        mission = mission.resumed()
        assertEquals(MissionExecutionStatus.RUNNING, mission.status)
        assertFalse(mission.isEmergencyStopped)
    }
}
