package com.mitu.akash.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

/**
 * Checks our Kotlin sky math against the pinned astronomy-engine 2.1.19
 * reference vectors produced for Akash (altitude includes "normal" refraction,
 * azimuth is clockwise from true north).
 */
class SkyMathVectorTest {
    companion object {
        private const val TOLERANCE_DEGREES = 0.6

        val vectors: Map<String, Any?> by lazy {
            val fromRepository = File(System.getProperty("user.dir"), "../../test_vectors.json")
            val text = if (fromRepository.isFile) {
                fromRepository.readText()
            } else {
                SkyMathVectorTest::class.java.getResourceAsStream("/test_vectors.json")
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }
            assertNotNull("test_vectors.json must be available", text)
            JsonLite.objectOf(JsonLite.parse(text!!))
        }

        private fun number(value: Any?): Double = JsonLite.number(value)
            ?: throw AssertionError("Expected a number, got $value")
    }

    @Test
    fun vectorFileHasExpectedShape() {
        assertTrue(JsonLite.arrayOf(vectors["horizon_vectors"]).isNotEmpty())
        assertEquals(1, number(vectors["schema_version"]).toInt())
        assertFalse(JsonLite.arrayOf(vectors["bodies"]).isEmpty())
    }

    @Test
    fun sunAltitudeAndAzimuthMatchReferenceVectors() {
        verifyBody("Sun")
    }

    @Test
    fun moonAltitudeAndAzimuthMatchReferenceVectors() {
        verifyBody("Moon")
    }

    private fun verifyBody(body: String) {
        var checked = 0
        for (raw in JsonLite.arrayOf(vectors["horizon_vectors"])) {
            val vector = JsonLite.objectOf(raw)
            val id = vector["id"] as? String ?: "unknown"
            val observer = JsonLite.objectOf(vector["observer"])
            val latitude = number(observer["latitude_deg"])
            val longitude = number(observer["longitude_deg"])
            val height = number(observer["height_m"])
            val utcMillis = Instant.parse(vector["date_utc"] as String).toEpochMilli()
            val jd = SkyMath.julianDate(utcMillis)

            val expected = JsonLite.objectOf(
                JsonLite.objectOf(vector["positions"])[body]
            )
            val horizontal = when (body) {
                "Sun" -> SkyMath.observedHorizontal(jd, latitude, longitude, height, SkyMath.sun(jd), 1.0)
                "Moon" -> {
                    val state = SkyMath.moonState(jd)
                    SkyMath.observedHorizontal(
                        jd, latitude, longitude, height, state.equatorial, state.distanceAu
                    )
                }
                else -> throw AssertionError("Unexpected body $body")
            }

            assertEquals(
                "$id $body altitude", number(expected["altitude_deg"]),
                horizontal.altitude, TOLERANCE_DEGREES
            )
            val azimuthDelta = wrapDelta(horizontal.azimuth, number(expected["azimuth_deg"]))
            assertEquals("$id $body azimuth", 0.0, azimuthDelta, TOLERANCE_DEGREES)
            checked++
        }
        assertEquals("Checked every horizon vector for $body", 5, checked)
    }

    private fun wrapDelta(a: Double, b: Double): Double {
        var delta = (a - b) % 360.0
        if (delta > 180.0) delta -= 360.0
        if (delta < -180.0) delta += 360.0
        return delta
    }
}
