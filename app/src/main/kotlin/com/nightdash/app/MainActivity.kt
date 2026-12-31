package com.nightdash.app

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nightdash.app.apps.AppItem
import com.nightdash.app.apps.AppRepository
import com.nightdash.app.car.CarPack
import com.nightdash.app.dim.DimController
import com.nightdash.app.media.NowPlaying
import com.nightdash.app.power.IgnitionMonitor
import com.nightdash.app.power.TripTracker
import com.nightdash.app.projection.Projection
import com.nightdash.app.safety.CrashGuard
import com.nightdash.app.ui.apps.AppsView
import com.nightdash.app.ui.greeting.GreetingView
import com.nightdash.app.ui.home.HomeView
import com.nightdash.app.ui.settings.SettingsView
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Single HOME Activity hosting Night Dash's four screens (Home, Apps, Settings, Greeting).
 * Never uses overlays for Welcome/Goodbye so the reverse camera always wins immediately.
 */
class MainActivity : Activity() {

    private enum class Screen { HOME, APPS, SETTINGS, WELCOME, GOODBYE, OFF }

    private companion object {
        const val REQ_LOCATION = 401
        const val THIRTY_MINUTES_MS = 30L * 60L * 1000L
    }

    private lateinit var prefs: Prefs
    private lateinit var appRepo: AppRepository
    private lateinit var dimController: DimController
    private lateinit var ignitionMonitor: IgnitionMonitor
    private lateinit var tripTracker: TripTracker
    private lateinit var nowPlaying: NowPlaying

    private lateinit var rootContainer: FrameLayout
    private lateinit var homeView: HomeView
    private lateinit var appsView: AppsView
    private lateinit var settingsView: SettingsView
    private lateinit var greetingView: GreetingView
    private lateinit var offView: View
    private lateinit var dimShade: View

    private val bgExecutor = Executors.newSingleThreadExecutor()

    private var cars: List<CarPack> = emptyList()
    private var currentScreen: Screen = Screen.HOME
    private var isInForeground = false
    private var hasPlayedLaunchWelcome = false
    private var lastAutoNight: Boolean? = null

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            homeView.updateClock()
            appsView.updateClock()
            applySunsetSuggestionIfChanged()
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            reloadAppsAsync()
            refreshProjectionLabel()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashGuard.install(this)
        super.onCreate(savedInstanceState)

        prefs = Prefs(this)
        appRepo = AppRepository(this)
        dimController = DimController(this, prefs)
        tripTracker = TripTracker(this)
        cars = CarPack.loadAll(this)

        nowPlaying = NowPlaying(this) { state ->
            homeView.updateMedia(state)
        }

        ignitionMonitor = IgnitionMonitor(this) { event, source ->
            prefs.lastIgnitionBroadcast = source
            when (event) {
                IgnitionMonitor.Event.ON -> handleKeyOn()
                IgnitionMonitor.Event.OFF -> handleKeyOff()
            }
        }

        configureSystemBars()
        buildViews()
        registerSystemReceivers()

        ignitionMonitor.start()
        tripTracker.startGpsIfPermitted()
        applyDimLevel(prefs.dimLevel, animate = false)
        refreshCarUi()
        refreshProjectionLabel()
        refreshDockSlotsAsync()
        reloadAppsAsync()
        lastAutoNight = dimController.checkSunsetSuggestion()

        // Decide whether to show the Welcome animation on launch / fresh boot.
        val bootCount = IgnitionMonitor.currentBootCount(this)
        val isFreshBoot = bootCount >= 0 && bootCount != prefs.lastBootCount
        if (bootCount >= 0) prefs.lastBootCount = bootCount

