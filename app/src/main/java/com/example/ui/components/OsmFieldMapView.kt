package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.DetectionStatus
import com.example.data.model.FieldRoute
import com.example.data.model.InvasiveDetection
import com.example.data.model.RouteWaypoint
import com.example.ui.viewmodel.ActiveRouteMissionState
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.infowindow.InfoWindow
import java.io.File
import kotlin.math.hypot

enum class FieldMapLayer {
    SATELLITE,
    TOPO_STREET
}

private val EsriSatelliteTileSource = object : OnlineTileSourceBase(
    "EsriWorldImagery",
    0,
    19,
    256,
    ".jpg",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        return "$baseUrl$z/$y/$x"
    }
}

private class PinBitmapCache {
    val selectedPin: Bitmap = createPinBitmap(AndroidColor.parseColor("#F59E0B"), true)
    val confirmedPin: Bitmap = createPinBitmap(AndroidColor.parseColor("#EF4444"), false)
    val eradicatedPin: Bitmap = createPinBitmap(AndroidColor.parseColor("#10B981"), false)
    val dismissedPin: Bitmap = createPinBitmap(AndroidColor.parseColor("#9CA3AF"), false)
    val reviewPin: Bitmap = createPinBitmap(AndroidColor.parseColor("#F97316"), false)
    val userBeacon: Bitmap = createUserBeaconBitmap()
    val draftStartPin: Bitmap = createDraftAnchorBitmap(AndroidColor.parseColor("#84CC16"))
    val draftEndPin: Bitmap = createDraftAnchorBitmap(AndroidColor.parseColor("#22C55E"))
}

@Volatile
private var isOsmdroidConfigured = false

private fun ensureOsmdroidConfigured(context: Context) {
    if (isOsmdroidConfigured) return
    synchronized(PinBitmapCache::class.java) {
        if (isOsmdroidConfigured) return
        val appCtx = context.applicationContext
        Configuration.getInstance().apply {
            load(appCtx, appCtx.getSharedPreferences("osmdroid_prefs", Context.MODE_PRIVATE))
            userAgentValue = appCtx.packageName
            osmdroidBasePath = appCtx.cacheDir
            osmdroidTileCache = File(appCtx.cacheDir, "osmdroid_tiles").apply { mkdirs() }
        }
        isOsmdroidConfigured = true
    }
}

