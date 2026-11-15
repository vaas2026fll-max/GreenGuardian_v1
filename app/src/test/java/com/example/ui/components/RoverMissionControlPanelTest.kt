package com.example.ui.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.model.FieldRoute
import com.example.data.model.RouteWaypoint
import com.example.telemetry.RoverTelemetryState
import com.example.ui.theme.GreenGuardianTheme
import com.example.ui.viewmodel.ActiveRouteMissionState
import com.example.ui.viewmodel.MissionExecutionStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoverMissionControlPanelTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun controlPanel_displaysStartPauseEmergencyStopAndTriggersStateTransitions() {
        val sampleRoute = FieldRoute(
            id = "route-alpha",
            name = "West Pasture",
            waypoints = listOf(
                RouteWaypoint(41.5868, -93.6250),
                RouteWaypoint(41.5872, -93.6246)
            )
        )
        val missionState = mutableStateOf<ActiveRouteMissionState?>(null)
        val telemetryState = mutableStateOf(RoverTelemetryState())
        var startClicks = 0
        var pauseClicks = 0
        var estopClicks = 0

        composeRule.setContent {
            GreenGuardianTheme {
                RoverMissionControlPanel(
                    activeMission = missionState.value,
                    roverTelemetry = telemetryState.value,
                    draftPointCount = 0,
                    selectedOrFirstRoute = sampleRoute,
                    onStartMission = {
                        startClicks++
                        missionState.value = ActiveRouteMissionState(
                            routeId = sampleRoute.id,
                            routeName = sampleRoute.name,
                            waypoints = sampleRoute.waypoints,
                            status = MissionExecutionStatus.RUNNING
                        )
                    },
                    onPauseMission = {
                        pauseClicks++
                        missionState.value = missionState.value?.paused()
                    },
                    onEmergencyStop = {
                        estopClicks++
                        missionState.value = missionState.value?.emergencyStopped()
                    }
                )
            }
        }

        // Initial READY state
        composeRule.onNodeWithTag("rover_mission_control_panel").assertIsDisplayed()
        composeRule.onNodeWithText("ROVER READY").assertIsDisplayed()
        composeRule.onNodeWithText("Start Mission").assertIsDisplayed()
        composeRule.onNodeWithText("Pause").assertIsDisplayed()
        composeRule.onNodeWithText("Emergency Stop").assertIsDisplayed()

        composeRule.onNodeWithTag("control_start_mission_button").assertIsEnabled()
        composeRule.onNodeWithTag("control_pause_mission_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("control_emergency_stop_button").assertIsEnabled()

        // Tap Start Mission -> MISSION ACTIVE, Pause enabled
        composeRule.onNodeWithTag("control_start_mission_button").performClick()
        assertEquals(1, startClicks)
        composeRule.onNodeWithText("MISSION ACTIVE").assertIsDisplayed()
        composeRule.onNodeWithTag("control_start_mission_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("control_pause_mission_button").assertIsEnabled()

        // Tap Pause -> MISSION PAUSED, Start Mission re-enabled for resume
        composeRule.onNodeWithTag("control_pause_mission_button").performClick()
        assertEquals(1, pauseClicks)
        composeRule.onNodeWithText("MISSION PAUSED").assertIsDisplayed()
        composeRule.onNodeWithTag("control_start_mission_button").assertIsEnabled()

        // Tap Emergency Stop -> E-STOP ENGAGED
        composeRule.onNodeWithTag("control_emergency_stop_button").performClick()
        assertEquals(1, estopClicks)
        composeRule.onNodeWithText("E-STOP ENGAGED").assertIsDisplayed()
        composeRule.onNodeWithTag("control_emergency_stop_button").assertIsEnabled()
    }
}
