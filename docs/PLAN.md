Night Dash: build plan
A dark, minimal Android home screen for two cars. Working title. 30 December 2026.
Decision summary
Test both head units before writing the launcher. The Civic unit drops Wi-Fi and cannot run Maps or YouTube, and a launcher cannot repair that. CarPlay or Android Auto over a USB cable probably can, because the phone then runs the apps on its own data connection. That makes the CarPlay button the most useful thing on the new home screen, and it can be tested this week with no code.
The launcher itself is a small native Kotlin app: one APK for both cars, car and paint chosen in Settings, with a welcome animation. The goodbye animation is conditional. Some units cut the screen or kill apps when the key goes off, so it ships only on a unit that passes the Phase 0 test.
The approved look is the interactive UI prototype. Press Play, then use the key button under the screen to see the welcome and goodbye.
Open decisions
Question
	Working assumption
	Why it matters
	Which Mercedes?
	E200, W211
	A200 and W211 are different cars. W211 is the 2002 to 2009 E-Class; the A200 is the A-Class (W169, W176 or W177). Only the car art changes.
	Which phone?
	iPhone
	Decides the receiver app. Android Auto is the safer route on software; CarPlay receivers are uncertified.
	Head unit model, Android version, RAM, resolution
	Unknown for both
	Phase 0 collects these. The layout assumes 1024×600 and scales.
	

Phase 0: test the head units
Budget one evening per car. Stop and review the results before Phase 1.
Test A: CarPlay or Android Auto, no code
1. Look in the app list for ZLink, TLink, SpeedPlay or Carlink. Many units ship with one. If it is there, connect the phone with a USB data cable and try it.
2. If nothing is installed and the phone is Android, install Open Headunit and connect by cable.
3. If nothing is installed and the phone is an iPhone, try DiPlay or CarLink by cable. Both are independent projects that Apple has not certified. CarLink states that CarPlay may stop working after an iOS update.
4. If software fails, use a Carlinkit-type USB dongle made for Android head units, with its AutoKit app. Buy it from a seller who accepts returns.
Use a cable for the first test. Wireless CarPlay and wireless Android Auto rely on the unit’s own Wi-Fi and Bluetooth, which are the parts already misbehaving. YouTube is not available for driving through either system.
Test B: why Wi-Fi fails
Check
	What it tells you
	Set date, time and time zone correctly, then retry
	A wrong clock breaks secure connections, so Wi-Fi shows connected while Maps and YouTube fail.
	Put the phone hotspot (2.4 GHz) next to the screen
	If it holds here but drops from a pocket, suspect the Wi-Fi antenna: loose, missing or behind metal.
	Turn the unit’s Bluetooth off and retry
	If Wi-Fi becomes stable, the two are sharing one weak radio.
	Join the same hotspot from another device
	Rules out the hotspot and the data plan.
	Check Google Play services and Maps versions
	Very old versions fail even on a good connection. Update both on home Wi-Fi.
	Read free RAM in the probe app
	If little is free, Maps and YouTube are being killed and the network is not the cause.
	

Test C: probe APK
A one-screen diagnostic app, written first. It must run on both units and write a log that can be read on screen and shared as a text file. It records:
* Model, board, real API level, CPU ABI, total and free RAM, resolution, density.
* Installed packages with launcher icons, plus package names containing zlink, tlink, carplay, autokit, bt, radio or camera.
* Every ignition candidate below, with a timestamp in both elapsedRealtime and uptimeMillis.
* A heartbeat every 500 ms, flushed to disk. The last heartbeat after key-off shows how long the app survives.
* Whether the overlay permission and the write-settings permission can be granted, and whether changing brightness changes the backlight.
Ignition candidates found in public head-unit projects. Vendors differ, so treat this list as a starting point:
com.fyt.boot.ACCON
com.fyt.boot.ACCOFF
com.glsx.boot.ACCON
com.cayboy.action.ACC_ON
com.carboy.action.ACC_ON
com.microntek.acc
com.mediatek.intent.action.QUICKBOOT_POWERON
com.mediatek.intent.action.BOOT_IPO
autochips.intent.action.QB_POWEROFF
android.intent.action.BOOT_COMPLETED
android.intent.action.ACTION_SHUTDOWN
android.intent.action.ACTION_POWER_CONNECTED
android.intent.action.ACTION_POWER_DISCONNECTED
android.intent.action.SCREEN_ON
android.intent.action.SCREEN_OFF
	