@Composable
fun OsmFieldMapView(
    centerLat: Double,
    centerLng: Double,
    zoomLevel: Double,
    mapLayer: FieldMapLayer,
    savedRoutes: List<FieldRoute>,
    activeDraftWaypoints: List<RouteWaypoint>,
    detections: List<InvasiveDetection>,
    activeTargetId: String?,
    activeMission: ActiveRouteMissionState? = null,
    userLat: Double?,
    userLng: Double?,
    isDrawingMode: Boolean,
    recenterTrigger: Int,
    zoomInTrigger: Int = 0,
    zoomOutTrigger: Int = 0,
    onDrawPoint: (RouteWaypoint) -> Unit = {},
    onDrawStrokeEnd: () -> Unit = {},
    onDetectionSelected: (InvasiveDetection) -> Unit = {},
    onViewportChanged: (lat: Double, lng: Double, zoom: Double) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val latestOnDrawPoint by rememberUpdatedState(onDrawPoint)
    val latestOnDrawStrokeEnd by rememberUpdatedState(onDrawStrokeEnd)
    val latestOnDetectionSelected by rememberUpdatedState(onDetectionSelected)
    val latestOnViewportChanged by rememberUpdatedState(onViewportChanged)

    val pinCache = remember { PinBitmapCache() }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var draftPolylineRef by remember { mutableStateOf<Polyline?>(null) }
    var draftStartMarkerRef by remember { mutableStateOf<Marker?>(null) }
    var draftEndMarkerRef by remember { mutableStateOf<Marker?>(null) }

    var lastRecenterTrigger by remember { mutableIntStateOf(recenterTrigger) }
    var lastZoomInTrigger by remember { mutableIntStateOf(zoomInTrigger) }
    var lastZoomOutTrigger by remember { mutableIntStateOf(zoomOutTrigger) }
    var lastStaticOverlayKey by remember { mutableStateOf<Any?>(null) }
    var lastDraftKey by remember { mutableStateOf<Any?>(null) }

    // Screen-space live stroke for 60fps instant finger drawing feedback
    val liveScreenStroke = remember { mutableStateListOf<Offset>() }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            try {
                when (event) {
                    Lifecycle.Event.ON_RESUME -> mapViewRef?.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                    else -> Unit
                }
            } catch (_: Exception) {
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try {
                mapViewRef?.let { map ->
                    InfoWindow.closeAllInfoWindowsOn(map)
                    map.overlays.clear()
                    map.onDetach()
                }
            } catch (_: Exception) {
            }
            draftPolylineRef = null
            draftStartMarkerRef = null
            draftEndMarkerRef = null
            mapViewRef = null
        }
    }

    Box(
        modifier = modifier.then(
            if (isDrawingMode) {
                Modifier.border(
                    width = 3.dp,
                    color = Color(0xFFA3E635),
                    shape = RoundedCornerShape(6.dp)
                )
            } else {
                Modifier
            }
        )
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                ensureOsmdroidConfigured(ctx)
                MapView(ctx).apply {
                    setMultiTouchControls(true)
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    isTilesScaledToDpi = true
                    minZoomLevel = 3.0
                    maxZoomLevel = 21.0
                    controller.setZoom(zoomLevel)
                    controller.setCenter(GeoPoint(centerLat, centerLng))
                    addMapListener(object : MapListener {
                        override fun onScroll(event: ScrollEvent?): Boolean {
                            val c = mapCenter
                            latestOnViewportChanged(c.latitude, c.longitude, zoomLevelDouble)
                            return false
                        }

                        override fun onZoom(event: ZoomEvent?): Boolean {
                            val c = mapCenter
                            latestOnViewportChanged(c.latitude, c.longitude, zoomLevelDouble)
                            return false
                        }
                    })
                    mapViewRef = this
                }
            },
            update = { map ->
                val targetSource = when (mapLayer) {
                    FieldMapLayer.SATELLITE -> EsriSatelliteTileSource
                    FieldMapLayer.TOPO_STREET -> TileSourceFactory.MAPNIK
                }
                if (map.tileProvider.tileSource.name() != targetSource.name()) {
                    map.setTileSource(targetSource)
                }

                if (recenterTrigger != lastRecenterTrigger) {
                    lastRecenterTrigger = recenterTrigger
                    map.controller.animateTo(GeoPoint(centerLat, centerLng), zoomLevel, 420L)
                }

                if (zoomInTrigger != lastZoomInTrigger) {
                    lastZoomInTrigger = zoomInTrigger
                    map.controller.zoomIn()
                }
                if (zoomOutTrigger != lastZoomOutTrigger) {
                    lastZoomOutTrigger = zoomOutTrigger
                    map.controller.zoomOut()
                }

                val staticOverlayKey = listOf(
                    savedRoutes.map { it.id to it.waypoints.size },
                    detections.map { "${it.id}:${it.status}:${it.latitude}:${it.longitude}" },
                    activeTargetId,
                    activeMission?.routeId,
                    activeMission?.currentWaypointIndex,
                    activeMission?.completedWaypointIndices?.size,
                    activeMission?.isCompleted,
                    userLat?.let { (it * 100000).toInt() },
                    userLng?.let { (it * 100000).toInt() }
                )

                val draftKey = activeDraftWaypoints.size to activeDraftWaypoints.lastOrNull()

                if (staticOverlayKey != lastStaticOverlayKey) {
                    lastStaticOverlayKey = staticOverlayKey
                    InfoWindow.closeAllInfoWindowsOn(map)
                    map.overlays.clear()

                    // 1. Saved planned routes (highlight active mission route)
                    savedRoutes.forEach { route ->
                        val isActiveRoute = activeMission?.routeId == route.id
                        if (route.waypoints.size >= 2) {
                            val line = Polyline(map).apply {
                                setPoints(route.waypoints.map { GeoPoint(it.lat, it.lng) })
                                outlinePaint.color = if (isActiveRoute) {
                                    AndroidColor.parseColor("#84CC16")
                                } else {
                                    AndroidColor.parseColor("#34D399")
                                }
                                outlinePaint.strokeWidth = if (isActiveRoute) 13f else 9f
                                outlinePaint.strokeCap = Paint.Cap.ROUND
                                outlinePaint.strokeJoin = Paint.Join.ROUND
                                title = route.name
                            }
                            map.overlays.add(line)
                        }
                    }

                    // 1b. Active route mission waypoints
                    if (activeMission != null && activeMission.waypoints.isNotEmpty()) {
                        activeMission.waypoints.forEachIndexed { idx, wp ->
                            val isDone = idx in activeMission.completedWaypointIndices
                            val isCurrent = !activeMission.isCompleted && idx == activeMission.currentWaypointIndex
                            val bmp = when {
                                isCurrent -> pinCache.selectedPin
                                isDone -> pinCache.eradicatedPin
                                else -> pinCache.draftStartPin
                            }
                            val wpMarker = Marker(map).apply {
                                position = GeoPoint(wp.lat, wp.lng)
                                title = "Waypoint ${idx + 1}/${activeMission.waypoints.size}"
                                snippet = when {
                                    isCurrent -> "Active Rover Waypoint"
                                    isDone -> "Completed"
                                    else -> "Upcoming"
                                }
                                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                                icon = BitmapDrawable(ctxResources(map), bmp)
                            }
                            map.overlays.add(wpMarker)
                        }
                    }

                    // 2. Persistent draft polyline & start/end pins (re-added cleanly)
                    val draftLine = draftPolylineRef ?: Polyline(map).apply {
                        outlinePaint.color = AndroidColor.parseColor("#A3E635")
                        outlinePaint.strokeWidth = 12f
                        outlinePaint.strokeCap = Paint.Cap.ROUND
                        outlinePaint.strokeJoin = Paint.Join.ROUND
                    }.also { draftPolylineRef = it }
                    map.overlays.add(draftLine)

                    val startMarker = draftStartMarkerRef ?: Marker(map).apply {
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        title = "Rover Start"
                    }.also { draftStartMarkerRef = it }
                    startMarker.icon = BitmapDrawable(ctxResources(map), pinCache.draftStartPin)
                    map.overlays.add(startMarker)

                    val endMarker = draftEndMarkerRef ?: Marker(map).apply {
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        title = "Rover End"
                    }.also { draftEndMarkerRef = it }
                    endMarker.icon = BitmapDrawable(ctxResources(map), pinCache.draftEndPin)
                    map.overlays.add(endMarker)

                    // 3. Navigation guide line from farmer GPS to active target or active route waypoint
                    val activeTarget = detections.firstOrNull { it.id == activeTargetId }
                    val guidePoint = when {
                        activeMission != null && !activeMission.isCompleted && activeMission.currentWaypoint != null -> {
                            GeoPoint(activeMission.currentWaypoint!!.lat, activeMission.currentWaypoint!!.lng)
                        }
                        activeTarget != null -> GeoPoint(activeTarget.latitude, activeTarget.longitude)
                        else -> null
                    }
                    if (userLat != null && userLng != null && guidePoint != null) {
                        val navLine = Polyline(map).apply {
                            setPoints(
                                listOf(
                                    GeoPoint(userLat, userLng),
                                    guidePoint
                                )
                            )
                            outlinePaint.color = AndroidColor.parseColor("#F59E0B")
                            outlinePaint.strokeWidth = 10f
                            outlinePaint.pathEffect = DashPathEffect(floatArrayOf(24f, 16f), 0f)
                        }
                        map.overlays.add(navLine)
                    }

                    // 4. Detection markers using immutable Bitmaps wrapped per Marker
                    detections.forEach { detection ->
                        val isSelected = detection.id == activeTargetId
                        val bmp = when {
                            isSelected -> pinCache.selectedPin
                            detection.status == DetectionStatus.CONFIRMED_INVASIVE -> pinCache.confirmedPin
                            detection.status == DetectionStatus.ERADICATED -> pinCache.eradicatedPin
                            detection.status == DetectionStatus.FALSE_POSITIVE -> pinCache.dismissedPin
                            else -> pinCache.reviewPin
                        }
                        val marker = Marker(map).apply {
                            position = GeoPoint(detection.latitude, detection.longitude)
                            title = detection.speciesName
                            snippet = when (detection.status) {
                                DetectionStatus.CONFIRMED_INVASIVE -> "Confirmed Invasive • ${detection.confidencePercent}%"
                                DetectionStatus.ERADICATED -> "Eradicated"
                                DetectionStatus.FALSE_POSITIVE -> "Not Invasive"
                                else -> "Needs Review • ${detection.confidencePercent}%"
                            }
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                            icon = BitmapDrawable(ctxResources(map), bmp)
                            setOnMarkerClickListener { _, _ ->
                                latestOnDetectionSelected(detection)
                                true
                            }
                        }
                        map.overlays.add(marker)
                    }

                    // 5. Farmer current GPS position marker
                    if (userLat != null && userLng != null) {
                        val userMarker = Marker(map).apply {
                            position = GeoPoint(userLat, userLng)
                            title = "You (Field Operator)"
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                            icon = BitmapDrawable(ctxResources(map), pinCache.userBeacon)
                        }
                        map.overlays.add(userMarker)
                    }

                    // Ensure draft state is synced onto newly attached draft overlays
                    syncDraftOverlays(
                        draftWaypoints = activeDraftWaypoints,
                        draftLine = draftLine,
                        startMarker = startMarker,
                        endMarker = endMarker
                    )
                    lastDraftKey = draftKey
                    map.invalidate()
                } else if (draftKey != lastDraftKey) {
                    lastDraftKey = draftKey
                    val draftLine = draftPolylineRef
                    val startMarker = draftStartMarkerRef
                    val endMarker = draftEndMarkerRef
                    if (draftLine != null && startMarker != null && endMarker != null) {
                        syncDraftOverlays(
                            draftWaypoints = activeDraftWaypoints,
                            draftLine = draftLine,
                            startMarker = startMarker,
                            endMarker = endMarker
                        )
                        map.invalidate()
                    }
                }
            }
        )

        // Instant zero-slop finger-drawing overlay when Draw Mode is active
        if (isDrawingMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isDrawingMode) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            liveScreenStroke.clear()
                            liveScreenStroke.add(down.position)
                            emitGeoPointIfValid(mapViewRef, down.position, latestOnDrawPoint)

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val prev = liveScreenStroke.lastOrNull()
                                if (prev == null || hypot(
                                        (change.position.x - prev.x).toDouble(),
                                        (change.position.y - prev.y).toDouble()
                                    ) >= 4.0
                                ) {
                                    change.consume()
                                    liveScreenStroke.add(change.position)
                                    emitGeoPointIfValid(mapViewRef, change.position, latestOnDrawPoint)
                                } else {
                                    change.consume()
                                }
                            }
                            liveScreenStroke.clear()
                            latestOnDrawStrokeEnd()
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (liveScreenStroke.size >= 2) {
                        val strokePath = Path().apply {
                            moveTo(liveScreenStroke.first().x, liveScreenStroke.first().y)
                            for (i in 1 until liveScreenStroke.size) {
                                lineTo(liveScreenStroke[i].x, liveScreenStroke[i].y)
                            }
                        }
                        drawPath(
                            path = strokePath,
                            color = Color(0x55A3E635),
                            style = Stroke(width = 24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = strokePath,
                            color = Color(0xFFA3E635),
                            style = Stroke(width = 11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    } else if (liveScreenStroke.size == 1) {
                        drawCircle(
                            color = Color(0xFFA3E635),
                            radius = 12f,
                            center = liveScreenStroke.first()
                        )
                    }
                }
            }
        }
    }
}

