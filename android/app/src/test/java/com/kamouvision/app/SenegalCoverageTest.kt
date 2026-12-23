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
}

    @Test
    fun locationUsesEveryEnabledProvider() {
        assertEquals(
            listOf("network", "gps"),
            SenegalLocation.providerCandidates(networkEnabled = true, gpsEnabled = true)
                .map { if (it == android.location.LocationManager.NETWORK_PROVIDER) "network" else "gps" }
        )
    }

    @Test
    fun locationFallsBackToGpsWhenNetworkProviderIsDisabled() {
        assertEquals(
            listOf(android.location.LocationManager.GPS_PROVIDER),
            SenegalLocation.providerCandidates(networkEnabled = false, gpsEnabled = true)
        )
    }

    @Test
    fun locationHasNoProviderWhenBothAreDisabled() {
        assertTrue(SenegalLocation.providerCandidates(networkEnabled = false, gpsEnabled = false).isEmpty())
    }
}
