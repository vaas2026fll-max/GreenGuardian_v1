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
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.util.VideoCaptureConfig
import com.example.util.VideoQualityPreset
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

private data class DetectedCameraOption(
    val cameraId: String,
    val label: String,
    val lensFacing: Int?
)

private data class CompletedVideoClip(
    val file: File,
    val uri: Uri,
    val durationSeconds: Int,
    val qualityLabel: String,
    val startEpochMs: Long,
    val latitude: Double?,
    val longitude: Double?,
    val telemetry: List<RecordedTelemetrySample>
)

@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun InAppRoverRecorderDialog(
    associatedRoute: FieldRoute?,
    userLat: Double,
    userLng: Double,
    hasLocationFix: Boolean,
    onUpdateUserLocation: (Double, Double, Float) -> Unit,
    onVideoRecorded: (
        videoUri: Uri,
        recordingStartEpochMs: Long,
        telemetry: List<RecordedTelemetrySample>
    ) -> Unit,
    onFramesCaptured: (
        frameUris: List<Uri>,
        recordingStartEpochMs: Long,
        telemetry: List<RecordedTelemetrySample>
    ) -> Unit,
    onVideoSavedToLibrary: () -> Unit,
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
    var selectedQuality by remember { mutableStateOf(VideoQualityPreset.FHD_1080P) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }

    var cameraError by remember { mutableStateOf<String?>(null) }
    var boundCameraRef by remember { mutableStateOf<Camera?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }

    var isRecording by remember { mutableStateOf(false) }
    var isFinalizing by remember { mutableStateOf(false) }
    var isCapturingPhoto by remember { mutableStateOf(false) }
    var recordingStartEpochMs by remember { mutableLongStateOf(0L) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var currentCstClock by remember { mutableStateOf(TimeUtils.formatCstClock()) }
    var completedClip by remember { mutableStateOf<CompletedVideoClip?>(null) }

    val fallbackFrameUris = remember { mutableStateListOf<Uri>() }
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
        val snapsDir = VideoCaptureConfig.recordingsDir(context)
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
                liveBitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            liveBitmap.recycle()
            Uri.fromFile(outFile)
        } catch (_: Exception) {
            runCatching { liveBitmap.recycle() }
            null
        }
    }

    fun stopCurrentRecording() {
        if (!isRecording || isFinalizing) return
        val rec = activeRecording
        if (rec != null) {
            isFinalizing = true
            isRecording = false
            runCatching { rec.stop() }
            activeRecording = null
        } else {
            // Fallback frame-burst stop
            isRecording = false
            isFinalizing = true
            scope.launch {
                if (fallbackFrameUris.isEmpty()) {
                    captureSingleFrame()?.let { fallbackFrameUris.add(it) }
                }
                val captured = fallbackFrameUris.toList()
                val startMs = recordingStartEpochMs
                val telemetry = telemetrySamples.toList()
                isFinalizing = false
                if (captured.isNotEmpty()) {
                    onFramesCaptured(captured, startMs, telemetry)
                } else {
                    cameraError = "No footage was captured. Try again or use Native Device Camera App."
                }
            }
        }
    }

    // Precision timer + GPS telemetry sampler + automatic < 1 minute (59s) cutoff
    LaunchedEffect(isRecording) {
        if (isRecording) {
            elapsedMs = 0L
            var lastSampleSecond = -1
            while (isRecording) {
                val nowElapsed = (System.currentTimeMillis() - recordingStartEpochMs).coerceAtLeast(0L)
                elapsedMs = VideoCaptureConfig.clampElapsedMs(nowElapsed)

                val wholeSec = (elapsedMs / 1000L).toInt()
                if (wholeSec > lastSampleSecond) {
                    lastSampleSecond = wholeSec
                    if (latestHasFix) {
                        telemetrySamples.add(
                            RecordedTelemetrySample(
                                elapsedMs = elapsedMs,
                                latitude = latestLat,
                                longitude = latestLng
                            )
                        )
                    }
                    // Only capture fallback JPEGs if CameraX VideoCapture is unavailable
                    if (activeRecording == null && fallbackFrameUris.size < 16) {
                        captureSingleFrame()?.let { uri ->
                            if (isRecording) fallbackFrameUris.add(uri)
                        }
                    }
                }

                if (VideoCaptureConfig.shouldAutoStopClip(nowElapsed)) {
                    stopCurrentRecording()
                    break
                }
                delay(100L)
            }
        }
    }

    // Bind CameraX Preview + HD VideoCapture (+ ImageCapture when supported)
    DisposableEffect(hasCameraPermission, requestedCameraId, selectedQuality, previewViewRef) {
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
                            CameraCharacteristics.LENS_FACING_BACK -> "Back #$camId"
                            CameraCharacteristics.LENS_FACING_FRONT -> "Front #$camId"
                            CameraCharacteristics.LENS_FACING_EXTERNAL -> "External #$camId"
                            else -> "Camera #${idx + 1}"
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
                    val recorder = Recorder.Builder()
                        .setQualitySelector(selectedQuality.toQualitySelector())
                        .build()
                    val videoCapture = VideoCapture.withOutput(recorder)

                    provider.unbindAll()
                    var boundVideoCapture: VideoCapture<Recorder>? = null
                    var boundImageCapture: ImageCapture? = null
                    val camera = try {
                        val c = provider.bindToLifecycle(lifecycleOwner, selector, preview, videoCapture, imageCapture)
                        boundVideoCapture = videoCapture
                        boundImageCapture = imageCapture
                        c
                    } catch (threeUseCaseError: Exception) {
                        Log.w("RoverCamera", "3-stream bind unsupported; binding Preview + VideoCapture", threeUseCaseError)
                        try {
                            provider.unbindAll()
                            val c = provider.bindToLifecycle(lifecycleOwner, selector, preview, videoCapture)
                            boundVideoCapture = videoCapture
                            c
                        } catch (videoBindError: Exception) {
                            Log.w("RoverCamera", "VideoCapture unsupported on this camera; falling back to Preview + ImageCapture", videoBindError)
                            provider.unbindAll()
                            val c = provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
                            boundImageCapture = imageCapture
                            c
                        }
                    }

                    boundCameraRef = camera
                    hasFlashUnit = camera.cameraInfo.hasFlashUnit()
                    torchEnabled = false
                    videoCaptureRef = boundVideoCapture
                    imageCaptureRef = boundImageCapture
                    cameraError = null
                } catch (e: Exception) {
                    Log.e("RoverCamera", "Failed to bind CameraX", e)
                    cameraError = "Could not start camera preview (${e.localizedMessage ?: "try Native Device Camera App"})."
                }
            }
            cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))
            onDispose {
                isDisposed = true
                runCatching { activeRecording?.stop() }
                activeRecording = null
                isRecording = false
                runCatching { boundCameraRef?.cameraControl?.enableTorch(false) }
                boundCameraRef = null
                try {
                    boundProvider?.unbindAll()
                } catch (_: Exception) {
                }
                videoCaptureRef = null
                imageCaptureRef = null
            }
        }
    }

    fun startRecording() {
        if (isRecording || isFinalizing || isCapturingPhoto) return
        cameraError = null
        fallbackFrameUris.clear()
        telemetrySamples.clear()
        recordingStartEpochMs = System.currentTimeMillis()
        elapsedMs = 0L

        val vc = videoCaptureRef
        if (vc != null) {
            try {
                val outFile = VideoCaptureConfig.createNewVideoFile(context, selectedQuality)
                val outputOptions = FileOutputOptions.Builder(outFile).build()
                val qualitySnapshot = selectedQuality.badgeLabel
                val startSnapshot = recordingStartEpochMs

                // Silent HD video recording (no RECORD_AUDIO permission required)
                val recording = vc.output
                    .prepareRecording(context, outputOptions)
                    .start(ContextCompat.getMainExecutor(context)) { event ->
                        when (event) {
                            is VideoRecordEvent.Start -> {
                                isRecording = true
                            }
                            is VideoRecordEvent.Finalize -> {
                                isRecording = false
                                isFinalizing = false
                                activeRecording = null
                                if (!event.hasError() && outFile.exists() && outFile.length() > 0L) {
                                    val durationSec = ((event.recordingStats.recordedDurationNanos / 1_000_000_000L)
                                        .toInt())
                                        .coerceIn(1, VideoCaptureConfig.MAX_CLIP_DURATION_SECONDS)
                                    val firstTelemetry = telemetrySamples.firstOrNull()
                                    val clipLat = firstTelemetry?.latitude
                                        ?: if (latestHasFix) latestLat else associatedRoute?.centerLat
                                    val clipLng = firstTelemetry?.longitude
                                        ?: if (latestHasFix) latestLng else associatedRoute?.centerLng
                                    VideoCaptureConfig.saveVideoMetadata(
                                        videoFile = outFile,
                                        recordedAtEpochMs = startSnapshot,
                                        latitude = clipLat,
                                        longitude = clipLng,
                                        qualityLabel = qualitySnapshot
                                    )
                                    onVideoSavedToLibrary()
                                    completedClip = CompletedVideoClip(
                                        file = outFile,
                                        uri = Uri.fromFile(outFile),
                                        durationSeconds = durationSec,
                                        qualityLabel = qualitySnapshot,
                                        startEpochMs = startSnapshot,
                                        latitude = clipLat,
                                        longitude = clipLng,
                                        telemetry = telemetrySamples.toList()
                                    )
                                } else {
                                    VideoCaptureConfig.deleteSavedVideo(outFile)
                                    cameraError = "Video could not be saved (code ${event.error}). Try 720p HD or Native Device Camera."
                                }
                            }
                        }
                    }
                activeRecording = recording
                isRecording = true
            } catch (e: Exception) {
                Log.e("RoverCamera", "Failed to start CameraX HD video recording", e)
                activeRecording = null
                isRecording = true
                cameraError = "Hardware video encoder busy; capturing high-res frame sequence instead."
            }
        } else {
            isRecording = true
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
                cameraError = "Camera stream is still starting. Wait a moment or tap 'Native Camera'."
            }
        }
    }

    val clipToPreview = completedClip
    if (clipToPreview != null) {
        VideoClipPreviewOverlay(
            videoUri = clipToPreview.uri,
            durationSeconds = clipToPreview.durationSeconds,
            qualityLabel = clipToPreview.qualityLabel,
            fileSizeBytes = clipToPreview.file.length(),
            latitude = clipToPreview.latitude,
            longitude = clipToPreview.longitude,
            recordedAtEpochMs = clipToPreview.startEpochMs,
            onScanVideo = {
                completedClip = null
                onVideoRecorded(
                    clipToPreview.uri,
                    clipToPreview.startEpochMs,
                    clipToPreview.telemetry
                )
            },
            onRetake = {
                VideoCaptureConfig.deleteSavedVideo(clipToPreview.file)
                onVideoSavedToLibrary()
                completedClip = null
            },
            onKeepAndClose = {
                completedClip = null
                onClose()
            }
        )
        return
    }

    val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
    val recDotAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_dot_alpha"
    )

    val elapsedSeconds = (elapsedMs / 1000L).toInt()
    val clipProgress = VideoCaptureConfig.computeClipProgress(elapsedMs)
    val remainingSec = VideoCaptureConfig.remainingSeconds(elapsedMs)

    Surface(
        color = Color(0xFF060E09),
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
                        text = "Allow camera access to record crisp HD field videos (under 1 minute) directly inside GreenGuardian.",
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
                            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            previewViewRef = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Subtle pro viewfinder framing reticles
                ViewfinderReticleOverlay(
                    isRecording = isRecording,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 128.dp)
                )

                // Top HUD gradient & controls
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xCC040B07), Color.Transparent)
                            )
                        )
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
                                isRecording -> Color(0xDDDC2626)
                                previewStreamState == PreviewView.StreamState.STREAMING -> Color(0xB30B140E)
                                else -> Color(0xCCD97706)
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("camera_rec_status_badge")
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
                                    modifier = Modifier
                                        .size(12.dp)
                                        .alpha(if (isRecording) recDotAlpha else 1f)
                                )
                                Text(
                                    text = when {
                                        isRecording -> "REC ${VideoCaptureConfig.formatClipCounter(elapsedSeconds)}"
                                        previewStreamState == PreviewView.StreamState.STREAMING -> "HD VIDEO • MAX 59s"
                                        else -> "STARTING..."
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Quality toggle pill (1080p FHD / 720p HD)
                            Surface(
                                color = Color(0xB30B140E),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = !isRecording && !isFinalizing) {
                                        selectedQuality = if (selectedQuality == VideoQualityPreset.FHD_1080P) {
                                            VideoQualityPreset.HD_720P
                                        } else {
                                            VideoQualityPreset.FHD_1080P
                                        }
                                    }
                                    .testTag("video_quality_toggle_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Hd,
                                        contentDescription = "Toggle HD video quality",
                                        tint = Color(0xFFA3E635),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = selectedQuality.shortLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            if (hasFlashUnit) {
                                FilledTonalIconButton(
                                    onClick = {
                                        val next = !torchEnabled
                                        torchEnabled = next
                                        runCatching { boundCameraRef?.cameraControl?.enableTorch(next) }
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("toggle_camera_torch_button")
                                ) {
                                    Icon(
                                        imageVector = if (torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                                        contentDescription = if (torchEnabled) "Turn flash off" else "Turn flash on"
                                    )
                                }
                            }

                            FilledTonalIconButton(
                                onClick = {
                                    runCatching { activeRecording?.stop() }
                                    activeRecording = null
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
                    }

                    // Live < 1 minute progress bar while recording
                    if (isRecording) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { clipProgress },
                                color = if (remainingSec <= 10) Color(0xFFEF4444) else Color(0xFF4ADE80),
                                trackColor = Color(0x55FFFFFF),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${selectedQuality.badgeLabel} recording",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE2F5E9)
                                )
                                Text(
                                    text = "${remainingSec}s remaining (auto-stops under 1 min)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (remainingSec <= 10) Color(0xFFFCA5A5) else Color(0xFFA3E635),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    } else if (availableCameras.size > 1) {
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

                // Bottom HUD & Shutter Controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xE6051009), Color(0xF5051009))
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        color = Color(0x99111E15),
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
                                    modifier = Modifier.size(15.dp)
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = Color(0xFFA3E635),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = currentCstClock,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE2F5E9)
                                )
                            }
                        }
                    }

                    // Primary Camera Control Row: Flip Camera | Circular Progress Record Button | Snap Photo
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                val idx = availableCameras.indexOfFirst { it.cameraId == activeCameraId }
                                val next = availableCameras.getOrNull((idx + 1) % availableCameras.size.coerceAtLeast(1))
                                if (next != null) {
                                    requestedCameraId = next.cameraId
                                }
                            },
                            enabled = availableCameras.size > 1 && !isRecording && !isFinalizing,
                            modifier = Modifier
                                .size(54.dp)
                                .testTag("switch_camera_lens_button")
                        ) {
                            Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch camera")
                        }

                        // Pro Circular Record Button with < 1 min Progress Ring
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(82.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !isFinalizing && !isCapturingPhoto) {
                                    if (isRecording) stopCurrentRecording() else startRecording()
                                }
                                .testTag("in_app_record_toggle_button")
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokeWidth = 5.dp.toPx()
                                drawCircle(
                                    color = Color(0x55FFFFFF),
                                    style = Stroke(width = strokeWidth)
                                )
                                if (isRecording && clipProgress > 0f) {
                                    drawArc(
                                        color = if (remainingSec <= 10) Color(0xFFEF4444) else Color(0xFF4ADE80),
                                        startAngle = -90f,
                                        sweepAngle = 360f * clipProgress,
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                                    )
                                }
                            }
                            Surface(
                                color = if (isRecording) Color(0xFFDC2626) else Color(0xFFEF4444),
                                shape = if (isRecording) RoundedCornerShape(14.dp) else CircleShape,
                                modifier = Modifier.size(if (isRecording) 34.dp else 62.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isRecording) {
                                        Icon(
                                            imageVector = Icons.Filled.Stop,
                                            contentDescription = "Stop HD video recording",
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Videocam,
                                            contentDescription = "Start HD video recording",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                            }
                        }

                        FilledTonalIconButton(
                            onClick = { snapLiveFrameAndScan() },
                            enabled = !isRecording && !isFinalizing && !isCapturingPhoto,
                            modifier = Modifier
                                .size(54.dp)
                                .testTag("snap_live_frame_button")
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = "Snap single photo")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                isFinalizing -> "Saving HD video..."
                                isRecording -> "Tap square to stop & preview"
                                isCapturingPhoto -> "Capturing frame..."
                                else -> "Tap red button to record (${selectedQuality.badgeLabel}, max 59s)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFD1FAE5)
                        )
                        OutlinedButton(
                            onClick = {
                                onClose()
                                onLaunchSystemCameraVideo()
                            },
                            enabled = !isRecording && !isFinalizing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("open_device_camera_app_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Native Cam", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewfinderReticleOverlay(
    isRecording: Boolean,
    modifier: Modifier = Modifier
) {
    val bracketColor = if (isRecording) Color(0xCCEF4444) else Color(0x88A3E635)
    Canvas(modifier = modifier) {
        val len = 24.dp.toPx()
        val stroke = 2.5.dp.toPx()
        val w = size.width
        val h = size.height

        // Top-left
        drawLine(bracketColor, Offset(0f, 0f), Offset(len, 0f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(bracketColor, Offset(0f, 0f), Offset(0f, len), strokeWidth = stroke, cap = StrokeCap.Round)
        // Top-right
        drawLine(bracketColor, Offset(w, 0f), Offset(w - len, 0f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(bracketColor, Offset(w, 0f), Offset(w, len), strokeWidth = stroke, cap = StrokeCap.Round)
        // Bottom-left
        drawLine(bracketColor, Offset(0f, h), Offset(len, h), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(bracketColor, Offset(0f, h), Offset(0f, h - len), strokeWidth = stroke, cap = StrokeCap.Round)
        // Bottom-right
        drawLine(bracketColor, Offset(w, h), Offset(w - len, h), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(bracketColor, Offset(w, h), Offset(w, h - len), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
