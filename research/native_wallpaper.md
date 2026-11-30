# Akash — native Android live-wallpaper implementation notes

Scope: the persistent native `WallpaperService` used by the Flutter app, its manifest/XML
registration, the "set as live wallpaper" intent flow, and lifecycle/battery pitfalls.
Target package observed in the repo: `com.mitu.akash.akash` (from
`android/app/build.gradle.kts` and `AndroidManifest.xml`). The current `AndroidManifest.xml`
has **no** `<service>` entry yet — the block in §1 must be added inside `<application>`.

Confidence legend (applies to every claim below):

- `[VERIFIED]` — read directly from a primary doc opened for this note; the inline `[n]`
  marker points to that source in **Sources** at the bottom.
- `[INFERRED]` — engineering conclusion or best practice not stated in the opened docs;
  no citation is attached. Treat as a decision to validate on device.
- `[UNTESTED]` — not executed locally (no emulator/device in this environment).

Primary docs opened this session: `WallpaperService`, `WallpaperService.Engine`,
`WallpaperManager`, `Manifest.permission`, `<uses-feature>`, `WallpaperInfo`. No secondary
tutorial was used as evidence for a `[VERIFIED]` claim.

---

## 1. Manifest registration (`AndroidManifest.xml`)

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <!-- [VERIFIED] Software feature; "the app uses or provides wallpapers that
         include animation". required="true" is the default but is stated explicitly. [4][6] -->
    <uses-feature
        android:name="android.software.live_wallpaper"
        android:required="true" />

    <application ...>

        <service
            android:name=".AkashWallpaperService"
            android:exported="true"
            android:label="@string/akash_wallpaper_label"
            android:icon="@mipmap/ic_launcher"
            android:permission="android.permission.BIND_WALLPAPER">

            <!-- [VERIFIED] Exact value of WallpaperService.SERVICE_INTERFACE.
                 The service "must also require ... BIND_WALLPAPER so that other
                 applications can not abuse it". [2] -->
            <intent-filter>
                <action android:name="android.service.wallpaper.WallpaperService" />
            </intent-filter>

            <!-- [VERIFIED] Exact value of WallpaperService.SERVICE_META_DATA;
                 "must reference an XML resource containing a <wallpaper> tag". [2] -->
            <meta-data
                android:name="android.service.wallpaper"
                android:resource="@xml/wallpaper" />
        </service>

    </application>
</manifest>
```

Supporting facts:

- `BIND_WALLPAPER` is a signature|privileged permission: "Must be required by a
  `WallpaperService`, to ensure that only the system can bind to it." Constant value
  `android.permission.BIND_WALLPAPER`, added in API 8. `[VERIFIED][5]`
- `<uses-feature>` is informational to Android itself; Google Play uses it for
  device filtering, and `android:required="false"` disables that filtering. Because
  Akash cannot function as a wallpaper on a device without live-wallpaper support,
  keep `required="true"`. `[VERIFIED][4]`
- `android:exported="true"` is required so the system/picker can bind to the service
  on API 31+. The label/icon are what the picker shows. `[INFERRED]` — not spelled out
  on the reference pages opened, but standard bound-service behaviour.

Pitfalls:

- Declaring `BIND_WALLPAPER` as a `<uses-permission>` on the *client* app does **not**
  grant it (signature|privileged); it only belongs on the service as
  `android:permission`. `[VERIFIED][5]` + `[INFERRED]` (client cannot obtain it).
- Do not put the `<uses-feature>` element inside `<application>`. `[INFERRED]`
  (manifest structure).
- More than one `Engine` can be alive at once (active wallpaper + picker preview), so
  no state may be held in the `Service` singleton. `[VERIFIED][1][2]`

---

## 2. `res/xml/wallpaper.xml` (picker metadata + thumbnail)

```xml
<?xml version="1.0" encoding="utf-8"?>
<wallpaper xmlns:android="http://schemas.android.com/apk/res/android"
    android:thumbnail="@drawable/akash_wallpaper_thumb"
    android:description="@string/akash_wallpaper_description"
    android:settingsActivity="com.mitu.akash.akash.WallpaperSettingsActivity"
    android:shouldUseDefaultUnfoldTransition="false"
    android:supportsMultipleDisplays="true" />
