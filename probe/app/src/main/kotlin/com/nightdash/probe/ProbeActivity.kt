package com.nightdash.probe

import android.app.Activity
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale

/**
 * Phase 0 diagnostic probe APK for Night Dash.
 *
 * One Activity, zero third-party or AndroidX libraries, no wake locks, no root,
 * no network calls. Registers all vendor ignition candidate broadcasts at runtime,
 * records device/package/permission/brightness diagnostics, writes a 500 ms heartbeat
 * flushed and synced to disk, and renders a large-text dark UI with Share and Clear.
 */
class ProbeActivity : Activity() {

    private companion object {
        const val COLOR_GROUND = "#060708"
        const val COLOR_SURFACE = "#0D0E10"
        const val COLOR_BUTTON = "#15171A"
        const val COLOR_LINE = "#24262A"
        const val COLOR_INK = "#B8B2A6"
        const val COLOR_INK_SOFT = "#9A9489"
        const val COLOR_INK_DIM = "#8A847A"
        const val COLOR_ACCENT = "#C65A4A"

        const val MAX_SCREEN_LOG_CHARS = 120_000
        const val BRIGHTNESS_STEP_MS = 2_500L
        const val BRIGHTNESS_TEST_LOW = 40
        const val BRIGHTNESS_TEST_MID = 120
    }

    private lateinit var logFile: File
    private lateinit var statusView: TextView
    private lateinit var heartbeatView: TextView
    private lateinit var logView: TextView
    private lateinit var scrollView: ScrollView

    private val screenLog = StringBuilder()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var writerThread: HandlerThread? = null
    private var writerHandler: Handler? = null
    private var logStream: FileOutputStream? = null

    private var receiverRegistered = false
    private var heartbeatRunning = false
    private var heartbeatCount = 0L
    private var lastDeltaMs: Long? = null
    private var lastBroadcastLabel = "none yet"

    private var originalBrightness: Int? = null
    private var originalBrightnessMode: Int? = null
    private var brightnessTestRunning = false
    private val pendingBrightnessRunnables = mutableListOf<Runnable>()

