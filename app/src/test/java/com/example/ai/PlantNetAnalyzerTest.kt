package com.example.ai

import android.graphics.Bitmap
import android.graphics.Color
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlantNetAnalyzerTest {

    private val sampleFrame = ExtractedFrame(
        frameIndex = 0,
        timestampMs = 2000L,
        capturedAtEpochMs = 1_700_000_000_000L,
        localThumbnailPath = "/tmp/frame_0.jpg"
    )

    @Test
    fun authInterceptor_attachesBearerHeaderQueryKeyAndJsonHeaders() {
        var capturedRequest: Request? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(PlantNetAuthInterceptor(apiKeyProvider = { "  \"test-plantnet-key-123\"  " }))
            .addInterceptor { chain ->
                capturedRequest = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody())
                    .build()
            }
            .build()

        val req = Request.Builder()
            .url("https://my-api.plantnet.org/v2/identify/all?lang=en")
            .build()
        client.newCall(req).execute().close()

        val finalReq = capturedRequest
        assertNotNull(finalReq)
        assertEquals("test-plantnet-key-123", finalReq!!.url.queryParameter("api-key"))
        assertEquals("Bearer test-plantnet-key-123", finalReq.header("Authorization"))
        assertEquals("application/json", finalReq.header("Accept"))
        assertEquals(PlantNetAuthInterceptor.USER_AGENT, finalReq.header("User-Agent"))
    }

    @Test
    fun parsePlantNetResponse_andFlagInvasiveSpecies() {
        val json = """
            {
              "bestMatch": "Cirsium arvense (L.) Scop.",
              "remainingIdentificationRequests": 487,
              "results": [
                {
                  "score": 0.892,
                  "species": {
                    "scientificNameWithoutAuthor": "Cirsium arvense",
                    "scientificName": "Cirsium arvense (L.) Scop.",
                    "commonNames": ["Canada thistle", "Creeping thistle"],
                    "family": { "scientificName": "Asteraceae" }
                  },
                  "gbif": { "id": "3114225" }
                },
                {
                  "score": 0.064,
                  "species": {
                    "scientificNameWithoutAuthor": "Cirsium vulgare",
                    "commonNames": ["Bull thistle"],
                    "family": { "scientificName": "Asteraceae" }
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = PlantNetApiClient.parsePlantNetResponse(json)
        assertEquals(487, parsed.remainingRequests)
        assertEquals(2, parsed.matches.size)
        assertNotNull(parsed.topMatch)
        assertEquals("Cirsium arvense", parsed.topMatch?.scientificName)
        assertEquals(89, parsed.topMatch?.confidencePercent)

        val result = PlantNetApiClient.toFrameAnalysisResult(sampleFrame, parsed)
        assertTrue(result.hasInvasivePlant)
        assertEquals("Canada Thistle (Cirsium arvense)", result.speciesName)
        assertTrue(result.confidencePercent >= 89)
        assertEquals("High", result.severity)
        assertTrue(result.eradicationAdvice.isNotBlank())
        assertTrue(result.visualNotes.contains("Pl@ntNet ID"))
        assertTrue(result.visualNotes.contains("Bull thistle"))
    }

    @Test
    fun lowConfidenceInvasiveMatch_isNotFlaggedAsFalsePositive() {
        val json = """
            {
              "bestMatch": "Cirsium arvense",
              "results": [
                {
                  "score": 0.12,
                  "species": {
                    "scientificNameWithoutAuthor": "Cirsium arvense",
                    "commonNames": ["Canada thistle"],
                    "family": { "scientificName": "Asteraceae" }
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = PlantNetApiClient.parsePlantNetResponse(json)
        val result = PlantNetApiClient.toFrameAnalysisResult(sampleFrame, parsed)

        assertFalse(result.hasInvasivePlant)
        assertTrue(result.visualNotes.contains("below 25% confidence threshold"))
    }

    @Test
    fun nonInvasivePlant_isIdentifiedButNotFlaggedAsInvasive() {
        val json = """
            {
              "bestMatch": "Helianthus annuus L.",
              "remainingIdentificationRequests": 486,
              "results": [
                {
                  "score": 0.94,
                  "species": {
                    "scientificNameWithoutAuthor": "Helianthus annuus",
                    "commonNames": ["Common sunflower"],
                    "family": { "scientificName": "Asteraceae" }
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = PlantNetApiClient.parsePlantNetResponse(json)
        val result = PlantNetApiClient.toFrameAnalysisResult(sampleFrame, parsed)

        assertFalse(result.hasInvasivePlant)
        assertEquals("Common sunflower (Helianthus annuus)", result.speciesName)
        assertEquals(94, result.confidencePercent)
        assertTrue(result.visualNotes.contains("not on invasive watch list"))
    }

    @Test
    fun noPlantDetected404_returnsClearFrameResult() {
        val result = PlantNetApiClient.toFrameAnalysisResult(sampleFrame, null)
        assertFalse(result.hasInvasivePlant)
        assertEquals("None", result.speciesName)
        assertEquals(0, result.confidencePercent)
        assertTrue(result.visualNotes.contains("No plant species detected"))
    }

    @Test
    fun invasiveSpeciesCatalog_matchesSynonymsAndCommonNames() {
        assertNotNull(InvasiveSpeciesCatalog.match("Fallopia japonica"))
        assertNotNull(InvasiveSpeciesCatalog.match("Ailanthus altissima"))
        assertNotNull(InvasiveSpeciesCatalog.match("Unknown sp.", listOf("Giant Hogweed")))
        assertNull(InvasiveSpeciesCatalog.match("Zea mays", listOf("Corn", "Maize")))
    }

    @Test
    fun sharpnessScore_distinguishesSharpEdgesFromFlatImage() {
        val flat = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        flat.eraseColor(Color.rgb(120, 120, 120))

        val sharp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        for (y in 0 until 32) {
            for (x in 0 until 32) {
                sharp.setPixel(x, y, if ((x + y) % 2 == 0) Color.WHITE else Color.BLACK)
            }
        }

        val flatScore = InvasiveFrameAnalyzer.computeSharpnessScore(flat)
        val sharpScore = InvasiveFrameAnalyzer.computeSharpnessScore(sharp)
        assertTrue("Expected sharp image ($sharpScore) > flat image ($flatScore)", sharpScore > flatScore + 100.0)
    }

    @Test
    fun frameAnalysisResult_resolvesAndInterpolatesCoordinatesFromTelemetrySamples() {
        val clearFrame = PlantNetApiClient.toFrameAnalysisResult(
            sampleFrame.copy(timestampMs = 3000L),
            null
        )
        assertNull(clearFrame.latitude)
        assertNull(clearFrame.longitude)

        val telemetry = listOf(
            RecordedTelemetrySample(elapsedMs = 2000L, latitude = 37.4200, longitude = -122.0800),
            RecordedTelemetrySample(elapsedMs = 4000L, latitude = 37.4220, longitude = -122.0840)
        )
        val resolved = clearFrame.withResolvedCoordinates(
            route = null,
            totalDurationMs = 10_000L,
            fallbackLat = 37.0,
            fallbackLng = -122.0,
            recordedTelemetry = telemetry
        )
        assertEquals(37.4210, resolved.latitude!!, 1e-5)
        assertEquals(-122.0820, resolved.longitude!!, 1e-5)

        val fallbackResolved = clearFrame.withResolvedCoordinates(
            route = null,
            totalDurationMs = 10_000L,
            fallbackLat = 37.5000,
            fallbackLng = -122.1000,
            recordedTelemetry = emptyList()
        )
        assertEquals(37.5000, fallbackResolved.latitude!!, 1e-5)
        assertEquals(-122.1000, fallbackResolved.longitude!!, 1e-5)
    }

    @Test
    fun maxExtractedFrames_supportsThirtyFramesSplit() {
        assertEquals(30, InvasiveFrameAnalyzer.MAX_EXTRACTED_FRAMES)
    }
}
