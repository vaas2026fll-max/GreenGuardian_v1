package com.example.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GreenGuardianDatabase
import com.example.data.model.CoordSource
import com.example.data.model.DetectionStatus
import com.example.data.model.InvasiveDetection
import com.example.data.model.RouteWaypoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GreenGuardianRepositoryTest {

    private lateinit var database: GreenGuardianDatabase
    private lateinit var repository: GreenGuardianRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, GreenGuardianDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = GreenGuardianRepository(database.greenGuardianDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun createObserveAndDeleteRoute_persistsLocallyWithoutSignIn() = runTest {
        val routeId = repository.createRoute(
            name = "North Pasture",
            fieldLabel = "4.2 ac Soybeans",
            waypoints = listOf(
                RouteWaypoint(37.4219, -122.0841),
                RouteWaypoint(37.4222, -122.0838)
            ),
            totalDistanceMeters = 45.2
        ).getOrThrow()

        val savedRoutes = repository.observeRoutes().first()
        assertEquals(1, savedRoutes.size)
        assertEquals(routeId, savedRoutes.first().id)
        assertEquals("North Pasture", savedRoutes.first().name)
        assertEquals(2, savedRoutes.first().waypoints.size)

        repository.deleteRoute(routeId).getOrThrow()
        assertTrue(repository.observeRoutes().first().isEmpty())
    }

    @Test
    fun saveUpdateAndDeleteDetection_persistsLocallyWithoutSignIn() = runTest {
        val detectionId = repository.saveDetection(
            InvasiveDetection(
                routeId = "route_1",
                routeName = "North Pasture",
                scanSessionId = "scan_local_1",
                frameIndex = 2L,
                frameTimestampMs = 4000L,
                speciesName = "Canada Thistle",
                confidencePercent = 91L,
                severity = "High",
                latitude = 37.42205,
                longitude = -122.08401,
                coordSource = CoordSource.CORNER_OCR,
                rawCornerCoordsText = "37.42205, -122.08401",
                visualNotes = "Prickly rosette near irrigation line",
                eradicationAdvice = "Remove root crown cleanly."
            )
        ).getOrThrow()

        repository.updateDetectionStatus(detectionId, DetectionStatus.CONFIRMED_INVASIVE).getOrThrow()
        repository.updateDetectionCoordinates(detectionId, 37.42299, -122.08499).getOrThrow()

        val detections = repository.observeDetections().first()
        assertEquals(1, detections.size)
        val item = detections.first()
        assertEquals(DetectionStatus.CONFIRMED_INVASIVE, item.status)
        assertEquals(37.42299, item.latitude, 1e-6)
        assertEquals(-122.08499, item.longitude, 1e-6)
        assertEquals(CoordSource.MANUAL_PIN, item.coordSource)

        repository.deleteDetection(detectionId).getOrThrow()
        assertFalse(repository.observeDetections().first().any { it.id == detectionId })
    }
}
