package com.example.telemetry

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.components.RoverBatteryStatusBar
import com.example.ui.theme.GreenGuardianTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoverTelemetryTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun parseBleBatteryCharacteristic_parsesAndClampsPercent() {
        assertNull(RoverTelemetryParser.parseBleBatteryCharacteristic(null))
        assertNull(RoverTelemetryParser.parseBleBatteryCharacteristic(byteArrayOf()))
        assertEquals(78, RoverTelemetryParser.parseBleBatteryCharacteristic(byteArrayOf(78)))
        assertEquals(100, RoverTelemetryParser.parseBleBatteryCharacteristic(byteArrayOf(127)))
        assertEquals(100, RoverTelemetryParser.parseBleBatteryCharacteristic(byteArrayOf(0xFA.toByte())))
        assertEquals(0, RoverTelemetryParser.parseBleBatteryCharacteristic(byteArrayOf(0)))
    }

    @Test
    fun parseJsonTelemetry_supportsStandardAndAlternateKeys() {
        val standard = RoverTelemetryParser.parseJsonTelemetry(
            """{"batteryPercent": 64, "voltage": 11.95, "isCharging": false, "roverName": "FieldBot-02"}"""
        )
        assertNotNull(standard)
        assertEquals(64, standard?.batteryPercent)
        assertEquals(11.95, standard?.voltageVolts ?: 0.0, 0.001)
        assertFalse(standard?.isCharging ?: true)
        assertEquals("FieldBot-02", standard?.roverName)

        val alt = RoverTelemetryParser.parseJsonTelemetry(
            """{"soc": 19, "volts": 10.8, "charging": true, "name": "ESP32-Rover"}"""
        )
        assertNotNull(alt)
        assertEquals(19, alt?.batteryPercent)
        assertEquals(10.8, alt?.voltageVolts ?: 0.0, 0.001)
        assertTrue(alt?.isCharging ?: false)
        assertEquals("ESP32-Rover", alt?.roverName)

        assertNull(RoverTelemetryParser.parseJsonTelemetry("""{"status": "ok"}"""))
        assertNull(RoverTelemetryParser.parseJsonTelemetry("not json"))
    }

    @Test
    fun determineUrgency_andReturnHomeTriggerWorkCorrectly() {
        assertEquals(BatteryUrgency.UNKNOWN, RoverTelemetryParser.determineUrgency(null, false, 20))
        assertEquals(BatteryUrgency.CHARGING, RoverTelemetryParser.determineUrgency(12, true, 20))
        assertEquals(BatteryUrgency.CRITICAL_RETURN_HOME, RoverTelemetryParser.determineUrgency(20, false, 20))
        assertEquals(BatteryUrgency.LOW_WARNING, RoverTelemetryParser.determineUrgency(28, false, 20))
        assertEquals(BatteryUrgency.NOMINAL, RoverTelemetryParser.determineUrgency(75, false, 20))

        val criticalState = RoverTelemetryState(
            source = RoverConnectionSource.BLE_GATT,
            phase = RoverConnectionPhase.CONNECTED,
            roverName = "GreenRover-01",
            batteryPercent = 18,
            returnHomeThresholdPercent = 20
        )
        assertTrue(criticalState.needsReturnHome)

        val chargingLowState = criticalState.copy(isCharging = true)
        assertFalse(chargingLowState.needsReturnHome)
    }

    @Test
    fun statusBar_displaysDisconnectedNominalAndCriticalReturnHomeBanner() {
        var clickCount = 0
        var returnHomeClicks = 0
        val currentState = androidx.compose.runtime.mutableStateOf(RoverTelemetryState())

        composeRule.setContent {
            GreenGuardianTheme {
                RoverBatteryStatusBar(
                    telemetry = currentState.value,
                    onClickBatteryBadge = { clickCount++ },
                    onReturnHomeClick = { returnHomeClicks++ }
                )
            }
        }

        composeRule.onNodeWithTag("rover_status_bar").assertIsDisplayed()
        composeRule.onNodeWithText("Rover Offline").assertIsDisplayed()
        composeRule.onNodeWithText("Connect").assertIsDisplayed()
        composeRule.onNodeWithTag("rover_return_home_alert_banner").assertDoesNotExist()

        composeRule.onNodeWithTag("rover_battery_indicator").performClick()
        assertEquals(1, clickCount)

        composeRule.runOnIdle {
            currentState.value = RoverTelemetryState(
                source = RoverConnectionSource.BLE_GATT,
                phase = RoverConnectionPhase.CONNECTED,
                roverName = "GreenRover-Alpha",
                batteryPercent = 82,
                voltageVolts = 12.4,
                lastUpdatedEpochMs = 1_700_000_000_000L
            )
        }
        composeRule.onNodeWithText("GreenRover-Alpha").assertIsDisplayed()
        composeRule.onNodeWithText("82%").assertIsDisplayed()
        composeRule.onNodeWithTag("rover_return_home_alert_banner").assertDoesNotExist()

        composeRule.runOnIdle {
            currentState.value = currentState.value.copy(
                batteryPercent = 16,
                returnHomeThresholdPercent = 20
            )
        }
        composeRule.onNodeWithText("16% • HOME").assertIsDisplayed()
        composeRule.onNodeWithTag("rover_return_home_alert_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("status_bar_return_home_button").performClick()
        assertEquals(1, returnHomeClicks)
    }
}