    private val ignitionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: "<null>"
            val extras = ProbeSpec.formatExtrasSummary(intent?.extras)
            lastBroadcastLabel = action
            recordEvent("BROADCAST", "action=$action | $extras")
            updateHeartbeatStrip(
                heartbeatCount,
                SystemClock.elapsedRealtime(),
                SystemClock.uptimeMillis()
            )
        }
    }

    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            if (!heartbeatRunning) return
            val nowEpoch = System.currentTimeMillis()
            val elapsed = SystemClock.elapsedRealtime()
            val uptime = SystemClock.uptimeMillis()
            val delta = elapsed - uptime
            heartbeatCount += 1L
            val count = heartbeatCount

            val prevDelta = lastDeltaMs
            lastDeltaMs = delta
            if (prevDelta != null && (delta - prevDelta) > ProbeSpec.SLEEP_GAP_THRESHOLD_MS) {
                val gap = delta - prevDelta
                writeLineToDisk(
                    ProbeSpec.formatLogLine(
                        nowEpoch,
                        elapsed,
                        uptime,
                        "SLEEP_GAP",
                        "delta jumped by ${gap}ms (prev=$prevDelta, now=$delta)"
                    )
                )
                appendToScreen(
                    ProbeSpec.formatLogLine(
                        nowEpoch,
                        elapsed,
                        uptime,
                        "SLEEP_GAP",
                        "delta jumped by ${gap}ms (prev=$prevDelta, now=$delta)"
                    )
                )
            }

            // Heartbeat is flushed and fsynced to disk every 500 ms so the last beat
            // survives abrupt key-off power cuts, while the live strip avoids log spam.
            val hbLine = ProbeSpec.formatLogLine(
                nowEpoch,
                elapsed,
                uptime,
                "HB",
                "#$count"
            )
            writeLineToDisk(hbLine)
            runOnUiThread {
                updateHeartbeatStrip(count, elapsed, uptime)
            }
            writerHandler?.postDelayed(this, ProbeSpec.HEARTBEAT_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logFile = LogFileProvider.logFile(filesDir)

        buildUi()
        startWriterThread()
        loadExistingLogTail()

        recordEvent("SESSION", "=== Probe started (v0.1.0, pid=${android.os.Process.myPid()}) ===")
        recordDeviceInfo()
        recordPermissionsAndBrightness()
        recordInstalledPackages()
        registerIgnitionReceivers()
        startHeartbeat()
    }

    override fun onStart() {
        super.onStart()
        recordEvent("LIFECYCLE", "onStart")
    }

    override fun onResume() {
        super.onResume()
        recordEvent("LIFECYCLE", "onResume")
        updateStatusStrip()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        recordEvent("LIFECYCLE", "onWindowFocusChanged(hasFocus=$hasFocus)")
    }

    override fun onPause() {
        recordEvent("LIFECYCLE", "onPause")
        super.onPause()
    }

    override fun onStop() {
        recordEvent("LIFECYCLE", "onStop")
        super.onStop()
    }

    override fun onDestroy() {
        recordEvent("LIFECYCLE", "onDestroy")
        cancelBrightnessTest(restore = true)
        stopHeartbeat()
        unregisterIgnitionReceivers()
        stopWriterThread()
        super.onDestroy()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(COLOR_GROUND))
            val pad = dp(12)
            setPadding(pad, dp(10), pad, dp(10))
        }

        // Row 1: Title + Share + Clear + Snapshot
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleView = TextView(this).apply {
            text = "Night Dash Probe"
            setTextColor(Color.parseColor(COLOR_INK))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        topRow.addView(
            titleView,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        topRow.addView(makeActionButton("Share", accent = true) { shareLog() }, buttonLp(dp(8)))
        topRow.addView(makeActionButton("Clear", accent = false) { clearLog() }, buttonLp(dp(8)))
        topRow.addView(
            makeActionButton("Refresh", accent = false) {
                recordEvent("SNAPSHOT", "Manual refresh")
                recordMemoryAndDisplaySummary()
                recordPermissionsAndBrightness()
                updateStatusStrip()
            },
            buttonLp(dp(8))
        )
        root.addView(
            topRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        // Row 2: Live heartbeat & permission status strip
        heartbeatView = TextView(this).apply {
            setTextColor(Color.parseColor(COLOR_INK))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.MONOSPACE
            setBackgroundColor(Color.parseColor(COLOR_SURFACE))
            setPadding(dp(10), dp(8), dp(10), dp(4))
            text = "HB #0 | waiting for first 500ms tick..."
        }
        root.addView(
            heartbeatView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )

        statusView = TextView(this).apply {
            setTextColor(Color.parseColor(COLOR_INK_SOFT))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.MONOSPACE
            setBackgroundColor(Color.parseColor(COLOR_SURFACE))
            setPadding(dp(10), dp(2), dp(10), dp(8))
        }
        root.addView(
            statusView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        // Row 3: Permission & backlight test controls
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        toolsRow.addView(
            makeActionButton("Overlay Perm", accent = false) { openOverlayPermission() },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        )
        toolsRow.addView(
            makeActionButton("Write Settings", accent = false) { openWriteSettingsPermission() },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) }
        )
        toolsRow.addView(
            makeActionButton("Test Brightness", accent = false) { runBrightnessTest() },
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )
        root.addView(
            toolsRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )

        // Divider
        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor(COLOR_LINE))
        }
        root.addView(
            divider,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                topMargin = dp(8)
                bottomMargin = dp(6)
            }
        )

        // Large-text scrollable log area
        logView = TextView(this).apply {
            setTextColor(Color.parseColor(COLOR_INK))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.MONOSPACE
            setLineSpacing(dp(2).toFloat(), 1.05f)
            setTextIsSelectable(true)
            setPadding(dp(8), dp(6), dp(8), dp(12))
        }

        scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor(COLOR_SURFACE))
            addView(
                logView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        root.addView(
            scrollView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        setContentView(root)
        updateStatusStrip()
    }

    private fun makeActionButton(label: String, accent: Boolean, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.parseColor(if (accent) COLOR_ACCENT else COLOR_INK))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            minHeight = dp(48)
            minimumHeight = dp(48)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor(COLOR_BUTTON))
                setStroke(dp(1), Color.parseColor(if (accent) COLOR_ACCENT else COLOR_LINE))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun buttonLp(marginStart: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(48)
        ).apply {
            this.marginStart = marginStart
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun startWriterThread() {
        val thread = HandlerThread("probe-log-writer").apply { start() }
        writerThread = thread
        writerHandler = Handler(thread.looper)
        writerHandler?.post {
            try {
                logStream = FileOutputStream(logFile, true)
            } catch (e: IOException) {
                runOnUiThread {
                    Toast.makeText(this, "Cannot open log file: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun stopWriterThread() {
        val handler = writerHandler
        val thread = writerThread
        writerHandler = null
        writerThread = null
        if (handler != null && thread != null) {
            handler.post {
                try {
                    logStream?.flush()
                    logStream?.fd?.sync()
                    logStream?.close()
                } catch (_: IOException) {
                } finally {
                    logStream = null
                }
            }
            thread.quitSafely()
        }
    }

    private fun startHeartbeat() {
        if (heartbeatRunning) return
        heartbeatRunning = true
        writerHandler?.post(heartbeatRunnable)
    }

    private fun stopHeartbeat() {
        heartbeatRunning = false
        writerHandler?.removeCallbacks(heartbeatRunnable)
    }

    private fun writeLineToDisk(line: String) {
        val bytes = (line + "\n").toByteArray(Charsets.UTF_8)
        val fos = logStream ?: try {
            FileOutputStream(logFile, true).also { logStream = it }
        } catch (_: IOException) {
            return
        }
        try {
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        } catch (_: IOException) {
            // Re-attempt once on next line if stream became invalid.
            try {
                fos.close()
            } catch (_: IOException) {
            }
            logStream = null
        }
    }

    private fun recordEvent(tag: String, message: String) {
        val nowEpoch = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val uptime = SystemClock.uptimeMillis()
        val line = ProbeSpec.formatLogLine(nowEpoch, elapsed, uptime, tag, message)

        writerHandler?.post { writeLineToDisk(line) }
        appendToScreen(line)
    }

    private fun appendToScreen(line: String) {
        runOnUiThread {
            if (screenLog.isNotEmpty()) screenLog.append('\n')
            screenLog.append(line)
            if (screenLog.length > MAX_SCREEN_LOG_CHARS) {
                val trimAt = screenLog.indexOf('\n', screenLog.length - MAX_SCREEN_LOG_CHARS)
                if (trimAt >= 0) {
                    screenLog.delete(0, trimAt + 1)
                }
            }
            logView.text = screenLog.toString()
            scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun loadExistingLogTail() {
        if (!logFile.exists() || logFile.length() == 0L) return
        try {
            val text = logFile.readText(Charsets.UTF_8)
            val lines = text.lineSequence().filter { !it.contains("| [HB] #") }.toList()
            val tail = if (lines.size > 80) lines.takeLast(80) else lines
            if (tail.isNotEmpty()) {
                screenLog.append("--- Previous log (non-HB tail, ${logFile.length()} bytes total) ---\n")
                screenLog.append(tail.joinToString("\n"))
                screenLog.append("\n--- End previous log ---")
                logView.text = screenLog.toString()
            }
        } catch (_: IOException) {
        }
    }

    private fun updateHeartbeatStrip(count: Long, elapsed: Long, uptime: Long) {
        val delta = elapsed - uptime
        heartbeatView.text = "HB #$count (500ms disk) | elapsed=$elapsed | uptime=$uptime | delta=$delta"
    }

    private fun updateStatusStrip() {
        val overlay = if (canDrawOverlaysCompat()) "OK" else "NO"
        val writeSet = if (canWriteSettingsCompat()) "OK" else "NO"
        val fileBytes = if (logFile.exists()) logFile.length() else 0L
        statusView.text =
            "Overlay:$overlay  WriteSettings:$writeSet  Log:${fileBytes}B  LastRX:$lastBroadcastLabel"
    }

    private fun recordDeviceInfo() {
        val securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Build.VERSION.SECURITY_PATCH
        } else {
            "n/a"
        }
        recordEvent(
            "DEVICE",
            "manufacturer=${Build.MANUFACTURER} | brand=${Build.BRAND} | model=${Build.MODEL} | device=${Build.DEVICE}"
        )
        recordEvent(
            "BOARD",
            "product=${Build.PRODUCT} | board=${Build.BOARD} | hardware=${Build.HARDWARE}"
        )
        recordEvent(
            "ANDROID",
            "release=${Build.VERSION.RELEASE} | api=${Build.VERSION.SDK_INT} | securityPatch=$securityPatch"
        )
        recordEvent(
            "CPU",
            "supportedAbis=${Build.SUPPORTED_ABIS.joinToString(",")}"
        )
        recordEvent(
            "FINGERPRINT",
            Build.FINGERPRINT
        )
        recordMemoryAndDisplaySummary()
    }

    private fun recordMemoryAndDisplaySummary() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            recordEvent(
                "RAM",
                "total=${ProbeSpec.formatBytesAsMb(info.totalMem)} | free=${ProbeSpec.formatBytesAsMb(info.availMem)} | threshold=${ProbeSpec.formatBytesAsMb(info.threshold)} | lowMem=${info.lowMemory}"
            )
        } else {
            recordEvent("RAM", "ActivityManager unavailable")
        }

        val procMemInfo = readProcMemInfo()
        if (procMemInfo != null) {
            recordEvent("MEMINFO", procMemInfo)
        }

        val metrics = DisplayMetrics()
        val displayManager = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display: Display? = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        @Suppress("DEPRECATION")
        display?.getRealMetrics(metrics) ?: metrics.setTo(resources.displayMetrics)

        val windowSize = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = windowManager.currentWindowMetrics.bounds
            "${b.width()}x${b.height()}"
        } else {
            val usable = resources.displayMetrics
            "${usable.widthPixels}x${usable.heightPixels}"
        }
        recordEvent(
            "DISPLAY",
            String.format(
                Locale.US,
                "real=%dx%d | window=%s | density=%.2f | densityDpi=%d | scaledDensity=%.2f | dpi=%.1fx%.1f",
                metrics.widthPixels,
                metrics.heightPixels,
                windowSize,
                metrics.density,
                metrics.densityDpi,
                metrics.scaledDensity,
                metrics.xdpi,
                metrics.ydpi
            )
        )
    }

    private fun readProcMemInfo(): String? {
        return try {
            val wanted = setOf("MemTotal:", "MemFree:", "MemAvailable:")
            val entries = File("/proc/meminfo").useLines { seq ->
                seq.mapNotNull { line ->
                    val trimmed = line.trim()
                    val key = wanted.firstOrNull { trimmed.startsWith(it) } ?: return@mapNotNull null
                    "$key${trimmed.removePrefix(key).trim()}"
                }.toList()
            }
            if (entries.isEmpty()) null else entries.joinToString(" | ")
        } catch (_: Exception) {
            null
        }
    }

    private fun recordPermissionsAndBrightness() {
        val overlay = canDrawOverlaysCompat()
        val writeSettings = canWriteSettingsCompat()
        val brightness = readSystemInt(Settings.System.SCREEN_BRIGHTNESS)
        val brightnessMode = readSystemInt(Settings.System.SCREEN_BRIGHTNESS_MODE)
        val modeLabel = when (brightnessMode) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC -> "AUTOMATIC"
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL -> "MANUAL"
            else -> "UNKNOWN($brightnessMode)"
        }
        recordEvent(
            "PERM",
            "canDrawOverlays=$overlay | canWriteSettings=$writeSettings | brightness=$brightness | brightnessMode=$modeLabel"
        )
    }

    private fun recordInstalledPackages() {
        val pm = packageManager
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchers = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launchIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launchIntent, 0)
            }
        } catch (e: Exception) {
            recordEvent("PKG_LAUNCHER", "error=${e.message}")
            emptyList()
        }

        val sortedLaunchers = launchers
            .map { info ->
                val label = try {
                    info.loadLabel(pm).toString().replace('\n', ' ')
                } catch (_: Exception) {
                    "?"
                }
                Triple(label, info.activityInfo.packageName, info.activityInfo.name)
            }
            .sortedBy { it.first.lowercase(Locale.US) }

        recordEvent("PKG_LAUNCHER_COUNT", "${sortedLaunchers.size} launchable activities")
        for ((label, pkg, activity) in sortedLaunchers) {
            recordEvent("PKG_LAUNCHER", "$label -> $pkg/$activity")
        }

        val allPackages = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        } catch (e: Exception) {
            recordEvent("PKG_MATCH", "getInstalledPackages error=${e.message}")
            emptyList()
        }

        recordEvent("PKG_TOTAL", "${allPackages.size} installed packages visible")
        val matches = allPackages
            .mapNotNull { info ->
                val hits = ProbeSpec.matchedKeywords(info.packageName)
                if (hits.isEmpty()) null else Pair(info.packageName, hits.joinToString(","))
            }
            .sortedBy { it.first.lowercase(Locale.US) }

        recordEvent("PKG_MATCH_COUNT", "${matches.size} packages matching ${ProbeSpec.PACKAGE_KEYWORDS}")
        for ((pkg, hits) in matches) {
            recordEvent("PKG_MATCH", "$pkg [keywords=$hits]")
        }
    }

    private fun registerIgnitionReceivers() {
        if (receiverRegistered) return
        val filter = IntentFilter()
        for (action in ProbeSpec.IGNITION_ACTIONS) {
            filter.addAction(action)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(ignitionReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(ignitionReceiver, filter)
            }
            receiverRegistered = true
            recordEvent(
                "RECEIVER",
                "Registered ${ProbeSpec.IGNITION_ACTIONS.size} runtime actions: ${ProbeSpec.IGNITION_ACTIONS.joinToString(", ")}"
            )
        } catch (e: Exception) {
            recordEvent("RECEIVER_ERR", "Failed to register receiver: ${e.message}")
        }
    }

    private fun unregisterIgnitionReceivers() {
        if (!receiverRegistered) return
        try {
            unregisterReceiver(ignitionReceiver)
        } catch (_: IllegalArgumentException) {
        }
        receiverRegistered = false
    }

    private fun canDrawOverlaysCompat(): Boolean {
        return try {
            Settings.canDrawOverlays(this)
        } catch (_: Exception) {
            false
        }
    }

    private fun canWriteSettingsCompat(): Boolean {
        return try {
            Settings.System.canWrite(this)
        } catch (_: Exception) {
            false
        }
    }

    private fun openOverlayPermission() {
        recordEvent("PERM_ACTION", "Opening overlay permission screen (currently=${canDrawOverlaysCompat()})")
        val pkgIntent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        val fallbackIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        launchSettingsSafely(pkgIntent, fallbackIntent, "Overlay permission")
    }

    private fun openWriteSettingsPermission() {
        recordEvent("PERM_ACTION", "Opening write-settings permission screen (currently=${canWriteSettingsCompat()})")
        val pkgIntent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:$packageName")
        )
        val fallbackIntent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
        launchSettingsSafely(pkgIntent, fallbackIntent, "Write settings")
    }

    private fun launchSettingsSafely(primary: Intent, fallback: Intent, label: String) {
        try {
            startActivity(primary)
            return
        } catch (_: Exception) {
        }
        try {
            startActivity(fallback)
            return
        } catch (e: Exception) {
            recordEvent("PERM_ACTION_ERR", "$label screen unavailable: ${e.message}")
            Toast.makeText(this, "$label screen unavailable on this unit", Toast.LENGTH_LONG).show()
        }
    }

    private fun runBrightnessTest() {
        if (brightnessTestRunning) {
            recordEvent("BRIGHTNESS", "Test already running")
            return
        }
        if (!canWriteSettingsCompat()) {
            recordEvent("BRIGHTNESS", "Cannot write system brightness (canWriteSettings=false)")
            Toast.makeText(this, "Grant Write Settings first", Toast.LENGTH_SHORT).show()
            openWriteSettingsPermission()
            return
        }

        val currentVal = readSystemInt(Settings.System.SCREEN_BRIGHTNESS)
        val currentMode = readSystemInt(Settings.System.SCREEN_BRIGHTNESS_MODE)
        originalBrightness = currentVal
        originalBrightnessMode = currentMode
        brightnessTestRunning = true

        recordEvent(
            "BRIGHTNESS",
            "Starting test: original=$currentVal, mode=$currentMode. Watch the screen backlight."
        )

        val okMode = writeSystemInt(
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        val okLow = writeSystemInt(Settings.System.SCREEN_BRIGHTNESS, BRIGHTNESS_TEST_LOW)
        val readLow = readSystemInt(Settings.System.SCREEN_BRIGHTNESS)
        setWindowBrightness(BRIGHTNESS_TEST_LOW / 255f)
        recordEvent(
            "BRIGHTNESS",
            "Step 1/3 LOW target=$BRIGHTNESS_TEST_LOW | setModeManualOk=$okMode | writeOk=$okLow | readBack=$readLow"
        )

        val stepMid = Runnable {
            val okMid = writeSystemInt(Settings.System.SCREEN_BRIGHTNESS, BRIGHTNESS_TEST_MID)
            val readMid = readSystemInt(Settings.System.SCREEN_BRIGHTNESS)
            setWindowBrightness(BRIGHTNESS_TEST_MID / 255f)
            recordEvent(
                "BRIGHTNESS",
                "Step 2/3 MID target=$BRIGHTNESS_TEST_MID | writeOk=$okMid | readBack=$readMid"
            )
        }
        val stepRestore = Runnable {
            restoreBrightness()
            brightnessTestRunning = false
            pendingBrightnessRunnables.clear()
            recordEvent(
                "BRIGHTNESS",
                "Step 3/3 RESTORED target=$originalBrightness | readBack=${readSystemInt(Settings.System.SCREEN_BRIGHTNESS)}. Confirm visually if backlight changed."
            )
        }

        pendingBrightnessRunnables.add(stepMid)
        pendingBrightnessRunnables.add(stepRestore)
        mainHandler.postDelayed(stepMid, BRIGHTNESS_STEP_MS)
        mainHandler.postDelayed(stepRestore, BRIGHTNESS_STEP_MS * 2)
    }

    private fun cancelBrightnessTest(restore: Boolean) {
        for (r in pendingBrightnessRunnables) {
            mainHandler.removeCallbacks(r)
        }
        pendingBrightnessRunnables.clear()
        if (brightnessTestRunning && restore) {
            restoreBrightness()
        }
        brightnessTestRunning = false
    }

    private fun restoreBrightness() {
        val orig = originalBrightness
        if (orig != null && orig >= 0 && canWriteSettingsCompat()) {
            writeSystemInt(Settings.System.SCREEN_BRIGHTNESS, orig)
        }
        val origMode = originalBrightnessMode
        if (origMode != null && origMode >= 0 && canWriteSettingsCompat()) {
            writeSystemInt(Settings.System.SCREEN_BRIGHTNESS_MODE, origMode)
        }
        setWindowBrightness(-1f)
    }

    private fun setWindowBrightness(value: Float) {
        val lp = window.attributes
        lp.screenBrightness = value
        window.attributes = lp
    }

    private fun readSystemInt(key: String): Int {
        return try {
            Settings.System.getInt(contentResolver, key)
        } catch (_: Exception) {
            -1
        }
    }

    private fun writeSystemInt(key: String, value: Int): Boolean {
        return try {
            Settings.System.putInt(contentResolver, key, value)
        } catch (e: Exception) {
            recordEvent("BRIGHTNESS_ERR", "putInt($key,$value) failed: ${e.message}")
            false
        }
    }

    private fun shareLog() {
        // Flush any pending bytes before opening the share sheet.
        val uri = LogFileProvider.logUri()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Night Dash Probe - ${Build.MODEL}")
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(contentResolver, LogFileProvider.LOG_FILE_NAME, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val share = Intent.createChooser(intent, "Share probe log")
        writerHandler?.post {
            try {
                logStream?.flush()
                logStream?.fd?.sync()
            } catch (_: IOException) {
            }
            runOnUiThread {
                try {
                    startActivity(share)
                } catch (e: Exception) {
                    Toast.makeText(this, "No app to share log: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun clearLog() {
        writerHandler?.post {
            try {
                logStream?.close()
            } catch (_: IOException) {
            }
            logStream = null
            try {
                FileOutputStream(logFile, false).use { it.fd.sync() }
                logStream = FileOutputStream(logFile, true)
            } catch (_: IOException) {
            }
            heartbeatCount = 0L
            lastDeltaMs = null
            lastBroadcastLabel = "none yet"
            runOnUiThread {
                screenLog.clear()
                logView.text = ""
                updateHeartbeatStrip(0L, SystemClock.elapsedRealtime(), SystemClock.uptimeMillis())
                updateStatusStrip()
            }
            val clearedLine = ProbeSpec.formatLogLine(
                System.currentTimeMillis(),
                SystemClock.elapsedRealtime(),
                SystemClock.uptimeMillis(),
                "LOG",
                "Cleared log"
            )
            writeLineToDisk(clearedLine)
            appendToScreen(clearedLine)
            runOnUiThread {
                recordDeviceInfo()
                recordPermissionsAndBrightness()
                updateStatusStrip()
            }
        }
    }
}
