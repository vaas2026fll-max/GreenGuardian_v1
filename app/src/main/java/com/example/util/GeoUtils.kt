package com.example.util

import com.example.data.model.RouteWaypoint
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object GeoUtils {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2.0)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    fun calculatePathDistanceMeters(waypoints: List<RouteWaypoint>): Double {
        if (waypoints.size < 2) return 0.0
        var total = 0.0
        for (i in 0 until waypoints.lastIndex) {
            total += distanceMeters(
                waypoints[i].lat,
                waypoints[i].lng,
                waypoints[i + 1].lat,
                waypoints[i + 1].lng
            )
        }
        return total
    }

    fun bearingDegrees(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val deltaLambda = Math.toRadians(lng2 - lng1)
        val y = sin(deltaLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(deltaLambda)
        val theta = atan2(y, x)
        return (Math.toDegrees(theta) + 360.0) % 360.0
    }

    fun cardinalDirection(bearingDeg: Double): String {
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val index = (((bearingDeg + 22.5) % 360.0) / 45.0).toInt()
        return dirs[index.coerceIn(0, 7)]
    }

    fun formatDistance(meters: Double): String {
        return if (meters < 1000.0) {
            val feet = (meters * 3.28084).roundToInt()
            String.format(Locale.US, "%.0f m (%d ft)", meters, feet)
        } else {
            val miles = meters / 1609.344
            String.format(Locale.US, "%.2f km (%.2f mi)", meters / 1000.0, miles)
        }
    }

    fun formatCompactDistance(meters: Double): String {
        return if (meters < 1000.0) {
            String.format(Locale.US, "%.0f m", meters)
        } else {
            String.format(Locale.US, "%.2f km", meters / 1000.0)
        }
    }

    fun formatCoords(lat: Double, lng: Double): String {
        return String.format(Locale.US, "%.5f, %.5f", lat, lng)
    }

    fun interpolateAlongRoute(waypoints: List<RouteWaypoint>, fraction: Double): RouteWaypoint? {
        if (waypoints.isEmpty()) return null
        if (waypoints.size == 1) return waypoints.first()
        val clamped = fraction.coerceIn(0.0, 1.0)
        val totalLen = calculatePathDistanceMeters(waypoints)
        if (totalLen <= 0.0) return waypoints.first()

        val targetDist = clamped * totalLen
        var accumulated = 0.0
        for (i in 0 until waypoints.lastIndex) {
            val a = waypoints[i]
            val b = waypoints[i + 1]
            val segLen = distanceMeters(a.lat, a.lng, b.lat, b.lng)
            if (accumulated + segLen >= targetDist && segLen > 0.0) {
                val segFraction = (targetDist - accumulated) / segLen
                return RouteWaypoint(
                    lat = a.lat + (b.lat - a.lat) * segFraction,
                    lng = a.lng + (b.lng - a.lng) * segFraction
                )
            }
            accumulated += segLen
        }
        return waypoints.last()
    }

    fun computeCenter(waypoints: List<RouteWaypoint>): RouteWaypoint {
        if (waypoints.isEmpty()) return RouteWaypoint(0.0, 0.0)
        val avgLat = waypoints.map { it.lat }.average()
        val avgLng = waypoints.map { it.lng }.average()
        return RouteWaypoint(lat = avgLat, lng = avgLng)
    }

    fun simplifyWaypoints(
        raw: List<RouteWaypoint>,
        minDistanceMeters: Double = 2.0,
        maxPoints: Int = 200
    ): List<RouteWaypoint> {
        if (raw.size <= 2) return raw
        val filtered = mutableListOf(raw.first())
        for (i in 1 until raw.lastIndex) {
            val prev = filtered.last()
            val curr = raw[i]
            if (distanceMeters(prev.lat, prev.lng, curr.lat, curr.lng) >= minDistanceMeters) {
                filtered.add(curr)
            }
        }
        filtered.add(raw.last())
        if (filtered.size <= maxPoints) return filtered

        val step = (filtered.size - 1).toDouble() / (maxPoints - 1)
        return (0 until maxPoints).map { idx ->
            filtered[(idx * step).toInt().coerceIn(0, filtered.lastIndex)]
        }
    }
}
