package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ExtractedFrame
import com.example.ai.FrameAnalysisResult
import com.example.ai.InvasiveFrameAnalyzer
import com.example.ai.RecordedTelemetrySample
import com.example.data.model.FieldRoute
import com.example.data.model.InvasiveDetection
import com.example.data.model.RouteWaypoint
import com.example.data.repository.GreenGuardianRepository
import com.example.telemetry.BatteryUrgency
import com.example.telemetry.RoverCommand
import com.example.telemetry.RoverTelemetryManager
import com.example.telemetry.RoverTelemetryState
import com.example.util.GeoUtils
import com.example.util.SavedFieldVideo
import com.example.util.VideoCaptureConfig
import com.example.util.VideoScanRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

sealed interface ScanUiState {
    data object Idle : ScanUiState
    data class ExtractingFrames(val sourceLabel: String) : ScanUiState
    data class Scanning(
        val currentFrame: Int,
        val totalFrames: Int,
        val extractedFrames: List<ExtractedFrame>,
        val completedResults: List<FrameAnalysisResult>
    ) : ScanUiState
    data class Completed(
        val extractedFrames: List<ExtractedFrame>,
        val results: List<FrameAnalysisResult>,
        val invasiveSavedCount: Int
    ) : ScanUiState
    data class Error(val message: String) : ScanUiState
}

data class UserLocationState(
    val latitude: Double = 37.4220,
    val longitude: Double = -122.0841,
    val accuracyMeters: Float = 0f,
    val hasFix: Boolean = false,
    val lastUpdatedEpochMs: Long = 0L,
    val isActiveGpsEnabled: Boolean = true
)

data class RoutePlannerState(
    val draftWaypoints: List<RouteWaypoint> = emptyList(),
    val strokeSizes: List<Int> = emptyList(),
    val currentStrokeCount: Int = 0,
    val centerLat: Double? = null,
    val centerLng: Double? = null,
    val zoomLevel: Double = 17.5
)

enum class MissionExecutionStatus {
    RUNNING,
    PAUSED,
    EMERGENCY_STOPPED,
    COMPLETED
}

data class ActiveRouteMissionState(
    val routeId: String,
    val routeName: String,
    val waypoints: List<RouteWaypoint>,
    val currentWaypointIndex: Int = 0,
    val completedWaypointIndices: Set<Int> = emptySet(),
    val startedAtEpochMs: Long = System.currentTimeMillis(),
    val isCompleted: Boolean = false,
    val status: MissionExecutionStatus = if (isCompleted) MissionExecutionStatus.COMPLETED else MissionExecutionStatus.RUNNING
) {
    val currentWaypoint: RouteWaypoint?
        get() = waypoints.getOrNull(currentWaypointIndex)

    val isPaused: Boolean
        get() = status == MissionExecutionStatus.PAUSED

    val isEmergencyStopped: Boolean
        get() = status == MissionExecutionStatus.EMERGENCY_STOPPED

    fun advanceWaypoint(): ActiveRouteMissionState {
        if (waypoints.isEmpty() || isCompleted) return this
        val nextCompleted = completedWaypointIndices + currentWaypointIndex
        return if (currentWaypointIndex + 1 >= waypoints.size) {
            copy(
                completedWaypointIndices = nextCompleted,
                isCompleted = true,
                status = MissionExecutionStatus.COMPLETED
            )
        } else {
            copy(
                completedWaypointIndices = nextCompleted,
                currentWaypointIndex = currentWaypointIndex + 1,
                status = MissionExecutionStatus.RUNNING
            )
        }
    }

    fun previousWaypoint(): ActiveRouteMissionState {
        if (waypoints.isEmpty()) return this
        val prevIdx = if (isCompleted) {
            (waypoints.size - 1).coerceAtLeast(0)
        } else {
            (currentWaypointIndex - 1).coerceAtLeast(0)
        }
        return copy(
            currentWaypointIndex = prevIdx,
            completedWaypointIndices = completedWaypointIndices - prevIdx,
            isCompleted = false,
            status = MissionExecutionStatus.RUNNING
        )
    }

    fun paused(): ActiveRouteMissionState =
        if (isCompleted) this else copy(status = MissionExecutionStatus.PAUSED)

    fun resumed(): ActiveRouteMissionState =
        if (isCompleted) this else copy(status = MissionExecutionStatus.RUNNING)

    fun emergencyStopped(): ActiveRouteMissionState =
        copy(status = MissionExecutionStatus.EMERGENCY_STOPPED)
}