Go or stop
Result
	Decision
	Wired projection works and the unit runs Android 6 or newer
	Go. Build Phases 1 to 5.
	Projection fails, even with a dongle
	Do not build for that unit. Put the money into a replacement head unit with CarPlay included, then return to this plan.
	No key-off signal, or under 3 seconds of screen time after key-off
	Build without the goodbye. Show the last trip in the next welcome.
	App is force-stopped at key-off
	Add it to the unit’s sleep or auto-start whitelist. If there is none, the welcome runs when the unit restarts the home app.
	

Ignis has a free three-day trial and does the same job on Android 6 and newer. Installing it on both cars is the fastest check of whether a welcome and a goodbye can work on this hardware. It costs Rs 3,499 per unit, so build this only if owning the look and the code is worth more than that.
Scope
In version 1
	Left out for now
	Home, Apps and Settings screens
	Live map on the home screen
	Two cars, two colours (black by default, silver)
	OBD engine data, sport timer
	Welcome, and goodbye where the unit allows it
	More colours, photo import, custom sounds, themes
	CarPlay or Android Auto button
	A built-in CarPlay receiver
	Dark icons, three dim levels, sunset schedule
	Accounts, analytics, activation, any server
	Now playing with previous, play and next
	Album art (bright and memory-hungry)
	

Design specification
One rule drives the look: no large light areas, ever. No pure white anywhere. The brightest colour is a warm grey reserved for text and icons. The accent is tail-light red and marks one thing per screen.
Colour
Token
	Value
	Use
	ground
	#060708
	Every background
	surface
	#0D0E10
	Dock and app buttons
	surfaceRaised
	#15171A
	CarPlay button only
	line
	#24262A
	Dividers, progress track
	ink
	#B8B2A6
	Primary text and icons
	inkSoft
	#9A9489
	Values, secondary text on surfaces
	inkDim
	#8A847A
	Secondary text on ground, progress
	accent
	#C65A4A
	CarPlay icon, selected car, welcome line
	lamp / tail
	#B39F74 / #963A2E
	Car lights when lit
	

Type and size
Barlow Light, Regular and Medium, bundled in the APK (Open Font License). At 1024×600: clock 76, greeting 46, screen title 28, media title 30, body and labels 20 to 22. Nothing below 20. Main touch targets are at least 76 px high at this size.
Layout at 1024×600
Element
	Position and size (px)
	Clock and date
	x 40, y 26
	Dim button
	right 24, y 20, height 76
	Car
	x 4, y 112, width 672, height 303; no floor line, no background
	Car name
	x 40, y 410
	Now playing
	x 696, y 164, width 304; buttons 88 high
	Dock
	24 from left, right and bottom; height 124; gap 12; columns 2:1:1:1:1; radius 14
	Apps grid
	6 columns by 2 rows, top 112, icon tile 104, radius 25, label 20; pages sideways
	Settings
	Two car cards 200 high at y 112; colour row at y 320; two columns of three rows, each 60 high, from y 404
	

Treat 1024×600 as the design canvas. Scale all values by min(width / 1024, height / 600), pin the clock and car to the left, the media block to the right and the dock to the bottom. Test 1280×720, 1920×720 and 2000×1200. On portrait screens, stack car, media, then dock.
App icons
* Dark mode is the default. Every installed app keeps its own real icon, darkened automatically, on a rounded tile with a #1D1F22 to #111214 gradient. Settings has a switch back to original icons.
* Layered (adaptive) icons on Android 8 and newer: draw the foreground layer on the dark tile and drop the app's own background. If the foreground is white, tint it with the background's main colour, softened.
* Flat icons: turn white and pale grey pixels dark and soften the remaining colours. Icons that are a full picture: keep the picture and dim it to 45% brightness. Cache each result at display size and rebuild only when the app is updated.
* No usable icon: show the first letter of the app name on the dark tile, never a blank or white square. Long-press an app to put it in the dock. The line icons in Appendix B are for the launcher's own buttons only.
Motion
Welcome, 5.2 s in total
	What happens
	0.0 to 0.8 s
	Red floor line opens from the centre
	0.7 to 2.2 s
	Car is revealed by a soft-edged sweep from left to right
	1.7 to 2.7 s
	Sweep finishes; the whole car is visible
	2.5 to 3.0 s
	Lights image fades in over the car
	2.4 to 3.2 s
	Greeting and car name fade in
	5.2 s
	Cut to Home, which fades in over 0.4 s
	

