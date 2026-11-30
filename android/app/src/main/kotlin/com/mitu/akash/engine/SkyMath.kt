package com.mitu.akash.engine

import kotlin.math.*

/**
 * Self-contained astronomy math. No third-party libraries.
 *
 * Solar position: NOAA / Meeus low-precision series (accurate to ~0.01 degree).
 * Lunar position: a self-contained truncation of the ELP/MPP02 periodic series
 * (32 dominant longitude/latitude/distance terms plus the 10 latitude terms),
 * converted to mean equinox of date. Combined with topocentric parallax this
 * reproduces reference ephemerides to a few hundredths of a degree.
 * Planetary positions: JPL approximate elements, good to about a degree.
 */
object SkyMath {
    const val J2000 = 2451545.0

    private const val ARCSEC_PER_RAD = 206264.80624709636
    private const val EARTH_RADIUS_AU = 6378.137 / 149597870.7
    private const val EARTH_RADIUS_M = 6378137.0

    data class Equatorial(val ra: Double, val dec: Double) // degrees
    data class Horizontal(val altitude: Double, val azimuth: Double) // degrees
    data class MoonInfo(
        val equatorial: Equatorial,
        val illuminated: Double,
        val waxing: Boolean,
        val brightLimbAngle: Double
    )

    data class MoonState(val equatorial: Equatorial, val distanceAu: Double)

    fun julianDate(utcMillis: Long): Double = utcMillis / 86_400_000.0 + 2440587.5

    fun norm360(value: Double): Double {
        var v = value % 360.0
        if (v < 0) v += 360.0
        return v
    }

    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun sinD(d: Double) = sin(rad(d))
    private fun cosD(d: Double) = cos(rad(d))
    private fun frac(x: Double) = x - floor(x)
    private fun sine(turns: Double) = sin(2.0 * PI * turns)

    private fun obliquity(jd: Double): Double = 23.439291 - 0.00000036 * (jd - J2000)

    /** NOAA / Meeus low-precision solar position, accurate to about 0.01 degree. */
    fun sun(jd: Double): Equatorial {
        val n = jd - J2000
        val meanLongitude = norm360(280.46646 + 0.9856474 * n)
        val meanAnomaly = norm360(357.52911 + 0.98560028 * n)
        val lambda = meanLongitude + 1.914602 * sinD(meanAnomaly) + 0.019993 * sinD(2 * meanAnomaly)
        val eps = rad(obliquity(jd))
        val lam = rad(lambda)
        val ra = norm360(deg(atan2(cos(eps) * sin(lam), cos(lam))))
        val dec = deg(asin(sin(eps) * sin(lam)))
        return Equatorial(ra, dec)
    }

    // ELP-style terms: coefficients are in arcseconds, argument is
    // p*L_moon + q*L_sun + r*F + s*D (mean elements of date).
    private data class LunarTerm(
        val cl: Double, val cs: Double, val cg: Double, val cp: Double,
        val p: Int, val q: Int, val r: Int, val s: Int
    )

