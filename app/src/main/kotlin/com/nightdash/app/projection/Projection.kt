package com.nightdash.app.projection

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale

/**
 * Discovers installed CarPlay / Android Auto receiver apps without bundling
 * any uncertified or GPL/AGPL protocol code.
 */
object Projection {

    data class Receiver(
        val packageName: String,
        val appName: String,
        val displayType: String // "CarPlay" or "Android Auto"
    )

    private val KNOWN_KEYWORDS = listOf(
        "zlink",
        "tlink",
        "speedplay",
        "carlink",
        "autokit",
        "carplay",
        "diplay",
        "headunit",
        "openheadunit",
        "hur"
    )

    fun findCandidates(context: Context): List<Receiver> {
        val pm = context.packageManager
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launchIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launchIntent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val seen = LinkedHashSet<String>()
        val results = mutableListOf<Receiver>()
        for (info in activities) {
            val pkg = info.activityInfo.packageName
            if (pkg == context.packageName || !seen.add(pkg)) continue
            val label = try {
                info.loadLabel(pm).toString()
            } catch (_: Exception) {
                pkg
            }
            val haystack = "$pkg $label".lowercase(Locale.US)
            if (KNOWN_KEYWORDS.any { haystack.contains(it) }) {
                results.add(Receiver(pkg, label, inferDisplayType(pkg, label)))
            }
        }
        return results.sortedBy { it.appName.lowercase(Locale.US) }
    }

    fun inferDisplayType(packageName: String, label: String): String {
        val s = "$packageName $label".lowercase(Locale.US)
        return if (s.contains("headunit") || s.contains("android auto") || s.contains("androidauto")) {
            "Android Auto"
        } else {
            "CarPlay"
        }
    }

    fun launch(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
