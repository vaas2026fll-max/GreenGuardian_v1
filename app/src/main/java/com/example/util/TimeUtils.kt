package com.example.util

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TimeUtils {
    // Fixed Central Standard Time (UTC-6) / Central Time
    val CST_TIME_ZONE: TimeZone = TimeZone.getTimeZone("GMT-06:00")

    fun formatCstClock(epochMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("hh:mm:ss a", Locale.US).apply {
            timeZone = CST_TIME_ZONE
        }
        return "${formatter.format(Date(epochMillis))} CST"
    }

    fun formatCstShortTime(epochMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("h:mm a", Locale.US).apply {
            timeZone = CST_TIME_ZONE
        }
        return "${formatter.format(Date(epochMillis))} CST"
    }

    fun formatCstDateTime(epochMillis: Long): String {
        val formatter = SimpleDateFormat("MMM d, h:mm a", Locale.US).apply {
            timeZone = CST_TIME_ZONE
        }
        return "${formatter.format(Date(epochMillis))} CST"
    }

    fun formatCstTimestamp(timestamp: Timestamp?): String {
        val millis = timestamp?.toDate()?.time ?: return "Just now (CST)"
        return formatCstDateTime(millis)
    }
}
