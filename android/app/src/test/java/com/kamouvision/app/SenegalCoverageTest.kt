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
    fun mapsEveryRegionToItsStableApiCode() {
        assertEquals("DK", SenegalCoverage.regionCode("Dakar"))
        assertEquals("KE", SenegalCoverage.regionCode("Kédougou"))
        assertEquals("TH", SenegalCoverage.regionCode("Thies"))
        assertEquals("ZG", SenegalCoverage.regionCode("Ziguinchor"))
        assertEquals(null, SenegalCoverage.regionCode("Région inconnue"))
    }
    @Test
    fun lastKnownPositionMustBeNoOlderThanTwoMinutesAndNotInTheFuture() {
        val now = 1_000_000L
        assertTrue(SenegalLocation.isFreshLocation(now, now))
        assertTrue(SenegalLocation.isFreshLocation(now - 120_000L, now))
        assertEquals(false, SenegalLocation.isFreshLocation(now - 120_001L, now))
        assertEquals(false, SenegalLocation.isFreshLocation(now + 1L, now))
    }

    @Test
    fun prefersGpsThenNetworkWhenFinePermissionIsGranted() {
        assertEquals(
            listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER),
            SenegalLocation.orderedProviders(
                true,
                setOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER)
            )
        )
    }

    @Test
    fun fallsBackToNetworkWhenGpsIsUnavailable() {
        assertEquals(
            listOf(android.location.LocationManager.NETWORK_PROVIDER),
            SenegalLocation.orderedProviders(
                true,
                setOf(android.location.LocationManager.NETWORK_PROVIDER)
            )
        )
    }

    @Test
    fun coarsePermissionUsesNetworkOnly() {
        assertEquals(
            listOf(android.location.LocationManager.NETWORK_PROVIDER),
            SenegalLocation.orderedProviders(
                false,
                setOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER)
            )
        )
    }

    @Test
    fun noEnabledProviderReturnsEmptyList() {
        assertTrue(SenegalLocation.orderedProviders(true, emptySet()).isEmpty())
    }

}
