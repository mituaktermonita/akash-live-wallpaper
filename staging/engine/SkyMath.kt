package com.mitu.akash.engine

import kotlin.math.*

/**
 * Self-contained astronomy math. No third-party libraries.
 * Reference algorithms: NOAA solar position, Meeus low-precision lunar theory,
 * JPL approximate planetary positions, standard sidereal-time conversion.
 */
object SkyMath {
    const val J2000 = 2451545.0

    data class Equatorial(val ra: Double, val dec: Double) // degrees
    data class Horizontal(val altitude: Double, val azimuth: Double) // degrees
    data class MoonInfo(val equatorial: Equatorial, val illuminated: Double,
                        val waxing: Boolean, val brightLimbAngle: Double)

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

    /** Meeus low-precision lunar position (Astronomical Almanac abridged). */
    fun moon(jd: Double): Equatorial {
        val d = jd - J2000
        val n = norm360(125.1228 - 0.0529538083 * d)
        val inclination = 5.1454
        val w = norm360(318.0634 + 0.1643573223 * d)
        val axis = 60.2666
        val ecc = 0.054900
        val m = norm360(115.3654 + 13.0649929509 * d)

        var e = m + ecc * deg(sinD(m)) * (1 + ecc * cosD(m))
        for (i in 0..3) {
            val delta = (m - e + ecc * deg(sin(e))) / (1 - ecc * cos(e))
            e += delta
        }
        val xv = axis * (cos(e) - ecc)
        val yv = axis * sqrt(1 - ecc * ecc) * sin(e)

        val cw = cosD(w); val sw = sinD(w)
        val cn = cosD(n); val sn = sinD(n); val ci = cosD(inclination); val si = sinD(inclination)
        val xecl = xv * (cw * cn - sw * sn * ci) - yv * (sw * cn + cw * sn * ci)
        val yecl = xv * (cw * sn + sw * cn * ci) + yv * (-sw * sn + cw * cn * ci)
        val zecl = xv * (sw * si) + yv * (cw * si)
        val lon = atan2(yecl, xecl)
        val lat = atan2(zecl, sqrt(xecl * xecl + yecl * yecl))
        val eps = rad(obliquity(jd))
        val ra = norm360(deg(atan2(sin(lon) * cos(eps) - tan(lat) * sin(eps), cos(lon))))
        val dec = deg(asin(sin(lat) * cos(eps) + cos(lat) * sin(eps) * sin(lon)))
        return Equatorial(ra, dec)
    }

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

    data class Orbital(val a: Double, val e: Double, val i: Double, val l: Double,
                       val peri: Double, val node: Double,
                       val da: Double, val de: Double, val di: Double,
                       val dl: Double, val dperi: Double, val dnode: Double)

    // J2000 elements and rates per Julian century (JPL approximate positions).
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
        var m = rad(norm360(meanLongitude - peri))
        var eccentric = m
        for (k in 0..7) eccentric = m + e * sin(eccentric)
        val xv = a * (cos(eccentric) - e)
        val yv = a * sqrt(1 - e * e) * sin(eccentric)
        val cw = cos(rad(peri - node)); val sw = sin(rad(peri - node))
        val cn = cos(rad(node)); val sn = sin(rad(node)); val ci = cos(inc); val si = sin(inc)
        return Vector3(
            (cw * cn - sw * sn * ci) * xv + (-sw * cn - cw * sn * ci) * yv,
            (cw * sn + sw * cn * ci) * xv + (-sw * sn + cw * cn * ci) * yv,
            sw * si * xv + cw * si * yv)
    }

    private fun toEquatorial(v: Vector3): Equatorial {
        val eps = rad(23.439291 - 0.00000036 * 0.0) // elements already J2000 mean ecliptic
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

    fun horizontal(jd: Double, latitude: Double, longitude: Double, eq: Equatorial): Horizontal {
        val lst = localSiderealTime(jd, longitude)
        val hourAngle = rad(norm360(lst - eq.ra))
        val dec = rad(eq.dec)
        val phi = rad(latitude)
        val altitude = deg(asin(sin(dec) * sin(phi) + cos(dec) * cos(phi) * cos(hourAngle)))
        val azimuth = norm360(deg(atan2(sin(hourAngle),
            cos(hourAngle) * sin(phi) - tan(dec) * cos(phi))) + 180.0)
        return Horizontal(altitude, azimuth)
    }
}
