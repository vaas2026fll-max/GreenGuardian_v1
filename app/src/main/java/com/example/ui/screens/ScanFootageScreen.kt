package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ai.ExtractedFrame
import com.example.ai.FrameAnalysisResult
import com.example.ai.PlantNetApiClient
import com.example.ai.RecordedTelemetrySample
import com.example.data.model.CoordSource
import com.example.data.model.DetectionStatus
import com.example.data.model.FieldRoute
import com.example.data.model.InvasiveDetection
import com.example.ui.components.FieldVideoLibrarySection
import com.example.ui.components.InAppRoverRecorderDialog
import com.example.ui.components.VideoClipPreviewOverlay
import com.example.ui.components.VideoScanReviewOverlay
import com.example.ui.theme.InvasiveRed
import com.example.ui.theme.InvasiveRedContainer
import com.example.ui.theme.OnInvasiveRedContainer
import com.example.ui.viewmodel.DataUiState
import com.example.ui.viewmodel.ScanUiState
import com.example.util.GeoUtils
import com.example.util.GoogleMapsHelper
import com.example.util.SavedFieldVideo
import com.example.util.TimeUtils
import com.example.util.VideoCaptureConfig
import com.example.util.hasLocationPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private enum class DetectionFilter(val label: String) {
    ALL("All"),
    PENDING("Needs Review"),
    CONFIRMED("Confirmed"),
    ERADICATED("Eradicated")
}

