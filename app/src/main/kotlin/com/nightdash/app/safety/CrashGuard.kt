package com.nightdash.app.safety

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/**
 * After three uncaught crashes within 60 seconds, opens another HOME launcher
 * (the stock launcher) and clears nothing.
 */
object CrashGuard {
    private const val PREF_FILE = "night_dash_crash_guard"
    private const val KEY_TIMESTAMPS = "timestamps"
    private const val WINDOW_MS = 60_000L
    private const val MAX_CRASHES = 3

    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val shouldFallback = recordCrashAndCheckThreshold(appContext)
            if (shouldFallback) {
                openStockLauncher(appContext)
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun recordCrashAndCheckThreshold(context: Context): Boolean {
        return try {
            val now = System.currentTimeMillis()
            val sp = context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            val existing = sp.getString(KEY_TIMESTAMPS, "")
                ?.split(',')
                ?.mapNotNull { it.toLongOrNull() }
                ?.filter { now - it <= WINDOW_MS }
                ?: emptyList()
            val updated = existing + now
            sp.edit().putString(KEY_TIMESTAMPS, updated.joinToString(",")).commit()
            updated.size >= MAX_CRASHES
        } catch (_: Exception) {
            false
        }
    }

    fun openStockLauncher(context: Context): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val pm = context.packageManager
        val candidates = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(homeIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(homeIntent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }
        val other = candidates.firstOrNull {
            it.activityInfo.packageName != context.packageName &&
                it.activityInfo.packageName != "android"
        } ?: return false

        return try {
            val launch = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                setClassName(other.activityInfo.packageName, other.activityInfo.name)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(launch)
            true
        } catch (_: Exception) {
            false
        }
    }
}
