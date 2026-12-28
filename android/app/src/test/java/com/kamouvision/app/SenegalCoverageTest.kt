package com.kamouvision.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SenegalCoverageTest {
    @Test
    fun exposesAllFourteenAdministrativeRegions() {
        assertEquals(14, SenegalCoverage.regions.size)
        assertEquals(14, SenegalCoverage.regions.distinct().size)
    }

    @Test
    fun normalizesAccentsAndWhitespace() {
        assertEquals("kedougou", SenegalCoverage.normalize("  Kédougou  "))
        assertEquals("saint-louis", SenegalCoverage.normalize("Saint-Louis"))
    }

    @Test
    fun searchesRegionsWithoutAccentSensitivity() {
        assertEquals(listOf("Kédougou"), SenegalCoverage.searchRegions("kedougou"))
        assertEquals(listOf("Thiès"), SenegalCoverage.searchRegions("thies"))
        assertTrue(SenegalCoverage.searchRegions("ville inexistante").isEmpty())
    }

    @Test
    fun blankSearchReturnsEveryRegion() {
        assertEquals(SenegalCoverage.regions, SenegalCoverage.searchRegions("  "))
    }

    @Test
    fun mapsEveryRegionToItsStableApiCode() {
        assertEquals("DK", SenegalCoverage.regionCode("Dakar"))
        assertEquals("KE", SenegalCoverage.regionCode("Kédougou"))
        assertEquals("TH", SenegalCoverage.regionCode("Thies"))
        assertEquals("ZG", SenegalCoverage.regionCode("Ziguinchor"))
        assertEquals(null, SenegalCoverage.regionCode("Région inconnue"))
    }
}


class SenegalEmployerServiceConfigTest {
    @Test
    fun missingEndpointStaysUnconfigured() {
        org.junit.Assert.assertNull(SenegalEmployerServiceConfig.configuredBase(null))
        org.junit.Assert.assertNull(SenegalEmployerServiceConfig.configuredBase(""))
        org.junit.Assert.assertNull(SenegalEmployerServiceConfig.configuredBase("   "))
    }

    @Test
    fun acceptsOnlyAnExplicitHttpsEmployerEndpoint() {
        assertEquals("https://employers.example.sn", SenegalEmployerServiceConfig.configuredBase(" https://employers.example.sn/ "))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAnInsecureEmployerEndpoint() {
        SenegalEmployerServiceConfig.configuredBase("http://employers.example.sn")
    }
}


class SenegalLocationFreshnessTest {
    @Test
    fun acceptsRecentLastKnownFix() {
        assertTrue(SenegalLocation.isRecentLocationTimestamp(1_000_000L, 1_000_000L + 60_000L))
    }

    @Test
    fun rejectsLastKnownFixOlderThanTwoMinutes() {
        assertFalse(SenegalLocation.isRecentLocationTimestamp(1_000_000L, 1_000_000L + 2 * 60 * 1000L + 1))
    }

    @Test
    fun rejectsFutureTimestampsAndNegativeAgeLimits() {
        assertFalse(SenegalLocation.isRecentLocationTimestamp(2_000_000L, 1_000_000L))
        assertFalse(SenegalLocation.isRecentLocationTimestamp(1_000_000L, 1_000_000L, -1))
    }

    @Test
    fun acceptsKnownAccuracyWithinFiveKilometres() {
        assertTrue(SenegalLocation.isAcceptableAccuracy(750f))
        assertTrue(SenegalLocation.isAcceptableAccuracy(5_000f))
    }

    @Test
    fun rejectsMissingInvalidOrExcessiveAccuracy() {
        assertFalse(SenegalLocation.isAcceptableAccuracy(100f, hasAccuracy = false))
        assertFalse(SenegalLocation.isAcceptableAccuracy(0f))
        assertFalse(SenegalLocation.isAcceptableAccuracy(Float.NaN))
        assertFalse(SenegalLocation.isAcceptableAccuracy(5_001f))
    }
}
