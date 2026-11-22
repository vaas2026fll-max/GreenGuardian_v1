package com.example.util

import com.example.ai.FrameAnalysisResult
import com.example.ai.RecordedTelemetrySample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class VideoCaptureConfigTest {

    @Test
    fun maxClipDuration_isThreeMinutes() {
        assertEquals(180, VideoCaptureConfig.MAX_CLIP_DURATION_SECONDS)
        assertEquals(180_000L, VideoCaptureConfig.MAX_CLIP_DURATION_MS)
    }

    @Test
    fun autoStopAndProgress_clampAt180Seconds() {
        assertFalse(VideoCaptureConfig.shouldAutoStopClip(0L))
        assertFalse(VideoCaptureConfig.shouldAutoStopClip(179_999L))
        assertTrue(VideoCaptureConfig.shouldAutoStopClip(180_000L))
        assertTrue(VideoCaptureConfig.shouldAutoStopClip(210_000L))

        assertEquals(0f, VideoCaptureConfig.computeClipProgress(0L), 1e-4f)
        assertEquals(0.5f, VideoCaptureConfig.computeClipProgress(90_000L), 1e-4f)
        assertEquals(1f, VideoCaptureConfig.computeClipProgress(180_000L), 1e-4f)
        assertEquals(1f, VideoCaptureConfig.computeClipProgress(220_000L), 1e-4f)
        assertEquals(180, VideoCaptureConfig.remainingSeconds(0L))
        assertEquals(15, VideoCaptureConfig.remainingSeconds(165_000L))
        assertEquals(0, VideoCaptureConfig.remainingSeconds(180_000L))
    }

    @Test
    fun formatTimerAndCounter_renderExpectedStrings() {
        assertEquals("00:00 / 03:00", VideoCaptureConfig.formatClipCounter(0))
        assertEquals("01:35 / 03:00", VideoCaptureConfig.formatClipCounter(95))
        assertEquals("03:00 / 03:00", VideoCaptureConfig.formatClipCounter(240))
        assertEquals("1.5 MB", VideoCaptureConfig.formatFileSize(1_572_864L))
        assertEquals("512 KB", VideoCaptureConfig.formatFileSize(524_288L))
    }

    @Test
    fun formatVideoLocation_usesLongitudeColonLatitudeOrder() {
        assertEquals(
            "-122.08410:37.42200",
            VideoCaptureConfig.formatVideoLocation(longitude = -122.0841, latitude = 37.4220)
        )
        assertEquals(
            "GPS unavailable",
            VideoCaptureConfig.formatVideoLocation(longitude = null, latitude = 37.4220)
        )
    }

    @Test
    fun formatVideoTimestamp_usesDdMmYyyyTimeHhMmFormat() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        // 2026-11-17T08:05:00Z
        val cal = java.util.Calendar.getInstance(utc).apply {
            set(2026, java.util.Calendar.NOVEMBER, 17, 8, 5, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        assertEquals(
            "17/11/2026-time:08:05",
            VideoCaptureConfig.formatVideoTimestamp(cal.timeInMillis, utc)
        )
    }

    @Test
    fun googleMapsHelper_buildsExpectedSearchAndDirectionsUrls() {
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=37.422000,-122.084100",
            GoogleMapsHelper.buildSearchUrl(37.422, -122.0841)
        )
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=37.422000,-122.084100&travelmode=walking",
            GoogleMapsHelper.buildDirectionsUrl(37.422, -122.0841)
        )
    }

    @Test
    fun videoScanRecord_persistsFramesAndCleansUpOnDelete() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "gg_scan_test_${System.nanoTime()}").apply { mkdirs() }
        val videoFile = File(tempDir, "field_video_1080p_12345.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val frameThumb = File(tempDir, "frame_0.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        try {
            assertNull(VideoCaptureConfig.loadVideoScanRecord(videoFile))

            VideoCaptureConfig.saveVideoMetadata(
                videoFile = videoFile,
                recordedAtEpochMs = 1_700_000_000_000L,
                latitude = 37.4220,
                longitude = -122.0841,
                qualityLabel = "1080p FHD",
                telemetrySamples = listOf(
                    RecordedTelemetrySample(0L, 37.4220, -122.0841),
                    RecordedTelemetrySample(2000L, 37.4222, -122.0843)
                )
            )
            assertTrue(VideoCaptureConfig.metadataFileFor(videoFile).readText().contains("telemetrySamples"))

            val record = VideoScanRecord(
                scannedAtEpochMs = 1_700_000_000_000L,
                invasiveCount = 1,
                frames = listOf(
                    FrameAnalysisResult(
                        frameIndex = 0,
                        timestampMs = 1500L,
                        capturedAtEpochMs = 1_700_000_001_500L,
                        localThumbnailPath = frameThumb.absolutePath,
                        hasInvasivePlant = true,
                        speciesName = "Canada Thistle (Cirsium arvense)",
                        confidencePercent = 88,
                        severity = "High",
                        cornerCoordsFound = false,
                        rawCornerCoordsText = "",
                        latitude = 37.4220,
                        longitude = -122.0841,
                        visualNotes = "Pl@ntNet ID: Canada Thistle",
                        eradicationAdvice = "Cut before seed set."
                    )
                )
            )

            VideoCaptureConfig.saveVideoScanRecord(videoFile, record)

            val loaded = VideoCaptureConfig.loadVideoScanRecord(videoFile)
            assertNotNull(loaded)
            assertEquals(1, loaded!!.invasiveCount)
            assertEquals(1, loaded.frames.size)
            assertEquals("Canada Thistle (Cirsium arvense)", loaded.frames.first().speciesName)
            assertEquals(frameThumb.absolutePath, loaded.frames.first().localThumbnailPath)
            assertTrue(loaded.frames.first().hasInvasivePlant)

            VideoCaptureConfig.deleteSavedVideo(videoFile)
            assertFalse(videoFile.exists())
            assertFalse(VideoCaptureConfig.scanResultFileFor(videoFile).exists())
            assertFalse(frameThumb.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