        if (!hasPlayedLaunchWelcome && (isFreshBoot || shouldPlayWelcome())) {
            hasPlayedLaunchWelcome = true
            tripTracker.resetAndStart()
            showWelcome()
        } else {
            showScreen(Screen.HOME)
        }
    }

    override fun onResume() {
        super.onResume()
        isInForeground = true
        homeView.updateClock()
        appsView.updateClock()
        nowPlaying.start()
        tripTracker.startGpsIfPermitted()
        ignitionMonitor.checkSleepGapOnResume()
        applyDimLevel(prefs.dimLevel, animate = false)
        if (currentScreen == Screen.SETTINGS) {
            refreshSettings()
        }
    }

    override fun onPause() {
        isInForeground = false
        nowPlaying.stop()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (currentScreen == Screen.APPS || currentScreen == Screen.SETTINGS || currentScreen == Screen.OFF) {
            showScreen(Screen.HOME)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when (currentScreen) {
            Screen.APPS, Screen.SETTINGS -> showScreen(Screen.HOME)
            Screen.WELCOME -> {
                greetingView.cancelRunning()
                showScreen(Screen.HOME)
            }
            Screen.GOODBYE, Screen.OFF -> showScreen(Screen.HOME)
            Screen.HOME -> {
                // Home screen intentionally consumes Back.
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION) {
            tripTracker.startGpsIfPermitted()
            refreshSettings()
        }
    }

    override fun onDestroy() {
        unregisterSystemReceivers()
        ignitionMonitor.stop()
        tripTracker.stopGps()
        nowPlaying.stop()
        greetingView.cancelRunning()
        dimController.removeOverlay()
        dimController.restoreBacklightIfChanged()
        appsView.shutdown()
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun configureSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = Design.GROUND
        window.navigationBarColor = Design.GROUND
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }

    private fun buildViews() {
        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(Design.GROUND)
        }

        homeView = HomeView(
            context = this,
            onDimTap = { cycleDimLevel() },
            onProjectionTap = { handleProjectionTap() },
            onDockSlotTap = { slot -> handleDockSlotTap(slot) },
            onPrevTap = { nowPlaying.skipPrevious() },
            onPlayPauseTap = { nowPlaying.togglePlayPause() },
            onNextTap = { nowPlaying.skipNext() }
        )

        appsView = AppsView(
            context = this,
            appRepo = appRepo,
            onBack = { showScreen(Screen.HOME) },
            onAppClick = { item -> handleAppClick(item) },
            onAppLongPress = { item -> showAssignDockDialog(item) }
        )

        settingsView = SettingsView(
            context = this,
            onBack = { showScreen(Screen.HOME) },
            onSelectCar = { pack ->
                prefs.carId = pack.id
                refreshCarUi()
                refreshSettings()
            },
            onSelectPaint = { paintId ->
                prefs.setPaintIdFor(selectedCar().id, paintId)
                refreshCarUi()
                refreshSettings()
            },
            onEditDriverName = { showDriverNameDialog() },
            onToggleWelcomeMode = {
                prefs.welcomeMode = prefs.welcomeMode.next()
                refreshSettings()
            },
            onToggleDimAfterSunset = {
                prefs.dimAfterSunset = !prefs.dimAfterSunset
                applySunsetSuggestionIfChanged()
                refreshSettings()
            },
            onToggleWelcomeSound = {
                prefs.welcomeSound = !prefs.welcomeSound
                refreshSettings()
            },
            onToggleIcons = {
                prefs.darkIcons = !prefs.darkIcons
                appRepo.clearMemoryCache()
                refreshDockSlotsAsync()
                reloadAppsAsync()
                refreshSettings()
            },
            onPickProjection = { showProjectionPicker() },
            onToggleGoodbye = {
                prefs.goodbyeEnabled = !prefs.goodbyeEnabled
                refreshSettings()
            },
            onToggleOverlay = { handleToggleOverlay() },
            onToggleBacklight = { handleToggleBacklight() },
            onOpenNotificationAccess = { openNotificationAccessSettings() },
            onEditSunsetLocation = { showSunsetLocationDialog() },
            onRequestLocationPermission = { requestLocationPermission() },
            onPreviewWelcome = { showWelcome() },
            onPreviewGoodbye = { showGoodbye(preview = true) },
            onOpenStockLauncher = {
                if (!CrashGuard.openStockLauncher(this)) {
                    toast("No other launcher installed")
                }
            }
        )

        greetingView = GreetingView(this)

        offView = View(this).apply {
            setBackgroundColor(Design.GROUND)
            isClickable = true
            setOnClickListener {
                showScreen(Screen.HOME)
            }
        }

        dimShade = View(this).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            isClickable = false
            isFocusable = false
        }

        val match = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        rootContainer.addView(homeView, match)
        rootContainer.addView(appsView, match)
        rootContainer.addView(settingsView, match)
        rootContainer.addView(greetingView, match)
        rootContainer.addView(offView, match)
        rootContainer.addView(dimShade, match)

        setContentView(rootContainer)
    }

    private fun showScreen(target: Screen) {
        currentScreen = target
        homeView.visibility = if (target == Screen.HOME) View.VISIBLE else View.GONE
        appsView.visibility = if (target == Screen.APPS) View.VISIBLE else View.GONE
        settingsView.visibility = if (target == Screen.SETTINGS) View.VISIBLE else View.GONE
        greetingView.visibility = if (target == Screen.WELCOME || target == Screen.GOODBYE) View.VISIBLE else View.GONE
        offView.visibility = if (target == Screen.OFF) View.VISIBLE else View.GONE

        if (target == Screen.HOME) {
            homeView.alpha = 0f
            homeView.animate().alpha(1f).setDuration(350L).start()
            homeView.updateClock()
            refreshProjectionLabel()
            if (prefs.dimLevel == Prefs.DimLevel.DUSK) {
                homeView.releaseCarLamps()
            }
        } else if (target == Screen.SETTINGS) {
            refreshSettings()
        } else if (target == Screen.APPS) {
            appsView.updateClock()
        }
    }

    private fun showWelcome() {
        val pack = selectedCar()
        val paintId = prefs.paintIdFor(pack.id, pack.defaultColour)
        showScreen(Screen.WELCOME)
        greetingView.playWelcome(
            pack = pack,
            paintId = paintId,
            driverName = prefs.driverName,
            playChime = prefs.welcomeSound
        ) {
            showScreen(Screen.HOME)
        }
    }

    private fun showGoodbye(preview: Boolean) {
        val pack = selectedCar()
        val paintId = prefs.paintIdFor(pack.id, pack.defaultColour)
        val summary = tripTracker.currentSummary()
        val summaryText = if (preview && summary.distanceKm == null) {
            summary.format()
        } else {
            summary.format()
        }
        showScreen(Screen.GOODBYE)
        greetingView.playGoodbye(
            pack = pack,
            paintId = paintId,
            driverName = prefs.driverName,
            tripSummaryText = summaryText
        ) {
            if (preview) {
                showScreen(Screen.SETTINGS)
            } else {
                showScreen(Screen.OFF)
            }
        }
    }

    private fun handleKeyOn() {
        val play = shouldPlayWelcome()
        tripTracker.resetAndStart()
        if (!play) return

        // If another app is in front and overlay permission is granted, bring launcher forward.
        if (!isInForeground && dimController.canDrawOverlays()) {
            try {
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(intent)
            } catch (_: Exception) {
            }
        }
        runOnUiThread {
            if (isInForeground) {
                showWelcome()
            } else {
                hasPlayedLaunchWelcome = false
            }
        }
    }

    private fun handleKeyOff() {
        val summary = tripTracker.currentSummary()
        prefs.lastKeyOffEpochMs = System.currentTimeMillis()
        prefs.lastTripMinutes = summary.minutes
        prefs.lastTripKm = summary.distanceKm ?: -1f
        tripTracker.stopGps()

        if (prefs.goodbyeEnabled && isInForeground) {
            runOnUiThread { showGoodbye(preview = false) }
        }
    }

    private fun shouldPlayWelcome(): Boolean {
        return when (prefs.welcomeMode) {
            Prefs.WelcomeMode.EVERY_START -> true
            Prefs.WelcomeMode.AFTER_30_MIN -> {
                val lastOff = prefs.lastKeyOffEpochMs
                lastOff == 0L || (System.currentTimeMillis() - lastOff) >= THIRTY_MINUTES_MS
            }
        }
    }

    private fun selectedCar(): CarPack {
        val wanted = prefs.carId
        return cars.firstOrNull { it.id == wanted }
            ?: cars.firstOrNull()
            ?: CarPack(
                id = "placeholder",
                name = "Night Dash",
                defaultColour = "black",
                lampsFile = null,
                colours = listOf(com.nightdash.app.car.PaintSet("black", "Black", 0xFF0B0C0D.toInt(), "black.webp")),
                folderPath = "cars/civic"
            )
    }

    private fun refreshCarUi() {
        val pack = selectedCar()
        val paintId = prefs.paintIdFor(pack.id, pack.defaultColour)
        val lampsOn = prefs.dimLevel != Prefs.DimLevel.DUSK
        homeView.updateCar(pack, paintId, lampsOn)
    }

    private fun cycleDimLevel() {
        val next = prefs.dimLevel.next()
        prefs.dimLevel = next
        applyDimLevel(next, animate = true)
    }

    private fun applyDimLevel(level: Prefs.DimLevel, animate: Boolean) {
        homeView.updateDimLabel(level)
        if (animate) {
            dimShade.animate().alpha(level.shadeAlpha).setDuration(400L).start()
        } else {
            dimShade.alpha = level.shadeAlpha
        }
        refreshCarUi()
        dimController.apply(level)
    }

    private fun applySunsetSuggestionIfChanged() {
        if (!prefs.dimAfterSunset) return
        val nightNow = dimController.checkSunsetSuggestion()
        if (lastAutoNight != null && lastAutoNight != nightNow) {
            val target = if (nightNow) Prefs.DimLevel.NIGHT else Prefs.DimLevel.DUSK
            prefs.dimLevel = target
            applyDimLevel(target, animate = true)
        }
        lastAutoNight = nightNow
    }

    private fun refreshProjectionLabel() {
        val pkg = prefs.projectionPackage
        val subtitle = when {
            pkg != null && packageManager.getLaunchIntentForPackage(pkg) != null -> "Tap to connect"
            Projection.findCandidates(this).isNotEmpty() -> "Tap to choose"
            else -> "No receiver app"
        }
        homeView.updateProjection(prefs.projectionLabel, subtitle)
    }

    private fun handleProjectionTap() {
        val savedPkg = prefs.projectionPackage
        if (savedPkg != null) {
            homeView.updateProjection(prefs.projectionLabel, "Opening")
            val ok = Projection.launch(this, savedPkg)
            homeView.postDelayed({ refreshProjectionLabel() }, 1_200L)
            if (ok) return
        }
        showProjectionPicker()
    }

    private fun showProjectionPicker() {
        val candidates = Projection.findCandidates(this)
        if (candidates.isEmpty()) {
            showDarkMessageDialog(
                title = "No receiver app found",
                message = "Install or enable a CarPlay / Android Auto receiver (such as ZLink, TLink, SpeedPlay, CarLink, AutoKit, DiPlay, or Open Headunit), or pick any app to assign."
            ) {
                showAllAppsProjectionPicker()
            }
            return
        }
        val names = candidates.map { "${it.appName} (${it.displayType})" }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Choose phone connection app")
            .setItems(names) { _, which ->
                val picked = candidates[which]
                prefs.projectionPackage = picked.packageName
                prefs.projectionLabel = picked.displayType
                refreshProjectionLabel()
                refreshSettings()
                Projection.launch(this, picked.packageName)
            }
            .setNeutralButton("Any app...") { _, _ ->
                showAllAppsProjectionPicker()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAllAppsProjectionPicker() {
        val apps = appRepo.loadLaunchableApps().filter { !it.isBuiltInSettings }
        if (apps.isEmpty()) return
        val names = apps.map { it.label }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Assign projection app")
            .setItems(names) { _, which ->
                val picked = apps[which]
                prefs.projectionPackage = picked.packageName
                prefs.projectionLabel = Projection.inferDisplayType(picked.packageName, picked.label)
                refreshProjectionLabel()
                refreshSettings()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun handleDockSlotTap(slotIndex: Int) {
        if (slotIndex == 3 && prefs.dockPackage(3) == null) {
            showScreen(Screen.APPS)
            return
        }
        val assignedPkg = prefs.dockPackage(slotIndex)
        if (assignedPkg != null) {
            val item = appRepo.loadLaunchableApps().firstOrNull { it.packageName == assignedPkg }
            if (item != null && appRepo.launch(item)) return
            val fallback = packageManager.getLaunchIntentForPackage(assignedPkg)
            if (fallback != null) {
                try {
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(fallback)
                    return
                } catch (_: Exception) {
                }
            }
        }

        // Smart defaults for slots 0..2 when uncustomized.
        when (slotIndex) {
            0 -> {
                val phonePkg = appRepo.findDefaultPackage("dialer", "phone", "telecom", "btphone", "bluetooth")
                if (phonePkg != null && Projection.launch(this, phonePkg)) return
                try {
                    startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                    toast("No phone app found")
                }
            }
            1 -> {
                val radioPkg = appRepo.findDefaultPackage("radio", "fm")
                if (radioPkg != null && Projection.launch(this, radioPkg)) return
                toast("Long-press an app in Apps to assign Radio")
            }
            2 -> {
                val musicPkg = appRepo.findDefaultPackage("spotify", "music", "audio", "vlc", "player", "media")
                if (musicPkg != null && Projection.launch(this, musicPkg)) return
                toast("Long-press an app in Apps to assign Music")
            }
            3 -> showScreen(Screen.APPS)
        }
    }

    private fun refreshDockSlotsAsync() {
        val dark = prefs.darkIcons
        val defaults = listOf(
            Triple("Phone", R.drawable.ic_phone, Design.TONE_PHONE),
            Triple("Radio", R.drawable.ic_radio, Design.TONE_RADIO),
            Triple("Music", R.drawable.ic_music, Design.TONE_MUSIC),
            Triple("Apps", R.drawable.ic_apps, Design.TONE_APPS)
        )
        for (i in 0..3) {
            val assignedPkg = prefs.dockPackage(i)
            if (assignedPkg == null) {
                val (label, path, color) = defaults[i]
                homeView.updateDockSlotDefault(i, label, path, color)
            } else {
                bgExecutor.execute {
                    val item = appRepo.loadLaunchableApps().firstOrNull { it.packageName == assignedPkg }
                    if (item != null) {
                        val iconPx = 128
                        val bmp = appRepo.getIconBitmap(item, iconPx, iconPx * 0.24f, dark)
                        runOnUiThread {
                            homeView.updateDockSlotBitmap(i, item.label, bmp)
                        }
                    } else {
                        val (label, path, color) = defaults[i]
                        runOnUiThread {
                            homeView.updateDockSlotDefault(i, label, path, color)
                        }
                    }
                }
            }
        }
    }

    private fun reloadAppsAsync() {
        val dark = prefs.darkIcons
        bgExecutor.execute {
            val list = appRepo.loadLaunchableApps(forceRefresh = true)
            runOnUiThread {
                appsView.setApps(list, dark)
            }
        }
    }

    private fun handleAppClick(item: AppItem) {
        if (item.isBuiltInSettings) {
            showScreen(Screen.SETTINGS)
            return
        }
        if (!appRepo.launch(item)) {
            toast("Could not open ${item.label}")
        }
    }

    private fun showAssignDockDialog(item: AppItem) {
        if (item.isBuiltInSettings) return
        val options = arrayOf(
            "Pin to Dock slot 1 (Phone)",
            "Pin to Dock slot 2 (Radio)",
            "Pin to Dock slot 3 (Music)",
            "Reset Dock slots to default"
        )
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(item.label)
            .setItems(options) { _, which ->
                when (which) {
                    0, 1, 2 -> {
                        prefs.setDockPackage(which, item.packageName)
                        refreshDockSlotsAsync()
                        toast("Pinned ${item.label} to Dock")
                    }
                    3 -> {
                        for (i in 0..3) prefs.setDockPackage(i, null)
                        refreshDockSlotsAsync()
                        toast("Dock reset to defaults")
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun refreshSettings() {
        val pack = selectedCar()
        val paintId = prefs.paintIdFor(pack.id, pack.defaultColour)
        val locationGranted = hasLocationPermission()
        val coordsText = String.format(Locale.US, "%.2f, %.2f", prefs.sunsetLat, prefs.sunsetLon)

        settingsView.render(
            SettingsView.State(
                cars = cars.ifEmpty { listOf(pack) },
                selectedCar = pack,
                selectedPaintId = paintId,
                driverName = prefs.driverName,
                welcomeModeLabel = prefs.welcomeMode.label,
                dimAfterSunset = prefs.dimAfterSunset,
                welcomeSound = prefs.welcomeSound,
                darkIcons = prefs.darkIcons,
                projectionLabel = prefs.projectionLabel,
                goodbyeEnabled = prefs.goodbyeEnabled,
                overlayEnabled = prefs.overlayEnabled,
                overlayGranted = dimController.canDrawOverlays(),
                backlightEnabled = prefs.backlightEnabled,
                writeSettingsGranted = dimController.canWriteSettings(),
                notificationAccessGranted = nowPlaying.hasNotificationAccess(),
                sunsetCoordsText = coordsText,
                locationGranted = locationGranted,
                diagnosticsText = buildDiagnosticsLine()
            )
        )
    }

    private fun buildDiagnosticsLine(): String {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay?.getRealMetrics(metrics)
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val freeMb = if (am != null) {
            am.getMemoryInfo(memInfo)
            memInfo.availMem / (1024 * 1024)
        } else {
            -1L
        }
        return "Unit: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})  ·  ${metrics.widthPixels}×${metrics.heightPixels}  ·  Free RAM: ${freeMb} MB  ·  Last key signal: ${prefs.lastIgnitionBroadcast}"
    }

    private fun showDriverNameDialog() {
        val input = EditText(this).apply {
            setText(prefs.driverName)
            setTextColor(Design.INK)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setPadding(40, 28, 40, 28)
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Driver name")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                prefs.driverName = input.text.toString()
                refreshSettings()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSunsetLocationDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 8)
        }
        val latInput = EditText(this).apply {
            hint = "Latitude (e.g. 31.52)"
            setText(prefs.sunsetLat.toString())
            setTextColor(Design.INK)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        val lonInput = EditText(this).apply {
            hint = "Longitude (e.g. 74.36)"
            setText(prefs.sunsetLon.toString())
            setTextColor(Design.INK)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        container.addView(latInput)
        container.addView(lonInput)

        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Sunset coordinate (offline)")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                latInput.text.toString().toDoubleOrNull()?.coerceIn(-89.0, 89.0)?.let { prefs.sunsetLat = it }
                lonInput.text.toString().toDoubleOrNull()?.coerceIn(-180.0, 180.0)?.let { prefs.sunsetLon = it }
                applySunsetSuggestionIfChanged()
                refreshSettings()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun handleToggleOverlay() {
        if (!prefs.overlayEnabled) {
            prefs.overlayEnabled = true
            if (!dimController.canDrawOverlays()) {
                openOverlayPermissionSettings()
            }
        } else {
            prefs.overlayEnabled = false
        }
        dimController.apply(prefs.dimLevel)
        refreshSettings()
    }

    private fun handleToggleBacklight() {
        if (!prefs.backlightEnabled) {
            prefs.backlightEnabled = true
            if (!dimController.canWriteSettings()) {
                openWriteSettingsPermission()
            }
        } else {
            prefs.backlightEnabled = false
        }
        dimController.apply(prefs.dimLevel)
        refreshSettings()
    }

    private fun openOverlayPermissionSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (_: Exception) {
                toast("Overlay permission screen unavailable")
            }
        }
    }

    private fun openWriteSettingsPermission() {
        try {
            startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS))
            } catch (_: Exception) {
                toast("Write settings screen unavailable")
            }
        }
    }

    private fun openNotificationAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Exception) {
            toast("Notification access screen unavailable")
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun requestLocationPermission() {
        if (hasLocationPermission()) {
            toast("Location permission already granted")
            return
        }
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
            REQ_LOCATION
        )
    }

    private fun showDarkMessageDialog(title: String, message: String, onPositive: () -> Unit) {
        val tv = TextView(this).apply {
            text = message
            setTextColor(Design.INK_SOFT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(48, 28, 48, 12)
            gravity = Gravity.START
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(title)
            .setView(tv)
            .setPositiveButton("Pick any app") { _, _ -> onPositive() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun registerSystemReceivers() {
        val timeFilter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiverCompat(timeReceiver, timeFilter)

        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiverCompat(packageReceiver, pkgFilter)
    }

    private fun registerReceiverCompat(receiver: BroadcastReceiver, filter: IntentFilter) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(receiver, filter)
            }
        } catch (_: Exception) {
        }
    }

    private fun unregisterSystemReceivers() {
        try {
            unregisterReceiver(timeReceiver)
        } catch (_: IllegalArgumentException) {
        }
        try {
            unregisterReceiver(packageReceiver)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