private fun ctxResources(map: MapView) = map.context.resources

private fun emitGeoPointIfValid(
    map: MapView?,
    screenPos: Offset,
    onDrawPoint: (RouteWaypoint) -> Unit
) {
    if (map == null || map.width <= 0 || map.height <= 0) return
    try {
        val geo = map.projection.fromPixels(screenPos.x.toInt(), screenPos.y.toInt())
        if (geo.latitude.isFinite() && geo.longitude.isFinite() &&
            geo.latitude in -85.05..85.05 && geo.longitude in -180.0..180.0
        ) {
            onDrawPoint(RouteWaypoint(geo.latitude, geo.longitude))
        }
    } catch (_: Exception) {
    }
}

private fun syncDraftOverlays(
    draftWaypoints: List<RouteWaypoint>,
    draftLine: Polyline,
    startMarker: Marker,
    endMarker: Marker
) {
    if (draftWaypoints.isEmpty()) {
        draftLine.isEnabled = false
        draftLine.setPoints(emptyList())
        startMarker.isEnabled = false
        endMarker.isEnabled = false
    } else if (draftWaypoints.size == 1) {
        val first = GeoPoint(draftWaypoints.first().lat, draftWaypoints.first().lng)
        draftLine.isEnabled = false
        draftLine.setPoints(emptyList())
        startMarker.position = first
        startMarker.isEnabled = true
        endMarker.isEnabled = false
    } else {
        val pts = draftWaypoints.map { GeoPoint(it.lat, it.lng) }
        draftLine.setPoints(pts)
        draftLine.isEnabled = true
        startMarker.position = pts.first()
        startMarker.isEnabled = true
        endMarker.position = pts.last()
        endMarker.isEnabled = true
    }
}

