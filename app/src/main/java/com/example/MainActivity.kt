package com.example

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.InvasiveFrameAnalyzer
import com.example.data.repository.GreenGuardianRepository
import com.example.telemetry.RoverTelemetryManager
import com.example.ui.components.RoverBatteryStatusBar
import com.example.ui.components.RoverConnectionSheet
import com.example.ui.screens.GetStartedScreen
import com.example.ui.screens.LiveMapScreen
import com.example.ui.screens.PlanRouteScreen
import com.example.ui.screens.PlantLogScreen
import com.example.ui.screens.ScanFootageScreen
import com.example.ui.theme.GreenGuardianTheme
import com.example.ui.viewmodel.GreenGuardianViewModel
import com.example.util.ActiveGpsStreamEffect
import com.example.util.hasLocationPermission

private data class NavTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val GreenGuardianTabs = listOf(
    NavTab(R.string.tab_get_started, Icons.Filled.Home, Icons.Outlined.Home, "tab_get_started"),
    NavTab(R.string.tab_plan_route, Icons.Filled.Draw, Icons.Outlined.Draw, "tab_plan_route"),
    NavTab(R.string.tab_scan_footage, Icons.Filled.QrCodeScanner, Icons.Outlined.QrCodeScanner, "tab_scan_footage"),
    NavTab(R.string.tab_plant_log, Icons.Filled.Eco, Icons.Outlined.Eco, "tab_plant_log"),
    NavTab(R.string.tab_live_map, Icons.Filled.Navigation, Icons.Outlined.Navigation, "tab_live_map")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        setContent {
            GreenGuardianTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    GreenGuardianShell()
                }
            }
        }
    }
}

