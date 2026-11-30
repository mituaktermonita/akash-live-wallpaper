package com.mitu.akash.akash

import android.content.Context
import android.content.SharedPreferences

/** Shared settings file used by both Flutter (via MethodChannel) and the wallpaper engine. */
object SettingsStore {
    const val PREF_NAME = "akash_settings"

    const val KEY_LATITUDE = "latitude"
    const val KEY_LONGITUDE = "longitude"
    const val KEY_LOCATION_NAME = "locationName"
    const val KEY_SHOW_STARS = "showStars"
    const val KEY_SHOW_PLANETS = "showPlanets"
    const val KEY_SHOW_MOON = "showMoon"
    const val KEY_PARALLAX = "parallaxEnabled"
    const val KEY_SIMULATED_TIME = "simulatedTimeEnabled"
    const val KEY_SIMULATED_TIME_MILLIS = "simulatedTimeUtcMillis"
    const val KEY_UPDATE_SECONDS = "updateIntervalSeconds"

    private const val DEFAULT_LATITUDE = 23.8103
    private const val DEFAULT_LONGITUDE = 90.4125
    private const val DEFAULT_UPDATE_SECONDS = 60

    fun preferences(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun read(context: Context): Map<String, Any?> {
        val p = preferences(context)
        return mapOf(
            KEY_LATITUDE to p.getFloat(KEY_LATITUDE, DEFAULT_LATITUDE.toFloat()).toDouble(),
            KEY_LONGITUDE to p.getFloat(KEY_LONGITUDE, DEFAULT_LONGITUDE.toFloat()).toDouble(),
            KEY_LOCATION_NAME to (p.getString(KEY_LOCATION_NAME, null) ?: "Dhaka, Bangladesh"),
            KEY_SHOW_STARS to p.getBoolean(KEY_SHOW_STARS, true),
            KEY_SHOW_PLANETS to p.getBoolean(KEY_SHOW_PLANETS, true),
            KEY_SHOW_MOON to p.getBoolean(KEY_SHOW_MOON, true),
            KEY_PARALLAX to p.getBoolean(KEY_PARALLAX, true),
            KEY_SIMULATED_TIME to p.getBoolean(KEY_SIMULATED_TIME, false),
            KEY_SIMULATED_TIME_MILLIS to p.getLong(KEY_SIMULATED_TIME_MILLIS, System.currentTimeMillis()),
            KEY_UPDATE_SECONDS to p.getInt(KEY_UPDATE_SECONDS, DEFAULT_UPDATE_SECONDS)
        )
    }

    /** Accepts values coming from Dart (Int, Long, Double, String, Boolean). */
    @Suppress("UNCHECKED_CAST")
    fun save(context: Context, values: Map<*, *>) {
        val editor = preferences(context).edit()
        for ((rawKey, rawValue) in values) {
            val key = rawKey as? String ?: continue
            when {
                rawValue == null -> editor.remove(key)
                rawValue is Boolean -> editor.putBoolean(key, rawValue)
                rawValue is String -> editor.putString(key, rawValue)
                rawValue is Int -> editor.putInt(key, rawValue)
                rawValue is Long -> editor.putLong(key, rawValue)
                rawValue is Float -> editor.putFloat(key, rawValue)
                rawValue is Double -> editor.putFloat(key, rawValue.toFloat())
                else -> editor.putString(key, rawValue.toString())
            }
        }
        editor.apply()
    }
}