private fun createPinBitmap(
    fillColor: Int,
    highlighted: Boolean
): Bitmap {
    val sizePx = if (highlighted) 56 else 42
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = sizePx / 2f

    if (highlighted) {
        paint.color = AndroidColor.argb(90, 245, 158, 11)
        canvas.drawCircle(center, center, center, paint)
    }

    paint.color = AndroidColor.WHITE
    canvas.drawCircle(center, center, if (highlighted) center * 0.72f else center * 0.85f, paint)

    paint.color = fillColor
    canvas.drawCircle(center, center, if (highlighted) center * 0.54f else center * 0.65f, paint)

    return bitmap
}

private fun createDraftAnchorBitmap(fillColor: Int): Bitmap {
    val sizePx = 36
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = sizePx / 2f

    paint.color = AndroidColor.WHITE
    canvas.drawCircle(center, center, center * 0.88f, paint)
    paint.color = fillColor
    canvas.drawCircle(center, center, center * 0.64f, paint)
    return bitmap
}

private fun createUserBeaconBitmap(): Bitmap {
    val sizePx = 54
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = sizePx / 2f

    paint.color = AndroidColor.argb(70, 37, 99, 235)
    canvas.drawCircle(center, center, center, paint)

    paint.color = AndroidColor.WHITE
    canvas.drawCircle(center, center, center * 0.62f, paint)

    paint.color = AndroidColor.parseColor("#2563EB")
    canvas.drawCircle(center, center, center * 0.44f, paint)

    return bitmap
}
