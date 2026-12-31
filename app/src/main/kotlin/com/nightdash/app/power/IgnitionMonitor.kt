package com.nightdash.app.power

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.provider.Settings

/**
 * Runtime ignition monitor combining all 15 known head-unit broadcast candidates
 * (merged within 5 seconds) plus the elapsedRealtime - uptimeMillis sleep-gap fallback.
 * Never holds a wake lock.
 */
class IgnitionMonitor(
    private val context: Context,
    private val onEvent: (event: Event, source: String) -> Unit
) {
    enum class Event { ON, OFF }

    companion object {
        const val DEBOUNCE_MS = 5_000L
        const val SLEEP_GAP_MS = 60_000L

        val ON_ACTIONS = setOf(
            "com.fyt.boot.ACCON",
            "com.glsx.boot.ACCON",
            "com.cayboy.action.ACC_ON",
            "com.carboy.action.ACC_ON",
            "com.mediatek.intent.action.QUICKBOOT_POWERON",
            "com.mediatek.intent.action.BOOT_IPO",
            "android.intent.action.BOOT_COMPLETED",
            "android.intent.action.ACTION_POWER_CONNECTED",
            "android.intent.action.SCREEN_ON"
        )

        val OFF_ACTIONS = setOf(
            "com.fyt.boot.ACCOFF",
            "autochips.intent.action.QB_POWEROFF",
            "android.intent.action.ACTION_SHUTDOWN",
            "android.intent.action.ACTION_POWER_DISCONNECTED",
            "android.intent.action.SCREEN_OFF"
        )

        val ALL_ACTIONS: List<String> = (ON_ACTIONS + OFF_ACTIONS + "com.microntek.acc").toList()

        fun classifyAction(action: String, accExtra: String?): Event? {
            if (action in ON_ACTIONS) return Event.ON
            if (action in OFF_ACTIONS) return Event.OFF
            if (action == "com.microntek.acc") {
                val normalized = accExtra?.lowercase()?.trim() ?: return null
                return when (normalized) {
                    "on", "1", "true", "accon" -> Event.ON
                    "off", "0", "false", "accoff" -> Event.OFF
                    else -> null
                }
            }
            return null
        }

        fun currentBootCount(context: Context): Int {
            return try {
                Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
            } catch (_: Exception) {
                -1
            }
        }
    }

    private var registered = false
    private var lastEvent: Event? = null
    private var lastEventElapsedMs = -DEBOUNCE_MS
    private var lastKnownDeltaMs = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val accExtra = intent.extras?.let { bundle ->
                bundle.getString("class")
                    ?: bundle.getString("state")
                    ?: run {
                        @Suppress("DEPRECATION")
                        bundle.get("acc")?.toString()
                    }
            }
            val classified = classifyAction(action, accExtra) ?: return
            emitDebounced(classified, action)
        }
    }

    fun start() {
        if (registered) return
        val filter = IntentFilter().apply {
            for (action in ALL_ACTIONS) addAction(action)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            registered = true
        } catch (_: Exception) {
        }
    }

    fun stop() {
        if (!registered) return
        try {
            context.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
        }
        registered = false
    }

    /**
     * Fallback check called on Activity resume: if deep sleep gap grew > 60 s,
     * treat it as a fresh key-on even if the vendor broadcast never arrived.
     */
    fun checkSleepGapOnResume() {
        val currentDelta = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()
        val gap = currentDelta - lastKnownDeltaMs
        lastKnownDeltaMs = currentDelta
        if (gap > SLEEP_GAP_MS) {
            emitDebounced(Event.ON, "sleep_gap_${gap / 1000}s")
        }
    }

    private fun emitDebounced(event: Event, source: String) {
        val now = SystemClock.elapsedRealtime()
        if (lastEvent == event && (now - lastEventElapsedMs) < DEBOUNCE_MS) {
            return
        }
        lastEvent = event
        lastEventElapsedMs = now
        lastKnownDeltaMs = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()
        onEvent(event, source)
    }
}
