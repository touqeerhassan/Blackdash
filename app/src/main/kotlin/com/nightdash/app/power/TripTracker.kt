package com.nightdash.app.power

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Tracks active drive time and optional GPS distance (hidden when no fix/permission).
 * Stops GPS immediately when paused/key-off to avoid waking the unit.
 */
class TripTracker(private val context: Context) {

    data class Summary(
        val minutes: Int,
        val distanceKm: Float? // null when no GPS fix
    ) {
        fun format(): String {
            val minsLabel = if (minutes == 1) "1 minute" else "$minutes minutes"
            return if (distanceKm != null && distanceKm >= 0.1f) {
                String.format(Locale.US, "%s, %.1f km today", minsLabel, distanceKm)
            } else {
                "$minsLabel today"
            }
        }
    }

    private var tripStartElapsedMs = SystemClock.elapsedRealtime()
    private var totalDistanceMeters = 0f
    private var hasFix = false
    private var lastLocation: Location? = null
    private var listeningGps = false

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (location.accuracy > 80f) return
            hasFix = true
            val prev = lastLocation
            if (prev != null) {
                val delta = prev.distanceTo(location)
                if (delta in 5f..1500f) {
                    totalDistanceMeters += delta
                }
            }
            lastLocation = location
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    fun resetAndStart() {
        tripStartElapsedMs = SystemClock.elapsedRealtime()
        totalDistanceMeters = 0f
        hasFix = false
        lastLocation = null
        startGpsIfPermitted()
    }

    @SuppressLint("MissingPermission")
    fun startGpsIfPermitted() {
        if (listeningGps || locationManager == null) return
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return
        val provider = when {
            fine && safeEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            coarse && safeEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return
        }
        try {
            locationManager.requestLocationUpdates(provider, 10_000L, 25f, listener)
            listeningGps = true
        } catch (_: Exception) {
        }
    }

    fun stopGps() {
        if (!listeningGps || locationManager == null) return
        try {
            locationManager.removeUpdates(listener)
        } catch (_: Exception) {
        }
        listeningGps = false
    }

    fun currentSummary(): Summary {
        val elapsedMin = ((SystemClock.elapsedRealtime() - tripStartElapsedMs) / 60_000L).toInt().coerceAtLeast(1)
        val km = if (hasFix && totalDistanceMeters >= 100f) totalDistanceMeters / 1000f else null
        return Summary(elapsedMin, km)
    }

    private fun safeEnabled(provider: String): Boolean {
        return try {
            locationManager?.isProviderEnabled(provider) == true
        } catch (_: Exception) {
            false
        }
    }
}
