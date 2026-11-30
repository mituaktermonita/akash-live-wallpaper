package com.mitu.akash.akash

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugins.GeneratedPluginRegistrant

class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        GeneratedPluginRegistrant.registerWith(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "getSettings" -> result.success(SettingsStore.read(this))
                    "saveSettings" -> {
                        val values = call.arguments<Map<*, *>>()
                        if (values == null) {
                            result.error("invalid_args", "Expected a settings map", null)
                        } else {
                            SettingsStore.save(this, values)
                            result.success(SettingsStore.read(this))
                        }
                    }
                    "setWallpaper" -> result.success(launchWallpaperChooser())
                    else -> result.notImplemented()
                }
            }
    }

    /**
     * Ask the system to apply the live wallpaper. Modern launchers accept the
     * direct ACTION_CHANGE_LIVE_WALLPAPER intent; older ones fall back to the
     * system live-wallpaper chooser.
     */
    private fun launchWallpaperChooser(): Boolean {
        val component = ComponentName(this, AkashWallpaperService::class.java)
        val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (canHandle(direct)) {
            return try {
                startActivity(direct)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
        val chooser = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun canHandle(intent: Intent): Boolean =
        packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null

    private companion object {
        const val CHANNEL = "com.mitu.akash/settings"
    }
}
