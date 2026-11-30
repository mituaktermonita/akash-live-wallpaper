package com.mitu.akash.akash

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.Shader
import com.mitu.akash.engine.SkyMath
import com.mitu.akash.engine.Star
import com.mitu.akash.engine.StarCatalog
import kotlin.math.*

/** Canvas renderer for the Akash live wallpaper. Pure drawing, no Android lifecycle logic. */
class WallpaperRenderer(context: Context) {
    data class Config(
        val latitude: Double = 23.8103,
        val longitude: Double = 90.4125,
        val showStars: Boolean = true,
        val showPlanets: Boolean = true,
        val showMoon: Boolean = true,
        val parallaxEnabled: Boolean = true,
        val tiltX: Float = 0f,
        val tiltY: Float = 0f
    )

    private data class Vec(val x: Double, val y: Double, val z: Double)

    private val stars: List<Star> = try {
        context.assets.open("stars.json").use { StarCatalog.load(it) }
    } catch (_: Exception) {
        StarCatalog.load(null)
    }

    private val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val planetPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val moonDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 58, 66, 84)
    }
    private val moonLitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(245, 240, 236, 214)
    }
    private val groundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 180, 200, 230)
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }

    fun draw(canvas: Canvas, width: Int, height: Int, timeMillis: Long, config: Config) {
        if (width <= 0 || height <= 0) return
        val jd = SkyMath.julianDate(timeMillis)
        val sunEq = SkyMath.sun(jd)
        val sunAlt = SkyMath.observedHorizontal(
            jd, config.latitude, config.longitude, 0.0, sunEq, 1.0
        ).altitude

        drawSky(canvas, width, height, sunAlt)

        val starAlpha = (( -2.0 - sunAlt) / 8.0).coerceIn(0.0, 1.0)
        if (config.showStars && starAlpha > 0.01f) {
            drawStars(canvas, width, height, jd, config, starAlpha)
        }

        if (config.showPlanets) drawPlanets(canvas, width, height, jd, config)
        if (config.showMoon) drawMoon(canvas, width, height, jd, config)
        drawSun(canvas, width, height, jd, config, sunEq)
        drawGround(canvas, width, height, config)
    }

    private fun drawSky(canvas: Canvas, width: Int, height: Int, sunAlt: Double) {
        val (top, bottom) = skyColors(sunAlt)
        skyPaint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), skyPaint)
    }

    /** Interpolated twilight / day / night gradient, keyed on the sun's altitude. */
    private fun skyColors(sunAlt: Double): Pair<Int, Int> {
        data class Stop(val altitude: Double, val top: Int, val bottom: Int)
        val stops = listOf(
            Stop(-18.0, Color.rgb(2, 6, 23), Color.rgb(9, 25, 51)),
            Stop(-6.0, Color.rgb(16, 27, 56), Color.rgb(74, 49, 91)),
            Stop(0.0, Color.rgb(43, 58, 103), Color.rgb(224, 122, 95)),
            Stop(6.0, Color.rgb(47, 127, 209), Color.rgb(191, 227, 255))
        )
        if (sunAlt <= stops.first().altitude) return stops.first().top to stops.first().bottom
        if (sunAlt >= stops.last().altitude) return stops.last().top to stops.last().bottom
        for (i in 0 until stops.size - 1) {
            val a = stops[i]
            val b = stops[i + 1]
            if (sunAlt <= b.altitude) {
                val t = ((sunAlt - a.altitude) / (b.altitude - a.altitude)).toFloat()
                return mix(a.top, b.top, t) to mix(a.bottom, b.bottom, t)
            }
        }
        return stops.last().top to stops.last().bottom
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val c = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * c).roundToInt().coerceIn(0, 255),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * c).roundToInt().coerceIn(0, 255),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * c).roundToInt().coerceIn(0, 255)
        )
    }

    private fun drawStars(
        canvas: Canvas, width: Int, height: Int, jd: Double, config: Config, alpha: Double
    ) {
        val (dx, dy) = parallax(config, 0.6f)
        for (star in stars) {
            if (star.mag > 7.0) continue
            val h = SkyMath.horizontal(jd, config.latitude, config.longitude, SkyMath.Equatorial(star.ra, star.dec))
            if (h.altitude <= 0.0) continue
            val p = project(h.altitude, h.azimuth, width, height, config, dx, dy)
            if (p.x !in 0f..width.toFloat() || p.y !in 0f..height.toFloat()) continue
            val brightness = ((7.0 - star.mag) / 8.0).coerceIn(0.12, 1.0) * alpha
            val a = (brightness * 255).roundToInt().coerceIn(0, 255)
            starPaint.color = Color.argb(a, 235, 242, 255)
            val radius = (2.6 - star.mag * 0.19).coerceIn(0.7, 2.6).toFloat() *
                    min(width, height) / 1080f
            canvas.drawCircle(p.x, p.y, max(0.8f, radius), starPaint)
        }
    }

    private val planetColors = mapOf(
        "mercury" to Color.rgb(190, 190, 180),
        "venus" to Color.rgb(255, 232, 176),
        "mars" to Color.rgb(226, 128, 92),
        "jupiter" to Color.rgb(226, 198, 154),
        "saturn" to Color.rgb(232, 214, 168)
    )

    private fun drawPlanets(canvas: Canvas, width: Int, height: Int, jd: Double, config: Config) {
        val (dx, dy) = parallax(config, 1f)
        val scale = min(width, height) / 1080f
        for ((name, color) in planetColors) {
            val eq = SkyMath.planet(name, jd) ?: continue
            val h = SkyMath.observedHorizontal(jd, config.latitude, config.longitude, 0.0, eq, 1.0)
            if (h.altitude <= 0.0) continue
            val p = project(h.altitude, h.azimuth, width, height, config, dx, dy)
            if (p.x !in 0f..width.toFloat() || p.y !in 0f..height.toFloat()) continue
            planetPaint.color = color
            planetPaint.alpha = 235
            canvas.drawCircle(p.x, p.y, 3.4f * scale, planetPaint)
        }
    }

    private fun drawSun(
        canvas: Canvas, width: Int, height: Int, jd: Double, config: Config,
        sunEq: SkyMath.Equatorial
    ) {
        val (dx, dy) = parallax(config, 1f)
        val h = SkyMath.observedHorizontal(jd, config.latitude, config.longitude, 0.0, sunEq, 1.0)
        if (h.altitude < -2.0) return
        val p = project(h.altitude, h.azimuth, width, height, config, dx, dy)
        val scale = min(width, height) / 1080f
        val r = 18f * scale
        glowPaint.shader = RadialGradient(
            p.x, p.y, r * 0.4f, p.x, p.y, r * 5f,
            longArrayOf(Color.pack(Color.argb(150, 255, 226, 150)), Color.pack(Color.argb(0, 255, 200, 120))),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(p.x, p.y, r * 5f, glowPaint)
        bodyPaint.color = Color.rgb(255, 246, 214)
        canvas.drawCircle(p.x, p.y, r, bodyPaint)
    }

    private fun drawMoon(canvas: Canvas, width: Int, height: Int, jd: Double, config: Config) {
        val (dx, dy) = parallax(config, 1.15f)
        val state = SkyMath.moonState(jd)
        val h = SkyMath.observedHorizontal(
            jd, config.latitude, config.longitude, 0.0, state.equatorial, state.distanceAu
        )
        if (h.altitude < -1.0) return
        val p = project(h.altitude, h.azimuth, width, height, config, dx, dy)
        val scale = min(width, height) / 1080f
        val r = 14f * scale
        glowPaint.shader = RadialGradient(
            p.x, p.y, r * 0.5f, p.x, p.y, r * 4f,
            longArrayOf(Color.pack(Color.argb(90, 210, 225, 255)), Color.pack(Color.argb(0, 180, 200, 255))),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(p.x, p.y, r * 4f, glowPaint)
        canvas.drawCircle(p.x, p.y, r, moonDarkPaint)

        val info = SkyMath.moonInfo(jd)
        val illuminated = info.illuminated.coerceIn(0.0, 1.0)
        val sign = if (info.waxing) 1.0 else -1.0
        val path = Path()
        val steps = 48
        for (i in 0..steps) {
            val y = -r + 2 * r * i / steps
            val half = sqrt(max(0.0, (r * r - y * y).toDouble())).toFloat()
            val x = (sign * half * (1 - 2 * illuminated)).toFloat()
            if (i == 0) path.moveTo(p.x + x, p.y + y.toFloat()) else path.lineTo(p.x + x, p.y + y.toFloat())
        }
        for (i in steps downTo 0) {
            val y = -r + 2 * r * i / steps
            val half = sqrt(max(0.0, (r * r - y * y).toDouble())).toFloat()
            val x = (sign * half).toFloat()
            path.lineTo(p.x + x, p.y + y.toFloat())
        }
        path.close()
        canvas.drawPath(path, moonLitPaint)
    }

    private fun drawGround(canvas: Canvas, width: Int, height: Int, config: Config) {
        val path = Path()
        var started = false
        var az = 0.0
        while (az <= 360.0) {
            val p = project(0.0, az, width, height, config, 0f, 0f)
            if (!started) {
                path.moveTo(p.x, p.y)
                started = true
            } else path.lineTo(p.x, p.y)
            az += 4.0
        }
        path.lineTo(width.toFloat(), height.toFloat())
        path.lineTo(0f, height.toFloat())
        path.close()
        groundPaint.shader = LinearGradient(
            0f, height * 0.5f, 0f, height.toFloat(),
            Color.rgb(9, 17, 32), Color.rgb(2, 5, 12), Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, groundPaint)

        val horizon = Path()
        az = 0.0
        while (az <= 360.0) {
            val p = project(0.0, az, width, height, config, 0f, 0f)
            if (az == 0.0) horizon.moveTo(p.x, p.y) else horizon.lineTo(p.x, p.y)
            az += 4.0
        }
        canvas.drawPath(horizon, horizonPaint)
    }

    private fun parallax(config: Config, depth: Float): Pair<Float, Float> =
        if (config.parallaxEnabled) {
            Pair(config.tiltX * 26f * depth, config.tiltY * 18f * depth)
        } else 0f to 0f

    private fun project(
        altitude: Double, azimuth: Double, width: Int, height: Int,
        config: Config, dx: Float, dy: Float
    ): PointF {
        val centerAz = if (config.latitude >= 0.0) 180.0 else 0.0
        val centerAlt = 25.0
        val ca = cos(Math.toRadians(centerAlt))
        val sa = sin(Math.toRadians(centerAlt))
        val cAz = Math.toRadians(centerAz)
        val c = Vec(cos(cAz) * ca, sin(cAz) * ca, sa)
        // right = up x forward, up = forward x right (ENU basis: x=north, y=east, z=up)
        val rRaw = Vec(-c.y, c.x, 0.0)
        val rLen = sqrt(rRaw.x * rRaw.x + rRaw.y * rRaw.y)
        val r = Vec(rRaw.x / rLen, rRaw.y / rLen, 0.0)
        val u = Vec(
            c.y * r.z - c.z * r.y,
            c.z * r.x - c.x * r.z,
            c.x * r.y - c.y * r.x
        )

        val alt = Math.toRadians(altitude)
        val az = Math.toRadians(azimuth)
        val v = Vec(cos(alt) * cos(az), cos(alt) * sin(az), sin(alt))
        val x = v.x * r.x + v.y * r.y + v.z * r.z
        val y = v.x * u.x + v.y * u.y + v.z * u.z
        val z = v.x * c.x + v.y * c.y + v.z * c.z
        val k = 1.0 / (1.0 + z)
        val scale = max(width, height) * 0.72
        return PointF(
            (width * 0.5 + scale * x * k).toFloat() + dx,
            (height * 0.5 - scale * y * k).toFloat() + dy
        )
    }
}
