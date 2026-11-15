package com.example.data.repository

import android.content.Context
import com.example.data.local.FieldRouteEntity
import com.example.data.local.GreenGuardianDao
import com.example.data.local.GreenGuardianDatabase
import com.example.data.local.InvasiveDetectionEntity
import com.example.data.model.CoordSource
import com.example.data.model.DetectionStatus
import com.example.data.model.FieldRoute
import com.example.data.model.InvasiveDetection
import com.example.data.model.RouteWaypoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class GreenGuardianRepository(
    private val dao: GreenGuardianDao
) {
    constructor(context: Context) : this(
        dao = GreenGuardianDatabase.getInstance(context.applicationContext).greenGuardianDao()
    )

    fun observeRoutes(): Flow<List<FieldRoute>> =
        dao.observeRoutes().map { entities -> entities.map { it.toDomain() } }

    fun observeDetections(): Flow<List<InvasiveDetection>> =
        dao.observeDetections().map { entities -> entities.map { it.toDomain() } }

    suspend fun createRoute(
        name: String,
        fieldLabel: String,
        waypoints: List<RouteWaypoint>,
        totalDistanceMeters: Double
    ): Result<String> = runCatchingExceptCancellation {
        require(waypoints.size >= 2) { "Route must have at least 2 waypoints." }
        val boundedWaypoints = waypoints.take(250)
        val centerLat = boundedWaypoints.map { it.lat }.average()
        val centerLng = boundedWaypoints.map { it.lng }.average()
        val now = System.currentTimeMillis()
        val routeId = "route_${UUID.randomUUID().toString().replace("-", "").take(16)}"

        dao.insertRoute(
            FieldRouteEntity(
                id = routeId,
                name = name.trim().take(80),
                fieldLabel = fieldLabel.trim().take(80),
                centerLat = centerLat,
                centerLng = centerLng,
                totalDistanceMeters = totalDistanceMeters.coerceIn(0.0, 1_000_000.0),
                waypointsJson = FieldRouteEntity.encodeWaypoints(boundedWaypoints),
                createdAt = now,
                updatedAt = now
            )
        )
        routeId
    }

    suspend fun deleteRoute(routeId: String): Result<Unit> = runCatchingExceptCancellation {
        require(routeId.isNotBlank()) { "Route ID must not be blank." }
        dao.deleteRouteById(routeId)
    }

    suspend fun saveDetection(detection: InvasiveDetection): Result<String> = runCatchingExceptCancellation {
        val detectionId = "det_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val now = System.currentTimeMillis()
        val safeSeverity = when (detection.severity) {
            "Low", "Medium", "High" -> detection.severity
            else -> "Medium"
        }
        val safeCoordSource = when (detection.coordSource) {
            CoordSource.CORNER_OCR, CoordSource.ROUTE_INTERPOLATED, CoordSource.MANUAL_PIN -> detection.coordSource
            else -> CoordSource.ROUTE_INTERPOLATED
        }

        dao.insertDetection(
            InvasiveDetectionEntity(
                id = detectionId,
                routeId = detection.routeId.take(128),
                routeName = detection.routeName.take(80),
                scanSessionId = detection.scanSessionId.ifBlank { "session_1" }.take(128),
                frameIndex = detection.frameIndex.coerceIn(0L, 10_000L),
                frameTimestampMs = detection.frameTimestampMs.coerceAtLeast(0L),
                speciesName = detection.speciesName.ifBlank { "Unidentified Invasive" }.take(100),
                confidencePercent = detection.confidencePercent.coerceIn(0L, 100L),
                severity = safeSeverity,
                latitude = detection.latitude.coerceIn(-90.0, 90.0),
                longitude = detection.longitude.coerceIn(-180.0, 180.0),
                coordSource = safeCoordSource,
                rawCornerCoordsText = detection.rawCornerCoordsText.take(120),
                visualNotes = detection.visualNotes.take(500),
                eradicationAdvice = detection.eradicationAdvice.take(500),
                localThumbnailPath = detection.localThumbnailPath.take(300),
                status = DetectionStatus.PENDING_REVIEW,
                createdAt = now,
                updatedAt = now
            )
        )
        detectionId
    }

    suspend fun updateDetectionStatus(
        detectionId: String,
        newStatus: String
    ): Result<Unit> = runCatchingExceptCancellation {
        require(detectionId.isNotBlank()) { "Detection ID must not be blank." }
        dao.updateDetectionStatus(
            detectionId = detectionId,
            newStatus = newStatus,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun updateDetectionCoordinates(
        detectionId: String,
        latitude: Double,
        longitude: Double,
        coordSource: String = CoordSource.MANUAL_PIN
    ): Result<Unit> = runCatchingExceptCancellation {
        require(detectionId.isNotBlank()) { "Detection ID must not be blank." }
        dao.updateDetectionCoordinates(
            detectionId = detectionId,
            latitude = latitude.coerceIn(-90.0, 90.0),
            longitude = longitude.coerceIn(-180.0, 180.0),
            coordSource = coordSource,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun deleteDetection(detectionId: String): Result<Unit> = runCatchingExceptCancellation {
        require(detectionId.isNotBlank()) { "Detection ID must not be blank." }
        dao.deleteDetectionById(detectionId)
    }

    private inline fun <T> runCatchingExceptCancellation(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
