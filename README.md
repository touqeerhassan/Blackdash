# Blackdash (Night Dash)

A dark, minimal native Android home screen for two car head units (**Honda Civic Rebirth** and **Mercedes E200, W211**).

## Download & Install (Phase 0 Probe APK)

**Direct APK download:** [night-dash-probe-v0.1.0.apk](https://github.com/touqeerhassan/Blackdash/releases/download/probe-v0.1.0/night-dash-probe-v0.1.0.apk)

- **Package:** `com.nightdash.probe`
- **Requirements:** Android 6.0+ (`minSdk 23`, `targetSdk 33`)
- **Size & deps:** Zero third-party or AndroidX runtime libraries, no root, no wake locks, no network calls.
- **Note:** This APK is debug-signed for sideloading on test head units. Before installing the launcher in later phases, create and back up a release keystore.

### Install via USB or browser
1. Download `night-dash-probe-v0.1.0.apk` from the direct link above (either on the head unit or onto a USB stick).
2. Open the APK on the head unit and allow installing from unknown sources if prompted.

### Install via ADB
```bash
adb install -r night-dash-probe-v0.1.0.apk
```

---

## Running Phase 0 (Test C) on each car

Follow the full plan in [docs/PLAN.md](docs/PLAN.md). Budget one evening per car:

1. Open **Night Dash Probe**. On startup it automatically logs:
   - Model, manufacturer, board, hardware, real API level, security patch, CPU ABIs, total/free RAM (`/proc/meminfo` + `ActivityManager`), real display resolution, window size, and density.
   - All installed launchable apps, plus any package names containing `zlink`, `tlink`, `carplay`, `autokit`, `bt`, `radio`, or `camera`.
   - Overlay (`SYSTEM_ALERT_WINDOW`) and Write Settings (`WRITE_SETTINGS`) permission status, plus current screen brightness and mode.
2. Tap **Overlay Perm** and **Write Settings** to verify whether each permission can be granted on the head unit.
3. Tap **Test Brightness** (requires Write Settings) and watch whether the physical backlight actually dims (steps `40` → `120` → restores original after 2.5 s each).
4. Leave the app open and cycle the ignition **key off** and **key on** so it captures:
   - Any of the 15 runtime-registered ignition candidate broadcasts with both `elapsedRealtime` and `uptimeMillis` (plus all intent extras).
   - A `500 ms` heartbeat flushed and synced to disk — the last heartbeat before power loss shows how long the app survives after key-off.
5. Tap **Share** to export `probe-log.txt` and save each car's log as:
   - `docs/probe-civic.txt`
   - `docs/probe-mercedes.txt`

Tap **Clear** to truncate the log and start a clean run.

---

## Repository structure

- [`docs/PLAN.md`](docs/PLAN.md) — full Night Dash build plan (Phase 0 through Phase 5).
- [`probe/`](probe/) — standalone Phase 0 diagnostic probe Gradle project (one Activity, zero runtime libraries).

## Build from source

Requires JDK 17+ (tested with OpenJDK 21) and Android SDK platform `android-34`:

```bash
cd probe
./gradlew lint test assembleDebug assembleRelease
```

Outputs:
- Debug-signed installable APK: `probe/app/build/outputs/apk/debug/app-debug.apk`
- Unsigned release APK: `probe/app/build/outputs/apk/release/app-release-unsigned.apk`

## Before Phase 1 & Phase 2

- Review `docs/probe-civic.txt` and `docs/probe-mercedes.txt` against the Go/Stop table in `docs/PLAN.md`.
- Add the car images (`car-images.zip` contents) under `docs/car-images/` before Phase 2.