class GreenGuardianViewModel(
    private val repository: GreenGuardianRepository,
    private val frameAnalyzer: InvasiveFrameAnalyzer,
    private val telemetryManager: RoverTelemetryManager? = null
) : ViewModel() {

    val routesState: StateFlow<DataUiState<List<FieldRoute>>> = repository.observeRoutes()
        .map<List<FieldRoute>, DataUiState<List<FieldRoute>>> { DataUiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing routes", error)
            emit(DataUiState.Error(error.localizedMessage ?: "Failed to load saved routes."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = DataUiState.Loading
        )

    val detectionsState: StateFlow<DataUiState<List<InvasiveDetection>>> = repository.observeDetections()
        .map<List<InvasiveDetection>, DataUiState<List<InvasiveDetection>>> { DataUiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing detections", error)
            emit(DataUiState.Error(error.localizedMessage ?: "Failed to load detections."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = DataUiState.Loading
        )

    private val _scanState = MutableStateFlow<ScanUiState>(ScanUiState.Idle)
    val scanState: StateFlow<ScanUiState> = _scanState.asStateFlow()

    private val _selectedRouteIdForScan = MutableStateFlow<String?>(null)
    val selectedRouteIdForScan: StateFlow<String?> = _selectedRouteIdForScan.asStateFlow()

    private val _activeTargetDetectionId = MutableStateFlow<String?>(null)
    val activeTargetDetectionId: StateFlow<String?> = _activeTargetDetectionId.asStateFlow()

    private val _userLocation = MutableStateFlow(UserLocationState())
    val userLocation: StateFlow<UserLocationState> = _userLocation.asStateFlow()

    private val _plannerState = MutableStateFlow(RoutePlannerState())
    val plannerState: StateFlow<RoutePlannerState> = _plannerState.asStateFlow()

    private val _activeRouteMission = MutableStateFlow<ActiveRouteMissionState?>(null)
    val activeRouteMission: StateFlow<ActiveRouteMissionState?> = _activeRouteMission.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _fallbackTelemetry = MutableStateFlow(RoverTelemetryState())
    val roverTelemetry: StateFlow<RoverTelemetryState> = telemetryManager?.state ?: _fallbackTelemetry.asStateFlow()

    private var wasCriticalBatteryAlerted = false

    init {
        telemetryManager?.let { mgr ->
            viewModelScope.launch {
                mgr.state.collect { state ->
                    if (state.needsReturnHome) {
                        if (!wasCriticalBatteryAlerted) {
                            wasCriticalBatteryAlerted = true
                            _actionMessage.value =
                                "LOW ROVER BATTERY (${state.batteryPercent}% ≤ ${state.returnHomeThresholdPercent}%): Return rover home now!"
                        }
                    } else if (state.urgency != BatteryUrgency.CRITICAL_RETURN_HOME) {
                        wasCriticalBatteryAlerted = false
                    }
                }
            }
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun selectRouteForScan(routeId: String?) {
        _selectedRouteIdForScan.value = routeId
    }

    fun selectNavigationTarget(detectionId: String?) {
        _activeTargetDetectionId.value = detectionId
    }

    fun startRoute(route: FieldRoute) {
        if (route.waypoints.isEmpty()) {
            _actionMessage.value = "This route has no waypoints."
            return
        }
        _selectedRouteIdForScan.value = route.id
        if (roverTelemetry.value.homeLatitude == null) {
            route.waypoints.firstOrNull()?.let { startWp ->
                telemetryManager?.setHomeBase(startWp.lat, startWp.lng)
            }
        }
        _activeRouteMission.value = ActiveRouteMissionState(
            routeId = route.id,
            routeName = route.name,
            waypoints = route.waypoints,
            currentWaypointIndex = 0,
            completedWaypointIndices = emptySet(),
            startedAtEpochMs = System.currentTimeMillis(),
            isCompleted = false,
            status = MissionExecutionStatus.RUNNING
        )
        telemetryManager?.sendCommand(
            command = RoverCommand.START_MISSION,
            routeName = route.name,
            waypointCount = route.waypoints.size
        )
        _actionMessage.value = "Started mission: ${route.name} (${route.waypoints.size} waypoints)."
    }

    fun startOrResumeMissionFromControlPanel() {
        val current = _activeRouteMission.value
        if (current != null && (current.isPaused || current.isEmergencyStopped)) {
            val resumed = current.resumed()
            _activeRouteMission.value = resumed
            telemetryManager?.sendCommand(
                command = RoverCommand.START_MISSION,
                routeName = resumed.routeName,
                waypointCount = resumed.waypoints.size
            )
            _actionMessage.value = "Mission resumed: ${resumed.routeName} (WP ${resumed.currentWaypointIndex + 1}/${resumed.waypoints.size})."
            return
        }

        val draftWps = GeoUtils.simplifyWaypoints(_plannerState.value.draftWaypoints)
        if (draftWps.size >= 2) {
            if (roverTelemetry.value.homeLatitude == null) {
                draftWps.firstOrNull()?.let { telemetryManager?.setHomeBase(it.lat, it.lng) }
            }
            val draftName = "Patrol Mission"
            _activeRouteMission.value = ActiveRouteMissionState(
                routeId = "draft_active",
                routeName = draftName,
                waypoints = draftWps,
                currentWaypointIndex = 0,
                completedWaypointIndices = emptySet(),
                startedAtEpochMs = System.currentTimeMillis(),
                isCompleted = false,
                status = MissionExecutionStatus.RUNNING
            )
            telemetryManager?.sendCommand(
                command = RoverCommand.START_MISSION,
                routeName = draftName,
                waypointCount = draftWps.size
            )
            _actionMessage.value = "Mission started on drawn path (${draftWps.size} waypoints)."
            return
        }

        val savedList = (routesState.value as? DataUiState.Success)?.data.orEmpty()
        val chosenRoute = savedList.firstOrNull { it.id == _selectedRouteIdForScan.value }
            ?: savedList.firstOrNull()
        if (chosenRoute != null) {
            startRoute(chosenRoute)
        } else {
            _actionMessage.value = "Draw a path on the map (at least 2 waypoints) or select a saved route first."
        }
    }

    fun pauseActiveMission() {
        val current = _activeRouteMission.value
        if (current != null && current.status == MissionExecutionStatus.RUNNING) {
            _activeRouteMission.value = current.paused()
            telemetryManager?.sendCommand(
                command = RoverCommand.PAUSE_MISSION,
                routeName = current.routeName,
                waypointCount = current.waypoints.size
            )
            _actionMessage.value = "Mission paused at WP ${current.currentWaypointIndex + 1}/${current.waypoints.size}."
        } else if (roverTelemetry.value.isConnected) {
            telemetryManager?.sendCommand(command = RoverCommand.PAUSE_MISSION)
            _actionMessage.value = "Pause command sent to rover."
        } else {
            _actionMessage.value = "No active mission is currently running."
        }
    }

    fun emergencyStopRover() {
        val current = _activeRouteMission.value
        if (current != null) {
            _activeRouteMission.value = current.emergencyStopped()
        }
        telemetryManager?.sendCommand(
            command = RoverCommand.EMERGENCY_STOP,
            routeName = current?.routeName,
            waypointCount = current?.waypoints?.size ?: 0
        )
        _actionMessage.value = "EMERGENCY STOP ENGAGED — Rover halted immediately."
    }

    fun advanceRouteWaypoint() {
        val current = _activeRouteMission.value ?: return
        val updated = current.advanceWaypoint()
        _activeRouteMission.value = updated
        if (updated.isCompleted && !current.isCompleted) {
            _actionMessage.value = "Route completed: ${updated.routeName}!"
        }
    }

    fun previousRouteWaypoint() {
        val current = _activeRouteMission.value ?: return
        _activeRouteMission.value = current.previousWaypoint()
    }

    fun stopActiveRoute() {
        val current = _activeRouteMission.value ?: return
        _activeRouteMission.value = null
        _actionMessage.value = "Ended route: ${current.routeName}."
    }

    fun hasBleHardware(): Boolean = telemetryManager?.hasBleHardware() == true

    fun hasRequiredBlePermissions(): Boolean = telemetryManager?.hasRequiredBlePermissions() == true

    fun requiredBlePermissions(): Array<String> = telemetryManager?.requiredBlePermissions() ?: emptyArray()

    fun startBleRoverScan() {
        telemetryManager?.startBleScan()
    }

    fun stopBleRoverScan() {
        telemetryManager?.stopBleScan()
    }

    fun connectBleRover(address: String, displayName: String) {
        telemetryManager?.connectBleDevice(address, displayName)
    }

    fun connectWifiRover(url: String) {
        telemetryManager?.connectWifiEndpoint(url)
    }

    fun connectOnboardDeviceBattery() {
        telemetryManager?.connectOnboardDeviceBattery()
    }

    fun disconnectRover() {
        telemetryManager?.disconnect()
    }

    fun setReturnHomeThreshold(percent: Int) {
        telemetryManager?.setReturnHomeThreshold(percent)
    }

    fun setCurrentGpsAsHomeBase() {
        val loc = _userLocation.value
        if (!loc.hasFix) {
            _actionMessage.value = "Wait for a GPS fix before setting Home Base."
            return
        }
        telemetryManager?.setHomeBase(loc.latitude, loc.longitude)
        _actionMessage.value = "Home Base updated to ${GeoUtils.formatCoords(loc.latitude, loc.longitude)}."
    }

    fun triggerReturnHomeGuidance(): Boolean {
        val t = roverTelemetry.value
        val fallbackStart = _activeRouteMission.value?.waypoints?.firstOrNull()
        val loc = _userLocation.value
        val homeLat = t.homeLatitude ?: fallbackStart?.lat ?: if (loc.hasFix) loc.latitude else null
        val homeLng = t.homeLongitude ?: fallbackStart?.lng ?: if (loc.hasFix) loc.longitude else null

        if (homeLat == null || homeLng == null) {
            _actionMessage.value = "Set a Home Base or acquire a GPS fix first to guide the rover home."
            return false
        }

        _activeRouteMission.value = ActiveRouteMissionState(
            routeId = "return_home",
            routeName = "Return to Home Base",
            waypoints = listOf(RouteWaypoint(lat = homeLat, lng = homeLng)),
            currentWaypointIndex = 0,
            completedWaypointIndices = emptySet(),
            startedAtEpochMs = System.currentTimeMillis(),
            isCompleted = false
        )
        _actionMessage.value = "Guiding return to Home Base (${GeoUtils.formatCoords(homeLat, homeLng)})."
        return true
    }

    fun setActiveGpsEnabled(enabled: Boolean) {
        _userLocation.value = _userLocation.value.copy(isActiveGpsEnabled = enabled)
        _actionMessage.value = if (enabled) {
            "Active GPS enabled (refreshing coordinates every ~2s)."
        } else {
            "Active GPS paused."
        }
    }

    fun updateUserLocation(lat: Double, lng: Double, accuracyMeters: Float) {
        val prev = _userLocation.value
        _userLocation.value = prev.copy(
            latitude = lat,
            longitude = lng,
            accuracyMeters = accuracyMeters,
            hasFix = true,
            lastUpdatedEpochMs = System.currentTimeMillis()
        )
        if (roverTelemetry.value.homeLatitude == null) {
            telemetryManager?.setHomeBase(lat, lng)
        }
        val mission = _activeRouteMission.value
        val wp = mission?.currentWaypoint
        if (mission != null && mission.status == MissionExecutionStatus.RUNNING && !mission.isCompleted && wp != null) {
            if (GeoUtils.distanceMeters(lat, lng, wp.lat, wp.lng) <= ROUTE_WAYPOINT_ARRIVAL_METERS) {
                val updated = mission.advanceWaypoint()
                _activeRouteMission.value = updated
                if (updated.isCompleted) {
                    _actionMessage.value = "Route completed: ${updated.routeName}!"
                }
            }
        }
    }

    fun updatePlannerViewport(lat: Double, lng: Double, zoom: Double) {
        _plannerState.value = _plannerState.value.copy(
            centerLat = lat,
            centerLng = lng,
            zoomLevel = zoom
        )
    }

    fun appendDraftWaypoint(wp: RouteWaypoint) {
        val current = _plannerState.value
        val last = current.draftWaypoints.lastOrNull()
        if (last == null || GeoUtils.distanceMeters(last.lat, last.lng, wp.lat, wp.lng) >= 0.5) {
            _plannerState.value = current.copy(
                draftWaypoints = current.draftWaypoints + wp,
                currentStrokeCount = current.currentStrokeCount + 1
            )
        }
    }

    fun finishDraftStroke() {
        val current = _plannerState.value
        if (current.currentStrokeCount > 0) {
            _plannerState.value = current.copy(
                strokeSizes = current.strokeSizes + current.currentStrokeCount,
                currentStrokeCount = 0
            )
        }
    }

    fun undoLastDraftStroke() {
        val current = _plannerState.value
        if (current.draftWaypoints.isEmpty()) return
        val lastStroke = current.strokeSizes.lastOrNull() ?: current.draftWaypoints.size
        val dropCount = lastStroke.coerceAtMost(current.draftWaypoints.size)
        _plannerState.value = current.copy(
            draftWaypoints = current.draftWaypoints.dropLast(dropCount),
            strokeSizes = if (current.strokeSizes.isNotEmpty()) current.strokeSizes.dropLast(1) else emptyList(),
            currentStrokeCount = 0
        )
    }

    fun clearDraftRoute() {
        _plannerState.value = _plannerState.value.copy(
            draftWaypoints = emptyList(),
            strokeSizes = emptyList(),
            currentStrokeCount = 0
        )
    }

    fun savePlannedRoute(
        name: String,
        fieldLabel: String,
        rawWaypoints: List<RouteWaypoint>,
        onSaved: (FieldRoute) -> Unit = {}
    ) {
        val simplified = GeoUtils.simplifyWaypoints(rawWaypoints)
        if (simplified.size < 2) {
            _actionMessage.value = "Draw a longer path on your field map (at least 2 waypoints)."
            return
        }
        val finalName = name.ifBlank { "Field Patrol Route" }
        val distanceMeters = GeoUtils.calculatePathDistanceMeters(simplified)
        val center = GeoUtils.computeCenter(simplified)
        viewModelScope.launch {
            val result = repository.createRoute(
                name = finalName,
                fieldLabel = fieldLabel,
                waypoints = simplified,
                totalDistanceMeters = distanceMeters
            )
            result.onSuccess { routeId ->
                _selectedRouteIdForScan.value = routeId
                clearDraftRoute()
                _actionMessage.value = "Route saved (${GeoUtils.formatDistance(distanceMeters)})."
                onSaved(
                    FieldRoute(
                        id = routeId,
                        name = finalName,
                        fieldLabel = fieldLabel,
                        waypoints = simplified,
                        totalDistanceMeters = distanceMeters,
                        centerLat = center.lat,
                        centerLng = center.lng
                    )
                )
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Could not save route."
            }
        }
    }

    fun deleteRoute(routeId: String) {
        viewModelScope.launch {
            repository.deleteRoute(routeId)
                .onSuccess {
                    if (_selectedRouteIdForScan.value == routeId) {
                        _selectedRouteIdForScan.value = null
                    }
                    _actionMessage.value = "Route removed."
                }
                .onFailure { err ->
                    _actionMessage.value = err.localizedMessage ?: "Failed to remove route."
                }
        }
    }

    fun scanRoverVideo(
        appContext: Context,
        videoUri: Uri,
        frameCount: Int,
        associatedRoute: FieldRoute?,
        captureStartEpochMs: Long = System.currentTimeMillis(),
        recordedTelemetry: List<RecordedTelemetrySample> = emptyList()
    ) {
        viewModelScope.launch {
            val sourceVideoFile = VideoCaptureConfig.resolveVideoFileFromUri(appContext, videoUri)
            val existingRecord = sourceVideoFile?.let { VideoCaptureConfig.loadVideoScanRecord(it) }
            if (existingRecord != null) {
                val restoredFrames = existingRecord.frames.map { f ->
                    ExtractedFrame(
                        frameIndex = f.frameIndex,
                        timestampMs = f.timestampMs,
                        capturedAtEpochMs = f.capturedAtEpochMs,
                        localThumbnailPath = f.localThumbnailPath
                    )
                }
                _scanState.value = ScanUiState.Completed(
                    extractedFrames = restoredFrames,
                    results = existingRecord.frames,
                    invasiveSavedCount = existingRecord.invasiveCount
                )
                _actionMessage.value = "This video has already been scanned. Showing saved scan results."
                return@launch
            }

            _scanState.value = ScanUiState.ExtractingFrames("Separating rover video into frames...")
            try {
                val (durationMs, extracted) = frameAnalyzer.extractFramesFromVideo(
                    context = appContext,
                    videoUri = videoUri,
                    maxFrames = frameCount,
                    captureStartEpochMs = captureStartEpochMs
                )
                if (extracted.isEmpty()) {
                    _scanState.value = ScanUiState.Error(
                        "No video frames could be decoded from this file. Try another MP4/MOV rover recording."
                    )
                    return@launch
                }
                runAnalysisOnFrames(
                    extracted = extracted,
                    totalDurationMs = durationMs,
                    associatedRoute = associatedRoute,
                    recordedTelemetry = recordedTelemetry,
                    sourceVideoFile = sourceVideoFile
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Video frame scan timed out", e)
                _scanState.value = ScanUiState.Error("AI frame scan timed out. Please try fewer frames or retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "Out of memory decoding rover video", e)
                _scanState.value = ScanUiState.Error("Video resolution is too high for available memory. Try fewer frames or shorter clips.")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to extract or scan rover video", e)
                _scanState.value = ScanUiState.Error(e.localizedMessage ?: "Failed to scan rover video.")
            }
        }
    }

    fun scanRoverVideos(
        appContext: Context,
        clips: List<SavedFieldVideo>,
        frameCountPerVideo: Int,
        associatedRoute: FieldRoute?
    ) {
        if (clips.isEmpty()) return
        if (clips.size == 1) {
            val clip = clips.first()
            val telemetry = clip.telemetrySamples.ifEmpty {
                if (clip.latitude != null && clip.longitude != null) {
                    listOf(RecordedTelemetrySample(0L, clip.latitude, clip.longitude))
                } else {
                    emptyList()
                }
            }
            scanRoverVideo(
                appContext = appContext,
                videoUri = clip.uri,
                frameCount = frameCountPerVideo,
                associatedRoute = associatedRoute,
                captureStartEpochMs = clip.createdAtEpochMs,
                recordedTelemetry = telemetry
            )
            return
        }

        viewModelScope.launch {
            _scanState.value = ScanUiState.ExtractingFrames(
                "Preparing ${clips.size} selected videos for invasive species scan..."
            )
            try {
                data class TaggedFrame(
                    val frame: ExtractedFrame,
                    val durationMs: Long,
                    val clipLat: Double?,
                    val clipLng: Double?
                )

                val allTagged = mutableListOf<TaggedFrame>()
                var globalIndex = 0

                clips.forEachIndexed { clipIdx, clip ->
                    _scanState.value = ScanUiState.ExtractingFrames(
                        "Separating frames from video ${clipIdx + 1} of ${clips.size}..."
                    )
                    val (durationMs, extracted) = frameAnalyzer.extractFramesFromVideo(
                        context = appContext,
                        videoUri = clip.uri,
                        maxFrames = frameCountPerVideo,
                        captureStartEpochMs = clip.createdAtEpochMs
                    )
                    extracted.forEach { frame ->
                        allTagged.add(
                            TaggedFrame(
                                frame = frame.copy(frameIndex = globalIndex++),
                                durationMs = durationMs,
                                clipLat = clip.latitude,
                                clipLng = clip.longitude
                            )
                        )
                    }
                }

                if (allTagged.isEmpty()) {
                    _scanState.value = ScanUiState.Error(
                        "No video frames could be decoded from the selected videos."
                    )
                    return@launch
                }

                val allFrames = allTagged.map { it.frame }
                val results = mutableListOf<FrameAnalysisResult>()
                val scanSessionId = "scan_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                val defaultLat = associatedRoute?.centerLat ?: _userLocation.value.latitude
                val defaultLng = associatedRoute?.centerLng ?: _userLocation.value.longitude
                var savedCount = 0
                var firstSavedId: String? = null

                for ((idx, tagged) in allTagged.withIndex()) {
                    _scanState.value = ScanUiState.Scanning(
                        currentFrame = idx + 1,
                        totalFrames = allTagged.size,
                        extractedFrames = allFrames,
                        completedResults = results.toList()
                    )
                    val rawAnalysis = frameAnalyzer.analyzeFrame(tagged.frame)
                    val telemetry = if (tagged.clipLat != null && tagged.clipLng != null) {
                        listOf(RecordedTelemetrySample(0L, tagged.clipLat, tagged.clipLng))
                    } else {
                        emptyList()
                    }
                    val analysis = rawAnalysis.withResolvedCoordinates(
                        route = associatedRoute,
                        totalDurationMs = tagged.durationMs,
                        fallbackLat = tagged.clipLat ?: associatedRoute?.centerLat ?: _userLocation.value.takeIf { it.hasFix }?.latitude,
                        fallbackLng = tagged.clipLng ?: associatedRoute?.centerLng ?: _userLocation.value.takeIf { it.hasFix }?.longitude,
                        recordedTelemetry = telemetry
                    )
                    results.add(analysis)

                    if (analysis.hasInvasivePlant) {
                        val detection = analysis.toDetection(
                            route = associatedRoute,
                            totalDurationMs = tagged.durationMs,
                            scanSessionId = scanSessionId,
                            fallbackLat = tagged.clipLat ?: defaultLat,
                            fallbackLng = tagged.clipLng ?: defaultLng,
                            recordedTelemetry = telemetry
                        )
                        repository.saveDetection(detection)
                            .onSuccess { id ->
                                savedCount++
                                if (firstSavedId == null) firstSavedId = id
                            }
                            .onFailure { err ->
                                Log.e(TAG, "Failed saving detection to local database", err)
                            }
                    }
                }

                if (firstSavedId != null) {
                    _activeTargetDetectionId.value = firstSavedId
                }
                _scanState.value = ScanUiState.Completed(
                    extractedFrames = allFrames,
                    results = results,
                    invasiveSavedCount = savedCount
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Multi-video frame scan timed out", e)
                _scanState.value = ScanUiState.Error("Video scan timed out. Try selecting fewer videos or fewer frames.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "Out of memory decoding selected videos", e)
                _scanState.value = ScanUiState.Error("Selected videos exceed available memory. Try scanning fewer videos at once.")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to scan selected videos", e)
                _scanState.value = ScanUiState.Error(e.localizedMessage ?: "Failed to scan selected videos.")
            }
        }
    }

    fun scanRoverImages(
        appContext: Context,
        imageUris: List<Uri>,
        associatedRoute: FieldRoute?,
        captureStartEpochMs: Long = System.currentTimeMillis(),
        recordedTelemetry: List<RecordedTelemetrySample> = emptyList()
    ) {
        if (imageUris.isEmpty()) return
        viewModelScope.launch {
            _scanState.value = ScanUiState.ExtractingFrames("Loading ${imageUris.size} rover frame(s)...")
            try {
                val extracted = imageUris.mapIndexedNotNull { idx, uri ->
                    frameAnalyzer.loadFrameFromImageUri(
                        context = appContext,
                        imageUri = uri,
                        index = idx,
                        captureStartEpochMs = captureStartEpochMs
                    )
                }
                if (extracted.isEmpty()) {
                    _scanState.value = ScanUiState.Error("Could not read the selected image frame(s).")
                    return@launch
                }
                runAnalysisOnFrames(
                    extracted = extracted,
                    totalDurationMs = (extracted.size * 1000L).coerceAtLeast(1000L),
                    associatedRoute = associatedRoute,
                    recordedTelemetry = recordedTelemetry
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Image frame scan timed out", e)
                _scanState.value = ScanUiState.Error("AI scan timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                Log.e(TAG, "Out of memory decoding rover images", e)
                _scanState.value = ScanUiState.Error("Selected photos exceed available memory. Try selecting fewer photos at a time.")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to scan rover images", e)
                _scanState.value = ScanUiState.Error(e.localizedMessage ?: "Failed to scan rover images.")
            }
        }
    }

    private suspend fun runAnalysisOnFrames(
        extracted: List<ExtractedFrame>,
        totalDurationMs: Long,
        associatedRoute: FieldRoute?,
        recordedTelemetry: List<RecordedTelemetrySample> = emptyList(),
        sourceVideoFile: File? = null
    ) {
        val results = mutableListOf<FrameAnalysisResult>()
        val scanSessionId = "scan_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val fallbackLat = associatedRoute?.centerLat ?: _userLocation.value.latitude
        val fallbackLng = associatedRoute?.centerLng ?: _userLocation.value.longitude
        var savedCount = 0
        var firstSavedId: String? = null

        val frameFallbackLat = recordedTelemetry.firstOrNull()?.latitude
            ?: associatedRoute?.centerLat
            ?: _userLocation.value.takeIf { it.hasFix }?.latitude
        val frameFallbackLng = recordedTelemetry.firstOrNull()?.longitude
            ?: associatedRoute?.centerLng
            ?: _userLocation.value.takeIf { it.hasFix }?.longitude

        for ((idx, frame) in extracted.withIndex()) {
            _scanState.value = ScanUiState.Scanning(
                currentFrame = idx + 1,
                totalFrames = extracted.size,
                extractedFrames = extracted,
                completedResults = results.toList()
            )
            val rawAnalysis = frameAnalyzer.analyzeFrame(frame)
            val analysis = rawAnalysis.withResolvedCoordinates(
                route = associatedRoute,
                totalDurationMs = totalDurationMs,
                fallbackLat = frameFallbackLat,
                fallbackLng = frameFallbackLng,
                recordedTelemetry = recordedTelemetry
            )
            results.add(analysis)

            if (analysis.hasInvasivePlant) {
                val detection = analysis.toDetection(
                    route = associatedRoute,
                    totalDurationMs = totalDurationMs,
                    scanSessionId = scanSessionId,
                    fallbackLat = fallbackLat,
                    fallbackLng = fallbackLng,
                    recordedTelemetry = recordedTelemetry
                )
                repository.saveDetection(detection)
                    .onSuccess { id ->
                        savedCount++
                        if (firstSavedId == null) firstSavedId = id
                    }
                    .onFailure { err ->
                        Log.e(TAG, "Failed saving detection to local database", err)
                    }
            }
        }

        if (sourceVideoFile != null) {
            VideoCaptureConfig.saveVideoScanRecord(
                videoFile = sourceVideoFile,
                record = VideoScanRecord(
                    scannedAtEpochMs = System.currentTimeMillis(),
                    invasiveCount = savedCount,
                    frames = results.toList()
                )
            )
        }

        if (firstSavedId != null) {
            _activeTargetDetectionId.value = firstSavedId
        }
        _scanState.value = ScanUiState.Completed(
            extractedFrames = extracted,
            results = results,
            invasiveSavedCount = savedCount
        )
    }

    fun resetScanState() {
        _scanState.value = ScanUiState.Idle
    }

    fun updateDetectionStatus(detectionId: String, newStatus: String) {
        viewModelScope.launch {
            repository.updateDetectionStatus(detectionId, newStatus)
                .onSuccess {
                    _actionMessage.value = when (newStatus) {
                        "confirmed_invasive" -> "Confirmed as invasive plant."
                        "eradicated" -> "Marked as eradicated / removed."
                        "false_positive" -> "Dismissed as non-invasive."
                        else -> "Status updated."
                    }
                }
                .onFailure { err ->
                    _actionMessage.value = err.localizedMessage ?: "Could not update status."
                }
        }
    }

    fun deleteDetection(detectionId: String) {
        viewModelScope.launch {
            repository.deleteDetection(detectionId)
                .onSuccess {
                    if (_activeTargetDetectionId.value == detectionId) {
                        _activeTargetDetectionId.value = null
                    }
                    _actionMessage.value = "Detection deleted."
                }
                .onFailure { err ->
                    _actionMessage.value = err.localizedMessage ?: "Failed to delete detection."
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        telemetryManager?.release()
    }

    private companion object {
        const val TAG = "GreenGuardianVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val ROUTE_WAYPOINT_ARRIVAL_METERS = 8.0
    }
}
