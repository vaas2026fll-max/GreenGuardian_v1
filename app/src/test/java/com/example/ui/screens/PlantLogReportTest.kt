package com.example.ui.screens

import com.example.data.model.CoordSource
import com.example.data.model.DetectionStatus
import com.example.data.model.InvasiveDetection
import com.google.firebase.Timestamp
import org.junit.Assert.assertTrue
import org.junit.Test

class PlantLogReportTest {

    @Test
    fun buildPlantReportText_includesSpeciesCoordinatesMapsLinkAndCstTime() {
        val detections = listOf(
            InvasiveDetection(
                id = "det-1",
                speciesName = "Canada Thistle",
                confidencePercent = 94,
                severity = "High",
                latitude = 41.586801,
                longitude = -93.625002,
                coordSource = CoordSource.ROUTE_INTERPOLATED,
                status = DetectionStatus.CONFIRMED_INVASIVE,
                routeName = "North Pasture",
                eradicationAdvice = "Dig taproot 15cm deep before seed set.",
                createdAt = Timestamp(1_700_000_000L, 0)
            )
        )

        val report = buildPlantReportText(detections)

        assertTrue(report.contains("Canada Thistle"))
        assertTrue(report.contains("Confirmed Invasive"))
        assertTrue(report.contains("41.586801"))
        assertTrue(report.contains("-93.625002"))
        assertTrue(report.contains("https://maps.google.com/?q=41.586801,-93.625002"))
        assertTrue(report.contains("CST"))
        assertTrue(report.contains("North Pasture"))
        assertTrue(report.contains("Dig taproot 15cm deep before seed set."))
    }
}