Goodbye, 3.3 s in total
	What happens
	0.0 s
	Car, “Goodbye” with the name, drive time and distance
	0.4 to 2.0 s
	Lights blink twice
	2.2 to 3.1 s
	Car fades, leaving a black screen
	

Any tap skips the welcome. Nothing animates while Home is idle.
Technical design
Stack
Choice
	Decision
	Reason
	Language and UI
	Kotlin, Android Views, custom Canvas drawing
	Smallest memory and fastest cold start on weak units. No Compose, Flutter, React Native or WebView.
	SDK levels
	minSdk 23, targetSdk 33, current stable compileSdk
	Covers old units. 33 avoids the stricter foreground-service and receiver rules that begin at 34. This app is not going on Google Play.
	Libraries
	androidx.core and recyclerview only
	No Hilt, Room, Glide, Lottie, Firebase or analytics.
	Storage
	SharedPreferences
	A dozen values do not need a database.
	Structure
	One module, one Activity, screens as Views
	Less to load and less for the coding agent to get wrong.
	

Packages
com.nightdash.app
  MainActivity          HOME activity; hosts the four screens
  ui/home, ui/apps, ui/settings, ui/greeting
  car/CarPack           reads assets/cars/<id>/car.json
  car/CarView           draws the car image, lights image and reveal
  car/PaintSet          colours listed in car.json, one image each
  power/IgnitionMonitor receivers plus sleep-gap fallback; emits On and Off
  apps/AppRepository    launchable apps, icon rules, dock slots
  media/NowPlaying      active media session and transport controls
  projection/Projection finds and opens the CarPlay or Android Auto app
  dim/DimController     level, sunset schedule, overlay, brightness
  safety/CrashGuard     returns to the stock launcher after repeated crashes
	

Adding a car later
A car is one folder in assets/cars, listed automatically in Settings. No Kotlin changes. The folder holds car.json, one transparent WebP per colour and one transparent WebP for the lights. The six images for the two cars total about 0.3 MB. A new colour is one more image of 50 to 65 KB. Decode only the car and colour in use, and release the lights image once the welcome ends.
Knowing when the key turns
Register the receivers at runtime from the live process, because Android 8 and newer do not deliver most custom broadcasts to receivers declared in the manifest. Merge signals within 5 seconds into one event.
Add a fallback that needs no broadcast. elapsedRealtime counts deep sleep and uptimeMillis does not. When the difference between them grows by more than 60 seconds, the unit has slept, so the next resume or screen-on is a key-on. A fresh boot counts as key-on too.
If another app is in front at key-on, starting the welcome from the background is restricted on Android 10 and newer. The “display over other apps” permission, which dimming already needs, is one of the documented exemptions. Never hold a wake lock after key-off: it can stop the unit sleeping and drain the car battery.
CarPlay and Android Auto
The button opens a receiver app that is already installed. On first use, show the installed candidates found by package name and let the driver pick; save the package. The label reads CarPlay or Android Auto to match that choice. If none is installed, the button opens a short explanation. Do not copy receiver code into this app: DiPlay is GPL-3.0, CarLink and Open Headunit are AGPL-3.0, and the protocol work is a project of its own.
Dimming
Level
	Inside the launcher
	Over other apps
	Dusk
	No shade
	None
	Night
	35% black
	35% black overlay
	Deep night
	60% black
	60% black overlay
	

The overlay is a full-screen TYPE_APPLICATION_OVERLAY window that ignores touch. Set the opacity on the window itself, and never above 0.75: Android 12 and newer block touches through overlays above 0.8. Use one window only, because stacked overlays add up.
These screens are LCD, so black pixels still leak backlight. Where the probe shows that brightness control works, lower the real backlight as well. Also check that the unit’s illumination wire is connected to the car’s headlight circuit; many units use it to dim automatically.
Reverse camera and driving safety
* The reverse camera always wins. The welcome is a normal screen, never an overlay, so the camera can cover it at once.
* If the dim overlay darkens the camera picture on either unit, disable the overlay on that unit and dim only inside the launcher.
* No typing, video or long lists on Home. Driver name can be edited only in Settings.
* After three crashes within 60 seconds, CrashGuard opens the stock launcher and clears nothing.
Budgets
Measure
	Limit
	Release APK
	5 MB
	Memory on Home, idle (total PSS)
	70 MB
	Cold start to first frame
	1.5 s on the weaker unit
	CPU on Home, idle
	Under 1%
	Welcome frame time
	No more than 5% of frames over 32 ms
	

