package com.example.telemetry

import org.json.JSONObject

enum class RoverConnectionSource(val shortLabel: String) {
    DISCONNECTED("Offline"),
    BLE_GATT("BLE"),
    WIFI_HTTP("Wi-Fi"),
    ONBOARD_DEVICE_BATTERY("On-Board")
}

enum class RoverConnectionPhase {
    IDLE,
    SCANNING,
    CONNECTING,
    CONNECTED,
    ERROR
}

enum class BatteryUrgency {
    UNKNOWN,
    CHARGING,
    NOMINAL,
    LOW_WARNING,
    CRITICAL_RETURN_HOME
}

enum class RoverCommand(val wireCode: String, val displayLabel: String) {
    START_MISSION("START", "Start Mission"),
    PAUSE_MISSION("PAUSE", "Pause"),
    EMERGENCY_STOP("ESTOP", "Emergency Stop")
}

data class DiscoveredBleRover(
    val name: String,
    val address: String,
    val rssi: Int,
    val isBonded: Boolean = false
)

data class ParsedTelemetryReading(
    val batteryPercent: Int,
    val voltageVolts: Double? = null,
    val isCharging: Boolean = false,
    val roverName: String? = null
)

data class RoverTelemetryState(
    val source: RoverConnectionSource = RoverConnectionSource.DISCONNECTED,
    val phase: RoverConnectionPhase = RoverConnectionPhase.IDLE,
    val roverName: String = "No Rover Connected",
    val deviceAddressOrUrl: String? = null,
    val batteryPercent: Int? = null,
    val voltageVolts: Double? = null,
    val isCharging: Boolean = false,
    val signalRssiDbm: Int? = null,
    val lastUpdatedEpochMs: Long? = null,
    val returnHomeThresholdPercent: Int = DEFAULT_RETURN_HOME_PERCENT,
    val homeLatitude: Double? = null,
    val homeLongitude: Double? = null,
    val errorMessage: String? = null,
    val lastCommandLabel: String? = null,
    val lastCommandEpochMs: Long? = null,
    val discoveredBleDevices: List<DiscoveredBleRover> = emptyList()
) {
    val isConnected: Boolean
        get() = source != RoverConnectionSource.DISCONNECTED && phase == RoverConnectionPhase.CONNECTED

    val urgency: BatteryUrgency
        get() = RoverTelemetryParser.determineUrgency(
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            returnHomeThresholdPercent = returnHomeThresholdPercent
        )

    val needsReturnHome: Boolean
        get() = isConnected && urgency == BatteryUrgency.CRITICAL_RETURN_HOME

    val lowWarningThresholdPercent: Int
        get() = (returnHomeThresholdPercent + 15).coerceAtMost(50)

    companion object {
        const val DEFAULT_RETURN_HOME_PERCENT = 20
    }
}

object RoverTelemetryParser {

    fun parseBleBatteryCharacteristic(bytes: ByteArray?): Int? {
        if (bytes == null || bytes.isEmpty()) return null
        val unsigned = bytes[0].toInt() and 0xFF
        return unsigned.coerceIn(0, 100)
    }

    fun parseJsonTelemetry(rawJson: String): ParsedTelemetryReading? {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) return null
        val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return null

        val percentKeys = listOf("batteryPercent", "battery_percent", "battery", "soc", "level", "percent")
        var foundPercent: Int? = null
        for (key in percentKeys) {
            if (json.has(key) && !json.isNull(key)) {
                val rawVal = json.optDouble(key, Double.NaN)
                if (!rawVal.isNaN()) {
                    foundPercent = rawVal.toInt().coerceIn(0, 100)
                    break
                }
            }
        }
        val battery = foundPercent ?: return null

        val voltage = listOf("voltage", "volts", "batteryVoltage", "battery_voltage")
            .firstNotNullOfOrNull { key ->
                if (json.has(key) && !json.isNull(key)) {
                    val v = json.optDouble(key, Double.NaN)
                    if (!v.isNaN() && v > 0.0) v else null
                } else {
                    null
                }
            }

        val charging = when {
            json.has("isCharging") -> json.optBoolean("isCharging", false)
            json.has("charging") -> json.optBoolean("charging", false)
            else -> false
        }

        val roverName = listOf("roverName", "rover_name", "name", "device")
            .firstNotNullOfOrNull { key ->
                json.optString(key, "").trim().takeIf { it.isNotEmpty() }
            }

        return ParsedTelemetryReading(
            batteryPercent = battery,
            voltageVolts = voltage,
            isCharging = charging,
            roverName = roverName
        )
    }

    fun determineUrgency(
        batteryPercent: Int?,
        isCharging: Boolean,
        returnHomeThresholdPercent: Int = RoverTelemetryState.DEFAULT_RETURN_HOME_PERCENT
    ): BatteryUrgency {
        if (batteryPercent == null) return BatteryUrgency.UNKNOWN
        if (isCharging) return BatteryUrgency.CHARGING
        val critical = returnHomeThresholdPercent.coerceIn(5, 45)
        val low = (critical + 15).coerceAtMost(60)
        return when {
            batteryPercent <= critical -> BatteryUrgency.CRITICAL_RETURN_HOME
            batteryPercent <= low -> BatteryUrgency.LOW_WARNING
            else -> BatteryUrgency.NOMINAL
        }
    }
}
