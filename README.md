# Blackdash (Night Dash)

A dark, minimal native Android home screen for two car head units (**Honda Civic Rebirth** and **Mercedes E200, W211**). Built with Kotlin, Android Views, custom Canvas drawing, bundled Barlow fonts, and only `androidx.core` and `recyclerview`.

## Download & Install

### Night Dash Launcher v1.0.0 (Phases 1–5)
**Direct APK download:** [night-dash-v1.0.0.apk](https://github.com/touqeerhassan/Blackdash/releases/download/v1.0.0/night-dash-v1.0.0.apk)

- **Package:** `com.nightdash.app`
- **Requirements:** Android 6.0+ (`minSdk 23`, `targetSdk 33`)
- **Size & privacy:** No network calls, no wake locks, no analytics, no pure white anywhere.
- **Note:** This APK is debug-signed for easy sideloading. Before long-term daily use across updates, create and back up a personal release keystore.

### Phase 0 Diagnostic Probe (optional)
**Direct APK download:** [night-dash-probe-v0.1.0.apk](https://github.com/touqeerhassan/Blackdash/releases/download/probe-v0.1.0/night-dash-probe-v0.1.0.apk)

---

## Install on a head unit

### Via USB stick or browser
1. Download `night-dash-v1.0.0.apk` from the direct link above.
2. Open it on the head unit and allow installing from unknown sources if prompted.

### Via ADB
```bash
adb install -r night-dash-v1.0.0.apk
```

After installing:
1. Open **Night Dash** → **Apps** → **Launcher** (red car icon) to open **Settings**.
2. Choose your car (**Honda Civic Rebirth** or **Mercedes E200, W211**) and paint (**Black** or **Silver**).
3. Tap **CarPlay** on Home to pick your installed receiver app (ZLink, TLink, SpeedPlay, CarLink, AutoKit, DiPlay, or Open Headunit — or any installed app).
4. Optional permissions in **Settings** (app stays fully usable if skipped):
   - **Dim over other apps** (`SYSTEM_ALERT_WINDOW`) — dims Maps/Radio/unit apps too, and enables background Welcome launches on Android 10+.
   - **Backlight dimming** (`WRITE_SETTINGS`) — lowers hardware LCD brightness alongside the dim shade where supported.
   - **Now playing access** (Notification Listener) — reads live track info & progress from Bluetooth/Spotify/CarPlay (media-key fallback still works without it).
   - **Trip GPS distance** (Location) — adds km to the Goodbye trip summary when a GPS fix is available.
5. **Goodbye animation** is **Off** by default — turn it **On** in Settings once you confirm your head unit keeps the screen alive after key-off.
6. Set **Night Dash** as your default home app, and keep your stock launcher installed (you can always switch back from **Settings → Stock launcher**).

---

## What's included (Phases 1–5)

- **Home (`1024×600` scaled, landscape & portrait):** clock & date, Dusk / Night / Deep night dim button, transparent hero car (no background or floor line), Now Playing with Previous / Play-Pause / Next, and `2:1:1:1:1` Dock (CarPlay/Android Auto card + 4 customizable app slots).
- **Apps:** horizontal paged `6×2` grid (`RecyclerView` + `PagerSnapHelper`) with automatic dark-mode icon adaptation (adaptive foreground extraction, flat-on-white stripping, 45% photo dim, letter fallback) and disk caching. Long-press any app to pin it to the Dock.
- **Cars & Settings:** dynamic car pack loader (`assets/cars/<id>/car.json`), Black & Silver paint per car, driver name, welcome mode (`Every start` / `After 30 minutes off`), soft chime with audio ducking, sunset auto-dim coordinate, Welcome/Goodbye previews, and a read-only unit diagnostics readout (Android version, resolution, free RAM, last ignition broadcast).
- **Welcome (5.2 s) & Goodbye (3.3 s):** floor line widen, soft diagonal car sweep, lamp fade-in, double lamp blink, body fade, tap to skip. Rendered as normal Views (never overlays) so the reverse camera always wins.
- **Safety:** `CrashGuard` opens the stock launcher after 3 uncaught crashes within 60 seconds and clears nothing. Overlay alpha is capped at `0.75` so touches always pass through on Android 12+.

---

## Build from source

Requires JDK 17+ (tested with OpenJDK 21) and Android SDK platform `android-34`:

```bash
# Launcher (root project)
./gradlew lint test assembleDebug assembleRelease

# Probe (separate project)
cd probe
./gradlew lint test assembleDebug assembleRelease
```

### Adding a third car
Drop a new folder into `app/src/main/assets/cars/<id>/` with `car.json`, one transparent WebP per colour, and an optional `lamps.webp`. It appears in **Settings** automatically with no Kotlin changes.
