package com.kamouvision.app

import org.junit.Assert.assertEquals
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
    fun rejectsStaleOrFutureGpsFixes() {
        val now = 1_800_000_000_000L
        assertTrue(SenegalLocation.isFreshTimestamp(now, now))
        assertTrue(SenegalLocation.isFreshTimestamp(now - 30L * 60L * 1000L, now))
        assertEquals(false, SenegalLocation.isFreshTimestamp(now - 30L * 60L * 1000L - 1L, now))
        assertEquals(false, SenegalLocation.isFreshTimestamp(now + 1L, now))
    }

    @Test
    fun acceptsFreshGpsFixesWithinConfiguredWindow() {
        val now = 1_800_000_000_000L
        assertTrue(SenegalLocation.isFreshTimestamp(now - 5L * 60L * 1000L, now))
    }

    @Test
    fun approximatePermissionUsesNetworkProviderAndSkipsGpsProvider() {
        assertEquals(
            listOf("network"),
            SenegalLocation.selectProviders(listOf("gps", "network"), finePermission = false)
        )
    }

    @Test
    fun precisePermissionCanUseBothGpsProviders() {
        assertEquals(
            listOf("gps", "network"),
            SenegalLocation.selectProviders(listOf("network", "gps", "gps"), finePermission = true)
        )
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
