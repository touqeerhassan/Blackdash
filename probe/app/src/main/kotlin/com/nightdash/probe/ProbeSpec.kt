package com.nightdash.probe

import android.os.Bundle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure Kotlin constants and formatting helpers kept separate from Android UI
 * so they can be verified directly with JVM unit tests.
 */
object ProbeSpec {

    val IGNITION_ACTIONS: List<String> = listOf(
        "com.fyt.boot.ACCON",
        "com.fyt.boot.ACCOFF",
        "com.glsx.boot.ACCON",
        "com.cayboy.action.ACC_ON",
        "com.carboy.action.ACC_ON",
        "com.microntek.acc",
        "com.mediatek.intent.action.QUICKBOOT_POWERON",
        "com.mediatek.intent.action.BOOT_IPO",
        "autochips.intent.action.QB_POWEROFF",
        "android.intent.action.BOOT_COMPLETED",
        "android.intent.action.ACTION_SHUTDOWN",
        "android.intent.action.ACTION_POWER_CONNECTED",
        "android.intent.action.ACTION_POWER_DISCONNECTED",
        "android.intent.action.SCREEN_ON",
        "android.intent.action.SCREEN_OFF"
    )

    val PACKAGE_KEYWORDS: List<String> = listOf(
        "zlink",
        "tlink",
        "carplay",
        "autokit",
        "bt",
        "radio",
        "camera"
    )

    const val HEARTBEAT_INTERVAL_MS = 500L
    const val SLEEP_GAP_THRESHOLD_MS = 5_000L

    fun formatTimestamp(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        return fmt.format(Date(epochMs))
    }

    fun formatLogLine(
        epochMs: Long,
        elapsedRealtimeMs: Long,
        uptimeMs: Long,
        tag: String,
        message: String
    ): String {
        val delta = elapsedRealtimeMs - uptimeMs
        return "${formatTimestamp(epochMs)} | elapsed=$elapsedRealtimeMs | uptime=$uptimeMs | delta=$delta | [$tag] $message"
    }

    fun matchedKeywords(packageName: String): List<String> {
        val lower = packageName.lowercase(Locale.US)
        return PACKAGE_KEYWORDS.filter { lower.contains(it) }
    }

    fun formatBytesAsMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun formatExtrasSummary(extras: Bundle?): String {
        if (extras == null || extras.isEmpty) return "extras=none"
        val keys = extras.keySet().sorted()
        val parts = keys.map { key ->
            val value = try {
                @Suppress("DEPRECATION")
                extras.get(key)
            } catch (_: Exception) {
                "<unreadable>"
            }
            val formatted = when (value) {
                is ByteArray -> "ByteArray(${value.size})"
                is IntArray -> value.joinToString(",", "[", "]")
                is Array<*> -> value.joinToString(",", "[", "]")
                else -> value?.toString() ?: "null"
            }
            "$key=$formatted"
        }
        return "extras={${parts.joinToString(", ")}}"
    }
}
