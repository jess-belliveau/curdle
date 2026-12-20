# Curdle (MVP)

Android companion app for the MAVO Lumicurve coffee scale. Kotlin + Jetpack Compose, minSdk 26.
Inspired by Curvelog (iOS).

## How the Lumicurve actually works (important)
The Lumicurve (Lefu CK850 module, firmware 008.06) **does not stream live weight over Bluetooth** and exposes
**no per-second curves**. What it does keep is an on-board debug log of every settled weight and brew. Curdle
downloads that log and derives each brew's date/time, mode (espresso/pour-over), dose, yield, time, ratio and flow.

- **Dose is inferred** from the log (espresso: last settled 10-20 g before the brew; pour-over: weight on leaving
  setup). It is flagged "est." in the app; correct it by hand.
- **Syncing has side effects** (per the community docs): the scale clears its log after sending, and Curdle sets
  the scale's clock. Curdle saves the raw log to disk *before* parsing. (One Curvelog issue reports the scale does
  not actually erase its history; unresolved.) Sync from one phone only.
- Charging resets the scale's clock; brews from before a clock reset may be undated.
- The scale must be awake and on battery (not charging).

## Features
- **Sync from scale** over BLE (service `fff0`), with a confirmation explaining the above.
- **Brew log**: scale brews + manual brews; add bag, recipe, grind, rating, notes; edit dose.
- **Beans**: CameraX + on-device ML Kit OCR on a bag photo pre-fills roaster/origin/process/variety/roast/weight
  (you confirm); bag weight is reduced by brews assigned to it.
- **Recipes**: built-ins, create/edit, pour-plan chart.
- **Share recipes** via the Android share sheet (readable text + `curdle://recipe/...` link). Open the link, share
  text to Curdle, or use the paste button to import.

## Status / honesty
- Built and unit-tested (protocol bytes, log parser, merge). **Never run against a real scale or on a phone.**
  The test log is synthetic. The BLE sequence (MTU request, ordering, timing) is a port of a browser (Web
  Bluetooth) implementation and may need tweaks on Android.
- Protocol is community reverse-engineered on one firmware; unofficial and unaffiliated with MAVO/Lefu.

## Build
    ANDROID_HOME=/path/to/sdk gradle :app:assembleDebug     # JDK 17+
    gradle :app:testDebugUnitTest
On arm64 Linux set `android.aapt2FromMavenOverride` to an emulated x86-64 aapt2 wrapper.

## Not in MVP
Live brewing (impossible with this firmware), curves, cloud sync, widgets, dial-in suggestions, Room DB (JSON file
store), import of a raw log file, recipe step-by-step timer.

## Credits
Protocol and log format: [mghdevfun/mavo-brew-data](https://github.com/mghdevfun/mavo-brew-data) (MIT,
(c) mghdevfun) - `LumicurveLog.kt` is a Kotlin port of its parser. Protocol write-up:
[Beanconqueror #1198](https://github.com/graphefruit/Beanconqueror/issues/1198).
See `THIRD_PARTY_NOTICES.md`.

## Screenshots
`app/src/test/java/app/curdle/shots/ScreenshotTest.kt` renders the real UI (list, swipe states, filters) with
synthetic brews, no emulator needed:

    gradle :app:testDebugUnitTest --tests 'app.curdle.shots.*'     # PNGs -> app/build/screenshots/

Works on macOS and Linux x86-64. Skipped automatically on Linux arm64 (Robolectric native graphics unsupported).
