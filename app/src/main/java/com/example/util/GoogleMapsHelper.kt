package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.util.Locale

object GoogleMapsHelper {

    fun buildSearchUrl(latitude: Double, longitude: Double): String {
        return String.format(
            Locale.US,
            "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f",
            latitude,
            longitude
        )
    }

    fun buildDirectionsUrl(
        latitude: Double,
        longitude: Double,
        travelMode: String = "walking"
    ): String {
        return String.format(
            Locale.US,
            "https://www.google.com/maps/dir/?api=1&destination=%.6f,%.6f&travelmode=%s",
            latitude,
            longitude,
            travelMode
        )
    }

    fun openLocationInGoogleMaps(
        context: Context,
        latitude: Double,
        longitude: Double,
        label: String = "GreenGuardian Field Location"
    ) {
        val geoUri = Uri.parse(
            String.format(
                Locale.US,
                "geo:%.6f,%.6f?q=%.6f,%.6f(%s)",
                latitude,
                longitude,
                latitude,
                longitude,
                Uri.encode(label)
            )
        )
        val googleMapsIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            setPackage("com.google.android.apps.maps")
        }
        try {
            context.startActivity(googleMapsIntent)
            return
        } catch (_: ActivityNotFoundException) {
            // Fall through to generic geo handler or Google Maps web URL
        } catch (_: Exception) {
        }

        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
            return
        } catch (_: ActivityNotFoundException) {
            // Fall through to Google Maps browser link
        } catch (_: Exception) {
        }

        try {
            val webUri = Uri.parse(buildSearchUrl(latitude, longitude))
            context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "No Google Maps or web browser app found on this device.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun openTurnByTurnAssistance(
        context: Context,
        latitude: Double,
        longitude: Double,
        label: String = "Target Location"
    ) {
        val navUri = Uri.parse(
            String.format(Locale.US, "google.navigation:q=%.6f,%.6f&mode=w", latitude, longitude)
        )
        val navIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
            setPackage("com.google.android.apps.maps")
        }
        try {
            context.startActivity(navIntent)
            return
        } catch (_: ActivityNotFoundException) {
            // Fall through to Google Maps directions web URL or pin search
        } catch (_: Exception) {
        }

        try {
            val webDirUri = Uri.parse(buildDirectionsUrl(latitude, longitude))
            context.startActivity(Intent(Intent.ACTION_VIEW, webDirUri))
        } catch (_: Exception) {
            openLocationInGoogleMaps(context, latitude, longitude, label)
        }
    }
}
