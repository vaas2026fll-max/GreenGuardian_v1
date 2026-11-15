package com.example.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.net.Uri
import android.os.Looper
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ai.RecordedTelemetrySample
import com.example.data.model.FieldRoute
import com.example.util.GeoUtils
import com.example.util.TimeUtils
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

private data class DetectedCameraOption(
    val cameraId: String,
    val label: String,
    val lensFacing: Int?
)

@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun InAppRoverRecorderDialog(
    associatedRoute: FieldRoute?,
    userLat: Double,
    userLng: Double,
    hasLocationFix: Boolean,
    onUpdateUserLocation: (Double, Double, Float) -> Unit,
    onFramesCaptured: (
        frameUris: List<Uri>,
        recordingStartEpochMs: Long,
        telemetry: List<RecordedTelemetrySample>
    ) -> Unit,
    onLaunchSystemCameraVideo: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val hasLocationPermission = remember {
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }
    val latestOnUpdateLoc by rememberUpdatedState(onUpdateUserLocation)

    @SuppressLint("MissingPermission")
    DisposableEffect(hasLocationPermission) {
        if (!hasLocationPermission) {
            onDispose { }
        } else {
            var client: com.google.android.gms.location.FusedLocationProviderClient? = null
            var callback: LocationCallback? = null
            try {
                client = LocationServices.getFusedLocationProviderClient(context)
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
                    .setMinUpdateDistanceMeters(0.5f)
                    .build()
                callback = object : LocationCallback() {
                    override fun onLocationResult(result: LocationResult) {
                        val loc = result.lastLocation ?: return
                        latestOnUpdateLoc(loc.latitude, loc.longitude, loc.accuracy)
                    }
                }
                client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            } catch (_: Exception) {
            }
            onDispose {
                try {
                    if (callback != null) client?.removeLocationUpdates(callback)
                } catch (_: Exception) {
                }
            }
        }
    }

    var availableCameras by remember { mutableStateOf<List<DetectedCameraOption>>(emptyList()) }
    var requestedCameraId by remember { mutableStateOf<String?>(null) }
    var activeCameraId by remember { mutableStateOf<String?>(null) }

    var cameraError by remember { mutableStateOf<String?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var isFinalizing by remember { mutableStateOf(false) }
    var isCapturingPhoto by remember { mutableStateOf(false) }
    var recordingStartEpochMs by remember { mutableLongStateOf(0L) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var currentCstClock by remember { mutableStateOf(TimeUtils.formatCstClock()) }
    val recordedUris = remember { mutableStateListOf<Uri>() }
    val telemetrySamples = remember { mutableStateListOf<RecordedTelemetrySample>() }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var previewStreamState by remember { mutableStateOf(PreviewView.StreamState.IDLE) }

    val latestLat by rememberUpdatedState(userLat)
    val latestLng by rememberUpdatedState(userLng)
    val latestHasFix by rememberUpdatedState(hasLocationFix)

    LaunchedEffect(Unit) {
        while (true) {
            currentCstClock = TimeUtils.formatCstClock()
            delay(1000L)
        }
    }

    DisposableEffect(previewViewRef) {
        val pv = previewViewRef
        if (pv == null) {
            onDispose { }
        } else {
            val streamObserver = Observer<PreviewView.StreamState> { state ->
                previewStreamState = state ?: PreviewView.StreamState.IDLE
            }
            pv.previewStreamState.observe(lifecycleOwner, streamObserver)
            onDispose {
                pv.previewStreamState.removeObserver(streamObserver)
            }
        }
    }

    suspend fun captureSingleFrame(): Uri? {
        val snapsDir = File(context.filesDir, "recordings").apply { mkdirs() }
        val outFile = File(snapsDir, "frame_${System.currentTimeMillis()}.jpg")
        val imgCapture = imageCaptureRef

        if (imgCapture != null) {
            val savedViaCameraX = suspendCancellableCoroutine<Uri?> { cont ->
                val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
                imgCapture.takePicture(
                    outputOptions,
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                            if (cont.isActive) cont.resume(Uri.fromFile(outFile))
                        }

                        override fun onError(exception: ImageCaptureException) {
                            Log.w("RoverCamera", "ImageCapture failed, trying PreviewView bitmap fallback", exception)
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            }
            if (savedViaCameraX != null) return savedViaCameraX
        }

        val liveBitmap = previewViewRef?.bitmap ?: return null
        return try {
            FileOutputStream(outFile).use { fos ->
                liveBitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
            }
            liveBitmap.recycle()
            Uri.fromFile(outFile)
        } catch (_: Exception) {
            runCatching { liveBitmap.recycle() }
            null
        }
    }

    // Continuous multi-frame recorder loop (zero Recorder/EncoderProfiles dependency)
    LaunchedEffect(isRecording) {
        if (isRecording) {
            elapsedSeconds = 0
            val maxRecordedFrames = 16
            while (isRecording) {
                val elapsedMs = (System.currentTimeMillis() - recordingStartEpochMs).coerceAtLeast(0L)
                if (latestHasFix) {
                    telemetrySamples.add(
                        RecordedTelemetrySample(
                            elapsedMs = elapsedMs,
                            latitude = latestLat,
                            longitude = latestLng
                        )
                    )
                }
                if (recordedUris.size < maxRecordedFrames) {
                    captureSingleFrame()?.let { uri ->
                        if (isRecording) recordedUris.add(uri)
                    }
                }
                delay(1000L)
                if (isRecording) elapsedSeconds++
            }
        }
    }

    // Bind ONLY Preview + ImageCapture (2 universal use cases; never touches MediaProfiles / Recorder)
    DisposableEffect(hasCameraPermission, requestedCameraId, previewViewRef) {
        val pv = previewViewRef
        if (!hasCameraPermission || pv == null) {
            onDispose { }
        } else {
            var isDisposed = false
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            var boundProvider: ProcessCameraProvider? = null
            val listener = Runnable {
                if (isDisposed) return@Runnable
                try {
                    val provider = cameraProviderFuture.get()
                    if (isDisposed) return@Runnable
                    boundProvider = provider

                    val discovered = provider.availableCameraInfos.mapIndexed { idx, info ->
                        val cam2 = Camera2CameraInfo.from(info)
                        val camId = cam2.cameraId
                        val facing = cam2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
                        val label = when (facing) {
                            CameraCharacteristics.LENS_FACING_BACK -> "Back Camera #$camId"
                            CameraCharacteristics.LENS_FACING_FRONT -> "Front Camera #$camId"
                            CameraCharacteristics.LENS_FACING_EXTERNAL -> "External / PC Cam #$camId"
                            else -> "Camera #$camId (${idx + 1})"
                        }
                        DetectedCameraOption(
                            cameraId = camId,
                            label = label,
                            lensFacing = facing
                        )
                    }
                    availableCameras = discovered

                    val chosen = discovered.firstOrNull { it.cameraId == requestedCameraId }
                        ?: discovered.firstOrNull { it.lensFacing == CameraCharacteristics.LENS_FACING_BACK }
                        ?: discovered.firstOrNull { it.lensFacing == CameraCharacteristics.LENS_FACING_EXTERNAL }
                        ?: discovered.firstOrNull { it.lensFacing == CameraCharacteristics.LENS_FACING_FRONT }
                        ?: discovered.firstOrNull()

                    activeCameraId = chosen?.cameraId

                    val selector = when {
                        chosen != null -> CameraSelector.Builder()
                            .addCameraFilter { infos ->
                                infos.filter { Camera2CameraInfo.from(it).cameraId == chosen.cameraId }
                            }
                            .build()
                        provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) ->
                            CameraSelector.DEFAULT_BACK_CAMERA
                        else ->
                            CameraSelector.DEFAULT_FRONT_CAMERA
                    }

                    val preview = Preview.Builder().build().apply {
                        surfaceProvider = pv.surfaceProvider
                    }
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()

                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
                    imageCaptureRef = imageCapture
                    cameraError = null
                } catch (e: Exception) {
                    Log.e("RoverCamera", "Failed to bind CameraX Preview + ImageCapture", e)
                    cameraError = "Could not start camera preview (${e.localizedMessage ?: "try Native Device Camera App"})."
                }
            }
            cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))
            onDispose {
                isDisposed = true
                isRecording = false
                try {
                    boundProvider?.unbindAll()
                } catch (_: Exception) {
                }
                imageCaptureRef = null
            }
        }
    }

    fun startRecording() {
        if (isRecording || isFinalizing || isCapturingPhoto) return
        recordedUris.clear()
        telemetrySamples.clear()
        recordingStartEpochMs = System.currentTimeMillis()
        isRecording = true
    }

    fun stopAndAutoScan() {
        if (!isRecording || isFinalizing) return
        isRecording = false
        isFinalizing = true
        scope.launch {
            if (recordedUris.isEmpty()) {
                captureSingleFrame()?.let { recordedUris.add(it) }
            }
            val captured = recordedUris.toList()
            val startMs = recordingStartEpochMs
            val telemetry = telemetrySamples.toList()
            isFinalizing = false
            if (captured.isNotEmpty()) {
                onFramesCaptured(captured, startMs, telemetry)
            } else {
                cameraError = "No frames were captured yet. Try again or use Native Device Camera App."
            }
        }
    }

    fun snapLiveFrameAndScan() {
        if (isCapturingPhoto || isRecording || isFinalizing) return
        isCapturingPhoto = true
        scope.launch {
            val nowMs = System.currentTimeMillis()
            val telemetry = if (latestHasFix) {
                listOf(RecordedTelemetrySample(0L, latestLat, latestLng))
            } else {
                emptyList()
            }
            val uri = captureSingleFrame()
            isCapturingPhoto = false
            if (uri != null) {
                onFramesCaptured(listOf(uri), nowMs, telemetry)
            } else {
                cameraError = "Camera stream is still starting. Wait a moment or tap 'Use Native Device Camera App'."
            }
        }
    }

    Surface(
        color = Color(0xFF07110B),
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {}
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            if (!hasCameraPermission) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Videocam,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Text(
                        text = "Camera Access Needed",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "Allow camera access so GreenGuardian can stream your device camera, capture field frames, and scan for invasive plants.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD1FAE5)
                    )
                    Button(
                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("grant_camera_permission_button")
                    ) {
                        Text("Allow Camera Access")
                    }
                    OutlinedButton(
                        onClick = onClose,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Back to Scan Tab", color = Color.White)
                    }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            previewViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = when {
                                isRecording -> Color(0xCCDC2626)
                                previewStreamState == PreviewView.StreamState.STREAMING -> Color(0xAA0B140E)
                                else -> Color(0xCCD97706)
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FiberManualRecord,
                                    contentDescription = null,
                                    tint = when {
                                        isRecording -> Color.White
                                        previewStreamState == PreviewView.StreamState.STREAMING -> Color(0xFF4ADE80)
                                        else -> Color.White
                                    },
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = when {
                                        isRecording -> "REC ${formatRecElapsed(elapsedSeconds)} • ${recordedUris.size}f"
                                        previewStreamState == PreviewView.StreamState.STREAMING -> "LIVE CAMERA"
                                        else -> "STARTING CAMERA..."
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Surface(
                            color = Color(0xAA0B140E),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = Color(0xFFA3E635),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = currentCstClock,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }

                        FilledTonalIconButton(
                            onClick = {
                                isRecording = false
                                onClose()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("close_in_app_camera_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close camera")
                        }
                    }

                    if (availableCameras.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(availableCameras, key = { it.cameraId }) { cam ->
                                FilterChip(
                                    selected = activeCameraId == cam.cameraId,
                                    onClick = {
                                        if (!isRecording && !isFinalizing) {
                                            requestedCameraId = cam.cameraId
                                        }
                                    },
                                    label = { Text(cam.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color(0xAA0B140E),
                                        labelColor = Color.White,
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xC2051009))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (cameraError != null) {
                        Surface(
                            color = Color(0xCC7F1D1D),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = cameraError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Surface(
                        color = Color(0x88111E15),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GpsFixed,
                                    contentDescription = null,
                                    tint = Color(0xFFA3E635),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (hasLocationFix) {
                                        GeoUtils.formatCoords(userLat, userLng)
                                    } else {
                                        associatedRoute?.let { "Route: ${it.name}" } ?: "GPS ready"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE2F5E9)
                                )
                            }
                            Text(
                                text = "Auto-separates & scans",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFA3E635)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (availableCameras.size > 1) {
                            FilledTonalIconButton(
                                onClick = {
                                    val idx = availableCameras.indexOfFirst { it.cameraId == activeCameraId }
                                    val next = availableCameras.getOrNull((idx + 1) % availableCameras.size)
                                    if (next != null) {
                                        requestedCameraId = next.cameraId
                                    }
                                },
                                enabled = !isRecording && !isFinalizing,
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("switch_camera_lens_button")
                            ) {
                                Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch camera source")
                            }
                        }

                        Button(
                            onClick = {
                                if (isRecording) stopAndAutoScan() else startRecording()
                            },
                            enabled = !isFinalizing && !isCapturingPhoto,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecording) Color(0xFFDC2626) else MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("in_app_record_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    isFinalizing -> "Finalizing..."
                                    isRecording -> "Stop & Scan"
                                    else -> "Record Scan"
                                },
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }

                        FilledTonalButton(
                            onClick = { snapLiveFrameAndScan() },
                            enabled = !isRecording && !isFinalizing && !isCapturingPhoto,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("snap_live_frame_button")
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isCapturingPhoto) "Snapping..." else "Snap & Scan",
                                maxLines = 1
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onClose()
                            onLaunchSystemCameraVideo()
                        },
                        enabled = !isRecording && !isFinalizing,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_device_camera_app_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Use Native Device Camera App", color = Color.White)
                    }
                }
            }
        }
    }
}

private fun formatRecElapsed(seconds: Int): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
