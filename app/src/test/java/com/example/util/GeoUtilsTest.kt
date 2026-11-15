package com.example.util

import com.example.data.model.RouteWaypoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoUtilsTest {

    @Test
    fun distanceAndBearing_northMovement_isAccurate() {
        val dist = GeoUtils.distanceMeters(37.0, -122.0, 37.001, -122.0)
        assertTrue("Expected ~111m for 0.001 deg lat, got $dist", dist in 105.0..118.0)

        val bearing = GeoUtils.bearingDegrees(37.0, -122.0, 37.001, -122.0)
        assertTrue("Expected bearing ~0 deg (N), got $bearing", bearing < 1.0 || bearing > 359.0)
        assertEquals("N", GeoUtils.cardinalDirection(bearing))
    }

    @Test
    fun interpolateAlongRoute_midpoint_returnsCenterCoordinate() {
        val route = listOf(
            RouteWaypoint(37.000, -122.000),
            RouteWaypoint(37.002, -122.000)
        )
        val mid = GeoUtils.interpolateAlongRoute(route, 0.5)
        assertNotNull(mid)
        assertEquals(37.001, mid!!.lat, 0.0001)
        assertEquals(-122.000, mid.lng, 0.0001)
    }

    @Test
    fun simplifyWaypoints_capsAtMaxPoints() {
        val dense = (0..500).map { i ->
            RouteWaypoint(37.0 + i * 0.0001, -122.0)
        }
        val simplified = GeoUtils.simplifyWaypoints(dense, minDistanceMeters = 3.0, maxPoints = 200)
        assertTrue("Expected <= 200 waypoints, got ${simplified.size}", simplified.size <= 200)
        assertEquals(dense.first(), simplified.first())
        assertEquals(dense.last(), simplified.last())
    }
}
