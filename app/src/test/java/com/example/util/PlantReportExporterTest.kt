package com.example.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CoordSource
import com.example.data.model.DetectionStatus
import com.example.data.model.InvasiveDetection
import com.google.firebase.Timestamp
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlantReportExporterTest {

    private val sampleDetections = listOf(
        InvasiveDetection(
            id = "det-1",
            speciesName = "Canada Thistle",
            confidencePercent = 93,
            severity = "High",
            latitude = 41.586801,
            longitude = -93.625002,
            coordSource = CoordSource.CORNER_OCR,
            status = DetectionStatus.CONFIRMED_INVASIVE,
            routeName = "North Pasture",
            eradicationAdvice = "Pull taproot, bag seeds, and monitor.",
            createdAt = Timestamp(1_700_000_000L, 0)
        )
    )

    @Test
    fun generateCsvContent_escapesCommasAndIncludesCoordinates() {
        val csv = PlantReportExporter.generateCsvContent(sampleDetections)
        val lines = csv.lines()

        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("Index,Species,Status,Confidence (%),Severity,Latitude,Longitude"))
        assertTrue(lines[1].contains("Canada Thistle"))
        assertTrue(lines[1].contains("41.586801"))
        assertTrue(lines[1].contains("-93.625002"))
        assertTrue(lines[1].contains("\"Pull taproot, bag seeds, and monitor.\""))
        assertTrue(lines[1].contains("https://maps.google.com/?q=41.586801,-93.625002"))
    }

    @Test
    fun exportToFile_createsCsvAndPdfAndFileProviderUri() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val csvFile = PlantReportExporter.exportToFile(context, sampleDetections, ExportFormat.CSV)
        assertTrue(csvFile.exists())
        assertTrue(csvFile.name.endsWith(".csv"))
        assertTrue(csvFile.readText().contains("Canada Thistle"))
        val csvUri = PlantReportExporter.getFileProviderUri(context, csvFile)
        assertEquals("content", csvUri.scheme)

        val pdfFile = PlantReportExporter.exportToFile(context, sampleDetections, ExportFormat.PDF)
        assertTrue(pdfFile.exists())
        assertTrue(pdfFile.name.endsWith(".pdf"))
        assertTrue(pdfFile.length() > 100L)
        val pdfHeader = pdfFile.inputStream().use { stream ->
            ByteArray(4).also { stream.read(it) }.decodeToString()
        }
        assertEquals("%PDF", pdfHeader)
        val pdfUri = PlantReportExporter.getFileProviderUri(context, pdfFile)
        assertEquals("content", pdfUri.scheme)
    }
}
