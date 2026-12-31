package com.nightdash.app

import android.content.Context
import android.content.SharedPreferences

/**
 * SharedPreferences wrapper holding all Night Dash settings and runtime state.
 * A dozen values do not need a database.
 */
class Prefs(context: Context) {

    enum class DimLevel(val label: String, val shadeAlpha: Float) {
        DUSK("Dusk", 0f),
        NIGHT("Night", 0.35f),
        DEEP_NIGHT("Deep night", 0.60f);

        fun next(): DimLevel = values()[(ordinal + 1) % values().size]

        companion object {
            fun fromOrdinal(ordinal: Int): DimLevel = values().getOrElse(ordinal) { DUSK }
        }
    }

    enum class WelcomeMode(val label: String) {
        EVERY_START("Every start"),
        AFTER_30_MIN("After 30 minutes off");

        fun next(): WelcomeMode = if (this == EVERY_START) AFTER_30_MIN else EVERY_START

        companion object {
            fun fromOrdinal(ordinal: Int): WelcomeMode = values().getOrElse(ordinal) { EVERY_START }
        }
    }

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    var driverName: String
        get() = sp.getString(KEY_DRIVER_NAME, DEFAULT_DRIVER)?.ifBlank { DEFAULT_DRIVER } ?: DEFAULT_DRIVER
        set(value) = sp.edit().putString(KEY_DRIVER_NAME, value.trim().ifBlank { DEFAULT_DRIVER }).apply()

    var carId: String
        get() = sp.getString(KEY_CAR_ID, DEFAULT_CAR_ID) ?: DEFAULT_CAR_ID
        set(value) = sp.edit().putString(KEY_CAR_ID, value).apply()

    fun paintIdFor(carId: String, defaultId: String): String {
        return sp.getString(KEY_PAINT_PREFIX + carId, defaultId) ?: defaultId
    }

    fun setPaintIdFor(carId: String, paintId: String) {
        sp.edit().putString(KEY_PAINT_PREFIX + carId, paintId).apply()
    }

    var dimLevel: DimLevel
        get() = DimLevel.fromOrdinal(sp.getInt(KEY_DIM_LEVEL, DimLevel.DUSK.ordinal))
        set(value) = sp.edit().putInt(KEY_DIM_LEVEL, value.ordinal).apply()

    var dimAfterSunset: Boolean
        get() = sp.getBoolean(KEY_DIM_AFTER_SUNSET, true)
        set(value) = sp.edit().putBoolean(KEY_DIM_AFTER_SUNSET, value).apply()

    var sunsetLat: Double
        get() = sp.getString(KEY_SUNSET_LAT, null)?.toDoubleOrNull() ?: DEFAULT_LAT
        set(value) = sp.edit().putString(KEY_SUNSET_LAT, value.toString()).apply()

    var sunsetLon: Double
        get() = sp.getString(KEY_SUNSET_LON, null)?.toDoubleOrNull() ?: DEFAULT_LON
        set(value) = sp.edit().putString(KEY_SUNSET_LON, value.toString()).apply()

    var overlayEnabled: Boolean
        get() = sp.getBoolean(KEY_OVERLAY_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_OVERLAY_ENABLED, value).apply()

    var backlightEnabled: Boolean
        get() = sp.getBoolean(KEY_BACKLIGHT_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_BACKLIGHT_ENABLED, value).apply()

    var welcomeMode: WelcomeMode
        get() = WelcomeMode.fromOrdinal(sp.getInt(KEY_WELCOME_MODE, WelcomeMode.EVERY_START.ordinal))
        set(value) = sp.edit().putInt(KEY_WELCOME_MODE, value.ordinal).apply()

    var welcomeSound: Boolean
        get() = sp.getBoolean(KEY_WELCOME_SOUND, true)
        set(value) = sp.edit().putBoolean(KEY_WELCOME_SOUND, value).apply()

    /** Per-unit switch: off by default until verified that the unit keeps the screen alive after key-off. */
    var goodbyeEnabled: Boolean
        get() = sp.getBoolean(KEY_GOODBYE_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_GOODBYE_ENABLED, value).apply()

