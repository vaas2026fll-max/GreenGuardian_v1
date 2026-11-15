package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CoordSource
import com.example.data.model.DetectionStatus
import com.example.data.model.FieldRoute
import com.example.data.model.InvasiveDetection
import com.example.data.model.RouteWaypoint
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class GreenGuardianRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = Firebase.auth
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeRoutes(): Flow<List<FieldRoute>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/routes"
        emitAll(
            db.collection("users").document(uid).collection("routes")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FieldRoute::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeDetections(): Flow<List<InvasiveDetection>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/detections"
        emitAll(
            db.collection("users").document(uid).collection("detections")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        InvasiveDetection::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createRoute(
        name: String,
        fieldLabel: String,
        waypoints: List<RouteWaypoint>,
        totalDistanceMeters: Double
    ): Result<String> = runCatching {
        val uid = requireUserId()
        require(waypoints.size >= 2) { "Route must have at least 2 waypoints." }
        val boundedWaypoints = waypoints.take(250)
        val centerLat = boundedWaypoints.map { it.lat }.average()
        val centerLng = boundedWaypoints.map { it.lng }.average()
        val docId = "route_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val docRef = db.collection("users").document(uid).collection("routes").document(docId)
        val payload = mapOf(
            "userId" to uid,
            "name" to name.trim().take(80),
            "fieldLabel" to fieldLabel.trim().take(80),
            "centerLat" to centerLat,
            "centerLng" to centerLng,
            "totalDistanceMeters" to totalDistanceMeters.coerceIn(0.0, 1_000_000.0),
            "waypoints" to boundedWaypoints.map { mapOf("lat" to it.lat, "lng" to it.lng) },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
            docId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun deleteRoute(routeId: String): Result<Unit> = runCatching {
        val uid = requireUserId()
        require(routeId.isNotBlank()) { "Route ID must not be blank." }
        val docRef = db.collection("users").document(uid).collection("routes").document(routeId)
        try {
            docRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            throw e
        }
    }

    suspend fun saveDetection(detection: InvasiveDetection): Result<String> = runCatching {
        val uid = requireUserId()
        val docId = "det_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val docRef = db.collection("users").document(uid).collection("detections").document(docId)
        val safeSeverity = when (detection.severity) {
            "Low", "Medium", "High" -> detection.severity
            else -> "Medium"
        }
        val safeCoordSource = when (detection.coordSource) {
            CoordSource.CORNER_OCR, CoordSource.ROUTE_INTERPOLATED, CoordSource.MANUAL_PIN -> detection.coordSource
            else -> CoordSource.ROUTE_INTERPOLATED
        }
        val payload = mapOf(
            "userId" to uid,
            "routeId" to detection.routeId.take(128),
            "routeName" to detection.routeName.take(80),
            "scanSessionId" to detection.scanSessionId.ifBlank { "session_1" }.take(128),
            "frameIndex" to detection.frameIndex.coerceIn(0L, 10_000L),
            "frameTimestampMs" to detection.frameTimestampMs.coerceAtLeast(0L),
            "speciesName" to detection.speciesName.ifBlank { "Unidentified Invasive" }.take(100),
            "confidencePercent" to detection.confidencePercent.coerceIn(0L, 100L),
            "severity" to safeSeverity,
            "latitude" to detection.latitude.coerceIn(-90.0, 90.0),
            "longitude" to detection.longitude.coerceIn(-180.0, 180.0),
            "coordSource" to safeCoordSource,
            "rawCornerCoordsText" to detection.rawCornerCoordsText.take(120),
            "visualNotes" to detection.visualNotes.take(500),
            "eradicationAdvice" to detection.eradicationAdvice.take(500),
            "localThumbnailPath" to detection.localThumbnailPath.take(300),
            "status" to DetectionStatus.PENDING_REVIEW,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
            docId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            throw e
        }
    }

    suspend fun updateDetectionStatus(
        detectionId: String,
        newStatus: String
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        require(detectionId.isNotBlank()) { "Detection ID must not be blank." }
        val docRef = db.collection("users").document(uid).collection("detections").document(detectionId)
        val payload = mapOf(
            "status" to newStatus,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.update(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            throw e
        }
    }

    suspend fun updateDetectionCoordinates(
        detectionId: String,
        latitude: Double,
        longitude: Double,
        coordSource: String = CoordSource.MANUAL_PIN
    ): Result<Unit> = runCatching {
        val uid = requireUserId()
        require(detectionId.isNotBlank()) { "Detection ID must not be blank." }
        val docRef = db.collection("users").document(uid).collection("detections").document(detectionId)
        val payload = mapOf(
            "latitude" to latitude.coerceIn(-90.0, 90.0),
            "longitude" to longitude.coerceIn(-180.0, 180.0),
            "coordSource" to coordSource,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.update(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            throw e
        }
    }

    suspend fun deleteDetection(detectionId: String): Result<Unit> = runCatching {
        val uid = requireUserId()
        require(detectionId.isNotBlank()) { "Detection ID must not be blank." }
        val docRef = db.collection("users").document(uid).collection("detections").document(detectionId)
        try {
            docRef.delete().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            throw e
        }
    }
}