Build phases
Each phase ends with an APK tested in a car. Give the coding agent one phase at a time.
Phase 1: Home and Apps
Build: HOME activity, static Home layout with clock, dock and dim button, Apps grid with the icon rules, CarPlay button, CrashGuard. Use a plain placeholder where the car goes.
Done when:
* Set as the default home app, survives a reboot, and the stock launcher can be chosen again.
* Every launchable app on the unit appears and opens.
* CarPlay button opens the chosen receiver.
* Reverse camera appears normally from every screen.
* Memory, APK size and cold start are within budget.
Phase 2: Cars, paint and Settings
Build: CarPack, CarView, black and silver, and the Settings screen. Both cars from Appendix A.
Done when:
* Switching car or colour updates Home at once and survives a restart.
* A third car folder dropped into assets/cars appears in Settings with no code change.
* The car has no visible background, box or edge on any screen, and matches the prototype at 1024×600.
Phase 3: Welcome and goodbye
Build: IgnitionMonitor using the signals that Phase 0 proved, the welcome, and the goodbye behind a per-unit switch. Soft chime that ducks other audio.
Done when:
* Ten key-on cycles in a row give ten welcomes, never two for one start.
* “After 30 minutes off” is respected.
* The unit still sleeps after key-off.
* Goodbye finishes before the screen cuts, or is switched off on that unit.
Phase 4: Dimming outside the launcher
Build: Overlay, brightness control where supported, and an offline sunset calculation from a saved city coordinate.
Done when:
* Touch works in Maps, Radio and unit Settings at every level.
* Reverse camera is not darkened.
* Turning the permission off removes the overlay without a crash.
Phase 5: Now playing and trip
Build: Media session through notification access, with media-key fallback for vendor music apps. Drive time, and distance when GPS has a fix.
Done when:
* Controls work with Bluetooth audio, one local player and the receiver app.
* With no session, the block reads “Nothing playing” and nothing breaks.
* Distance is hidden when there is no GPS fix.
Instructions for Gemini Helium
Put this document in the repository as docs/PLAN.md and screenshots of the prototype in docs/design. Unzip car-images.zip into docs/car-images. Google’s model code is gemini-helium. Use a high thinking level for Phases 1 and 3, where the Android lifecycle work sits. Start with this prompt:
You are building Night Dash, a native Android home-screen app for low-memory car
head units. Read docs/PLAN.md and every image in docs/design before writing code.
 
Rules
1. Work on ONE phase only: PHASE <n>. Do not start later phases or add features.
2. Kotlin and Android Views only. Allowed libraries: androidx.core, recyclerview.
   Ask before adding any other dependency.
3. Use the colour tokens, sizes and image files in the plan exactly. No pure white.
   No text under 20 px at the 1024x600 design size.
4. Do not guess vendor broadcasts or package names. Use docs/probe-civic.txt and
   docs/probe-mercedes.txt. If a value is missing, stop and ask.
5. Check the API level before every call newer than API 23, with a working fallback.
6. No wake locks, network calls, analytics or background polling.
7. Never cover or delay the reverse camera.
8. Handle every permission being refused. The app must stay usable.
 
First reply with: files you will create or change, risks, and questions. Wait for
my approval. Then implement, run ./gradlew lint test assembleRelease, and fix all
errors. Finish with a table of each "Done when" item: how to test it in the car,
and whether you verified it or it still needs a real unit.
	

Phase 0 prompt:
Read docs/PLAN.md. Build only the probe APK described in "Test C: probe APK", as a
separate Gradle project in /probe. One Activity, no libraries, minSdk 23. Register
all listed broadcasts at runtime. Append to a log file and flush after every line.
Show the log on screen in large text, with Share and Clear buttons. Do not request
root. Do not build any part of the launcher.
	