    var darkIcons: Boolean
        get() = sp.getBoolean(KEY_DARK_ICONS, true)
        set(value) = sp.edit().putBoolean(KEY_DARK_ICONS, value).apply()

    var projectionPackage: String?
        get() = sp.getString(KEY_PROJECTION_PKG, null)?.ifBlank { null }
        set(value) = sp.edit().putString(KEY_PROJECTION_PKG, value).apply()

    var projectionLabel: String
        get() = sp.getString(KEY_PROJECTION_LABEL, "CarPlay") ?: "CarPlay"
        set(value) = sp.edit().putString(KEY_PROJECTION_LABEL, value).apply()

    fun dockPackage(slotIndex: Int): String? {
        return sp.getString(KEY_DOCK_PREFIX + slotIndex, null)?.ifBlank { null }
    }

    fun setDockPackage(slotIndex: Int, packageName: String?) {
        sp.edit().putString(KEY_DOCK_PREFIX + slotIndex, packageName).apply()
    }

    var lastKeyOffEpochMs: Long
        get() = sp.getLong(KEY_LAST_KEY_OFF_MS, 0L)
        set(value) = sp.edit().putLong(KEY_LAST_KEY_OFF_MS, value).apply()

    var lastBootCount: Int
        get() = sp.getInt(KEY_LAST_BOOT_COUNT, -1)
        set(value) = sp.edit().putInt(KEY_LAST_BOOT_COUNT, value).apply()

    var lastTripMinutes: Int
        get() = sp.getInt(KEY_LAST_TRIP_MIN, 0)
        set(value) = sp.edit().putInt(KEY_LAST_TRIP_MIN, value).apply()

    var lastTripKm: Float
        get() = sp.getFloat(KEY_LAST_TRIP_KM, -1f)
        set(value) = sp.edit().putFloat(KEY_LAST_TRIP_KM, value).apply()

    var lastIgnitionBroadcast: String
        get() = sp.getString(KEY_LAST_BROADCAST, "none") ?: "none"
        set(value) = sp.edit().putString(KEY_LAST_BROADCAST, value).apply()

    companion object {
        private const val FILE_NAME = "night_dash_prefs"
        private const val KEY_DRIVER_NAME = "driver_name"
        private const val KEY_CAR_ID = "car_id"
        private const val KEY_PAINT_PREFIX = "paint_"
        private const val KEY_DIM_LEVEL = "dim_level"
        private const val KEY_DIM_AFTER_SUNSET = "dim_after_sunset"
        private const val KEY_SUNSET_LAT = "sunset_lat"
        private const val KEY_SUNSET_LON = "sunset_lon"
        private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
        private const val KEY_BACKLIGHT_ENABLED = "backlight_enabled"
        private const val KEY_WELCOME_MODE = "welcome_mode"
        private const val KEY_WELCOME_SOUND = "welcome_sound"
        private const val KEY_GOODBYE_ENABLED = "goodbye_enabled"
        private const val KEY_DARK_ICONS = "dark_icons"
        private const val KEY_PROJECTION_PKG = "projection_pkg"
        private const val KEY_PROJECTION_LABEL = "projection_label"
        private const val KEY_DOCK_PREFIX = "dock_slot_"
        private const val KEY_LAST_KEY_OFF_MS = "last_key_off_ms"
        private const val KEY_LAST_BOOT_COUNT = "last_boot_count"
        private const val KEY_LAST_TRIP_MIN = "last_trip_min"
        private const val KEY_LAST_TRIP_KM = "last_trip_km"
        private const val KEY_LAST_BROADCAST = "last_ignition_broadcast"

        const val DEFAULT_DRIVER = "Touqeer"
        const val DEFAULT_CAR_ID = "civic"
        // Default coordinate for offline sunset calculation (Lahore, UTC+5); editable in Settings.
        const val DEFAULT_LAT = 31.5204
        const val DEFAULT_LON = 74.3587
    }
}