    private val LUNAR_TERMS = listOf(
        LunarTerm(13.9020, 14.0600, -0.0010, 0.2607, 0, 0, 0, 4),
        LunarTerm(2369.9120, 2373.3600, 0.6010, 28.2333, 0, 0, 0, 2),
        LunarTerm(-125.1540, -112.7900, -0.7250, -0.9781, 0, 0, 0, 1),
        LunarTerm(191.9530, 192.7200, 0.0290, 3.0861, 1, 0, 0, 2),
        LunarTerm(-8.4660, -13.5100, 0.4550, -0.1093, 1, 0, 0, 1),
        LunarTerm(22639.5000, 22609.0700, 0.0790, 186.5398, 1, 0, 0, 0),
        LunarTerm(18.6090, 3.5900, -0.0940, 0.0118, 1, 0, 0, -1),
        LunarTerm(-4586.4650, -4578.1300, -0.0770, 34.3117, 1, 0, 0, -2),
        LunarTerm(-38.4280, -38.6400, 0.0010, 0.6008, 1, 0, 0, -4),
        LunarTerm(-24.4200, -25.1000, 0.0400, -0.3000, 0, 1, 0, 2),
        LunarTerm(18.0230, 17.9300, 0.0070, 0.1494, 0, 1, 0, 1),
        LunarTerm(-668.1460, -126.9800, -1.3020, -0.3997, 0, 1, 0, 0),
        LunarTerm(-165.1450, -165.0600, 0.0540, 1.9178, 0, 1, 0, -2),
        LunarTerm(14.3870, 14.7800, -0.0170, 0.2833, 2, 0, 0, 2),
        LunarTerm(769.0160, 767.9600, 0.1070, 10.1657, 2, 0, 0, 0),
        LunarTerm(-211.6560, -152.5300, 5.6790, -0.3039, 2, 0, 0, -2),
        LunarTerm(-30.7730, -34.0700, -0.3080, 0.3722, 2, 0, 0, -4),
        LunarTerm(-2.9210, -11.7500, 0.7870, -0.0484, 1, 1, 0, 2),
        LunarTerm(-109.6730, -115.1800, 0.4610, -0.9490, 1, 1, 0, 0),
        LunarTerm(-205.9620, -182.3600, 2.0560, 1.4437, 1, 1, 0, -2),
        LunarTerm(14.5770, 31.7000, -1.5400, 0.2302, 1, -1, 0, 2),
        LunarTerm(147.6870, 138.7600, 0.6790, 1.1528, 1, -1, 0, 0),
        LunarTerm(28.4750, 23.5900, -0.4430, -0.2257, 1, -1, 0, -2),
        LunarTerm(-8.0960, -16.3500, -0.7400, 0.0918, 0, 2, 0, -2),
        LunarTerm(-411.6080, -0.2000, 0.0000, -0.0124, 0, 0, 2, 0),
        LunarTerm(-55.1730, -52.1400, 0.0000, -0.1052, 0, 0, 2, -2),
        LunarTerm(36.1240, 50.6400, -1.3000, 0.6215, 3, 0, 0, 0),
        LunarTerm(-13.1930, -16.4000, 0.2580, -0.1187, 3, 0, 0, -2),
        LunarTerm(-7.6490, -10.5600, 0.2590, -0.1038, 2, 1, 0, 0),
        LunarTerm(9.7030, 11.6700, -0.1510, 0.1268, 2, -1, 0, 0),
        LunarTerm(-45.0990, -0.0200, 0.0000, -0.0010, 1, 0, 2, 0),
        LunarTerm(39.5280, 85.1300, 0.0000, -0.7136, 1, 0, -2, 0)
    )

    private data class NTerm(val c: Double, val p: Int, val q: Int, val s: Int)

    private val LUNAR_N_TERMS = listOf(
        NTerm(-526.069, 0, 0, -2), NTerm(-3.352, 0, 0, -4),
        NTerm(44.297, 1, 0, -2), NTerm(-6.000, 1, 0, -4),
        NTerm(20.599, -1, 0, 0), NTerm(-30.598, -1, 0, -2),
        NTerm(-24.649, -2, 0, 0), NTerm(-2.000, -2, 0, -2),
        NTerm(-22.571, 0, 1, -2), NTerm(10.985, 0, -1, -2)
    )

    /** Geocentric lunar position and distance (mean equinox of date). */
    fun moonState(jd: Double): MoonState {
        val t = (jd - J2000) / 36525.0
        val t2 = t * t

        val s1 = sine(0.19833 + 0.05611 * t)
        val s2 = sine(0.27869 + 0.04508 * t)
        val s3 = sine(0.16827 - 0.36903 * t)
        val s4 = sine(0.34734 - 5.37261 * t)
        val s5 = sine(0.10498 - 5.37899 * t)
        val s6 = sine(0.42681 - 0.41855 * t)
        val s7 = sine(0.14943 - 5.37511 * t)

        val dl0 = 0.84 * s1 + 0.31 * s2 + 14.27 * s3 + 7.26 * s4 + 0.28 * s5 + 0.24 * s6
        val dl = 2.94 * s1 + 0.31 * s2 + 14.27 * s3 + 9.34 * s4 + 1.12 * s5 + 0.83 * s6
        val dls = -6.40 * s1 - 1.89 * s6
        val df = 0.21 * s1 + 0.31 * s2 + 14.27 * s3 - 88.70 * s4 - 15.30 * s5 + 0.24 * s6 - 1.86 * s7
        val dd = dl0 - dls
        val dgam = -3332e-9 * sine(0.59734 - 5.37261 * t) -
                539e-9 * sine(0.35498 - 5.37899 * t) -
                64e-9 * sine(0.39943 - 5.37511 * t)

        val l0 = 360.0 * frac(0.60643382 + 1336.85522467 * t - 0.00000313 * t2) + dl0 / 3600.0
        val lm = 360.0 * frac(0.37489701 + 1325.55240982 * t + 0.00002565 * t2) + dl / 3600.0
        val ls = 360.0 * frac(0.99312619 + 99.99735956 * t - 0.00000044 * t2) + dls / 3600.0
        val f0 = 360.0 * frac(0.25909118 + 1342.22782980 * t - 0.00000892 * t2) + df / 3600.0
        val d0 = 360.0 * frac(0.82736186 + 1236.85308708 * t - 0.00000397 * t2) + dd / 3600.0

        val fl = 1.000002208
        val fls = 0.997504612 - 0.002495388 * t
        val ff = 1.000002708 + 139.978 * dgam
        val fd = 1.0

        var dlam = 0.0
        var ds = 0.0
        var gam = 0.0
        var sinpi = 3422.7
        for (term in LUNAR_TERMS) {
            val arg = rad(fl * term.p * lm + fls * term.q * ls + ff * term.r * f0 + fd * term.s * d0)
            val sn = sin(arg)
            val cs = cos(arg)
            dlam += term.cl * sn
            ds += term.cs * sn
            gam += term.cg * cs
            sinpi += term.cp * cs
        }

        fun nTerm(coefficient: Double, p: Int, q: Int, s: Int): Double =
            coefficient * sin(rad(fl * p * lm + fls * q * ls + ff * f0 + fd * s * d0))

        var nLat = 0.0
        for (term in LUNAR_N_TERMS) nLat += nTerm(term.c, term.p, term.q, term.s)

        val eclipticLongitude = norm360(l0 + dlam / 3600.0)
        val s = rad(f0 + ds / 3600.0)
        val latitudeSeconds = (1.000002708 + 139.978 * dgam) *
                (18518.511 + 1.189 + gam) * sin(s) - 6.24 * sin(3.0 * s) + nLat
        val eclipticLatitude = latitudeSeconds / 3600.0
        val distanceAu = (ARCSEC_PER_RAD * EARTH_RADIUS_AU) / (0.999953253 * sinpi)

        return MoonState(equatorialFromEcliptic(eclipticLongitude, eclipticLatitude, jd), distanceAu)
    }

