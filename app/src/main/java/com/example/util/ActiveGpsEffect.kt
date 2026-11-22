package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay

fun hasLocationPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
}

/**
 * Keeps GPS coordinates actively streaming every ~2 seconds whenever [enabled] and
 * [permissionGranted] are true, with FusedLocationProvider + LocationManager fallback.
 */
@SuppressLint("MissingPermission")
@Composable
fun ActiveGpsStreamEffect(
    context: Context,
    enabled: Boolean,
    permissionGranted: Boolean,
    intervalMillis: Long = 2000L,
    onLocationUpdate: (lat: Double, lng: Double, accuracyMeters: Float) -> Unit
) {
    val latestOnUpdate by rememberUpdatedState(onLocationUpdate)

    DisposableEffect(enabled, permissionGranted, intervalMillis) {
        if (!enabled || !permissionGranted) {
            onDispose { }
        } else {
            val client = runCatching { LocationServices.getFusedLocationProviderClient(context) }.getOrNull()
            var callback: LocationCallback? = null

            // Seed immediately from last known location so HUD shows coordinates right away
            try {
                client?.lastLocation?.addOnSuccessListener { loc ->
                    if (loc != null) {
                        latestOnUpdate(loc.latitude, loc.longitude, loc.accuracy)
                    }
                }
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                val cached = lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (cached != null) {
                    latestOnUpdate(cached.latitude, cached.longitude, cached.accuracy)
                }
            } catch (_: Exception) {
            }

            try {
                if (client != null) {
                    val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMillis)
                        .setMinUpdateIntervalMillis((intervalMillis / 2L).coerceAtLeast(1000L))
                        .setMaxUpdateDelayMillis(intervalMillis)
                        .setMinUpdateDistanceMeters(0f)
                        .build()
                    callback = object : LocationCallback() {
                        override fun onLocationResult(result: LocationResult) {
                            val loc = result.lastLocation ?: return
                            latestOnUpdate(loc.latitude, loc.longitude, loc.accuracy)
                        }
                    }
                    client.requestLocationUpdates(request, callback, Looper.getMainLooper())
                }
            } catch (_: Exception) {
            }

            onDispose {
                try {
                    if (callback != null) client?.removeLocationUpdates(callback)
                } catch (_: Exception) {
                }
            }
        }
    }

    // Periodic high-accuracy pulse every couple of seconds in case callback delivery stalls indoors/stationary
    LaunchedEffect(enabled, permissionGranted, intervalMillis) {
        if (!enabled || !permissionGranted) return@LaunchedEffect
        val client = runCatching { LocationServices.getFusedLocationProviderClient(context) }.getOrNull()
        while (true) {
            delay(intervalMillis.coerceAtLeast(2000L))
            try {
                client?.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                    ?.addOnSuccessListener { loc ->
                        if (loc != null) {
                            latestOnUpdate(loc.latitude, loc.longitude, loc.accuracy)
                        }
                    }
            } catch (_: Exception) {
            }
        }
    }
}
