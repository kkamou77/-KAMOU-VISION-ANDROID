package com.kamouvision.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicationLocationMatcherTest {
    private fun publication(
        countryCode: String = "SN",
        country: String = "Sénégal",
        region: String = "Dakar",
        city: String = "Dakar",
        commune: String = "Médina",
        latitude: Double? = 14.675,
        longitude: Double? = -17.438
    ) = Opportunity(
        id = "user-listing-1",
        title = "Réfrigérateur à vendre",
        employer = "Utilisateur",
        country = country,
        status = "PUBLISHED",
        url = "https://example.org/listing/1",
        countryCode = countryCode,
        region = region,
        city = city,
        commune = commune,
        latitude = latitude,
        longitude = longitude,
        authorType = "USER"
    )

    @Test
    fun matchesCommuneAndIgnoresCaseAndAccents() {
        val result = PublicationLocationMatcher.match(
            publication(),
            UserResidence(countryCode = "SN", country = "Senegal", city = "DAKAR", commune = "Medina")
        )
        assertEquals(LocationMatchLevel.COMMUNE, result)
    }

    @Test
    fun fallsBackToCityThenRegionThenCountry() {
        assertEquals(
            LocationMatchLevel.CITY,
            PublicationLocationMatcher.match(
                publication(commune = ""),
                UserResidence(countryCode = "SN", city = "Dakar")
            )
        )
        assertEquals(
            LocationMatchLevel.REGION,
            PublicationLocationMatcher.match(
                publication(city = "", commune = ""),
                UserResidence(countryCode = "SN", region = "Dakar")
            )
        )
        assertEquals(
            LocationMatchLevel.COUNTRY,
            PublicationLocationMatcher.match(
                publication(region = "", city = "", commune = ""),
                UserResidence(countryCode = "SN")
            )
        )
    }

    @Test
    fun doesNotMatchSameCityAcrossDifferentCountries() {
        assertEquals(
            LocationMatchLevel.NONE,
            PublicationLocationMatcher.match(
                publication(countryCode = "FR", country = "France"),
                UserResidence(countryCode = "SN", country = "Sénégal", city = "Dakar")
            )
        )
    }

    @Test
    fun doesNotMatchWhenNoStructuredLocationIsAvailable() {
        assertEquals(
            LocationMatchLevel.NONE,
            PublicationLocationMatcher.match(
                publication(countryCode = "", country = "", region = "", city = "", commune = ""),
                UserResidence(countryCode = "SN", country = "Sénégal", region = "Dakar", city = "Dakar")
            )
        )
    }

    @Test
    fun acceptsOnlyCompleteInRangeCoordinates() {
        assertTrue(PublicationLocationMatcher.hasValidCoordinates(publication()))
        assertFalse(PublicationLocationMatcher.hasValidCoordinates(publication(longitude = null)))
        assertFalse(PublicationLocationMatcher.hasValidCoordinates(publication(latitude = 95.0)))
    }

    @Test
    fun convertsIsoCountryCodeToFlag() {
        assertEquals("🇸🇳", PublicationLocationMatcher.flagEmoji("sn"))
        assertEquals("", PublicationLocationMatcher.flagEmoji("SEN"))
    }
}