```

- The `<wallpaper>` root element is mandated by `SERVICE_META_DATA`. `[VERIFIED][2]`
- `WallpaperInfo` exposes `loadThumbnail()`, `loadDescription()`, `getSettingsActivity()`,
  `getComponent()`; the last two optional attributes above are confirmed against
  `R.styleable.Wallpaper_*` on that page: `android:shouldUseDefaultUnfoldTransition`
  (default `true`; when true the Engine receives `onZoomChanged` fold/unfold updates that
  must be rendered manually) and `android:supportsMultipleDisplays` (allows one engine
  per display surface). `[VERIFIED][6]`
- Exact spelling of `android:thumbnail`, `android:description`, and
  `android:settingsActivity` is `[INFERRED]` from the `WallpaperInfo` getter names plus
  the Android sample lineage; the opened reference pages document the getters and the
  styleable element, not those three attribute literals verbatim. They are the canonical
  names but should be confirmed once on a device/picker.
- `settingsActivity` is optional; if present the activity must be exportable so the
  picker can launch it, and the class name is launched with `ACTION_MAIN` plus an
  explicit `ComponentName` built from `getPackageName()`. `[VERIFIED][6]` +
  `[INFERRED]` (exported requirement).
- `thumbnail` must be a real drawable resource (a small static preview image), not a
  runtime-generated handle; it is loaded by the picker, not by `Engine`. `[INFERRED]`

---

## 3. Kotlin service and persistent engine

All `Engine` callbacks run on the app's main thread. `[VERIFIED][1]` Drawing must
therefore happen off the main thread; the skeleton uses one `HandlerThread` per Engine.
`[INFERRED]` (callback docs state the thread requirement but do not prescribe a thread).

```kotlin
package com.mitu.akash.akash

import android.graphics.Canvas
import android.os.Handler
import android.os.HandlerThread
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

class AkashWallpaperService : WallpaperService() {

    // [VERIFIED] onCreateEngine() is abstract and may create multiple concurrent
    // engines (live wallpaper + picker preview). [1][2]
    override fun onCreateEngine(): Engine = AkashEngine()

    inner class AkashEngine : Engine() {

        private val renderThread = HandlerThread("akash-wallpaper").apply { start() }
        private val renderHandler = Handler(renderThread.looper)
        private val lock = Any()

        private var surfaceValid = false
        private var running = false
        private var width = 0
        private var height = 0
        private var xOffset = 0f
        private var yOffset = 0f

        private val tick = object : Runnable {
            override fun run() {
                if (!isRunning()) return
                drawFrame()
                renderHandler.postDelayed(this, FRAME_INTERVAL_MS)
            }
        }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            // [VERIFIED] These are "performance optimizations"; default is to
            // receive offset notifications. [1]
            setOffsetNotificationsEnabled(false) // set true only if parallax is used
            setTouchEventsEnabled(false)          // set true only if needed
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            synchronized(lock) { surfaceValid = true }
            startLoop()
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder, format: Int, width: Int, height: Int
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            synchronized(lock) {
                this.width = width
                this.height = height
            }
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            // [VERIFIED] After onSurfaceDestroyed the surface goes away; never
            // touch the holder from the render thread after this returns. [1]
            synchronized(lock) { surfaceValid = false }
            stopLoop()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            // [VERIFIED] "It is very important that a wallpaper only use CPU while
            // it is visible." isVisible() mirrors this last value. [1]
            if (visible) startLoop() else stopLoop()
        }

        override fun onOffsetsChanged(
            xOffset: Float, yOffset: Float,
            xOffsetStep: Float, yOffsetStep: Float,
            xPixelOffset: Int, yPixelOffset: Int
        ) {
            super.onOffsetsChanged(
                xOffset, yOffset, xOffsetStep, yOffsetStep, xPixelOffset, yPixelOffset
            )
            synchronized(lock) {
                this.xOffset = xOffset
                this.yOffset = yOffset
                // xPixelOffset/yPixelOffset are pixel offsets supplied by the
                // launcher; use them for parallax instead of re-deriving.
            }
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            drawFrame() // [VERIFIED] convenience for surfaceRedrawNeeded [1]
        }

        override fun onDestroy() {
            stopLoop()
            renderThread.quitSafely()
            super.onDestroy() // [VERIFIED] Engine is invalid after this returns [1]
        }

