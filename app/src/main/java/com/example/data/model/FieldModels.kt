package com.example.data.model

data class RouteWaypoint(
    val lat: Double = 0.0,
    val lng: Double = 0.0
)

data class FieldRoute(
    val id: String = "",
    val name: String = "",
    val fieldLabel: String = "",
    val centerLat: Double = 0.0,
    val centerLng: Double = 0.0,
    val totalDistanceMeters: Double = 0.0,
    val waypoints: List<RouteWaypoint> = emptyList(),
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

data class InvasiveDetection(
    val id: String = "",
    val routeId: String = "",
    val routeName: String = "",
    val scanSessionId: String = "",
    val frameIndex: Long = 0L,
    val frameTimestampMs: Long = 0L,
    val speciesName: String = "",
    val confidencePercent: Long = 0L,
    val severity: String = "Medium",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val coordSource: String = "corner_ocr",
    val rawCornerCoordsText: String = "",
    val visualNotes: String = "",
    val eradicationAdvice: String = "",
    val localThumbnailPath: String = "",
    val status: String = "pending_review",
    val createdAt: Long? = null,
    val updatedAt: Long? = null
)

object DetectionStatus {
    const val PENDING_REVIEW = "pending_review"
    const val CONFIRMED_INVASIVE = "confirmed_invasive"
    const val FALSE_POSITIVE = "false_positive"
    const val ERADICATED = "eradicated"
}

object CoordSource {
    const val CORNER_OCR = "corner_ocr"
    const val ROUTE_INTERPOLATED = "route_interpolated"
    const val MANUAL_PIN = "manual_pin"
}
