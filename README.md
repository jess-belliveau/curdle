<div align="center">

<img src="docs/logo.svg" alt="Curdle logo" width="140" />

# Curdle

**The companion app for your MAVO Lumicurve coffee scale.**
Sync every brew, log it, rate it, share it.

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
![Status](https://img.shields.io/badge/status-MVP-C2571A)

</div>

---

## Features

- **Scale sync over Bluetooth.** Pull every brew the scale has stored, including ones made while your phone wasn't connected.
- **Brew log.** Dose, yield, ratio, time and flow for each brew, plus grind, rating, notes, bag, recipe and gear.
- **Swipe to manage.** Swipe right to favourite, left to archive, left and hold to delete, with undo. Filter and sort the list.
- **Stats.** Streaks, brews per day or week, per-method averages, and how many days of beans you have left.
- **Share cards.** Turn a brew or your stats into an image, in four colour ways.
- **Bean scanning.** Photograph a bag and on-device OCR fills in the roaster, origin, process and more. The photo is kept with the bag.
- **Bag tracking.** Enter a bag's weight and a little bag icon empties as you brew from it.
- **Gear.** Save your espresso machines, grinders, brewers and tools, and set defaults for new brews.
- **Recipes.** Built-in and custom recipes with a pour plan chart, shared as a text or `curdle://` link.
- **Themes.** Light, dark or system, with Material You, Synthwave, Retro, Pokedex and PixelArt.
- **Private by design.** Your data stays on your phone. There is no account and no cloud.

## Good to know

The Lumicurve doesn't stream live weight. It keeps an on-board log of settled weights and brews, and Curdle
reads that log. So brews can't be replayed as a curve, and the **dose is estimated** from the log (flagged
"est." and editable). Syncing may clear the scale's log and sets its clock; Curdle saves the raw log before
parsing. Sync from one phone only.

Unofficial, and not affiliated with MAVO or Lefu. The protocol is community reverse-engineered, and I have only
tested sync on one scale.

## Build

```sh
ANDROID_HOME=/path/to/sdk gradle :app:assembleDebug     # JDK 17+
gradle :app:testDebugUnitTest
```

The debug APK lands in `app/build/outputs/apk/debug/`. Debug builds include a **Debug** tab for inspecting the raw scale log.
On arm64 Linux, set `android.aapt2FromMavenOverride` to an emulated x86-64 aapt2.

## Credits

Protocol and log format: [mghdevfun/mavo-brew-data](https://github.com/mghdevfun/mavo-brew-data) (MIT). `LumicurveLog.kt` is a
Kotlin port of its parser. Protocol write-up: [Beanconqueror #1198](https://github.com/graphefruit/Beanconqueror/issues/1198).
Inspired by Curvelog on iOS. See `THIRD_PARTY_NOTICES.md`.
