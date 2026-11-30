# Akash — Live Sky Wallpaper

Akash is an Android live wallpaper that renders the sky above you from your
location and the current time. It is fully offline: no server, no API key, no
network call at runtime. The first release is Android-only (`minSdk 26`).

The Flutter front end handles settings, location permission, a live preview and
the "Set as wallpaper" action. A persistent native Kotlin `WallpaperService`
does the real work: it computes positions itself and paints a Canvas every 60
seconds only while the wallpaper is visible.

## Architecture

```
Flutter (Dart)                     Native (Kotlin)
-------------------------------    -------------------------------------------
Settings UI, permissions          WallpaperService.Engine (persistent)
Live preview (CustomPainter)      SkyMath + SkyRenderer (Canvas)
MethodChannel settings bridge --> SharedPreferences "akash_settings"
Set-as-wallpaper button           ACTION_CHANGE_LIVE_WALLPAPER -> CHOOSER
Dart sky math (preview only)      JUnit tests against test_vectors.json
```

Settings exchanged over `MethodChannel('com.mitu.akash/settings')`:
`latitude`, `longitude`, `useDeviceLocation`, `parallaxEnabled`, `theme`,
`timeOffsetHours` (-12 to +24). The native service reads the same
`SharedPreferences` file directly, so a wallpaper survives app restarts.

## Astronomy

Implemented from first principles, with no astronomy dependency in the app:

* Sun — NOAA low-precision solar position (about 0.01 degree).
* Moon — abridged Meeus lunar theory plus illuminated fraction, waxing state
  and bright-limb angle.
* Planets — JPL approximate Keplerian elements, low precision (~1 degree).
* Local sidereal time and hour angle convert equatorial RA/Dec to altitude and
  azimuth for the observer.
* Colour steps follow solar altitude: day, golden light, civil/nautical/
  astronomical twilight, night, with smooth interpolation between them. Stars
  fade in as the Sun drops below -2 degrees.

Rendering uses a stereographic projection centred at about 25 degrees altitude
so the horizon sits near the bottom of a portrait screen and the whole sky
drifts as the Earth rotates. Optional accelerometer parallax can be disabled.

## Data sources and licensing

* **Stars:** `assets/stars.json` is self-authored. It contains 72 curated
  naked-eye stars (astronomical facts written here) plus deterministic
  procedural stars from seed `0x416B6173`, 6,000 rows total. Regenerate with
  `python3 tools/generate_stars.py`; the SHA-256 is reproducible. The research
  note `research/stars.md` explains why HYG (CC BY-SA) and the Yale Bright Star
  Catalog (unclear commercial licence) were **not** vendored.
* **Reference vectors:** `test_vectors.json` is produced by the MIT-licensed
  `astronomy-engine` npm package, pinned to 2.1.19, via
  `tools/generate_vectors.js`. It is test data only and is never shipped in the
  app. No test compares our formulas with our own output.
* **Icons / thumbnails:** generated from vector XML and mathematical shapes;
  no copyrighted artwork is included. Fonts fall back to the system font.

## Pinned toolchain (read from official sources on 2026-11-30)

| Component | Version |
|---|---|
| Flutter stable | 3.50.1 (Dart 3.14.0) |
| Android Gradle Plugin | 9.3.1 |
| Gradle wrapper | 9.5.0 |
| Kotlin Gradle plugin | 2.4.20 |
| geolocator | 14.1.2 (exact pin) |
| flutter_lints | 6.0.0 (exact pin) |
| JUnit | 4.13.2 |
| JDK | Temurin 17 |

These are the mutually compatible versions reported by Flutter's own template
and the pub.dev / Maven metadata captured in `research/versions.md`.

## Build and verify locally

```bash
flutter pub get
flutter analyze
flutter test
cd android && ./gradlew testDebugUnitTest && ./gradlew assembleDebug
flutter build apk --release --split-per-abi
```

`flutter test` and the Kotlin JUnit suite both read `test_vectors.json` and
check Sun/Moon altitude and azimuth to within 0.6 degrees across Dhaka, Oslo
and Sydney. Known new-moon/full-moon dates and Julian-date checks are covered
by the same reference file.

## CI, signing and releases

`.github/workflows/ci.yml` runs on push, pull request and `workflow_dispatch`:
checkout, JDK 17, cached Flutter 3.50.1, `flutter pub get`, analyze, test,
`./gradlew testDebugUnitTest`, then a split release APK build. All reports and
APKs are uploaded as artifacts. Pushing a `v*` tag attaches the APKs to a
GitHub Release.

Signing uses only GitHub Secrets: `KEYSTORE_BASE64`, `KEY_ALIAS`,
`KEY_PASSWORD`, `STORE_PASSWORD`. When any of them is absent the workflow falls
back to the template debug signing config and still builds. No keystore or
password is ever committed.

## Status

Verified locally: static analysis, Dart tests, Kotlin unit tests, debug and
release APK builds. Not verified in this environment: installation on a real
phone, wallpaper activation through the system picker, and on-device rendering
(no emulator/device is available here). Those three checks remain **UNTESTED**
until run on an Android 8+ device.