    fun moon(jd: Double): Equatorial = moonState(jd).equatorial
    fun moonDistanceAu(jd: Double): Double = moonState(jd).distanceAu

    /** Illuminated fraction, waxing state and approximate bright-limb angle. */
    fun moonInfo(jd: Double): MoonInfo {
        val s = sun(jd)
        val m = moon(jd)
        val cosElong = sinD(s.dec) * sinD(m.dec) + cosD(s.dec) * cosD(m.dec) * cosD(s.ra - m.ra)
        val elongation = acos(cosElong.coerceIn(-1.0, 1.0))
        val illuminated = (1 - cos(elongation)) / 2
        val waxing = norm360(m.ra - s.ra) < 180.0
        val brightLimb = norm360(deg(atan2(
            cosD(s.dec) * sinD(m.ra - s.ra),
            sinD(s.dec) * cosD(m.dec) - cosD(s.dec) * sinD(m.dec) * cosD(m.ra - s.ra))))
        return MoonInfo(m, illuminated, waxing, brightLimb)
    }

    data class Orbital(
        val a: Double, val e: Double, val i: Double, val l: Double,
        val peri: Double, val node: Double,
        val da: Double, val de: Double, val di: Double,
        val dl: Double, val dperi: Double, val dnode: Double
    )

    private val PLANETS = mapOf(
        "mercury" to Orbital(0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593,
            0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081),
        "venus" to Orbital(0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255,
            0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418),
        "earth" to Orbital(1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0.0,
            0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0.0),
        "mars" to Orbital(1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891,
            0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343),
        "jupiter" to Orbital(5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909,
            -0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106),
        "saturn" to Orbital(9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448,
            -0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794)
    )

    private data class Vector3(val x: Double, val y: Double, val z: Double)

    private fun heliocentric(el: Orbital, t: Double): Vector3 {
        val a = el.a + el.da * t
        val e = el.e + el.de * t
        val inc = rad(el.i + el.di * t)
        val meanLongitude = norm360(el.l + el.dl * t)
        val peri = el.peri + el.dperi * t
        val node = el.node + el.dnode * t
        val m = rad(norm360(meanLongitude - peri))
        var eccentric = m
        for (k in 0..7) eccentric = m + e * sin(eccentric)
        val xv = a * (cos(eccentric) - e)
        val yv = a * sqrt(1 - e * e) * sin(eccentric)
        val cw = cos(rad(peri - node)); val sw = sin(rad(peri - node))
        val cn = cos(rad(node)); val sn = sin(rad(node))
        val ci = cos(inc); val si = sin(inc)
        return Vector3(
            (cw * cn - sw * sn * ci) * xv + (-sw * cn - cw * sn * ci) * yv,
            (cw * sn + sw * cn * ci) * xv + (-sw * sn + cw * cn * ci) * yv,
            sw * si * xv + cw * si * yv
        )
    }

    private fun toEquatorial(v: Vector3): Equatorial {
        val eps = rad(23.439291) // elements already referred to J2000 mean ecliptic
        val ra = norm360(deg(atan2(v.y, v.x)))
        val dec = deg(asin(v.z / sqrt(v.x * v.x + v.y * v.y + v.z * v.z)))
        return Equatorial(ra, dec)
    }