Review before accepting a phase
* Compare a screenshot from the real unit with the prototype, side by side.
* Run adb shell dumpsys meminfo com.nightdash.app and check it against the budget.
* Reject any new dependency, service or permission that the plan does not name.
Installing on both cars
1. Create one release keystore. Back it up in two places. Losing it means uninstalling before every future update.
2. Build one signed APK and copy it by USB stick, or use adb install -r.
3. Open it, choose the car and colour, then grant permissions one at a time.
4. Set it as the home app. Keep the stock launcher installed.
5. Add the app to the unit’s auto-start and sleep whitelist, if it has one.
Google is extending developer verification for sideloaded apps worldwide during 2027 on certified Android devices. Installs through ADB stay exempt, so confirm that ADB works on both units during Phase 0.
Main risks
Risk
	Early sign
	Response
	Unit hardware is too weak for anything
	Projection stutters in Test A
	Replace the unit before building
	iOS update breaks an uncertified CarPlay receiver
	Works, then fails after an update
	Keep a dongle as backup; do not update iOS the day before a trip
	No usable key-off signal
	Nothing logged in the probe
	Drop the goodbye on that unit
	Vendor radio or Bluetooth app has no media session
	Now playing stays empty
	Media keys, or open the vendor app
	Scope grows toward a full Ignis copy
	Requests for maps, OBD or themes before Phase 3
	Hold until version 1 has run for two weeks in both cars
	

Appendix A: car files
Use the WebP files from car-images.zip. The PNG files in the same zip are masters and must not go into the APK. Every image is 1220×550 with a fully transparent background: no backdrop, floor or shadow.
assets/cars/civic holds car.json, black.webp, silver.webp and lamps.webp. assets/cars/e200 holds the same four names. In the zip the files start with the car id, for example civic-black.webp.
car.json holds id, name, a colours list with id, label, swatch and file for each entry, the default colour (black), and the lamps file. A car without a lamps file skips the lights step.
Draw the colour image first, then lamps.webp at the same position and size. The opacity of the lamps image runs the lights: 0 when off, 1 when on, stepped for the goodbye blink. Never add a background, glow or shadow behind the car.
Each image takes about 2.7 MB of memory once decoded at full size. Decode to the size shown on screen, and keep one colour image in memory at a time.
Appendix B: line icons
24×24 canvas, no fill, 1.5 px round stroke in ink. CarPlay uses a phone outline in accent.
{
  "phone": "M6 3h3l2 5-2.5 1.5a11 11 0 0 0 6 6L16 13l5 2v3a3 3 0 0 1-3 3A15 15 0 0 1 3 6a3 3 0 0 1 3-3z",
  "radio": "M4 9h16v11H4zM7 9l10-5M8 14.5h.01M12 13h5M12 16h5",
  "music": "M9 18V6l10-2v12M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zM19 16a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z",
  "apps": "M5 5h4v4H5zM15 5h4v4h-4zM5 15h4v4H5zM15 15h4v4h-4z",
  "map": "M12 21s7-6.5 7-12a7 7 0 1 0-14 0c0 5.5 7 12 7 12zM12 11.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z",
  "video": "M3 6h18v12H3zM10 9.5v5l4.5-2.5z",
  "camera": "M3 8h4l2-3h6l2 3h4v11H3zM12 16.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7z",
  "bt": "M7 8l10 8-5 4V4l5 4L7 16",
  "wifi": "M3 9.5a13 13 0 0 1 18 0M6.5 13a8 8 0 0 1 11 0M10 16.5a3 3 0 0 1 4 0M12 20h.01",
  "files": "M3 6h6l2 2h10v11H3z",
  "sound": "M6 4v16M12 4v16M18 4v16M4 9h4M10 15h4M16 8h4",
  "car": "M4 16v-4l2-5h12l2 5v4zM4 12h16M7 16v2M17 16v2",
  "gear": "M4 7h9M17 7h3M4 17h3M11 17h9M15 9.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM9 19.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z",
  "globe": "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18",
  "projection": "M8 3h8a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 16 21H8a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 8 3zM10.5 18h3M10.2 8.2v5l4-2.5z"
}
	

Sources
* Ignis: features, Android requirement, price and trial
* Open Headunit issue 292: ignition broadcasts by vendor
* Open Headunit pull request 294: quick boot and force-stop behaviour
* Open Headunit issue 1549: wake lock prevents sleep
* Android: background activity launch exemptions
* Android Developers: touch through overlays
* Google: Gemini Helium model page