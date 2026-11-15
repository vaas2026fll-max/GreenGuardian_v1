package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BatteryUnknown
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Battery0Bar
import androidx.compose.material.icons.filled.Battery1Bar
import androidx.compose.material.icons.filled.Battery2Bar
import androidx.compose.material.icons.filled.Battery3Bar
import androidx.compose.material.icons.filled.Battery4Bar
import androidx.compose.material.icons.filled.Battery5Bar
import androidx.compose.material.icons.filled.Battery6Bar
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.telemetry.BatteryUrgency
import com.example.telemetry.RoverConnectionPhase
import com.example.telemetry.RoverConnectionSource
import com.example.telemetry.RoverTelemetryState
import com.example.util.GeoUtils
import com.example.util.TimeUtils
import java.util.Locale

@Composable
fun RoverBatteryStatusBar(
    telemetry: RoverTelemetryState,
    onClickBatteryBadge: () -> Unit,
    onReturnHomeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val urgency = telemetry.urgency
    val isCritical = telemetry.needsReturnHome

    val pulseAlpha = if (isCritical) {
        val transition = rememberInfiniteTransition(label = "rover_critical_pulse")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.72f,
            animationSpec = infiniteRepeatable(
                animation = tween(650),
                repeatMode = RepeatMode.Reverse
            ),
            label = "rover_critical_alpha"
        )
        alpha
    } else {
        1f
    }

    val pillContainerColor by animateColorAsState(
        targetValue = when {
            !telemetry.isConnected && telemetry.phase != RoverConnectionPhase.CONNECTING ->
                MaterialTheme.colorScheme.surfaceVariant
            urgency == BatteryUrgency.CRITICAL_RETURN_HOME -> Color(0xFFDC2626)
            urgency == BatteryUrgency.LOW_WARNING -> MaterialTheme.colorScheme.tertiaryContainer
            urgency == BatteryUrgency.CHARGING || urgency == BatteryUrgency.NOMINAL ->
                MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        label = "battery_pill_bg"
    )

    val pillContentColor by animateColorAsState(
        targetValue = when {
            !telemetry.isConnected && telemetry.phase != RoverConnectionPhase.CONNECTING ->
                MaterialTheme.colorScheme.onSurfaceVariant
            urgency == BatteryUrgency.CRITICAL_RETURN_HOME -> Color.White
            urgency == BatteryUrgency.LOW_WARNING -> MaterialTheme.colorScheme.onTertiaryContainer
            urgency == BatteryUrgency.CHARGING || urgency == BatteryUrgency.NOMINAL ->
                MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "battery_pill_fg"
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("rover_status_bar")
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (telemetry.isConnected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.SmartToy,
                                contentDescription = "Connected rover telemetry",
                                tint = if (telemetry.isConnected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (telemetry.isConnected || telemetry.phase == RoverConnectionPhase.CONNECTING) {
                                    telemetry.roverName
                                } else {
                                    "Rover Offline"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (telemetry.source != RoverConnectionSource.DISCONNECTED) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = telemetry.source.shortLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }

                        val subtitleText = when {
                            telemetry.phase == RoverConnectionPhase.CONNECTING ->
                                "Connecting to rover telemetry..."
                            telemetry.isConnected -> {
                                val timePart = telemetry.lastUpdatedEpochMs?.let {
                                    TimeUtils.formatCstClock(it)
                                } ?: "Live"
                                val voltagePart = telemetry.voltageVolts?.let {
                                    String.format(Locale.US, " • %.1fV", it)
                                }.orEmpty()
                                "$timePart$voltagePart"
                            }
                            telemetry.errorMessage != null -> telemetry.errorMessage
                            else -> "Tap battery pill to link rover"
                        }
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (telemetry.errorMessage != null && !telemetry.isConnected) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = pillContainerColor,
                    modifier = Modifier
                        .alpha(pulseAlpha)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onClickBatteryBadge)
                        .testTag("rover_battery_indicator")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (telemetry.phase == RoverConnectionPhase.CONNECTING) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = pillContentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = batteryIconFor(
                                    percent = telemetry.batteryPercent,
                                    isCharging = telemetry.isCharging,
                                    urgency = urgency
                                ),
                                contentDescription = "Rover battery level",
                                tint = pillContentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        val pctLabel = when {
                            telemetry.phase == RoverConnectionPhase.CONNECTING -> "Sync"
                            telemetry.batteryPercent != null -> {
                                val suffix = when (urgency) {
                                    BatteryUrgency.CRITICAL_RETURN_HOME -> " • HOME"
                                    BatteryUrgency.LOW_WARNING -> " • LOW"
                                    BatteryUrgency.CHARGING -> " • CHG"
                                    else -> ""
                                }
                                "${telemetry.batteryPercent}%$suffix"
                            }
                            else -> "Connect"
                        }
                        Text(
                            text = pctLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = pillContentColor,
                            maxLines = 1
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isCritical) {
                Surface(
                    color = Color(0xFF991B1B),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rover_return_home_alert_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = "Low battery return home alert",
                                tint = Color(0xFFFDE047),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Rover battery ${telemetry.batteryPercent ?: 0}% (≤${telemetry.returnHomeThresholdPercent}%). Return to home base now.",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onReturnHomeClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF991B1B)
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("status_bar_return_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Home,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Return Home",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RoverConnectionSheet(
    telemetry: RoverTelemetryState,
    hasLocationFix: Boolean,
    userLat: Double,
    userLng: Double,
    hasBleHardware: Boolean,
    hasBlePermissions: Boolean,
    requiredBlePermissions: Array<String>,
    onStartBleScan: () -> Unit,
    onStopBleScan: () -> Unit,
    onConnectBleDevice: (address: String, name: String) -> Unit,
    onConnectWifiEndpoint: (url: String) -> Unit,
    onConnectOnboardBattery: () -> Unit,
    onDisconnect: () -> Unit,
    onSetReturnHomeThreshold: (Int) -> Unit,
    onSetCurrentGpsAsHome: () -> Unit,
    onGuideHome: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var wifiUrlInput by remember(telemetry.deviceAddressOrUrl) {
        mutableStateOf(
            telemetry.deviceAddressOrUrl?.takeIf { it.startsWith("http") }
                ?: "http://192.168.4.1/telemetry"
        )
    }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val allGranted = perms.values.all { it }
        if (allGranted) {
            onStartBleScan()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            onStopBleScan()
            onDismiss()
        },
        sheetState = sheetState,
        modifier = Modifier.testTag("rover_connection_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Rover Battery & Telemetry",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Real-time power link so you know when to recall your rover",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (telemetry.isConnected) {
                    TextButton(
                        onClick = onDisconnect,
                        modifier = Modifier.testTag("disconnect_rover_button")
                    ) {
                        Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Disconnect")
                    }
                }
            }

            // Live Battery Telemetry Card
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = when (telemetry.urgency) {
                        BatteryUrgency.CRITICAL_RETURN_HOME -> Color(0xFFFEE2E2)
                        BatteryUrgency.LOW_WARNING -> MaterialTheme.colorScheme.tertiaryContainer
                        BatteryUrgency.CHARGING, BatteryUrgency.NOMINAL -> MaterialTheme.colorScheme.primaryContainer
                        BatteryUrgency.UNKNOWN -> MaterialTheme.colorScheme.surfaceVariant
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val contentTint = when (telemetry.urgency) {
                        BatteryUrgency.CRITICAL_RETURN_HOME -> Color(0xFF7F1D1D)
                        BatteryUrgency.LOW_WARNING -> MaterialTheme.colorScheme.onTertiaryContainer
                        BatteryUrgency.CHARGING, BatteryUrgency.NOMINAL -> MaterialTheme.colorScheme.onPrimaryContainer
                        BatteryUrgency.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = batteryIconFor(
                                    percent = telemetry.batteryPercent,
                                    isCharging = telemetry.isCharging,
                                    urgency = telemetry.urgency
                                ),
                                contentDescription = null,
                                tint = contentTint,
                                modifier = Modifier.size(32.dp)
                            )
                            Column {
                                Text(
                                    text = if (telemetry.batteryPercent != null) {
                                        "${telemetry.batteryPercent}% Battery"
                                    } else {
                                        "Not Connected"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = contentTint
                                )
                                Text(
                                    text = when (telemetry.urgency) {
                                        BatteryUrgency.CRITICAL_RETURN_HOME -> "CRITICAL: Return rover to home base now"
                                        BatteryUrgency.LOW_WARNING -> "Low reserve: finish current row soon"
                                        BatteryUrgency.CHARGING -> "Charging / Docked power"
                                        BatteryUrgency.NOMINAL -> "Healthy power reserve"
                                        BatteryUrgency.UNKNOWN -> "Connect BLE, Wi-Fi HTTP, or On-Board battery"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = contentTint
                                )
                            }
                        }
                    }

                    if (telemetry.batteryPercent != null) {
                        LinearProgressIndicator(
                            progress = { (telemetry.batteryPercent / 100f).coerceIn(0f, 1f) },
                            color = if (telemetry.urgency == BatteryUrgency.CRITICAL_RETURN_HOME) {
                                Color(0xFFDC2626)
                            } else {
                                contentTint
                            },
                            trackColor = contentTint.copy(alpha = 0.2f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = buildString {
                                    append("Source: ${telemetry.source.shortLabel}")
                                    telemetry.voltageVolts?.let {
                                        append(String.format(Locale.US, " • %.2f V", it))
                                    }
                                    telemetry.signalRssiDbm?.let {
                                        append(" • $it dBm")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = contentTint
                            )
                            telemetry.lastUpdatedEpochMs?.let { ts ->
                                Text(
                                    text = TimeUtils.formatCstClock(ts),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = contentTint
                                )
                            }
                        }
                    }

                    if (telemetry.errorMessage != null) {
                        Text(
                            text = telemetry.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Return-Home Threshold + Home Base Controls
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Return-Home Threshold: ${telemetry.returnHomeThresholdPercent}%",
                        style = MaterialTheme.typography.titleSmall
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(15, 20, 25, 30).forEach { threshold ->
                            FilterChip(
                                selected = telemetry.returnHomeThresholdPercent == threshold,
                                onClick = { onSetReturnHomeThreshold(threshold) },
                                label = { Text("$threshold%") },
                                modifier = Modifier.testTag("threshold_chip_$threshold")
                            )
                        }
                    }

                    val homeLabel = if (telemetry.homeLatitude != null && telemetry.homeLongitude != null) {
                        "Home Base: ${GeoUtils.formatCoords(telemetry.homeLatitude, telemetry.homeLongitude)}"
                    } else {
                        "Home Base: Auto-anchors from first GPS fix or route start"
                    }
                    Text(
                        text = homeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onSetCurrentGpsAsHome,
                            enabled = hasLocationFix,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (hasLocationFix) "Set Home (${GeoUtils.formatCoords(userLat, userLng).take(11)}…)" else "No GPS Yet", maxLines = 1)
                        }
                        Button(
                            onClick = {
                                onGuideHome()
                                onDismiss()
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sheet_guide_home_button")
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Guide Home", maxLines = 1)
                        }
                    }
                }
            }

            // Option 1: Bluetooth LE GATT Battery Service
            Card(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(
                                    text = "Bluetooth LE Rover (GATT 0x180F)",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Reads standard BLE Battery Service from ESP32 / field rover",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (telemetry.phase == RoverConnectionPhase.SCANNING) {
                                onStopBleScan()
                            } else if (hasBlePermissions) {
                                onStartBleScan()
                            } else {
                                blePermissionLauncher.launch(requiredBlePermissions)
                            }
                        },
                        enabled = hasBleHardware,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("scan_ble_rovers_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            when {
                                !hasBleHardware -> "BLE Unavailable on This Device"
                                telemetry.phase == RoverConnectionPhase.SCANNING -> "Stop BLE Scan"
                                else -> "Scan Nearby BLE Rovers"
                            }
                        )
                    }

                    if (telemetry.discoveredBleDevices.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            telemetry.discoveredBleDevices.forEach { dev ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onConnectBleDevice(dev.address, dev.name) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = dev.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = "${dev.address} • ${if (dev.isBonded) "Paired" else "${dev.rssi} dBm"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = "Connect",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Option 2: Wi-Fi / LAN Telemetry JSON Endpoint
            Card(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(
                                text = "Rover Wi-Fi Telemetry URL",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Polls JSON {\"batteryPercent\": 82, \"voltage\": 12.4}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = wifiUrlInput,
                        onValueChange = { wifiUrlInput = it },
                        label = { Text("Telemetry Endpoint URL") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rover_wifi_url_input")
                    )

                    OutlinedButton(
                        onClick = { onConnectWifiEndpoint(wifiUrlInput) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("connect_wifi_rover_button")
                    ) {
                        Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connect Live Wi-Fi Telemetry")
                    }
                }
            }

            // Option 3: On-Board Phone Battery (Real Android BatteryManager)
            Card(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(
                                text = "On-Board Phone Mode",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Monitors this device's real BatteryManager when mounted directly on the rover.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onConnectOnboardBattery,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("connect_onboard_battery_button")
                    ) {
                        Icon(Icons.Filled.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Monitor This Device Battery")
                    }
                }
            }
        }
    }
}

fun batteryIconFor(
    percent: Int?,
    isCharging: Boolean,
    urgency: BatteryUrgency
): ImageVector {
    if (percent == null) return Icons.AutoMirrored.Filled.BatteryUnknown
    if (isCharging) return Icons.Filled.BatteryChargingFull
    if (urgency == BatteryUrgency.CRITICAL_RETURN_HOME) return Icons.Filled.BatteryAlert
    return when {
        percent >= 92 -> Icons.Filled.BatteryFull
        percent >= 78 -> Icons.Filled.Battery6Bar
        percent >= 62 -> Icons.Filled.Battery5Bar
        percent >= 48 -> Icons.Filled.Battery4Bar
        percent >= 34 -> Icons.Filled.Battery3Bar
        percent >= 20 -> Icons.Filled.Battery2Bar
        percent >= 8 -> Icons.Filled.Battery1Bar
        else -> Icons.Filled.Battery0Bar
    }
}
