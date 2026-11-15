package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeUtilsTest {

    @Test
    fun formatCstClock_formatsEpochInUtcMinus6Cst() {
        // 2026-11-14T21:27:25Z == 2026-11-14 03:27:25 PM CST (UTC-6)
        val utcMillis = 1794691645_000L
        val formatted = TimeUtils.formatCstClock(utcMillis)
        assertEquals("03:27:25 PM CST", formatted)
    }

    @Test
    fun formatCstDateTime_includesDateAndCstSuffix() {
        val utcMillis = 1794691645_000L
        val formatted = TimeUtils.formatCstDateTime(utcMillis)
        assertTrue("Expected Nov 14 and CST in '$formatted'", formatted.contains("Nov 14") && formatted.endsWith("CST"))
    }
}
