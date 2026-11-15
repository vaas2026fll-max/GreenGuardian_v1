package com.example.data.repository

import com.example.base.FirestoreEmulatorTestBase
import com.example.data.model.CoordSource
import com.example.data.model.DetectionStatus
import com.example.data.model.InvasiveDetection
import com.example.data.model.RouteWaypoint
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class GreenGuardianRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun createAndObserveRoute_authenticatedOwner_succeeds() = runBlocking {
        signInTestUser(ALICE_EMAIL)
        val repository = GreenGuardianRepository(firestore, auth)

        val routeName = "North Pasture ${UUID.randomUUID().toString().take(6)}"
        val createResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createRoute(
                name = routeName,
                fieldLabel = "4.2 ac Soybeans",
                waypoints = listOf(
                    RouteWaypoint(37.4219, -122.0841),
                    RouteWaypoint(37.4222, -122.0838)
                ),
                totalDistanceMeters = 45.2
            )
        }
        assertTrue("Expected route creation to succeed: ${createResult.exceptionOrNull()}", createResult.isSuccess)
        val routeId = createResult.getOrThrow()

        val routes = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeRoutes().first { list -> list.any { it.id == routeId } }
        }
        assertTrue(routes.any { it.id == routeId && it.name == routeName })
    }

    @Test
    fun saveAndTransitionDetection_authenticatedOwner_succeeds() = runBlocking {
        signInTestUser(ALICE_EMAIL)
        val repository = GreenGuardianRepository(firestore, auth)

        val saveResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.saveDetection(
                InvasiveDetection(
                    routeId = "route_test",
                    routeName = "North Pasture",
                    scanSessionId = "scan_${UUID.randomUUID().toString().take(6)}",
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
            )
        }
        assertTrue("Expected detection save to succeed: ${saveResult.exceptionOrNull()}", saveResult.isSuccess)
        val detId = saveResult.getOrThrow()

        val confirmResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.updateDetectionStatus(detId, DetectionStatus.CONFIRMED_INVASIVE)
        }
        assertTrue("Expected confirm to succeed: ${confirmResult.exceptionOrNull()}", confirmResult.isSuccess)

        val eradicateResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.updateDetectionStatus(detId, DetectionStatus.ERADICATED)
        }
        assertTrue("Expected eradicate to succeed: ${eradicateResult.exceptionOrNull()}", eradicateResult.isSuccess)
    }

    @Test
    fun crossUserUpdateDetection_failsWithPermissionDenied() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val aliceRepo = GreenGuardianRepository(firestore, auth)
        val detId = withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.saveDetection(
                InvasiveDetection(
                    scanSessionId = "scan_cross_${UUID.randomUUID().toString().take(6)}",
                    frameIndex = 0L,
                    frameTimestampMs = 1000L,
                    speciesName = "Kudzu",
                    confidencePercent = 88L,
                    severity = "High",
                    latitude = 37.4220,
                    longitude = -122.0840,
                    coordSource = CoordSource.CORNER_OCR
                )
            ).getOrThrow()
        }

        signInTestUser(BOB_EMAIL)
        // Bob tries to mutate Alice's detection directly in Firestore
        var caught: FirebaseFirestoreException? = null
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                firestore.collection("users").document(aliceUid)
                    .collection("detections").document(detId)
                    .update("status", DetectionStatus.ERADICATED)
                    .await()
            }
        } catch (e: Exception) {
            caught = e.unwrapFirestoreException()
        }
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, caught?.code)
    }

    @Test
    fun observeRoutes_unauthenticatedUser_fails() = runBlocking {
        auth.signOut()
        val repository = GreenGuardianRepository(firestore, auth)
        var failed = false
        try {
            withTimeout(FLOW_TIMEOUT_MS) {
                repository.observeRoutes().first()
            }
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("Expected unauthenticated observeRoutes to fail", failed)
    }

    private companion object {
        const val ALICE_EMAIL = "alice_gg@test.com"
        const val BOB_EMAIL = "bob_gg@test.com"
        const val DEFAULT_TIMEOUT_MS = 5000L
        const val FLOW_TIMEOUT_MS = 3000L
    }
}
