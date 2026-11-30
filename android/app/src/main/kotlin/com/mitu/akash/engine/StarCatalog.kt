package com.mitu.akash.engine

import java.io.InputStream

/** A star with J2000 equatorial coordinates and visual magnitude. */
data class Star(val ra: Double, val dec: Double, val mag: Double, val name: String?)

/**
 * Deterministic star catalogue loader. Reads assets/stars.json when present
 * ({"stars":[{"ra":..,"dec":..,"mag":..,"name":..}]}) and otherwise uses a
 * self-authored list of bright naked-eye stars, so the wallpaper is never blank.
 */
object StarCatalog {
    val FALLBACK: List<Star> = listOf(
        Star(101.287, -16.716, -1.46, "Sirius"),
        Star(95.988, -52.696, -0.72, "Canopus"),
        Star(213.915, 19.182, -0.05, "Arcturus"),
        Star(279.234, 38.784, 0.03, "Vega"),
        Star(79.172, 45.998, 0.08, "Capella"),
        Star(78.634, -8.202, 0.13, "Rigel"),
        Star(114.825, 5.225, 0.34, "Procyon"),
        Star(24.429, -57.237, 0.46, "Achernar"),
        Star(88.793, 7.407, 0.50, "Betelgeuse"),
        Star(210.956, -60.373, 0.61, "Hadar"),
        Star(297.696, 8.868, 0.77, "Altair"),
        Star(186.650, -63.099, 0.77, "Acrux"),
        Star(68.980, 16.509, 0.85, "Aldebaran"),
        Star(201.298, -11.161, 0.97, "Spica"),
        Star(247.352, -26.432, 1.09, "Antares"),
        Star(116.329, 28.026, 1.14, "Pollux"),
        Star(344.413, -29.622, 1.16, "Fomalhaut"),
        Star(310.358, 45.280, 1.25, "Deneb"),
        Star(191.930, -59.689, 1.25, "Mimosa"),
        Star(152.093, 11.967, 1.35, "Regulus"),
        Star(104.656, -28.972, 1.50, "Adhara"),
        Star(113.650, 31.888, 1.58, "Castor"),
        Star(263.402, -37.104, 1.62, "Shaula"),
        Star(187.791, -57.113, 1.63, "Gacrux"),
        Star(81.283, 6.350, 1.64, "Bellatrix"),
        Star(81.573, 28.608, 1.65, "Elnath"),
        Star(138.300, -69.717, 1.68, "Miaplacidus"),
        Star(84.053, -1.202, 1.69, "Alnilam"),
        Star(332.061, -46.961, 1.74, "Alnair"),
        Star(193.507, 55.960, 1.77, "Alioth"),
        Star(165.932, 61.751, 1.79, "Dubhe"),
        Star(51.081, 49.861, 1.79, "Mirfak"),
        Star(206.885, 49.313, 1.86, "Alkaid"),
        Star(296.234, -42.998, 1.86, "Sargas"),
        Star(306.412, -56.735, 1.94, "Peacock"),
        Star(37.954, 89.264, 1.98, "Polaris"),
        Star(93.580, -17.956, 1.98, "Mirzam"),
        Star(141.897, -8.659, 1.98, "Alphard"),
        Star(31.793, 23.462, 2.00, "Hamal"),
        Star(276.043, -34.384, 1.85, "Kaus Australis")
    )

    /** Load from an asset stream if possible, with graceful fallback. */
    fun load(stream: InputStream?): List<Star> {
        if (stream == null) return FALLBACK
        return try {
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JsonLite.objectOf(JsonLite.parse(text))
            val stars = ArrayList<Star>()
            for (raw in JsonLite.arrayOf(root["stars"])) {
                val row = JsonLite.objectOf(raw)
                val ra = JsonLite.number(row["ra"]) ?: continue
                val dec = JsonLite.number(row["dec"]) ?: continue
                val mag = JsonLite.number(row["mag"]) ?: continue
                val name = row["name"] as? String
                if (ra < 0.0 || ra >= 360.0 || dec < -90.0 || dec > 90.0) continue
                stars.add(Star(ra, dec, mag, name))
            }
            if (stars.isEmpty()) FALLBACK else stars
        } catch (_: Exception) {
            FALLBACK
        }
    }
}
