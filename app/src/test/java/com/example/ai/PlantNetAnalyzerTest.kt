package com.example.ai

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
                }
              ]
            }
        """.trimIndent()

        val parsed = PlantNetApiClient.parsePlantNetResponse(json)
        assertEquals(487, parsed.remainingRequests)
        assertNotNull(parsed.topMatch)
        assertEquals("Cirsium arvense", parsed.topMatch?.scientificName)
        assertEquals(89, parsed.topMatch?.confidencePercent)

        val result = PlantNetApiClient.toFrameAnalysisResult(sampleFrame, parsed)
        assertTrue(result.hasInvasivePlant)
        assertEquals("Canada Thistle (Cirsium arvense)", result.speciesName)
        assertEquals(89, result.confidencePercent)
        assertEquals("High", result.severity)
        assertTrue(result.eradicationAdvice.isNotBlank())
        assertTrue(result.visualNotes.contains("Pl@ntNet ID"))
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
        assertNotNull(InvasiveSpeciesCatalog.match("Unknown sp.", listOf("Giant Hogweed")))
        assertNull(InvasiveSpeciesCatalog.match("Zea mays", listOf("Corn", "Maize")))
    }
}