        private fun isRunning(): Boolean =
            synchronized(lock) { running && surfaceValid && isVisible }

        private fun startLoop() {
            synchronized(lock) {
                if (running || !surfaceValid || !isVisible) return
                running = true
            }
            renderHandler.post(tick)
        }

        private fun stopLoop() {
            synchronized(lock) { running = false }
            renderHandler.removeCallbacks(tick)
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            val ready: Boolean
            synchronized(lock) {
                ready = surfaceValid && width > 0 && height > 0
            }
            if (!ready) return
            val canvas: Canvas = holder.lockCanvas() ?: return
            try {
                synchronized(lock) {
                    // [TODO] akashRenderer.draw(canvas, width, height, xOffset, yOffset)
                }
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }

        companion object {
            private const val FRAME_INTERVAL_MS = 33L // ~30 fps cap [INFERRED]
        }
    }
}
```

Lifecycle and rendering rules:

- `onCreate` → `onSurfaceCreated` → `onSurfaceChanged` (possibly many times) →
  `onSurfaceDestroyed` → `onDestroy`. `onVisibilityChanged` can arrive at any point and
  may repeat; gate on `isVisible` rather than assuming edges. `[VERIFIED][1]` + `[INFERRED]`
  (ordering from the callback set documented on the page).
- On `onSurfaceChanged`, teardown/recreate any size-dependent renderer targets before the
  next draw; `lockCanvas()` may return `null` while the surface is being replaced, so
  always handle null. `[INFERRED]`
- `onSurfaceDestroyed` must stop the loop and join/quit the render thread before the
  callback returns; posting work that touches the old holder afterwards will throw
  `IllegalArgumentException`/`SurfaceNotReleased`. `[INFERRED]` (exception type not from
  the opened docs).
- `onOffsetsChanged` gives normalized `xOffset`/`yOffset` plus `xOffsetStep`/`yOffsetStep`
  and pixel offsets; it is driven by `WallpaperManager.setWallpaperOffsets()` and runs on
  the main thread. Call `setOffsetNotificationsEnabled(false)` if the wallpaper does not
  react to scrolling. `[VERIFIED][1][3]`
- `onTouchEvent` is delivered from the *foreground app's* window ("if it is slow you will
  get fewer move events"); keep it disabled unless essential. `[VERIFIED][1]`
- For multi-display, use `getDisplayContext()` (API 29+) for density-correct resources
  instead of the Service context. `[VERIFIED][1]` The repo's `minSdk = flutter.minSdkVersion`
  is not pinned in source, so guard that call with `Build.VERSION.SDK_INT >= 29` unless
  the effective minSdk is already 29+. `[INFERRED]`
- `onApplyWindowInsets` supplies the area generally visible to the user; call it from the
  main thread only. `[VERIFIED][1]`

Screen on/off:

- The current `WallpaperService.Engine` reference lists **no** `onScreenOn()` /
  `onScreenOff()` callbacks. `[VERIFIED]` (absence from the opened API reference).
- Rely on `onVisibilityChanged(boolean)` plus the surface callbacks as the documented
  signal for "only use CPU while visible". If the product needs an explicit screen-on
  signal, register `ACTION_SCREEN_ON` / `ACTION_SCREEN_OFF` dynamically in `onCreate` and
  unregister in `onDestroy`. `[INFERRED]` — not in the docs opened; verify on device,
  because OEM behaviour differs and visibility callbacks may lag screen state.
- `UNTESTED`: real screen-off behaviour on Akash's target devices.

Battery / performance:

- Hard rule from docs: only use CPU while visible. `[VERIFIED][1]`
- `setOffsetNotificationsEnabled(false)` and `setTouchEventsEnabled(false)` when unused
  are documented performance optimizations. `[VERIFIED][1]`
- Cap the frame rate (30 fps skeleton), never hold a `WakeLock`, pause animation/asset
  decoding while hidden, avoid per-frame allocations, and unregister receivers in
  `onDestroy`. `[INFERRED]`
- Avoid continuous network streaming in the Engine; fetch/cache frames outside the draw
  path. `[INFERRED]`

---

## 4. Requesting the live wallpaper from Flutter/Kotlin

```kotlin
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