@Composable
fun GreenGuardianShell() {
    val context = LocalContext.current
    val appContext = context.applicationContext

    val viewModel: GreenGuardianViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val repository = GreenGuardianRepository(app)
                val analyzer = InvasiveFrameAnalyzer()
                val telemetryManager = RoverTelemetryManager(app)
                GreenGuardianViewModel(
                    repository = repository,
                    frameAnalyzer = analyzer,
                    telemetryManager = telemetryManager
                )
            }
        }
    )

    val routesState by viewModel.routesState.collectAsStateWithLifecycle()
    val detectionsState by viewModel.detectionsState.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()
    val selectedRouteId by viewModel.selectedRouteIdForScan.collectAsStateWithLifecycle()
    val activeTargetId by viewModel.activeTargetDetectionId.collectAsStateWithLifecycle()
    val userLocation by viewModel.userLocation.collectAsStateWithLifecycle()
    val plannerState by viewModel.plannerState.collectAsStateWithLifecycle()
    val activeRouteMission by viewModel.activeRouteMission.collectAsStateWithLifecycle()
    val roverTelemetry by viewModel.roverTelemetry.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showRoverConnectionSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val lifecycleOwner = LocalLifecycleOwner.current
    var hasGpsPermission by remember { mutableStateOf(hasLocationPermission(context)) }
    val gpsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasGpsPermission = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            hasLocationPermission(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasGpsPermission = hasLocationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ActiveGpsStreamEffect(
        context = context,
        enabled = userLocation.isActiveGpsEnabled,
        permissionGranted = hasGpsPermission,
        intervalMillis = 2000L,
        onLocationUpdate = viewModel::updateUserLocation
    )

    LaunchedEffect(actionMessage) {
        val msg = actionMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    if (selectedTab != 0) {
        BackHandler {
            selectedTab = 0
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                RoverBatteryStatusBar(
                    telemetry = roverTelemetry,
                    onClickBatteryBadge = { showRoverConnectionSheet = true },
                    onReturnHomeClick = {
                        if (viewModel.triggerReturnHomeGuidance()) {
                            selectedTab = 4
                        } else {
                            showRoverConnectionSheet = true
                        }
                    }
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        GreenGuardianTabs.forEachIndexed { index, tab ->
                            val label = stringResource(tab.labelRes)
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == index) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        GreenGuardianTabs.forEachIndexed { index, tab ->
                            val label = stringResource(tab.labelRes)
                            NavigationRailItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        imageVector = if (selectedTab == index) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (selectedTab) {
                        0 -> GetStartedScreen(
                            routesState = routesState,
                            detectionsState = detectionsState,
                            onNavigateToTab = { selectedTab = it }
                        )

                        1 -> PlanRouteScreen(
                            routesState = routesState,
                            detectionsState = detectionsState,
                            plannerState = plannerState,
                            userLat = userLocation.latitude,
                            userLng = userLocation.longitude,
                            hasLocationFix = userLocation.hasFix,
                            onUpdateUserLocation = viewModel::updateUserLocation,
                            onViewportChanged = viewModel::updatePlannerViewport,
                            onAppendDraftWaypoint = viewModel::appendDraftWaypoint,
                            onFinishDraftStroke = viewModel::finishDraftStroke,
                            onUndoDraftStroke = viewModel::undoLastDraftStroke,
                            onClearDraftRoute = viewModel::clearDraftRoute,
                            onSaveRoute = { name, fieldLabel, wps ->
                                viewModel.savePlannedRoute(name, fieldLabel, wps)
                            },
                            onSaveAndStartRoute = { name, fieldLabel, wps ->
                                viewModel.savePlannedRoute(name, fieldLabel, wps) { savedRoute ->
                                    viewModel.startRoute(savedRoute)
                                    selectedTab = 4
                                }
                            },
                            onStartRoute = { route ->
                                viewModel.startRoute(route)
                                selectedTab = 4
                            },
                            onDeleteRoute = viewModel::deleteRoute,
                            onSelectRouteForScan = viewModel::selectRouteForScan,
                            onGoToScanWithRoute = { routeId ->
                                viewModel.selectRouteForScan(routeId)
                                selectedTab = 2
                            },
                            selectedRouteId = selectedRouteId,
                            activeMission = activeRouteMission,
                            roverTelemetry = roverTelemetry,
                            onControlStartMission = viewModel::startOrResumeMissionFromControlPanel,
                            onControlPauseMission = viewModel::pauseActiveMission,
                            onControlEmergencyStop = viewModel::emergencyStopRover
                        )

                        2 -> ScanFootageScreen(
                            routesState = routesState,
                            detectionsState = detectionsState,
                            scanState = scanState,
                            selectedRouteId = selectedRouteId,
                            userLat = userLocation.latitude,
                            userLng = userLocation.longitude,
                            hasLocationFix = userLocation.hasFix,
                            gpsAccuracyMeters = userLocation.accuracyMeters,
                            gpsLastUpdatedMs = userLocation.lastUpdatedEpochMs,
                            isActiveGpsEnabled = userLocation.isActiveGpsEnabled,
                            onToggleActiveGps = { enabled ->
                                if (enabled && !hasGpsPermission) {
                                    gpsPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                                viewModel.setActiveGpsEnabled(enabled)
                            },
                            onUpdateUserLocation = viewModel::updateUserLocation,
                            onSelectRoute = viewModel::selectRouteForScan,
                            onScanVideo = { uri, count, route, startEpochMs, telemetry ->
                                viewModel.scanRoverVideo(
                                    appContext = appContext,
                                    videoUri = uri,
                                    frameCount = count,
                                    associatedRoute = route,
                                    captureStartEpochMs = startEpochMs,
                                    recordedTelemetry = telemetry
                                )
                            },
                            onScanVideos = { clips, countPerVideo, route ->
                                viewModel.scanRoverVideos(
                                    appContext = appContext,
                                    clips = clips,
                                    frameCountPerVideo = countPerVideo,
                                    associatedRoute = route
                                )
                            },
                            onScanImages = { uris, route, startMs, telemetry ->
                                viewModel.scanRoverImages(
                                    appContext = appContext,
                                    imageUris = uris,
                                    associatedRoute = route,
                                    captureStartEpochMs = startMs,
                                    recordedTelemetry = telemetry
                                )
                            },
                            onResetScan = viewModel::resetScanState,
                            onNavigateToDetection = { detId ->
                                viewModel.selectNavigationTarget(detId)
                                selectedTab = 4
                            },
                            onDeleteDetection = viewModel::deleteDetection
                        )

                        3 -> PlantLogScreen(
                            detectionsState = detectionsState,
                            onNavigateToDetection = { detId ->
                                viewModel.selectNavigationTarget(detId)
                                selectedTab = 4
                            },
                            onDeleteDetection = viewModel::deleteDetection
                        )

                        4 -> LiveMapScreen(
                            routesState = routesState,
                            detectionsState = detectionsState,
                            activeTargetId = activeTargetId,
                            activeMission = activeRouteMission,
                            userLat = userLocation.latitude,
                            userLng = userLocation.longitude,
                            hasLocationFix = userLocation.hasFix,
                            onUpdateUserLocation = viewModel::updateUserLocation,
                            onSelectTarget = viewModel::selectNavigationTarget,
                            onUpdateDetectionStatus = viewModel::updateDetectionStatus,
                            onStartRoute = viewModel::startRoute,
                            onStopRoute = viewModel::stopActiveRoute,
                            onNextWaypoint = viewModel::advanceRouteWaypoint,
                            onPrevWaypoint = viewModel::previousRouteWaypoint,
                            onScanRoute = { routeId ->
                                viewModel.selectRouteForScan(routeId)
                                selectedTab = 2
                            }
                        )
                    }
                }
            }
        }

        if (showRoverConnectionSheet) {
            RoverConnectionSheet(
                telemetry = roverTelemetry,
                hasLocationFix = userLocation.hasFix,
                userLat = userLocation.latitude,
                userLng = userLocation.longitude,
                hasBleHardware = viewModel.hasBleHardware(),
                hasBlePermissions = viewModel.hasRequiredBlePermissions(),
                requiredBlePermissions = viewModel.requiredBlePermissions(),
                onStartBleScan = viewModel::startBleRoverScan,
                onStopBleScan = viewModel::stopBleRoverScan,
                onConnectBleDevice = viewModel::connectBleRover,
                onConnectWifiEndpoint = viewModel::connectWifiRover,
                onConnectOnboardBattery = viewModel::connectOnboardDeviceBattery,
                onDisconnect = viewModel::disconnectRover,
                onSetReturnHomeThreshold = viewModel::setReturnHomeThreshold,
                onSetCurrentGpsAsHome = viewModel::setCurrentGpsAsHomeBase,
                onGuideHome = {
                    if (viewModel.triggerReturnHomeGuidance()) {
                        selectedTab = 4
                    }
                },
                onDismiss = { showRoverConnectionSheet = false }
            )
        }
    }
}
