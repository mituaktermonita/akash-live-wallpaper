package com.mitu.akash.akash

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

/** Native live wallpaper service. The Engine owns rendering and all background work. */
class AkashWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = AkashEngine()

    inner class AkashEngine : Engine() {
        private val renderer = WallpaperRenderer(this@AkashWallpaperService)
        private val thread = HandlerThread("akash-wallpaper").apply { start() }
        private val handler = Handler(thread.looper)

        private var visible = false
        private var surfaceReady = false
        private var intervalMs = 60_000L
        private var tiltX = 0f
        private var tiltY = 0f
        private var targetTiltX = 0f
        private var targetTiltY = 0f
        private var sensorRegistered = false
        private var receiverRegistered = false

        private val sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        private val sensorListener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                targetTiltX = (-event.values[0] / 9.81f).coerceIn(-1f, 1f)
                targetTiltY = (event.values[1] / 9.81f).coerceIn(-1f, 1f)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        private val redrawReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (visible) scheduleDraw()
            }
        }

        private val drawRunnable = object : Runnable {
            override fun run() {
                drawFrame()
                if (visible) handler.postDelayed(this, intervalMs)
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            try {
                this@AkashWallpaperService.registerReceiver(redrawReceiver, filter)
                receiverRegistered = true
            } catch (_: Exception) {
                receiverRegistered = false
            }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder?) {
            super.onSurfaceCreated(holder)
            surfaceReady = true
            if (visible) startDrawing()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder?, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (visible) scheduleDraw()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder?) {
            surfaceReady = false
            stopDrawing()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
                startDrawing()
                registerSensor()
            } else {
                stopDrawing()
                unregisterSensor()
            }
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder?) {
            super.onSurfaceRedrawNeeded(holder)
            scheduleDraw()
        }

        override fun onDestroy() {
            stopDrawing()
            unregisterSensor()
            if (receiverRegistered) {
                try {
                    this@AkashWallpaperService.unregisterReceiver(redrawReceiver)
                } catch (_: Exception) {
                    // Already unregistered by the system.
                }
                receiverRegistered = false
            }
            thread.quitSafely()
            super.onDestroy()
        }

        private fun startDrawing() {
            if (!surfaceReady || !visible) return
            registerSensor()
            scheduleDraw()
        }

        private fun scheduleDraw() {
            handler.removeCallbacks(drawRunnable)
            handler.post(drawRunnable)
        }

        private fun stopDrawing() {
            handler.removeCallbacks(drawRunnable)
        }

        private fun registerSensor() {
            if (sensorRegistered || accelerometer == null || sensorManager == null) return
            try {
                sensorManager.registerEventListener(sensorListener, accelerometer, SensorManager.SENSOR_DELAY_UI)
                sensorRegistered = true
            } catch (_: Exception) {
                sensorRegistered = false
            }
        }

        private fun unregisterSensor() {
            if (!sensorRegistered) return
            try {
                sensorManager?.unregisterEventListener(sensorListener)
            } catch (_: Exception) {
                // Ignore.
            }
            sensorRegistered = false
            targetTiltX = 0f
            targetTiltY = 0f
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            if (!visible || !surfaceReady || !holder.surface.isValid) return
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas() ?: return
                val settings = SettingsStore.read(this@AkashWallpaperService)
                val simulated = settings[SettingsStore.KEY_SIMULATED_TIME] == true
                val timeMillis = if (simulated) {
                    (settings[SettingsStore.KEY_SIMULATED_TIME_MILLIS] as? Long)
                        ?: System.currentTimeMillis()
                } else {
                    System.currentTimeMillis()
                }
                intervalMs = (settings[SettingsStore.KEY_UPDATE_SECONDS] as? Int ?: 60)
                    .coerceIn(1, 3600) * 1000L

                val parallax = settings[SettingsStore.KEY_PARALLAX] == true
                if (parallax && sensorRegistered) {
                    tiltX += (targetTiltX - tiltX) * 0.15f
                    tiltY += (targetTiltY - tiltY) * 0.15f
                } else {
                    tiltX = 0f
                    tiltY = 0f
                }

                val config = WallpaperRenderer.Config(
                    latitude = numberSetting(settings, SettingsStore.KEY_LATITUDE, 23.8103),
                    longitude = numberSetting(settings, SettingsStore.KEY_LONGITUDE, 90.4125),
                    showStars = settings[SettingsStore.KEY_SHOW_STARS] != false,
                    showPlanets = settings[SettingsStore.KEY_SHOW_PLANETS] != false,
                    showMoon = settings[SettingsStore.KEY_SHOW_MOON] != false,
                    parallaxEnabled = parallax,
                    tiltX = tiltX,
                    tiltY = tiltY
                )
                val frame = holder.surfaceFrame
                renderer.draw(canvas, frame.width(), frame.height(), timeMillis, config)
            } finally {
                if (canvas != null) holder.unlockCanvasAndPost(canvas)
            }
        }

        private fun numberSetting(settings: Map<String, Any?>, key: String, fallback: Double): Double =
            when (val value = settings[key]) {
                is Number -> value.toDouble()
                is String -> value.toDoubleOrNull() ?: fallback
                else -> fallback
            }
    }
}
