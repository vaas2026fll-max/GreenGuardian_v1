package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCaptureConfigTest {

    @Test
    fun maxClipDuration_isStrictlyUnderOneMinute() {
        assertTrue(VideoCaptureConfig.MAX_CLIP_DURATION_SECONDS < 60)
        assertEquals(59, VideoCaptureConfig.MAX_CLIP_DURATION_SECONDS)
        assertEquals(59_000L, VideoCaptureConfig.MAX_CLIP_DURATION_MS)
    }

    @Test
    fun autoStopAndProgress_clampAt59Seconds() {
        assertFalse(VideoCaptureConfig.shouldAutoStopClip(0L))
        assertFalse(VideoCaptureConfig.shouldAutoStopClip(58_999L))
        assertTrue(VideoCaptureConfig.shouldAutoStopClip(59_000L))
        assertTrue(VideoCaptureConfig.shouldAutoStopClip(75_000L))

        assertEquals(0f, VideoCaptureConfig.computeClipProgress(0L), 1e-4f)
        assertEquals(1f, VideoCaptureConfig.computeClipProgress(59_000L), 1e-4f)
        assertEquals(1f, VideoCaptureConfig.computeClipProgress(90_000L), 1e-4f)
        assertEquals(59, VideoCaptureConfig.remainingSeconds(0L))
        assertEquals(10, VideoCaptureConfig.remainingSeconds(49_000L))
        assertEquals(0, VideoCaptureConfig.remainingSeconds(59_000L))
    }

    @Test
    fun formatTimerAndCounter_renderExpectedStrings() {
        assertEquals("00:00 / 00:59", VideoCaptureConfig.formatClipCounter(0))
        assertEquals("00:24 / 00:59", VideoCaptureConfig.formatClipCounter(24))
        assertEquals("00:59 / 00:59", VideoCaptureConfig.formatClipCounter(99))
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
}
