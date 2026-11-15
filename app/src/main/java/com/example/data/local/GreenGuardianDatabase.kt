package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.FieldRoute
import com.example.data.model.InvasiveDetection
import com.example.data.model.RouteWaypoint
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "field_routes")
data class FieldRouteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val fieldLabel: String,
    val centerLat: Double,
    val centerLng: Double,
    val totalDistanceMeters: Double,
    val waypointsJson: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): FieldRoute = FieldRoute(
        id = id,
        name = name,
        fieldLabel = fieldLabel,
        centerLat = centerLat,
        centerLng = centerLng,
        totalDistanceMeters = totalDistanceMeters,
        waypoints = decodeWaypoints(waypointsJson),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun encodeWaypoints(waypoints: List<RouteWaypoint>): String {
            val array = JSONArray()
            waypoints.forEach { wp ->
                array.put(
                    JSONObject().apply {
                        put("lat", wp.lat)
                        put("lng", wp.lng)
                    }
                )
            }
            return array.toString()
        }

        fun decodeWaypoints(json: String): List<RouteWaypoint> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(json)
                List(array.length()) { index ->
                    val obj = array.getJSONObject(index)
                    RouteWaypoint(
                        lat = obj.optDouble("lat", 0.0),
                        lng = obj.optDouble("lng", 0.0)
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}

@Entity(tableName = "invasive_detections")
data class InvasiveDetectionEntity(
    @PrimaryKey val id: String,
    val routeId: String,
    val routeName: String,
    val scanSessionId: String,
    val frameIndex: Long,
    val frameTimestampMs: Long,
    val speciesName: String,
    val confidencePercent: Long,
    val severity: String,
    val latitude: Double,
    val longitude: Double,
    val coordSource: String,
    val rawCornerCoordsText: String,
    val visualNotes: String,
    val eradicationAdvice: String,
    val localThumbnailPath: String,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): InvasiveDetection = InvasiveDetection(
        id = id,
        routeId = routeId,
        routeName = routeName,
        scanSessionId = scanSessionId,
        frameIndex = frameIndex,
        frameTimestampMs = frameTimestampMs,
        speciesName = speciesName,
        confidencePercent = confidencePercent,
        severity = severity,
        latitude = latitude,
        longitude = longitude,
        coordSource = coordSource,
        rawCornerCoordsText = rawCornerCoordsText,
        visualNotes = visualNotes,
        eradicationAdvice = eradicationAdvice,
        localThumbnailPath = localThumbnailPath,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

@Dao
interface GreenGuardianDao {
    @Query("SELECT * FROM field_routes ORDER BY createdAt DESC")
    fun observeRoutes(): Flow<List<FieldRouteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoute(route: FieldRouteEntity)

    @Query("DELETE FROM field_routes WHERE id = :routeId")
    suspend fun deleteRouteById(routeId: String)

    @Query("SELECT * FROM invasive_detections ORDER BY createdAt DESC")
    fun observeDetections(): Flow<List<InvasiveDetectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDetection(detection: InvasiveDetectionEntity)

    @Query("UPDATE invasive_detections SET status = :newStatus, updatedAt = :updatedAt WHERE id = :detectionId")
    suspend fun updateDetectionStatus(detectionId: String, newStatus: String, updatedAt: Long)

    @Query(
        "UPDATE invasive_detections SET latitude = :latitude, longitude = :longitude, coordSource = :coordSource, updatedAt = :updatedAt WHERE id = :detectionId"
    )
    suspend fun updateDetectionCoordinates(
        detectionId: String,
        latitude: Double,
        longitude: Double,
        coordSource: String,
        updatedAt: Long
    )

    @Query("DELETE FROM invasive_detections WHERE id = :detectionId")
    suspend fun deleteDetectionById(detectionId: String)
}

@Database(
    entities = [FieldRouteEntity::class, InvasiveDetectionEntity::class],
    version = 1,
    exportSchema = false
)
abstract class GreenGuardianDatabase : RoomDatabase() {
    abstract fun greenGuardianDao(): GreenGuardianDao

    companion object {
        @Volatile
        private var INSTANCE: GreenGuardianDatabase? = null

        fun getInstance(context: Context): GreenGuardianDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GreenGuardianDatabase::class.java,
                    "greenguardian.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