@Composable
fun ScanFootageScreen(
    routesState: DataUiState<List<FieldRoute>>,
    detectionsState: DataUiState<List<InvasiveDetection>>,
    scanState: ScanUiState,
    selectedRouteId: String?,
    userLat: Double,
    userLng: Double,
    hasLocationFix: Boolean,
    gpsAccuracyMeters: Float = 0f,
    gpsLastUpdatedMs: Long = 0L,
    isActiveGpsEnabled: Boolean = true,
    onToggleActiveGps: (Boolean) -> Unit = {},
    onUpdateUserLocation: (Double, Double, Float) -> Unit,
    onSelectRoute: (String?) -> Unit,
    onScanVideo: (
        android.net.Uri,
        Int,
        FieldRoute?,
        Long,
        List<RecordedTelemetrySample>
    ) -> Unit,
    onScanVideos: (
        List<SavedFieldVideo>,
        Int,
        FieldRoute?
    ) -> Unit = { _, _, _ -> },
    onScanImages: (
        List<Uri>,
        FieldRoute?,
        Long,
        List<RecordedTelemetrySample>
    ) -> Unit,
    onResetScan: () -> Unit,
    onNavigateToDetection: (String) -> Unit,
    onDeleteDetection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val routes = (routesState as? DataUiState.Success)?.data.orEmpty()
    val detections = (detectionsState as? DataUiState.Success)?.data.orEmpty()
    val selectedRoute = routes.firstOrNull { it.id == selectedRouteId } ?: routes.firstOrNull()

    var frameCount by remember { mutableIntStateOf(6) }
    var activeFilter by remember { mutableStateOf(DetectionFilter.ALL) }
    var inspectedDetection by remember { mutableStateOf<InvasiveDetection?>(null) }
    var showInAppCamera by remember { mutableStateOf(false) }
    var previewedSavedVideo by remember { mutableStateOf<SavedFieldVideo?>(null) }
    var reviewedSavedVideo by remember { mutableStateOf<SavedFieldVideo?>(null) }
    var savedVideos by remember { mutableStateOf<List<SavedFieldVideo>>(emptyList()) }
    var selectedVideoName by remember { mutableStateOf<String?>(null) }
    var videoLibraryVersion by remember { mutableIntStateOf(0) }
    var liveCstTime by remember { mutableStateOf(TimeUtils.formatCstClock()) }

    val context = LocalContext.current
    val hasGpsPermission = hasLocationPermission(context)

    LaunchedEffect(videoLibraryVersion) {
        val loaded = withContext(Dispatchers.IO) {
            VideoCaptureConfig.listSavedFieldVideos(context)
        }
        savedVideos = loaded
        if (selectedVideoName != null && loaded.none { it.file.name == selectedVideoName && !it.isScanned }) {
            selectedVideoName = null
        }
    }

    LaunchedEffect(scanState) {
        if (scanState is ScanUiState.Completed) {
            videoLibraryVersion++
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            liveCstTime = TimeUtils.formatCstClock()
            delay(1000L)
        }
    }

    val filteredDetections = remember(detections, activeFilter) {
        when (activeFilter) {
            DetectionFilter.ALL -> detections
            DetectionFilter.PENDING -> detections.filter { it.status == DetectionStatus.PENDING_REVIEW }
            DetectionFilter.CONFIRMED -> detections.filter { it.status == DetectionStatus.CONFIRMED_INVASIVE }
            DetectionFilter.ERADICATED -> detections.filter { it.status == DetectionStatus.ERADICATED }
        }
    }

    var pendingCaptureFile by remember { mutableStateOf<File?>(null) }
    var pendingCaptureStartMs by remember { mutableStateOf(0L) }
    var pendingSystemVideoRequest by remember { mutableStateOf(false) }

    val deviceVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { saved ->
        val file = pendingCaptureFile
        val startMs = pendingCaptureStartMs
        pendingCaptureFile = null
        if (saved && file != null && file.exists() && file.length() > 0L) {
            val clipLat = if (hasLocationFix) userLat else selectedRoute?.centerLat
            val clipLng = if (hasLocationFix) userLng else selectedRoute?.centerLng
            VideoCaptureConfig.saveVideoMetadata(
                videoFile = file,
                recordedAtEpochMs = startMs,
                latitude = clipLat,
                longitude = clipLng,
                qualityLabel = "1080p FHD"
            )
            selectedVideoName = file.name
            videoLibraryVersion++
        } else if (file != null) {
            VideoCaptureConfig.deleteSavedVideo(file)
        }
    }

    fun launchSystemVideoCamera() {
        try {
            val (file, captureUri) = VideoCaptureConfig.createDeviceVideoFileAndUri(context)
            pendingCaptureFile = file
            pendingCaptureStartMs = System.currentTimeMillis()
            deviceVideoLauncher.launch(captureUri)
        } catch (e: Exception) {
            Toast.makeText(
                context,
                e.localizedMessage ?: "No device camera app available.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val systemCameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldLaunch = pendingSystemVideoRequest
        pendingSystemVideoRequest = false
        if (granted && shouldLaunch) {
            launchSystemVideoCamera()
        } else if (!granted) {
            Toast.makeText(
                context,
                "Camera permission is required to record field videos.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun requestAndLaunchSystemVideoCamera() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchSystemVideoCamera()
        } else {
            pendingSystemVideoRequest = true
            systemCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val isScanning = scanState is ScanUiState.ExtractingFrames || scanState is ScanUiState.Scanning

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Rover Footage Scanner",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = liveCstTime,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isPlantNetConfigured = remember { PlantNetApiClient.isKeyConfigured() }
                        Surface(
                            color = if (isPlantNetConfigured) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                InvasiveRedContainer
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("plantnet_key_status_badge")
                        ) {
                            Text(
                                text = if (isPlantNetConfigured) "Pl@ntNet API: Ready" else "Pl@ntNet API: Key Missing",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isPlantNetConfigured) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    OnInvasiveRedContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = "Record HD field videos (up to 3 min) with live 2s GPS coordinates and Google Maps assistance, then check a video to scan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                ActiveGpsAssistCard(
                    hasGpsPermission = hasGpsPermission,
                    isActiveGpsEnabled = isActiveGpsEnabled,
                    hasLocationFix = hasLocationFix,
                    userLat = userLat,
                    userLng = userLng,
                    accuracyMeters = gpsAccuracyMeters,
                    lastUpdatedMs = gpsLastUpdatedMs,
                    fallbackRoute = selectedRoute,
                    onToggleActiveGps = onToggleActiveGps,
                    onOpenGoogleMaps = {
                        val mapLat = if (hasLocationFix) userLat else selectedRoute?.centerLat
                        val mapLng = if (hasLocationFix) userLng else selectedRoute?.centerLng
                        if (mapLat != null && mapLng != null) {
                            GoogleMapsHelper.openLocationInGoogleMaps(
                                context = context,
                                latitude = mapLat,
                                longitude = mapLng,
                                label = "GreenGuardian Field GPS"
                            )
                        } else {
                            onToggleActiveGps(true)
                        }
                    },
                    onOpenGoogleMapsAssist = selectedRoute?.waypoints?.firstOrNull()?.let { wp ->
                        {
                            GoogleMapsHelper.openTurnByTurnAssistance(
                                context = context,
                                latitude = wp.lat,
                                longitude = wp.lng,
                                label = selectedRoute.name
                            )
                        }
                    }
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "1. Associate Planned Rover Route (Fallback GPS)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (routes.isEmpty()) {
                            Text(
                                text = "No saved field routes yet. Built-in GPS and corner telemetry will still locate detected weeds.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(routes, key = { it.id }) { route ->
                                    FilterChip(
                                        selected = selectedRoute?.id == route.id,
                                        onClick = { onSelectRoute(route.id) },
                                        label = { Text(route.name) }
                                    )
                                }
                            }
                        }

                        Text(
                            text = "2. Frame Separation Count",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(4, 6, 10, 15, 30)) { count ->
                                FilterChip(
                                    selected = frameCount == count,
                                    onClick = { frameCount = count },
                                    label = { Text("$count Frames") },
                                    modifier = Modifier.testTag("frame_count_chip_$count")
                                )
                            }
                        }
                        Text(
                            text = "Splits your video evenly into $frameCount frames and tags each frame with GPS coordinates.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = { showInAppCamera = true },
                            enabled = !isScanning,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("record_in_app_video_button")
                        ) {
                            Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.record_hd_video_cta), fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = { requestAndLaunchSystemVideoCamera() },
                            enabled = !isScanning,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("device_video_camera_button")
                        ) {
                            Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Record with Device Video Camera")
                        }
                    }
                }
            }

            item {
                FieldVideoLibrarySection(
                    savedVideos = savedVideos,
                    selectedVideoName = selectedVideoName,
                    isScanning = isScanning,
                    onToggleSelection = { fileName ->
                        selectedVideoName = if (selectedVideoName == fileName) null else fileName
                    },
                    onClearSelection = {
                        selectedVideoName = null
                    },
                    onPlayVideo = { clip -> previewedSavedVideo = clip },
                    onReviewVideo = { clip ->
                        if (clip.scanRecord != null) {
                            reviewedSavedVideo = clip
                        }
                    },
                    onDeleteVideo = { clip ->
                        VideoCaptureConfig.deleteSavedVideo(clip.file)
                        if (selectedVideoName == clip.file.name) {
                            selectedVideoName = null
                        }
                        if (reviewedSavedVideo?.file?.name == clip.file.name) {
                            reviewedSavedVideo = null
                        }
                        videoLibraryVersion++
                    },
                    onScanSelectedVideo = {
                        val chosen = savedVideos.firstOrNull {
                            it.file.name == selectedVideoName && !it.isScanned
                        }
                        if (chosen != null) {
                            onScanVideos(listOf(chosen), frameCount, selectedRoute)
                        }
                    }
                )
            }

            when (scanState) {
                is ScanUiState.Idle -> Unit
                is ScanUiState.ExtractingFrames -> {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = scanState.sourceLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }

                is ScanUiState.Scanning -> {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Separated ${scanState.totalFrames} Frames — Scanning #${scanState.currentFrame}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Automatically scanning every separated frame for invasive plants and corner GPS coordinates...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                LinearProgressIndicator(
                                    progress = {
                                        scanState.currentFrame.toFloat() / scanState.totalFrames.coerceAtLeast(1)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                SeparatedFramesStrip(
                                    frames = scanState.extractedFrames,
                                    results = scanState.completedResults,
                                    activeFrameIndex = scanState.currentFrame - 1
                                )
                            }
                        }
                    }

                    items(scanState.completedResults, key = { "live_${it.frameIndex}" }) { result ->
                        AnalyzedFrameCard(result = result)
                    }
                }

                is ScanUiState.Completed -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Scan Complete: ${scanState.results.size} Separated Frames",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            text = "${scanState.invasiveSavedCount} invasive plant target(s) logged & pinned.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    TextButton(onClick = onResetScan) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Clear")
                                    }
                                }
                                SeparatedFramesStrip(
                                    frames = scanState.extractedFrames,
                                    results = scanState.results,
                                    activeFrameIndex = null
                                )
                            }
                        }
                    }

                    items(scanState.results, key = { "done_${it.frameIndex}" }) { result ->
                        AnalyzedFrameCard(result = result)
                    }
                }

                is ScanUiState.Error -> {
                    item {
                        Surface(
                            color = InvasiveRedContainer,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Frame Scan Error",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OnInvasiveRedContainer
                                )
                                Text(
                                    text = scanState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnInvasiveRedContainer
                                )
                                TextButton(onClick = onResetScan) {
                                    Text("Dismiss")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Detected Invasive Targets (${detections.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    if (detections.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(DetectionFilter.entries) { filter ->
                                FilterChip(
                                    selected = activeFilter == filter,
                                    onClick = { activeFilter = filter },
                                    label = { Text(filter.label) }
                                )
                            }
                        }
                    }
                }
            }

            if (filteredDetections.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GpsFixed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = if (detections.isEmpty()) {
                                    "No Invasive Plant Targets Yet"
                                } else {
                                    "No Targets Match Filter"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (detections.isEmpty()) {
                                    "Record a field video and check it in Field Videos above to scan for invasive plants with GPS coordinates."
                                } else {
                                    "Try switching the filter chip above to view all detections."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredDetections, key = { it.id }) { detection ->
                    SavedDetectionCard(
                        detection = detection,
                        onInspect = { inspectedDetection = detection },
                        onNavigate = { onNavigateToDetection(detection.id) },
                        onDelete = { onDeleteDetection(detection.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    inspectedDetection?.let { det ->
        AlertDialog(
            onDismissRequest = { inspectedDetection = null },
            title = { Text(det.speciesName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (det.localThumbnailPath.isNotBlank() && File(det.localThumbnailPath).exists()) {
                        AsyncImage(
                            model = File(det.localThumbnailPath),
                            contentDescription = det.speciesName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                    Text(
                        text = "Coordinates: ${GeoUtils.formatCoords(det.latitude, det.longitude)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Captured: ${TimeUtils.formatCstTimestamp(det.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (det.rawCornerCoordsText.isNotBlank()) {
                        Text(
                            text = "Telemetry / OCR: ${det.rawCornerCoordsText}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (det.visualNotes.isNotBlank()) {
                        Text(
                            text = "Visual Notes: ${det.visualNotes}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (det.eradicationAdvice.isNotBlank()) {
                        Text(
                            text = "Removal Guidance: ${det.eradicationAdvice}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    inspectedDetection = null
                    onNavigateToDetection(det.id)
                }) {
                    Text("Navigate")
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedDetection = null }) {
                    Text("Close")
                }
            }
        )
    }

    if (showInAppCamera) {
        BackHandler {
            showInAppCamera = false
        }
        InAppRoverRecorderDialog(
            associatedRoute = selectedRoute,
            userLat = userLat,
            userLng = userLng,
            hasLocationFix = hasLocationFix,
            gpsAccuracyMeters = gpsAccuracyMeters,
            gpsLastUpdatedMs = gpsLastUpdatedMs,
            isActiveGpsEnabled = isActiveGpsEnabled,
            onToggleActiveGps = onToggleActiveGps,
            onUpdateUserLocation = onUpdateUserLocation,
            onVideoRecorded = { videoUri, startMs, telemetry ->
                showInAppCamera = false
                videoLibraryVersion++
                onScanVideo(videoUri, frameCount, selectedRoute, startMs, telemetry)
            },
            onFramesCaptured = { uris, startMs, telemetry ->
                showInAppCamera = false
                onScanImages(uris, selectedRoute, startMs, telemetry)
            },
            onVideoSavedToLibrary = {
                videoLibraryVersion++
            },
            onLaunchSystemCameraVideo = {
                showInAppCamera = false
                requestAndLaunchSystemVideoCamera()
            },
            onClose = { showInAppCamera = false }
        )
    }

    previewedSavedVideo?.let { clip ->
        BackHandler {
            previewedSavedVideo = null
        }
        val clipTelemetry = clip.telemetrySamples.ifEmpty {
            if (clip.latitude != null && clip.longitude != null) {
                listOf(RecordedTelemetrySample(0L, clip.latitude, clip.longitude))
            } else {
                emptyList()
            }
        }
        VideoClipPreviewOverlay(
            videoUri = clip.uri,
            durationSeconds = (clip.durationMs / 1000L).toInt().coerceIn(1, VideoCaptureConfig.MAX_CLIP_DURATION_SECONDS),
            qualityLabel = clip.qualityLabel,
            fileSizeBytes = clip.fileSizeBytes,
            latitude = clip.latitude,
            longitude = clip.longitude,
            recordedAtEpochMs = clip.createdAtEpochMs,
            scanRecord = clip.scanRecord,
            onScanVideo = {
                previewedSavedVideo = null
                onScanVideo(clip.uri, frameCount, selectedRoute, clip.createdAtEpochMs, clipTelemetry)
            },
            onReviewResults = if (clip.scanRecord != null) {
                {
                    previewedSavedVideo = null
                    reviewedSavedVideo = clip
                }
            } else {
                null
            },
            onRetake = null,
            onKeepAndClose = { previewedSavedVideo = null }
        )
    }

    reviewedSavedVideo?.let { clip ->
        val record = clip.scanRecord
        if (record != null) {
            BackHandler {
                reviewedSavedVideo = null
            }
            VideoScanReviewOverlay(
                clip = clip,
                scanRecord = record,
                onWatchVideo = {
                    reviewedSavedVideo = null
                    previewedSavedVideo = clip
                },
                onClose = { reviewedSavedVideo = null }
            )
        }
    }
}



@Composable
private fun SeparatedFramesStrip(
    frames: List<ExtractedFrame>,
    results: List<FrameAnalysisResult>,
    activeFrameIndex: Int?
) {
    val resultByIndex = remember(results) { results.associateBy { it.frameIndex } }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(frames, key = { "sep_${it.frameIndex}" }) { frame ->
            val res = resultByIndex[frame.frameIndex]
            val badgeText = when {
                res?.hasInvasivePlant == true -> "INVASIVE"
                res != null -> "CLEAR"
                activeFrameIndex == frame.frameIndex -> "SCANNING"
                else -> "QUEUED"
            }
            val badgeColor = when {
                res?.hasInvasivePlant == true -> InvasiveRed
                res != null -> MaterialTheme.colorScheme.primary
                activeFrameIndex == frame.frameIndex -> Color(0xFFD97706)
                else -> Color(0xFF374151)
            }
            val thumbFile = remember(frame.localThumbnailPath) {
                File(frame.localThumbnailPath).takeIf { it.exists() }
            }
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black)
            ) {
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = "Separated frame ${frame.frameIndex + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Surface(
                    color = Color(0xAA000000),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp)
                ) {
                    Text(
                        text = "#${frame.frameIndex + 1} ${formatTimestampMs(frame.timestampMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
                Surface(
                    color = badgeColor,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalyzedFrameCard(result: FrameAnalysisResult) {
    val thumbFile = remember(result.localThumbnailPath) {
        File(result.localThumbnailPath).takeIf { it.exists() }
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (result.hasInvasivePlant) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(width = 108.dp, height = 84.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
            ) {
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = "Extracted frame ${result.frameIndex + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Surface(
                    color = Color(0xAA000000),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                ) {
                    Text(
                        text = formatTimestampMs(result.timestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }

                if (result.latitude != null && result.longitude != null) {
                    Surface(
                        color = Color(0xBB060E09),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                    ) {
                        Text(
                            text = GeoUtils.formatCoords(result.latitude, result.longitude),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF86EFAC),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (result.hasInvasivePlant) Icons.Filled.WarningAmber else Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = if (result.hasInvasivePlant) InvasiveRed else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (result.hasInvasivePlant) {
                            "${result.speciesName} (${result.confidencePercent}%)"
                        } else {
                            "Frame #${result.frameIndex + 1}: Clear"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (result.hasInvasivePlant) InvasiveRed else MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = "Time: ${TimeUtils.formatCstClock(result.capturedAtEpochMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (result.latitude != null && result.longitude != null) {
                    Text(
                        text = "Frame GPS: ${GeoUtils.formatCoords(result.latitude, result.longitude)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (result.hasInvasivePlant) {
                    Text(
                        text = "Pinned via Live/Route GPS Telemetry",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                if (result.visualNotes.isNotBlank()) {
                    Text(
                        text = result.visualNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedDetectionCard(
    detection: InvasiveDetection,
    onInspect: () -> Unit,
    onNavigate: () -> Unit,
    onDelete: () -> Unit
) {
    val thumbFile = remember(detection.localThumbnailPath) {
        if (detection.localThumbnailPath.isBlank()) null
        else File(detection.localThumbnailPath).takeIf { it.exists() }
    }

    val statusBadge = when (detection.status) {
        DetectionStatus.CONFIRMED_INVASIVE -> "CONFIRMED INVASIVE" to InvasiveRedContainer
        DetectionStatus.ERADICATED -> "ERADICATED" to MaterialTheme.colorScheme.primaryContainer
        DetectionStatus.FALSE_POSITIVE -> "NOT INVASIVE" to MaterialTheme.colorScheme.surfaceVariant
        else -> "NEEDS FIELD REVIEW" to MaterialTheme.colorScheme.tertiaryContainer
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect)
            .testTag("detection_card_${detection.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = detection.speciesName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = statusBadge.second,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = statusBadge.first,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Delete detection",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Text(
                        text = "${detection.speciesName} • ${detection.confidencePercent}% (${detection.severity})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${GeoUtils.formatCoords(detection.latitude, detection.longitude)} (${
                            when (detection.coordSource) {
                                CoordSource.CORNER_OCR -> "Corner OCR"
                                CoordSource.ROUTE_INTERPOLATED -> "GPS Telemetry"
                                else -> "Manual Pin"
                            }
                        })",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = TimeUtils.formatCstTimestamp(detection.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (detection.visualNotes.isNotBlank()) {
                Text(
                    text = detection.visualNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }

            Button(
                onClick = onNavigate,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("navigate_to_detection_${detection.id}")
            ) {
                Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Navigate to Plant on Live Map")
            }
        }
    }
}

private fun formatTimestampMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@Composable
private fun ActiveGpsAssistCard(
    hasGpsPermission: Boolean,
    isActiveGpsEnabled: Boolean,
    hasLocationFix: Boolean,
    userLat: Double,
    userLng: Double,
    accuracyMeters: Float,
    lastUpdatedMs: Long,
    fallbackRoute: FieldRoute?,
    onToggleActiveGps: (Boolean) -> Unit,
    onOpenGoogleMaps: () -> Unit,
    onOpenGoogleMapsAssist: (() -> Unit)?
) {
    val mapsReady = hasLocationFix || fallbackRoute != null

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActiveGpsEnabled && hasLocationFix) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_gps_assist_card")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isActiveGpsEnabled && hasGpsPermission) {
                            Icons.Filled.GpsFixed
                        } else {
                            Icons.Filled.GpsOff
                        },
                        contentDescription = null,
                        tint = if (isActiveGpsEnabled && hasLocationFix) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = when {
                                !hasGpsPermission -> "Active GPS (Permission Required)"
                                !isActiveGpsEnabled -> "Active GPS Paused"
                                hasLocationFix -> "Active GPS Stream (~2s updates)"
                                else -> "Active GPS • Locking Satellites..."
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val subtitle = when {
                            hasLocationFix -> {
                                val accLabel = if (accuracyMeters > 0f) " • ±${accuracyMeters.roundToInt()}m" else ""
                                val timeLabel = if (lastUpdatedMs > 0L) " • ${TimeUtils.formatCstClock(lastUpdatedMs)}" else ""
                                "${GeoUtils.formatCoords(userLat, userLng)}$accLabel$timeLabel"
                            }
                            !hasGpsPermission -> "Turn on Active GPS to tag live video coordinates every 2 seconds."
                            else -> "Waiting for high-accuracy GPS coordinate fix..."
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = if (hasLocationFix) FontFamily.Monospace else FontFamily.Default,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Switch(
                    checked = isActiveGpsEnabled && hasGpsPermission,
                    onCheckedChange = onToggleActiveGps,
                    modifier = Modifier.testTag("active_gps_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenGoogleMaps,
                    enabled = mapsReady,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .testTag("scan_open_google_maps_button")
                ) {
                    Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Google Maps Pin", style = MaterialTheme.typography.labelMedium)
                }

                if (onOpenGoogleMapsAssist != null) {
                    FilledTonalButton(
                        onClick = onOpenGoogleMapsAssist,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("scan_google_maps_assist_button")
                    ) {
                        Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Route Assist", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
