package com.nightdash.app.dim

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.nightdash.app.Prefs
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Manages Dusk / Night / Deep night dimming:
 * - Inside the launcher (always works via a shade view)
 * - Over other apps (single TYPE_APPLICATION_OVERLAY window, never > 0.75 alpha)
 * - Optional real LCD backlight reduction (WRITE_SETTINGS)
 * - Offline sunset calculation from saved lat/lon (no network calls)
 */
class DimController(
    private val context: Context,
    private val prefs: Prefs
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private var overlayView: View? = null
    private var savedOriginalBrightness: Int? = null
    private var savedOriginalMode: Int? = null

    fun apply(level: Prefs.DimLevel) {
        updateOverlay(level)
        updateBacklight(level)
    }

    fun canDrawOverlays(): Boolean {
        return try {
            Settings.canDrawOverlays(context)
        } catch (_: Exception) {
            false
        }
    }

    fun canWriteSettings(): Boolean {
        return try {
            Settings.System.canWrite(context)
        } catch (_: Exception) {
            false
        }
    }

    fun removeOverlay() {
        val view = overlayView ?: return
        try {
            windowManager?.removeViewImmediate(view)
        } catch (_: Exception) {
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        overlayView = null
    }

    fun restoreBacklightIfChanged() {
        val orig = savedOriginalBrightness ?: return
        if (!canWriteSettings()) return
        try {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, orig)
            savedOriginalMode?.let {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, it)
            }
        } catch (_: Exception) {
        }
        savedOriginalBrightness = null
        savedOriginalMode = null
    }

    /**
     * If Dim After Sunset is enabled, returns Night when currently after sunset
     * or before sunrise; otherwise returns the saved manual level.
     */
    fun checkSunsetSuggestion(nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (!prefs.dimAfterSunset) return false
        return isNightTime(nowMillis, prefs.sunsetLat, prefs.sunsetLon, TimeZone.getDefault())
    }

    private fun updateOverlay(level: Prefs.DimLevel) {
        val safeAlpha = level.shadeAlpha.coerceIn(0f, MAX_OVERLAY_ALPHA)
        if (!prefs.overlayEnabled || safeAlpha <= 0f || !canDrawOverlays()) {
            removeOverlay()
            return
        }
        val wm = windowManager ?: return
        val existing = overlayView
        if (existing != null) {
            val lp = existing.layoutParams as? WindowManager.LayoutParams ?: return
            lp.alpha = safeAlpha
            try {
                wm.updateViewLayout(existing, lp)
            } catch (_: Exception) {
                removeOverlay()
            }
            return
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = safeAlpha
        }

        val shade = View(context).apply {
            setBackgroundColor(Color.BLACK)
        }
        try {
            wm.addView(shade, params)
            overlayView = shade
        } catch (_: Exception) {
            overlayView = null
        }
    }

    private fun updateBacklight(level: Prefs.DimLevel) {
        if (!prefs.backlightEnabled || !canWriteSettings()) {
            restoreBacklightIfChanged()
            return
        }
        val target = when (level) {
            Prefs.DimLevel.DUSK -> {
                restoreBacklightIfChanged()
                return
            }
            Prefs.DimLevel.NIGHT -> 90
            Prefs.DimLevel.DEEP_NIGHT -> 28
        }
        try {
            if (savedOriginalBrightness == null) {
                savedOriginalBrightness = Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS
                )
                savedOriginalMode = Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE
                )
            }
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                target
            )
        } catch (_: Exception) {
        }
    }

    companion object {
        // Android 12+ blocks touches through overlays above 0.80 alpha.
        const val MAX_OVERLAY_ALPHA = 0.75f

        /**
         * Offline astronomical sunrise/sunset calculation (zenith 90.833 deg).
         * Returns Pair(sunriseMinutesOfDay, sunsetMinutesOfDay) in local timezone,
         * or null in polar day/night.
         */
        fun computeSunriseSunsetMinutes(
            year: Int,
            month1Based: Int,
            dayOfMonth: Int,
            latitudeDeg: Double,
            longitudeDeg: Double,
            timeZoneOffsetHours: Double
        ): Pair<Int, Int>? {
            val n1 = floor(275.0 * month1Based / 9.0)
            val n2 = floor((month1Based + 9.0) / 12.0)
            val n3 = 1.0 + floor((year - 4.0 * floor(year / 4.0) + 2.0) / 3.0)
            val dayOfYear = n1 - (n2 * n3) + dayOfMonth - 30.0

            val rise = computeEventMinutes(dayOfYear, latitudeDeg, longitudeDeg, timeZoneOffsetHours, isSunrise = true)
                ?: return null
            val set = computeEventMinutes(dayOfYear, latitudeDeg, longitudeDeg, timeZoneOffsetHours, isSunrise = false)
                ?: return null
            return Pair(rise, set)
        }

        fun isNightTime(epochMs: Long, lat: Double, lon: Double, tz: TimeZone): Boolean {
            val cal = Calendar.getInstance(tz).apply { timeInMillis = epochMs }
            val offsetHours = tz.getOffset(epochMs) / 3_600_000.0
            val pair = computeSunriseSunsetMinutes(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH),
                lat,
                lon,
                offsetHours
            ) ?: return false
            val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            return nowMin < pair.first || nowMin >= pair.second
        }

        private fun computeEventMinutes(
            dayOfYear: Double,
            latDeg: Double,
            lonDeg: Double,
            tzOffsetHours: Double,
            isSunrise: Boolean
        ): Int? {
            val lngHour = lonDeg / 15.0
            val t = dayOfYear + ((if (isSunrise) 6.0 else 18.0) - lngHour) / 24.0
            val m = (0.9856 * t) - 3.289
            var l = m + (1.916 * sin(Math.toRadians(m))) + (0.020 * sin(Math.toRadians(2.0 * m))) + 282.634
            l = normalizeDegrees(l)

            var ra = Math.toDegrees(kotlin.math.atan(0.91764 * tan(Math.toRadians(l))))
            ra = normalizeDegrees(ra)
            val lQuadrant = floor(l / 90.0) * 90.0
            val raQuadrant = floor(ra / 90.0) * 90.0
            ra = (ra + (lQuadrant - raQuadrant)) / 15.0

            val sinDec = 0.39782 * sin(Math.toRadians(l))
            val cosDec = cos(kotlin.math.asin(sinDec))
            val cosH = (cos(Math.toRadians(90.833)) - (sinDec * sin(Math.toRadians(latDeg)))) /
                (cosDec * cos(Math.toRadians(latDeg)))
            if (cosH > 1.0 || cosH < -1.0) return null

            var h = if (isSunrise) 360.0 - Math.toDegrees(acos(cosH)) else Math.toDegrees(acos(cosH))
            h /= 15.0

            val localMeanTime = h + ra - (0.06571 * t) - 6.622
            var ut = (localMeanTime - lngHour) % 24.0
            if (ut < 0.0) ut += 24.0
            var localHours = (ut + tzOffsetHours) % 24.0
            if (localHours < 0.0) localHours += 24.0
            return (localHours * 60.0).toInt().coerceIn(0, 1439)
        }

        private fun normalizeDegrees(angle: Double): Double {
            var a = angle % 360.0
            if (a < 0.0) a += 360.0
            return a
        }
    }
}