fun requestAkashLiveWallpaper(context: Context) {
    val component = ComponentName(context, AkashWallpaperService::class.java)

    // [VERIFIED] "Directly launch live wallpaper preview, allowing the user to
    // immediately confirm to switch to a specific live wallpaper. You must specify
    // EXTRA_LIVE_WALLPAPER_COMPONENT with the ComponentName". [3]
    val primary = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // [VERIFIED] ACTION_LIVE_WALLPAPER_CHOOSER "launch[es] an activity for the user
    // to pick the current global live wallpaper". [3]
    val fallback = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    val intent = if (primary.resolveActivity(context.packageManager) != null)
        primary else fallback
    context.startActivity(intent)
}

fun isAkashWallpaperActive(context: Context): Boolean {
    // getComponent() is documented on WallpaperInfo. [VERIFIED][6]
    val info = WallpaperManager.getInstance(context).wallpaperInfo ?: return false
    return info.component?.className == AkashWallpaperService::class.java.name
}
```

- Constant values (from the API reference): `ACTION_CHANGE_LIVE_WALLPAPER =
  "android.service.wallpaper.CHANGE_LIVE_WALLPAPER"`,
  `EXTRA_LIVE_WALLPAPER_COMPONENT =
  "android.service.wallpaper.extra.LIVE_WALLPAPER_COMPONENT"`,
  `ACTION_LIVE_WALLPAPER_CHOOSER =
  "android.service.wallpaper.LIVE_WALLPAPER_CHOOSER"`. `[VERIFIED][3]`
- Both intents are **preview/picker UX**, not a programmatic set: the user still confirms
  the switch. `[VERIFIED][3]`
- `FLAG_ACTIVITY_NEW_TASK`, `resolveActivity()` fallback, and wrapping `startActivity`
  in `try/catch (ActivityNotFoundException)` are `[INFERRED]` (needed when called from a
  Flutter `MethodChannel` with an application context, and on devices where no activity
  handles the primary action).
- `SET_WALLPAPER` exists as a distinct permission. `[VERIFIED][5]` It is not needed for
  this preview flow. `[INFERRED]`
- Flutter wiring: expose a `MethodChannel` name such as `com.mitu.akash.akash/wallpaper`
  with methods `requestLiveWallpaper()` and `isActive()`, calling the two functions
  above on the main thread. `[INFERRED]`

## 5. Quick pitfall checklist

| Pitfall | Rule | Tag |
|---|---|---|
| ANR / jank | All Engine callbacks are main-thread; draw on a HandlerThread | `[VERIFIED][1]` + `[INFERRED]` |
| Battery drain | Stop the loop in `onVisibilityChanged(false)` and `onSurfaceDestroyed` | `[VERIFIED][1]` |
| Infinite loop after destroy | Guard the Runnable with `isRunning()` and `removeCallbacks` | `[INFERRED]` |
| Null canvas | `lockCanvas()` can return null; always null-check | `[INFERRED]` |
| `SurfaceHolder` leak | Never draw after `onSurfaceDestroyed` | `[VERIFIED][1]` |
| Stale parallax | Store offsets from `onOffsetsChanged`; disable notifications if unused | `[VERIFIED][1]` |
| Screen-on handling | No `onScreenOn/Off` in the current API; use visibility + dynamic broadcast | `[VERIFIED]` absence + `[INFERRED]` |
| Picker metadata missing | `<meta-data android:name="android.service.wallpaper">` must point to `@xml/wallpaper` | `[VERIFIED][2]` |
| Unauthorised binding | Require `BIND_WALLPAPER` on the service | `[VERIFIED][2][5]` |
| Play filtering | Declare `android.software.live_wallpaper` as required | `[VERIFIED][4]` |
| Two engines at once | Keep all per-engine state inside `Engine`, never the Service | `[VERIFIED][1][2]` |
| Intent flow | Both actions require user confirmation; add a chooser fallback | `[VERIFIED][3]` + `[INFERRED]` |

## Sources

[1] https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine
[2] https://developer.android.com/reference/android/service/wallpaper/WallpaperService
[3] https://developer.android.com/reference/android/app/WallpaperManager
[4] https://developer.android.com/guide/topics/manifest/uses-feature-element
[5] https://developer.android.com/reference/android/Manifest.permission
[6] https://developer.android.com/reference/android/app/WallpaperInfo
