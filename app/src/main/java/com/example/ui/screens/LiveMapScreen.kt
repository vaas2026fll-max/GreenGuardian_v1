package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.model.DetectionStatus
import com.example.data.model.FieldRoute
import com.example.data.model.InvasiveDetection
import com.example.ui.components.FieldMapLayer
import com.example.ui.components.OsmFieldMapView
import com.example.ui.theme.InvasiveRed
import com.example.ui.viewmodel.ActiveRouteMissionState
import com.example.ui.viewmodel.DataUiState
import com.example.util.GeoUtils
import com.example.util.GoogleMapsHelper
import com.example.util.TimeUtils
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private const val ARRIVAL_RADIUS_METERS = 10.0

@Composable
fun LiveMapScreen(
    routesState: DataUiState<List<FieldRoute>>,
    detectionsState: DataUiState<List<InvasiveDetection>>,
    activeTargetId: String?,
    activeMission: ActiveRouteMissionState? = null,
    userLat: Double,
    userLng: Double,
    hasLocationFix: Boolean,
    onUpdateUserLocation: (Double, Double, Float) -> Unit,
    onSelectTarget: (String?) -> Unit,
    onUpdateDetectionStatus: (String, String) -> Unit,
    onStartRoute: (FieldRoute) -> Unit = {},
    onStopRoute: () -> Unit = {},
    onNextWaypoint: () -> Unit = {},
    onPrevWaypoint: () -> Unit = {},
    onScanRoute: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val routes = (routesState as? DataUiState.Success)?.data.orEmpty()
    val detections = (detectionsState as? DataUiState.Success)?.data.orEmpty()

    val activeDetections = remember(detections, hasLocationFix, userLat, userLng) {
        val active = detections.filter {
            it.status == DetectionStatus.PENDING_REVIEW || it.status == DetectionStatus.CONFIRMED_INVASIVE
        }
        if (hasLocationFix) {
            active.sortedBy { GeoUtils.distanceMeters(userLat, userLng, it.latitude, it.longitude) }
        } else {
            active
        }
    }

    val currentTarget = remember(detections, activeTargetId, activeDetections) {
        detections.firstOrNull { it.id == activeTargetId }
            ?: activeDetections.firstOrNull()
            ?: detections.firstOrNull()
    }

    var mapLayer by remember { mutableStateOf(FieldMapLayer.SATELLITE) }
    var centerLat by remember {
        mutableDoubleStateOf(
            currentTarget?.latitude
                ?: if (hasLocationFix) userLat else routes.firstOrNull()?.centerLat ?: 37.4220
        )
    }
    var centerLng by remember {
        mutableDoubleStateOf(
            currentTarget?.longitude
                ?: if (hasLocationFix) userLng else routes.firstOrNull()?.centerLng ?: -122.0841
        )
    }
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var zoomInTrigger by remember { mutableIntStateOf(0) }
    var zoomOutTrigger by remember { mutableIntStateOf(0) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var lastAlertedTargetId by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasLocationPermission = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    LaunchedEffect(Unit) {
        if (!hasLocationPermission) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    val latestOnUpdateUserLocation by androidx.compose.runtime.rememberUpdatedState(onUpdateUserLocation)

    @SuppressLint("MissingPermission")
    DisposableEffect(hasLocationPermission) {
        if (!hasLocationPermission) {
            onDispose { }
        } else {
            var client: com.google.android.gms.location.FusedLocationProviderClient? = null
            var callback: LocationCallback? = null
            try {
                if (!hasLocationFix) {
                    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
                    val lastLoc = lm?.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                        ?: lm?.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)
                    if (lastLoc != null) {
                        latestOnUpdateUserLocation(lastLoc.latitude, lastLoc.longitude, lastLoc.accuracy)
                    }
                }
                client = LocationServices.getFusedLocationProviderClient(context)
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
                    .setMinUpdateDistanceMeters(1.0f)
                    .build()
                callback = object : LocationCallback() {
                    override fun onLocationResult(result: LocationResult) {
                        val loc = result.lastLocation ?: return
                        latestOnUpdateUserLocation(loc.latitude, loc.longitude, loc.accuracy)
                    }
                }
                client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            } catch (_: Exception) {
            }
            onDispose {
                try {
                    if (callback != null) {
                        client?.removeLocationUpdates(callback)
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    val distanceMeters = remember(hasLocationFix, userLat, userLng, currentTarget) {
        if (hasLocationFix && currentTarget != null) {
            GeoUtils.distanceMeters(userLat, userLng, currentTarget.latitude, currentTarget.longitude)
        } else {
            null
        }
    }
    val targetBearing = remember(hasLocationFix, userLat, userLng, currentTarget) {
        if (hasLocationFix && currentTarget != null) {
            GeoUtils.bearingDegrees(userLat, userLng, currentTarget.latitude, currentTarget.longitude)
        } else {
            null
        }
    }
    val isArrived = distanceMeters != null && distanceMeters <= ARRIVAL_RADIUS_METERS

    val missionTargetWp = activeMission?.currentWaypoint
    val routeWpDistance = remember(hasLocationFix, userLat, userLng, activeMission, missionTargetWp) {
        if (hasLocationFix && activeMission != null && !activeMission.isCompleted && missionTargetWp != null) {
            GeoUtils.distanceMeters(userLat, userLng, missionTargetWp.lat, missionTargetWp.lng)
        } else {
            null
        }
    }
    val routeWpBearing = remember(hasLocationFix, userLat, userLng, activeMission, missionTargetWp) {
        if (hasLocationFix && activeMission != null && !activeMission.isCompleted && missionTargetWp != null) {
            GeoUtils.bearingDegrees(userLat, userLng, missionTargetWp.lat, missionTargetWp.lng)
        } else {
            null
        }
    }

    LaunchedEffect(activeMission?.routeId) {
        val wp = activeMission?.currentWaypoint
        if (wp != null) {
            centerLat = wp.lat
            centerLng = wp.lng
            recenterTrigger++
        }
    }

    LaunchedEffect(activeMission?.isCompleted) {
        if (activeMission?.isCompleted == true) {
            triggerArrivalHaptic(context)
        }
    }

    LaunchedEffect(isArrived, currentTarget?.id) {
        val targetId = currentTarget?.id
        if (isArrived && targetId != null && lastAlertedTargetId != targetId) {
            lastAlertedTargetId = targetId
            triggerArrivalHaptic(context)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        OsmFieldMapView(
            centerLat = centerLat,
            centerLng = centerLng,
            zoomLevel = 18.5,
            mapLayer = mapLayer,
            savedRoutes = routes,
            activeDraftWaypoints = emptyList(),
            detections = detections,
            activeTargetId = currentTarget?.id,
            activeMission = activeMission,
            userLat = if (hasLocationFix) userLat else null,
            userLng = if (hasLocationFix) userLng else null,
            isDrawingMode = false,
            recenterTrigger = recenterTrigger,
            zoomInTrigger = zoomInTrigger,
            zoomOutTrigger = zoomOutTrigger,
            onDetectionSelected = { det ->
                onSelectTarget(det.id)
                centerLat = det.latitude
                centerLng = det.longitude
                recenterTrigger++
            },
            modifier = Modifier.fillMaxSize()
        )

        // Top Google-Maps-Style Navigation HUD (Active Route OR Plant Target)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeMission != null) {
                ActiveRouteBanner(
                    mission = activeMission,
                    distanceMeters = routeWpDistance,
                    bearingDeg = routeWpBearing,
                    hasLocationPermission = hasLocationPermission,
                    onOpenExternalMaps = {
                        val wp = activeMission.currentWaypoint ?: activeMission.waypoints.lastOrNull()
                        if (wp != null) {
                            openExternalMapsSafely(
                                context = context,
                                lat = wp.lat,
                                lng = wp.lng,
                                label = "${activeMission.routeName} WP ${activeMission.currentWaypointIndex + 1}"
                            )
                        }
                    }
                )
            } else if (currentTarget != null) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = if (isArrived) Color(0xFF065F46) else MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_navigation_banner")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CompassNavArrow(
                                targetBearing = targetBearing,
                                isArrived = isArrived
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        isArrived -> "ARRIVED AT TARGET!"
                                        distanceMeters != null && targetBearing != null -> {
                                            "${GeoUtils.formatCompactDistance(distanceMeters)} ${GeoUtils.cardinalDirection(targetBearing)}"
                                        }
                                        !hasLocationPermission -> "Enable GPS for Live Turn Guidance"
                                        else -> "Acquiring Live GPS Fix..."
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${currentTarget.speciesName} • ${GeoUtils.formatCoords(currentTarget.latitude, currentTarget.longitude)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFD1FAE5)
                                )
                                if (distanceMeters != null && !isArrived) {
                                    val walkMinutes = ((distanceMeters / 1.2) / 60.0).roundToInt().coerceAtLeast(1)
                                    Text(
                                        text = "~$walkMinutes min walk • ${GeoUtils.formatDistance(distanceMeters)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.9f)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    openExternalMapsSafely(
                                        context = context,
                                        lat = currentTarget.latitude,
                                        lng = currentTarget.longitude,
                                        label = currentTarget.speciesName
                                    )
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("open_external_maps_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Open coordinates in Google Maps",
                                    tint = Color.White
                                )
                            }
                        }

                        if (distanceMeters != null) {
                            val proximity = (1f - (distanceMeters.toFloat() / 120f)).coerceIn(0.05f, 1f)
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { if (isArrived) 1f else proximity },
                                color = Color(0xFFA3E635),
                                trackColor = Color.White.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Explore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (routes.isNotEmpty()) {
                                "Select a saved route below to start live waypoint guidance, or scan footage to pin plants."
                            } else {
                                "Draw a route in Plan Route or scan rover footage to start field navigation."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (activeMission == null && routes.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(routes, key = { "start_${it.id}" }) { route ->
                        FilterChip(
                            selected = false,
                            onClick = { onStartRoute(route) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Start: ${route.name}") },
                            modifier = Modifier.testTag("live_start_route_chip_${route.id}")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = { zoomInTrigger++ },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Zoom in")
                }
                Spacer(modifier = Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = { zoomOutTrigger++ },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Remove, contentDescription = "Zoom out")
                }
                Spacer(modifier = Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = {
                        if (!hasLocationPermission) {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        } else if (hasLocationFix) {
                            centerLat = userLat
                            centerLng = userLng
                            recenterTrigger++
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.MyLocation, contentDescription = "Center on my GPS")
                }
                Spacer(modifier = Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = {
                        mapLayer = if (mapLayer == FieldMapLayer.SATELLITE) {
                            FieldMapLayer.TOPO_STREET
                        } else {
                            FieldMapLayer.SATELLITE
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Layers, contentDescription = "Toggle map layer")
                }
            }
        }

        if (activeMission != null) {
            ActiveRouteControlCard(
                mission = activeMission,
                onPrevWaypoint = {
                    onPrevWaypoint()
                    val prevIdx = (activeMission.currentWaypointIndex - 1).coerceAtLeast(0)
                    activeMission.waypoints.getOrNull(prevIdx)?.let { wp ->
                        centerLat = wp.lat
                        centerLng = wp.lng
                        recenterTrigger++
                    }
                },
                onNextWaypoint = {
                    onNextWaypoint()
                    val nextIdx = (activeMission.currentWaypointIndex + 1)
                        .coerceAtMost((activeMission.waypoints.size - 1).coerceAtLeast(0))
                    activeMission.waypoints.getOrNull(nextIdx)?.let { wp ->
                        centerLat = wp.lat
                        centerLng = wp.lng
                        recenterTrigger++
                    }
                },
                onScanRoute = { onScanRoute(activeMission.routeId) },
                onStopRoute = onStopRoute,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
            )
        } else if (currentTarget != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (activeDetections.size > 1) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        items(activeDetections, key = { it.id }) { det ->
                            val distLabel = if (hasLocationFix) {
                                " (${GeoUtils.formatCompactDistance(GeoUtils.distanceMeters(userLat, userLng, det.latitude, det.longitude))})"
                            } else {
                                ""
                            }
                            FilterChip(
                                selected = det.id == currentTarget.id,
                                onClick = {
                                    onSelectTarget(det.id)
                                    centerLat = det.latitude
                                    centerLng = det.longitude
                                    recenterTrigger++
                                },
                                label = { Text("${det.speciesName}$distLabel") }
                            )
                        }
                    }
                }

                TargetActionCard(
                    target = currentTarget,
                    hasNext = activeDetections.size > 1,
                    onConfirmInvasive = {
                        onUpdateDetectionStatus(currentTarget.id, DetectionStatus.CONFIRMED_INVASIVE)
                    },
                    onDismissFalsePositive = {
                        onUpdateDetectionStatus(currentTarget.id, DetectionStatus.FALSE_POSITIVE)
                    },
                    onMarkEradicated = {
                        onUpdateDetectionStatus(currentTarget.id, DetectionStatus.ERADICATED)
                    },
                    onNextTarget = {
                        val idx = activeDetections.indexOfFirst { it.id == currentTarget.id }
                        val next = activeDetections.getOrNull((idx + 1) % activeDetections.size)
                        if (next != null) {
                            onSelectTarget(next.id)
                            centerLat = next.latitude
                            centerLng = next.longitude
                            recenterTrigger++
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ActiveRouteBanner(
    mission: ActiveRouteMissionState,
    distanceMeters: Double?,
    bearingDeg: Double?,
    hasLocationPermission: Boolean,
    onOpenExternalMaps: () -> Unit
) {
    val total = mission.waypoints.size.coerceAtLeast(1)
    val doneCount = mission.completedWaypointIndices.size
    val progress = if (mission.isCompleted) 1f else (doneCount.toFloat() / total.toFloat()).coerceIn(0.05f, 1f)
    val wp = mission.currentWaypoint

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = when {
            mission.isEmergencyStopped -> InvasiveRed
            mission.isPaused -> MaterialTheme.colorScheme.tertiary
            mission.isCompleted -> Color(0xFF065F46)
            else -> MaterialTheme.colorScheme.primary
        },
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_route_banner")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompassNavArrow(
                    targetBearing = bearingDeg,
                    isArrived = mission.isCompleted
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            mission.isEmergencyStopped -> "EMERGENCY STOP ENGAGED"
                            mission.isPaused -> "MISSION PAUSED • WP ${mission.currentWaypointIndex + 1}/$total"
                            mission.isCompleted -> "ROUTE COMPLETED!"
                            distanceMeters != null && bearingDeg != null ->
                                "WP ${mission.currentWaypointIndex + 1}/$total • ${GeoUtils.formatCompactDistance(distanceMeters)} ${GeoUtils.cardinalDirection(bearingDeg)}"
                            !hasLocationPermission ->
                                "Waypoint ${mission.currentWaypointIndex + 1} of $total"
                            else ->
                                "WP ${mission.currentWaypointIndex + 1}/$total • Acquiring GPS..."
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${mission.routeName} • Started ${TimeUtils.formatCstClock(mission.startedAtEpochMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFD1FAE5)
                    )
                    if (wp != null && !mission.isCompleted) {
                        Text(
                            text = "Next: ${GeoUtils.formatCoords(wp.lat, wp.lng)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }

                IconButton(
                    onClick = onOpenExternalMaps,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("route_open_external_maps_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open waypoint in Google Maps",
                        tint = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                color = Color(0xFFA3E635),
                trackColor = Color.White.copy(alpha = 0.25f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
private fun ActiveRouteControlCard(
    mission: ActiveRouteMissionState,
    onPrevWaypoint: () -> Unit,
    onNextWaypoint: () -> Unit,
    onScanRoute: () -> Unit,
    onStopRoute: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Route,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = mission.routeName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (mission.isCompleted) {
                                "All ${mission.waypoints.size} waypoints reached"
                            } else {
                                "Progress: ${mission.completedWaypointIndices.size}/${mission.waypoints.size} waypoints reached"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                IconButton(
                    onClick = onStopRoute,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("stop_active_route_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Stop,
                        contentDescription = "Stop active route",
                        tint = InvasiveRed
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPrevWaypoint,
                    enabled = mission.currentWaypointIndex > 0 || mission.isCompleted,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("prev_waypoint_button")
                ) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Prev", maxLines = 1)
                }

                if (!mission.isCompleted) {
                    Button(
                        onClick = onNextWaypoint,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("next_waypoint_button")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (mission.currentWaypointIndex + 1 >= mission.waypoints.size) {
                                "Finish Route"
                            } else {
                                "Reached WP"
                            },
                            maxLines = 1
                        )
                    }
                } else {
                    Button(
                        onClick = onScanRoute,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("scan_completed_route_button")
                    ) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Scan Footage", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompassNavArrow(
    targetBearing: Double?,
    isArrived: Boolean
) {
    val context = LocalContext.current
    var deviceHeadingDeg by remember { mutableFloatStateOf(0f) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        var lastEmitMs = 0L
        val listener = object : SensorEventListener {
            private val rotationMatrix = FloatArray(9)
            private val orientationAngles = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastEmitMs < 80L) return
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)
                val azimuthDeg = ((Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0).toFloat()
                if (abs(azimuthDeg - deviceHeadingDeg) >= 2.5f) {
                    lastEmitMs = now
                    deviceHeadingDeg = azimuthDeg
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (rotationSensor != null) {
            try {
                sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
            } catch (_: Exception) {
            }
        }
        onDispose {
            try {
                sensorManager?.unregisterListener(listener)
            } catch (_: Exception) {
            }
        }
    }

    val rawRotation = if (targetBearing != null && !isArrived) {
        ((targetBearing - deviceHeadingDeg + 360.0) % 360.0).toFloat()
    } else {
        0f
    }
    val smoothRotation by animateFloatAsState(targetValue = rawRotation, label = "compass_arrow")

    Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.2f),
        modifier = Modifier.size(52.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isArrived) Icons.Filled.CheckCircle else Icons.Filled.Navigation,
                contentDescription = "Direction to target",
                tint = Color.White,
                modifier = Modifier
                    .size(28.dp)
                    .rotate(smoothRotation)
            )
        }
    }
}

@Composable
private fun TargetActionCard(
    target: InvasiveDetection,
    hasNext: Boolean,
    onConfirmInvasive: () -> Unit,
    onDismissFalsePositive: () -> Unit,
    onMarkEradicated: () -> Unit,
    onNextTarget: () -> Unit
) {
    val context = LocalContext.current
    val thumbFile = remember(target.localThumbnailPath) {
        if (target.localThumbnailPath.isBlank()) null
        else File(target.localThumbnailPath).takeIf { it.exists() }
    }

    val isTerminal = target.status == DetectionStatus.ERADICATED ||
        target.status == DetectionStatus.FALSE_POSITIVE

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = target.speciesName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.GpsFixed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = target.speciesName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${target.confidencePercent}% • ${target.severity} • ${TimeUtils.formatCstTimestamp(target.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (target.eradicationAdvice.isNotBlank()) {
                        Text(
                            text = target.eradicationAdvice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                }

                IconButton(
                    onClick = {
                        GoogleMapsHelper.openTurnByTurnAssistance(
                            context = context,
                            latitude = target.latitude,
                            longitude = target.longitude,
                            label = target.speciesName
                        )
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("target_google_maps_assist_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Walking assistance in Google Maps",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                if (hasNext) {
                    FilledTonalIconButton(
                        onClick = onNextTarget,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Filled.SkipNext, contentDescription = "Next invasive target")
                    }
                }
            }

            if (isTerminal) {
                Surface(
                    color = if (target.status == DetectionStatus.ERADICATED) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (target.status == DetectionStatus.ERADICATED) {
                            "Confirmed Invasive & Eradicated"
                        } else {
                            "Dismissed as Non-Invasive"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (target.status == DetectionStatus.PENDING_REVIEW) {
                        OutlinedButton(
                            onClick = onDismissFalsePositive,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("dismiss_false_positive_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Not Invasive")
                        }
                        Button(
                            onClick = onConfirmInvasive,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = InvasiveRed),
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp)
                                .testTag("confirm_invasive_button")
                        ) {
                            Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Confirm Invasive")
                        }
                    } else {
                        Button(
                            onClick = onMarkEradicated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("mark_eradicated_button")
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Confirm Killed / Eradicated")
                        }
                    }
                }
            }
        }
    }
}

private fun openExternalMapsSafely(
    context: Context,
    lat: Double,
    lng: Double,
    label: String
) {
    GoogleMapsHelper.openLocationInGoogleMaps(
        context = context,
        latitude = lat,
        longitude = lng,
        label = label
    )
}

private fun triggerArrivalHaptic(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator?.vibrate(
                VibrationEffect.createOneShot(260L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v?.vibrate(VibrationEffect.createOneShot(260L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v?.vibrate(260L)
            }
        }
    } catch (_: Exception) {
    }
}
