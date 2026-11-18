package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.FieldRoute
import com.example.data.model.InvasiveDetection
import com.example.data.model.RouteWaypoint
import com.example.telemetry.RoverTelemetryState
import com.example.ui.components.FieldMapLayer
import com.example.ui.components.OsmFieldMapView
import com.example.ui.components.RoverMissionControlPanel
import com.example.ui.viewmodel.ActiveRouteMissionState
import com.example.ui.viewmodel.DataUiState
import com.example.ui.viewmodel.RoutePlannerState
import com.example.util.GeoUtils
import com.example.util.TimeUtils
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener {
        if (cont.isActive) cont.resume(null)
    }
    addOnCanceledListener {
        if (cont.isActive) cont.resume(null)
    }
}

@Composable
fun PlanRouteScreen(
    routesState: DataUiState<List<FieldRoute>>,
    detectionsState: DataUiState<List<InvasiveDetection>>,
    plannerState: RoutePlannerState,
    userLat: Double,
    userLng: Double,
    hasLocationFix: Boolean,
    onUpdateUserLocation: (Double, Double, Float) -> Unit,
    onViewportChanged: (Double, Double, Double) -> Unit,
    onAppendDraftWaypoint: (RouteWaypoint) -> Unit,
    onFinishDraftStroke: () -> Unit,
    onUndoDraftStroke: () -> Unit,
    onClearDraftRoute: () -> Unit,
    onSaveRoute: (name: String, fieldLabel: String, waypoints: List<RouteWaypoint>) -> Unit,
    onSaveAndStartRoute: (name: String, fieldLabel: String, waypoints: List<RouteWaypoint>) -> Unit = { _, _, _ -> },
    onStartRoute: (FieldRoute) -> Unit = {},
    onDeleteRoute: (String) -> Unit,
    onSelectRouteForScan: (String) -> Unit,
    onGoToScanWithRoute: (String) -> Unit = {},
    selectedRouteId: String? = null,
    activeMission: ActiveRouteMissionState? = null,
    roverTelemetry: RoverTelemetryState = RoverTelemetryState(),
    onControlStartMission: () -> Unit = {},
    onControlPauseMission: () -> Unit = {},
    onControlEmergencyStop: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    val savedRoutes = (routesState as? DataUiState.Success)?.data.orEmpty()
    val detections = (detectionsState as? DataUiState.Success)?.data.orEmpty()
    val draftWaypoints = plannerState.draftWaypoints
    val preferredSavedRoute = savedRoutes.firstOrNull { it.id == selectedRouteId } ?: savedRoutes.firstOrNull()

    var centerLat by remember {
        mutableDoubleStateOf(
            plannerState.centerLat
                ?: if (hasLocationFix) userLat else savedRoutes.firstOrNull()?.centerLat ?: 37.4220
        )
    }
    var centerLng by remember {
        mutableDoubleStateOf(
            plannerState.centerLng
                ?: if (hasLocationFix) userLng else savedRoutes.firstOrNull()?.centerLng ?: -122.0841
        )
    }
    var zoomLevel by remember { mutableDoubleStateOf(plannerState.zoomLevel) }
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var zoomInTrigger by remember { mutableIntStateOf(0) }
    var zoomOutTrigger by remember { mutableIntStateOf(0) }
    var mapLayer by remember { mutableStateOf(FieldMapLayer.SATELLITE) }
    var isDrawingMode by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var routeNameInput by remember { mutableStateOf("") }
    var fieldLabelInput by remember { mutableStateOf("") }

    @SuppressLint("MissingPermission")
    fun fetchCurrentGpsLocation() {
        scope.launch {
            try {
                statusNotice = "Locating your field via GPS..."
                val client = LocationServices.getFusedLocationProviderClient(context)
                val fusedLoc = try {
                    withTimeoutOrNull(4500L) {
                        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).awaitOrNull()
                    } ?: withTimeoutOrNull(2000L) {
                        client.lastLocation.awaitOrNull()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }

                val loc = fusedLoc ?: run {
                    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                        ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                }

                if (loc != null) {
                    onUpdateUserLocation(loc.latitude, loc.longitude, loc.accuracy)
                    centerLat = loc.latitude
                    centerLng = loc.longitude
                    zoomLevel = 18.0
                    recenterTrigger++
                    onViewportChanged(loc.latitude, loc.longitude, 18.0)
                    statusNotice = "Centered on GPS: ${GeoUtils.formatCoords(loc.latitude, loc.longitude)}"
                } else {
                    statusNotice = "GPS fix unavailable yet. Search your farm address or pan the map."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusNotice = e.localizedMessage ?: "Unable to obtain GPS fix."
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchCurrentGpsLocation()
        } else {
            statusNotice = "Location permission denied. Search an address or lat, lng instead."
        }
    }

    fun requestLocationOrLocate() {
        val fineGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (fineGranted || coarseGranted) {
            fetchCurrentGpsLocation()
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    fun performSearch() {
        val query = searchQuery.trim()
        if (query.isEmpty()) return
        keyboardController?.hide()

        val coordMatch = Regex("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\s*$").find(query)
        if (coordMatch != null) {
            val lat = coordMatch.groupValues[1].toDoubleOrNull()
            val lng = coordMatch.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                centerLat = lat
                centerLng = lng
                zoomLevel = 17.5
                recenterTrigger++
                statusNotice = "Moved to ${GeoUtils.formatCoords(lat, lng)}"
                return
            }
        }

        if (!Geocoder.isPresent()) {
            statusNotice = "Address search unavailable on this device. Enter decimal coords like 37.422, -122.084."
            return
        }

        scope.launch {
            try {
                val results = withContext(Dispatchers.IO) {
                    val geocoder = Geocoder(context, Locale.getDefault())
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(query, 1)
                }
                val first = results?.firstOrNull()
                if (first != null) {
                    centerLat = first.latitude
                    centerLng = first.longitude
                    zoomLevel = 17.5
                    recenterTrigger++
                    statusNotice = "Jumped to ${first.featureName ?: query}"
                } else {
                    statusNotice = "No location found. Try decimal coords like 37.422, -122.084."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusNotice = "Location search failed: ${e.localizedMessage ?: "check network"}"
            }
        }
    }

    val draftDistance = remember(draftWaypoints.size, draftWaypoints.lastOrNull()) {
        GeoUtils.calculatePathDistanceMeters(draftWaypoints)
    }

    Box(modifier = modifier.fillMaxSize()) {
        OsmFieldMapView(
            centerLat = centerLat,
            centerLng = centerLng,
            zoomLevel = zoomLevel,
            mapLayer = mapLayer,
            savedRoutes = savedRoutes,
            activeDraftWaypoints = draftWaypoints,
            detections = detections,
            activeTargetId = null,
            activeMission = activeMission,
            userLat = if (hasLocationFix) userLat else null,
            userLng = if (hasLocationFix) userLng else null,
            isDrawingMode = isDrawingMode,
            recenterTrigger = recenterTrigger,
            zoomInTrigger = zoomInTrigger,
            zoomOutTrigger = zoomOutTrigger,
            onDrawPoint = onAppendDraftWaypoint,
            onDrawStrokeEnd = onFinishDraftStroke,
            onViewportChanged = onViewportChanged,
            modifier = Modifier.fillMaxSize()
        )

        // Top Search + Land Controls
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text("Search farm address or lat, lng", maxLines = 1)
                        },
                        singleLine = true,
                        leadingIcon = {
                            IconButton(
                                onClick = { performSearch() },
                                modifier = Modifier.testTag("search_land_button")
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = "Search location")
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { performSearch() }),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_land_input")
                    )

                    FilledTonalIconButton(
                        onClick = { requestLocationOrLocate() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("locate_my_land_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MyLocation,
                            contentDescription = "Locate my land GPS"
                        )
                    }

                    FilledTonalIconButton(
                        onClick = {
                            mapLayer = if (mapLayer == FieldMapLayer.SATELLITE) {
                                FieldMapLayer.TOPO_STREET
                            } else {
                                FieldMapLayer.SATELLITE
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("toggle_map_layer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Layers,
                            contentDescription = "Switch Satellite or Street Map"
                        )
                    }
                }
            }

            if (isDrawingMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 3.dp
                ) {
                    Text(
                        text = "DRAWING ACTIVE — Drag or tap across your land to trace the rover path",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            } else if (statusNotice != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(12.dp),
                    shadowElevation = 2.dp
                ) {
                    Text(
                        text = statusNotice!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Right-edge precision Zoom Controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalIconButton(
                onClick = { zoomInTrigger++ },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("zoom_in_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Zoom in")
            }
            FilledTonalIconButton(
                onClick = { zoomOutTrigger++ },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("zoom_out_button")
            ) {
                Icon(Icons.Filled.Remove, contentDescription = "Zoom out")
            }
        }

        // Bottom Drawing Controls + Saved Routes Strip
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (savedRoutes.isNotEmpty() && draftWaypoints.isEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp)
                ) {
                    items(savedRoutes, key = { it.id }) { route ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                            ),
                            shape = RoundedCornerShape(16.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            modifier = Modifier
                                .clickable {
                                    centerLat = route.centerLat
                                    centerLng = route.centerLng
                                    zoomLevel = 18.0
                                    recenterTrigger++
                                    onSelectRouteForScan(route.id)
                                    statusNotice = "Focused on ${route.name} (${GeoUtils.formatDistance(route.totalDistanceMeters)})"
                                }
                                .testTag("saved_route_chip_${route.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Column {
                                    Text(
                                        text = route.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${GeoUtils.formatCompactDistance(route.totalDistanceMeters)} • ${route.waypoints.size} pts • ${TimeUtils.formatCstTimestamp(route.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Button(
                                    onClick = { onStartRoute(route) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("start_route_button_${route.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Start")
                                }
                                IconButton(
                                    onClick = { onGoToScanWithRoute(route.id) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.QrCodeScanner,
                                        contentDescription = "Scan footage for route",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteRoute(route.id) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete route",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !isDrawingMode,
                            onClick = { isDrawingMode = false },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = {
                                Icon(Icons.Filled.PanTool, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier.testTag("mode_pan_button")
                        ) {
                            Text("Move Map")
                        }
                        SegmentedButton(
                            selected = isDrawingMode,
                            onClick = { isDrawingMode = true },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = {
                                Icon(Icons.Filled.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier.testTag("toggle_draw_mode_button")
                        ) {
                            Text("Draw Rover Path")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val estMinutes = ((draftDistance / 0.8) / 60.0).roundToInt().coerceAtLeast(1)
                        Text(
                            text = if (draftWaypoints.isEmpty()) {
                                if (isDrawingMode) {
                                    "Drag your finger across the map above"
                                } else {
                                    "Switch to Draw Rover Path to trace your route"
                                }
                            } else {
                                "${draftWaypoints.size} pts • ${GeoUtils.formatDistance(draftDistance)} • ~$estMinutes min rover"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (draftWaypoints.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onUndoDraftStroke,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("undo_route_stroke_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Undo")
                            }

                            OutlinedButton(
                                onClick = onClearDraftRoute,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("clear_route_button")
                            ) {
                                Icon(Icons.Filled.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear")
                            }

                            Button(
                                onClick = {
                                    routeNameInput = "Field Sweep #${savedRoutes.size + 1}"
                                    fieldLabelInput = ""
                                    showSaveDialog = true
                                },
                                enabled = draftWaypoints.size >= 2,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(48.dp)
                                    .testTag("save_route_button")
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save")
                            }
                        }
                    }
                }
            }

            RoverMissionControlPanel(
                activeMission = activeMission,
                roverTelemetry = roverTelemetry,
                draftPointCount = draftWaypoints.size,
                selectedOrFirstRoute = preferredSavedRoute,
                onStartMission = {
                    onControlStartMission()
                },
                onPauseMission = {
                    onControlPauseMission()
                },
                onEmergencyStop = {
                    triggerEmergencyStopHaptic(context)
                    onControlEmergencyStop()
                }
            )
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Rover Patrol Route") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Path length: ${GeoUtils.formatDistance(draftDistance)} (${draftWaypoints.size} raw pts)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = routeNameInput,
                        onValueChange = { routeNameInput = it },
                        label = { Text("Route Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("route_name_input")
                    )
                    OutlinedTextField(
                        value = fieldLabelInput,
                        onValueChange = { fieldLabelInput = it },
                        label = { Text("Field / Crop Notes (optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("route_field_label_input")
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onSaveRoute(routeNameInput, fieldLabelInput, draftWaypoints)
                            isDrawingMode = false
                            showSaveDialog = false
                        },
                        modifier = Modifier.testTag("confirm_save_route_button")
                    ) {
                        Text("Save Only")
                    }
                    Button(
                        onClick = {
                            onSaveAndStartRoute(routeNameInput, fieldLabelInput, draftWaypoints)
                            isDrawingMode = false
                            showSaveDialog = false
                        },
                        modifier = Modifier.testTag("confirm_save_and_start_route_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save & Start")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun triggerEmergencyStopHaptic(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0L, 140L, 70L, 200L), -1)
            )
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 140L, 70L, 200L), -1))
            } else {
                @Suppress("DEPRECATION")
                v?.vibrate(280L)
            }
        }
    } catch (_: Exception) {
    }
}