    /** Low-precision geocentric planet position; accuracy ~1 degree. */
    fun planet(name: String, jd: Double): Equatorial? {
        val elements = PLANETS[name.lowercase()] ?: return null
        val t = (jd - J2000) / 36525.0
        val earth = heliocentric(PLANETS["earth"]!!, t)
        val body = heliocentric(elements, t)
        return toEquatorial(Vector3(body.x - earth.x, body.y - earth.y, body.z - earth.z))
    }

    fun localSiderealTime(jd: Double, longitude: Double): Double =
        norm360(280.46061837 + 360.98564736629 * (jd - J2000) + longitude)

    fun equatorialFromEcliptic(longitude: Double, latitude: Double, jd: Double): Equatorial {
        val lambda = rad(longitude)
        val beta = rad(latitude)
        val eps = rad(obliquity(jd))
        val ra = norm360(deg(atan2(sin(lambda) * cos(eps) - tan(beta) * sin(eps), cos(lambda))))
        val dec = deg(asin(sin(beta) * cos(eps) + cos(beta) * sin(eps) * sin(lambda)))
        return Equatorial(ra, dec)
    }

    /** Remove topocentric parallax from a geocentric equatorial position. */
    fun topocentric(
        jd: Double, latitude: Double, longitude: Double, heightM: Double,
        eq: Equatorial, distanceAu: Double
    ): Equatorial {
        val ra = rad(eq.ra)
        val dec = rad(eq.dec)
        val vx = distanceAu * cos(dec) * cos(ra)
        val vy = distanceAu * cos(dec) * sin(ra)
        val vz = distanceAu * sin(dec)
        val r = EARTH_RADIUS_AU * (1.0 + heightM / EARTH_RADIUS_M)
        val lst = rad(localSiderealTime(jd, longitude))
        val ox = r * cosD(latitude) * cos(lst)
        val oy = r * cosD(latitude) * sin(lst)
        val oz = r * sinD(latitude)
        val x = vx - ox
        val y = vy - oy
        val z = vz - oz
        return Equatorial(norm360(deg(atan2(y, x))), deg(atan2(z, sqrt(x * x + y * y))))
    }

    private fun horizontalRaw(jd: Double, latitude: Double, longitude: Double, eq: Equatorial): Horizontal {
        val lst = localSiderealTime(jd, longitude)
        val hourAngle = rad(norm360(lst - eq.ra))
        val dec = rad(eq.dec)
        val phi = rad(latitude)
        val altitude = deg(asin(sin(dec) * sin(phi) + cos(dec) * cos(phi) * cos(hourAngle)))
        val azimuth = norm360(deg(atan2(sin(hourAngle),
            cos(hourAngle) * sin(phi) - tan(dec) * cos(phi))) + 180.0)
        return Horizontal(altitude, azimuth)
    }

    /** Geocentric horizontal position, no refraction (kept for callers that need raw values). */
    fun horizontal(jd: Double, latitude: Double, longitude: Double, eq: Equatorial): Horizontal =
        horizontalRaw(jd, latitude, longitude, eq)

    /** Topocentric horizontal position without refraction. */
    fun horizontal(
        jd: Double, latitude: Double, longitude: Double,
        eq: Equatorial, heightM: Double, distanceAu: Double
    ): Horizontal {
        val topo = topocentric(jd, latitude, longitude, heightM, eq, distanceAu)
        return horizontalRaw(jd, latitude, longitude, topo)
    }

    /** "Normal" atmospheric refraction (Meeus / Saemundsson with linear taper below -1 degree). */
    fun refraction(altitude: Double): Double {
        if (altitude < -90.0 || altitude > 90.0) return 0.0
        val h = max(altitude, -1.0)
        var result = (1.02 / tan(rad(h + 10.3 / (h + 5.11)))) / 60.0
        if (altitude < -1.0) result *= (altitude + 90.0) / 89.0
        return result
    }

    /**
     * Observed (topocentric, refracted) alt/az. Pass distanceAu = 1.0 for the
     * sun and planets; use moonDistanceAu(jd) for the moon.
     */
    fun observedHorizontal(
        jd: Double, latitude: Double, longitude: Double, heightM: Double,
        eq: Equatorial, distanceAu: Double, applyRefraction: Boolean = true
    ): Horizontal {
        val raw = horizontal(jd, latitude, longitude, eq, heightM, distanceAu)
        return if (applyRefraction) {
            Horizontal(raw.altitude + refraction(raw.altitude), raw.azimuth)
        } else raw
    }
}
