package com.example.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class RoverTelemetryManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(RoverTelemetryState())
    val state: StateFlow<RoverTelemetryState> = _state.asStateFlow()

    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(BluetoothManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private var activeScanner: BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private var scanTimeoutJob: Job? = null

    private var activeGatt: BluetoothGatt? = null
    private var batteryCharacteristic: BluetoothGattCharacteristic? = null
    private var commandCharacteristic: BluetoothGattCharacteristic? = null
    private var bleRefreshJob: Job? = null
    private var wifiPollJob: Job? = null
    private var onboardReceiverRegistered = false

    private val onboardBatteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return
            if (_state.value.source != RoverConnectionSource.ONBOARD_DEVICE_BATTERY) return
            applyOnboardBatteryIntent(intent)
        }
    }

    fun hasBleHardware(): Boolean {
        return appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
            bluetoothAdapter != null
    }

    fun isBluetoothEnabled(): Boolean {
        return runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)
    }

    fun hasRequiredBlePermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredBlePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    @SuppressLint("MissingPermission")
    fun startBleScan() {
        if (!hasBleHardware()) {
            _state.update {
                it.copy(
                    phase = RoverConnectionPhase.ERROR,
                    errorMessage = "Bluetooth Low Energy hardware is unavailable on this device."
                )
            }
            return
        }
        if (!hasRequiredBlePermissions()) {
            _state.update {
                it.copy(
                    phase = RoverConnectionPhase.ERROR,
                    errorMessage = "Nearby devices (Bluetooth) permission is required to scan for rovers."
                )
            }
            return
        }
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            _state.update {
                it.copy(
                    phase = RoverConnectionPhase.ERROR,
                    errorMessage = "Turn on Bluetooth on your device to discover BLE rovers."
                )
            }
            return
        }

        stopBleScan()

        val bonded = runCatching {
            adapter.bondedDevices.orEmpty().map { dev ->
                DiscoveredBleRover(
                    name = dev.name?.takeIf { n -> n.isNotBlank() } ?: "Paired Rover (${dev.address.takeLast(5)})",
                    address = dev.address,
                    rssi = -65,
                    isBonded = true
                )
            }
        }.getOrDefault(emptyList())

        _state.update {
            it.copy(
                phase = RoverConnectionPhase.SCANNING,
                errorMessage = null,
                discoveredBleDevices = bonded.distinctBy { d -> d.address }
            )
        }

        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _state.update {
                it.copy(
                    phase = if (bonded.isNotEmpty()) RoverConnectionPhase.IDLE else RoverConnectionPhase.ERROR,
                    errorMessage = if (bonded.isEmpty()) "BLE scanner unavailable on this adapter." else null
                )
            }
            return
        }

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                val devName = result.scanRecord?.deviceName
                    ?: runCatching { device.name }.getOrNull()
                    ?: "Rover BLE (${device.address.takeLast(5)})"
                val entry = DiscoveredBleRover(
                    name = devName,
                    address = device.address,
                    rssi = result.rssi,
                    isBonded = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)
                )
                _state.update { curr ->
                    val merged = (curr.discoveredBleDevices.filterNot { it.address == entry.address } + entry)
                        .sortedByDescending { it.rssi }
                        .take(16)
                    curr.copy(discoveredBleDevices = merged)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                _state.update {
                    it.copy(
                        phase = RoverConnectionPhase.ERROR,
                        errorMessage = "BLE scan failed (code $errorCode)."
                    )
                }
            }
        }

        activeScanner = scanner
        scanCallback = cb
        try {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, cb)
            scanTimeoutJob = scope.launch {
                delay(BLE_SCAN_DURATION_MS)
                stopBleScan()
            }
        } catch (se: SecurityException) {
            _state.update {
                it.copy(
                    phase = RoverConnectionPhase.ERROR,
                    errorMessage = se.localizedMessage ?: "Bluetooth permission denied."
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopBleScan() {
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        val cb = scanCallback
        val scanner = activeScanner
        scanCallback = null
        activeScanner = null
        if (cb != null && scanner != null && hasRequiredBlePermissions()) {
            runCatching { scanner.stopScan(cb) }
        }
        _state.update { curr ->
            if (curr.phase == RoverConnectionPhase.SCANNING) {
                curr.copy(
                    phase = if (curr.isConnected) RoverConnectionPhase.CONNECTED else RoverConnectionPhase.IDLE
                )
            } else {
                curr
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectBleDevice(address: String, displayName: String) {
        if (!hasRequiredBlePermissions()) {
            _state.update {
                it.copy(
                    phase = RoverConnectionPhase.ERROR,
                    errorMessage = "Bluetooth permission required to connect to $displayName."
                )
            }
            return
        }
        val adapter = bluetoothAdapter ?: return
        stopBleScan()
        disconnectInternal(keepHomeAndThreshold = true)

        _state.update {
            it.copy(
                source = RoverConnectionSource.BLE_GATT,
                phase = RoverConnectionPhase.CONNECTING,
                roverName = displayName,
                deviceAddressOrUrl = address,
                batteryPercent = null,
                voltageVolts = null,
                isCharging = false,
                errorMessage = null
            )
        }

        val gattCallback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    _state.update { it.copy(phase = RoverConnectionPhase.CONNECTED, errorMessage = null) }
                    runCatching { gatt.discoverServices() }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    bleRefreshJob?.cancel()
                    batteryCharacteristic = null
                    runCatching { gatt.close() }
                    if (activeGatt == gatt) activeGatt = null
                    _state.update {
                        it.copy(
                            source = RoverConnectionSource.DISCONNECTED,
                            phase = if (status != BluetoothGatt.GATT_SUCCESS) RoverConnectionPhase.ERROR else RoverConnectionPhase.IDLE,
                            roverName = "No Rover Connected",
                            batteryPercent = null,
                            voltageVolts = null,
                            signalRssiDbm = null,
                            errorMessage = if (status != BluetoothGatt.GATT_SUCCESS) {
                                "Rover BLE link dropped (status $status)."
                            } else {
                                null
                            }
                        )
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    _state.update {
                        it.copy(
                            phase = RoverConnectionPhase.ERROR,
                            errorMessage = "Could not inspect BLE services on rover (status $status)."
                        )
                    }
                    return
                }
                val batteryService = gatt.getService(UUID_BATTERY_SERVICE)
                val levelChar = batteryService?.getCharacteristic(UUID_BATTERY_LEVEL_CHAR)
                commandCharacteristic = findWritableCommandCharacteristic(gatt)
                if (levelChar == null) {
                    _state.update {
                        it.copy(
                            phase = RoverConnectionPhase.ERROR,
                            errorMessage = "$displayName does not expose the standard BLE Battery Service (0x180F)."
                        )
                    }
                    return
                }
                batteryCharacteristic = levelChar
                runCatching { gatt.readCharacteristic(levelChar) }
                enableBleNotifications(gatt, levelChar)
                startBlePeriodicRefresh(gatt, levelChar)
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == UUID_BATTERY_LEVEL_CHAR) {
                    applyBleBatteryBytes(value)
                }
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Android 13")
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == UUID_BATTERY_LEVEL_CHAR) {
                    applyBleBatteryBytes(characteristic.value)
                }
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                if (characteristic.uuid == UUID_BATTERY_LEVEL_CHAR) {
                    applyBleBatteryBytes(value)
                }
            }

            @Suppress("DEPRECATION")
            @Deprecated("Deprecated in Android 13")
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic
            ) {
                if (characteristic.uuid == UUID_BATTERY_LEVEL_CHAR) {
                    applyBleBatteryBytes(characteristic.value)
                }
            }

            override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    _state.update { it.copy(signalRssiDbm = rssi) }
                }
            }
        }

        try {
            val device = adapter.getRemoteDevice(address)
            activeGatt = device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    source = RoverConnectionSource.DISCONNECTED,
                    phase = RoverConnectionPhase.ERROR,
                    roverName = "No Rover Connected",
                    errorMessage = e.localizedMessage ?: "Failed to connect BLE rover."
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableBleNotifications(gatt: BluetoothGatt, char: BluetoothGattCharacteristic) {
        val props = char.properties
        if (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0) return
        runCatching {
            gatt.setCharacteristicNotification(char, true)
            val descriptor = char.getDescriptor(UUID_CCCD) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                gatt.writeDescriptor(descriptor)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBlePeriodicRefresh(gatt: BluetoothGatt, char: BluetoothGattCharacteristic) {
        bleRefreshJob?.cancel()
        bleRefreshJob = scope.launch {
            while (isActive && activeGatt == gatt) {
                delay(BLE_POLL_INTERVAL_MS)
                if (hasRequiredBlePermissions()) {
                    runCatching {
                        gatt.readCharacteristic(char)
                        gatt.readRemoteRssi()
                    }
                }
            }
        }
    }

    private fun applyBleBatteryBytes(bytes: ByteArray?) {
        val pct = RoverTelemetryParser.parseBleBatteryCharacteristic(bytes) ?: return
        _state.update {
            it.copy(
                phase = RoverConnectionPhase.CONNECTED,
                batteryPercent = pct,
                lastUpdatedEpochMs = System.currentTimeMillis(),
                errorMessage = null
            )
        }
    }

    fun connectWifiEndpoint(rawUrl: String) {
        val normalizedUrl = rawUrl.trim()
        if (!normalizedUrl.startsWith("http://") && !normalizedUrl.startsWith("https://")) {
            _state.update {
                it.copy(
                    phase = RoverConnectionPhase.ERROR,
                    errorMessage = "Enter a valid http:// or https:// rover telemetry URL."
                )
            }
            return
        }
        stopBleScan()
        disconnectInternal(keepHomeAndThreshold = true)

        _state.update {
            it.copy(
                source = RoverConnectionSource.WIFI_HTTP,
                phase = RoverConnectionPhase.CONNECTING,
                roverName = "Wi-Fi Rover",
                deviceAddressOrUrl = normalizedUrl,
                batteryPercent = null,
                voltageVolts = null,
                isCharging = false,
                errorMessage = null
            )
        }

        wifiPollJob = scope.launch {
            while (isActive) {
                val result = withContext(Dispatchers.IO) {
                    fetchWifiTelemetryJson(normalizedUrl)
                }
                result.onSuccess { reading ->
                    _state.update { curr ->
                        curr.copy(
                            source = RoverConnectionSource.WIFI_HTTP,
                            phase = RoverConnectionPhase.CONNECTED,
                            roverName = reading.roverName ?: curr.roverName.ifBlank { "Wi-Fi Rover" },
                            batteryPercent = reading.batteryPercent,
                            voltageVolts = reading.voltageVolts,
                            isCharging = reading.isCharging,
                            lastUpdatedEpochMs = System.currentTimeMillis(),
                            errorMessage = null
                        )
                    }
                }.onFailure { err ->
                    _state.update { curr ->
                        curr.copy(
                            phase = RoverConnectionPhase.ERROR,
                            errorMessage = err.localizedMessage ?: "Unable to read rover telemetry JSON."
                        )
                    }
                }
                delay(WIFI_POLL_INTERVAL_MS)
            }
        }
    }

    private fun fetchWifiTelemetryJson(urlString: String): Result<ParsedTelemetryReading> = runCatching {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 3500
            readTimeout = 3500
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Rover HTTP $code from telemetry endpoint.")
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            RoverTelemetryParser.parseJsonTelemetry(body)
                ?: throw IllegalStateException("Invalid telemetry JSON: expected batteryPercent field.")
        } finally {
            conn.disconnect()
        }
    }

    fun connectOnboardDeviceBattery() {
        stopBleScan()
        disconnectInternal(keepHomeAndThreshold = true)

        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val stickyIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(onboardBatteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(onboardBatteryReceiver, filter)
        }
        onboardReceiverRegistered = true

        _state.update {
            it.copy(
                source = RoverConnectionSource.ONBOARD_DEVICE_BATTERY,
                phase = RoverConnectionPhase.CONNECTED,
                roverName = "On-Board Phone Rover",
                deviceAddressOrUrl = "System BatteryManager",
                errorMessage = null
            )
        }

        if (stickyIntent != null) {
            applyOnboardBatteryIntent(stickyIntent)
        } else {
            val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ?.takeIf { it in 0..100 }
            if (pct != null) {
                _state.update {
                    it.copy(
                        batteryPercent = pct,
                        lastUpdatedEpochMs = System.currentTimeMillis()
                    )
                }
            }
        }
    }

    private fun applyOnboardBatteryIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val computedPct = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
        } else {
            val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        }
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val voltageV = if (voltageMv > 0) voltageMv / 1000.0 else null

        if (computedPct != null) {
            _state.update {
                it.copy(
                    phase = RoverConnectionPhase.CONNECTED,
                    batteryPercent = computedPct,
                    voltageVolts = voltageV,
                    isCharging = isCharging,
                    lastUpdatedEpochMs = System.currentTimeMillis(),
                    errorMessage = null
                )
            }
        }
    }

    fun setReturnHomeThreshold(percent: Int) {
        _state.update {
            it.copy(returnHomeThresholdPercent = percent.coerceIn(5, 45))
        }
    }

    fun setHomeBase(lat: Double, lng: Double) {
        _state.update {
            it.copy(homeLatitude = lat, homeLongitude = lng)
        }
    }

    @SuppressLint("MissingPermission")
    fun sendCommand(
        command: RoverCommand,
        routeName: String? = null,
        waypointCount: Int = 0
    ) {
        val now = System.currentTimeMillis()
        _state.update {
            it.copy(
                lastCommandLabel = command.displayLabel,
                lastCommandEpochMs = now
            )
        }

        val curr = _state.value
        when (curr.source) {
            RoverConnectionSource.BLE_GATT -> {
                val gatt = activeGatt
                val cmdChar = commandCharacteristic
                if (gatt != null && cmdChar != null && hasRequiredBlePermissions()) {
                    val payload = command.wireCode.toByteArray(Charsets.UTF_8)
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            gatt.writeCharacteristic(
                                cmdChar,
                                payload,
                                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            cmdChar.value = payload
                            @Suppress("DEPRECATION")
                            gatt.writeCharacteristic(cmdChar)
                        }
                    }
                }
            }
            RoverConnectionSource.WIFI_HTTP -> {
                val telemetryUrl = curr.deviceAddressOrUrl ?: return
                scope.launch(Dispatchers.IO) {
                    postWifiRoverCommand(telemetryUrl, command, routeName, waypointCount, now)
                }
            }
            RoverConnectionSource.ONBOARD_DEVICE_BATTERY,
            RoverConnectionSource.DISCONNECTED -> Unit
        }
    }

    private fun findWritableCommandCharacteristic(gatt: BluetoothGatt): BluetoothGattCharacteristic? {
        val nordicUartService = gatt.getService(UUID_NORDIC_UART_SERVICE)
        val nordicRx = nordicUartService?.getCharacteristic(UUID_NORDIC_UART_RX)
        if (nordicRx != null) return nordicRx

        return gatt.services.orEmpty()
            .flatMap { it.characteristics.orEmpty() }
            .firstOrNull { ch ->
                (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                    (ch.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            }
    }

    private fun postWifiRoverCommand(
        telemetryUrl: String,
        command: RoverCommand,
        routeName: String?,
        waypointCount: Int,
        timestampMs: Long
    ) {
        runCatching {
            val base = telemetryUrl.substringBeforeLast("/", telemetryUrl).trimEnd('/')
            val cmdUrl = if (telemetryUrl.endsWith("/command")) telemetryUrl else "$base/command"
            val conn = (URL(cmdUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 2500
                readTimeout = 2500
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                val payload = org.json.JSONObject().apply {
                    put("command", command.wireCode)
                    put("label", command.displayLabel)
                    if (!routeName.isNullOrBlank()) put("routeName", routeName)
                    put("waypointCount", waypointCount)
                    put("timestampMs", timestampMs)
                }.toString()
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                conn.responseCode
            } finally {
                conn.disconnect()
            }
        }
    }

    fun disconnect() {
        stopBleScan()
        disconnectInternal(keepHomeAndThreshold = true)
    }

    @SuppressLint("MissingPermission")
    private fun disconnectInternal(keepHomeAndThreshold: Boolean) {
        bleRefreshJob?.cancel()
        bleRefreshJob = null
        wifiPollJob?.cancel()
        wifiPollJob = null
        batteryCharacteristic = null
        commandCharacteristic = null

        val gatt = activeGatt
        activeGatt = null
        if (gatt != null) {
            runCatching {
                if (hasRequiredBlePermissions()) gatt.disconnect()
                gatt.close()
            }
        }

        if (onboardReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(onboardBatteryReceiver) }
            onboardReceiverRegistered = false
        }

        _state.update { curr ->
            curr.copy(
                source = RoverConnectionSource.DISCONNECTED,
                phase = RoverConnectionPhase.IDLE,
                roverName = "No Rover Connected",
                deviceAddressOrUrl = null,
                batteryPercent = null,
                voltageVolts = null,
                isCharging = false,
                signalRssiDbm = null,
                lastUpdatedEpochMs = null,
                errorMessage = null,
                homeLatitude = if (keepHomeAndThreshold) curr.homeLatitude else null,
                homeLongitude = if (keepHomeAndThreshold) curr.homeLongitude else null
            )
        }
    }

    fun release() {
        try {
            stopBleScan()
            disconnectInternal(keepHomeAndThreshold = false)
            scope.cancel()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing RoverTelemetryManager", e)
        }
    }

    private companion object {
        const val TAG = "RoverTelemetryMgr"
        const val BLE_SCAN_DURATION_MS = 12_000L
        const val BLE_POLL_INTERVAL_MS = 5_000L
        const val WIFI_POLL_INTERVAL_MS = 3_000L
        val UUID_BATTERY_SERVICE: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        val UUID_BATTERY_LEVEL_CHAR: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
        val UUID_CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        val UUID_NORDIC_UART_SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        val UUID_NORDIC_UART_RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
    }
}
