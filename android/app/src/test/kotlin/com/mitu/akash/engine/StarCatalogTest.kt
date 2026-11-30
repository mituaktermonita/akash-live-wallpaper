package com.mitu.akash.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class StarCatalogTest {
    @Test
    fun hardcodedFallbackIsDeterministicAndValid() {
        val first = StarCatalog.load(null)
        assertEquals(first, StarCatalog.load(null))
        assertTrue(first.size >= 30)
        for (star in first) {
            assertTrue(star.ra in 0.0..<360.0)
            assertTrue(star.dec in -90.0..90.0)
            assertTrue(star.mag <= 3.5)
        }
    }

    @Test
    fun loadsSelfAuthoredAssetFormat() {
        val json = """
            {"stars":[
              {"ra":101.287,"dec":-16.716,"mag":-1.46,"name":"Sirius"},
              {"ra":279.234,"dec":38.784,"mag":0.03,"name":"Vega"},
              {"ra":400.0,"dec":0.0,"mag":1.0,"name":"invalid"}
            ]}
        """.trimIndent()
        val stars = StarCatalog.load(ByteArrayInputStream(json.toByteArray(Charsets.UTF_8)))
        assertEquals(2, stars.size)
        assertEquals("Sirius", stars[0].name)
        assertEquals(101.287, stars[0].ra, 1e-9)
    }

    @Test
    fun missingOrMalformedAssetFallsBackGracefully() {
        val malformed = ByteArrayInputStream("{not json".toByteArray(Charsets.UTF_8))
        assertEquals(StarCatalog.FALLBACK, StarCatalog.load(malformed))
    }
}
