package com.kamouvision.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicationLocationMatcherTest {
    private fun publication(
        id: String = "user-listing-1",
        countryCode: String = "SN",
        country: String = "Sénégal",
        region: String = "Dakar",
        city: String = "Dakar",
        commune: String = "Médina",
        latitude: Double? = 14.675,
        longitude: Double? = -17.438
    ) = Opportunity(
        id = id,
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
    fun fodemMunicipalProgrammesMatchOnlyTheNineteenDakarCityCommunes() {
        val fodem = publication(
            id = "sn_fodem_dakar:funding-1",
            countryCode = "SN",
            country = "Sénégal",
            region = "Dakar",
            city = "Dakar",
            commune = ""
        )
        assertEquals(
            LocationMatchLevel.COMMUNE,
            PublicationLocationMatcher.match(
                fodem,
                UserResidence(countryCode = "SN", country = "Sénégal", region = "Dakar", city = "Grand Yoff")
            )
        )
        assertEquals(
            LocationMatchLevel.CITY,
            PublicationLocationMatcher.match(
                fodem,
                UserResidence(countryCode = "SN", country = "Sénégal", region = "Dakar", city = "Dakar")
            )
        )
        assertEquals(
            LocationMatchLevel.COMMUNE,
            PublicationLocationMatcher.match(
                fodem,
                UserResidence(countryCode = "SN", country = "Sénégal", region = "Dakar", city = "Fann - Amitié - Point E")
            )
        )
        assertEquals(
            LocationMatchLevel.NONE,
            PublicationLocationMatcher.match(
                fodem,
                UserResidence(countryCode = "SN", country = "Sénégal", region = "Dakar", city = "Pikine", commune = "Pikine")
            )
        )
        assertEquals(
            LocationMatchLevel.NONE,
            PublicationLocationMatcher.match(
                fodem,
                UserResidence(countryCode = "SN", country = "Sénégal", region = "Dakar", city = "Dakar", commune = "Pikine")
            )
        )
    }

    @Test
    fun doesNotMatchSameCommuneWhenParentCityOrRegionConflicts() {
        assertEquals(
            LocationMatchLevel.NONE,
            PublicationLocationMatcher.match(
                publication(city = "Thiès"),
                UserResidence(countryCode = "SN", country = "Sénégal", region = "Dakar", city = "Dakar", commune = "Médina")
            )
        )
        assertEquals(
            LocationMatchLevel.NONE,
            PublicationLocationMatcher.match(
                publication(region = "Thiès"),
                UserResidence(countryCode = "SN", country = "Sénégal", region = "Dakar", city = "Dakar", commune = "Médina")
            )
        )
    }

    @Test
    fun fodemDakarDoesNotMatchAnotherRegionEvenIfCityLabelSaysDakar() {
        val fodem = publication(
            id = "sn_fodem_dakar:funding-2",
            countryCode = "SN",
            country = "Sénégal",
            region = "Dakar",
            city = "Dakar",
            commune = ""
        )
        assertEquals(
            LocationMatchLevel.NONE,
            PublicationLocationMatcher.match(
                fodem,
                UserResidence(countryCode = "SN", country = "Sénégal", region = "Thiès", city = "Dakar")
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
    fun returnsOnlyCompleteFiniteInRangeStructuredCoordinates() {
        assertEquals(14.675 to -17.438, PublicationLocationMatcher.coordinates(publication()))
        assertEquals(null, PublicationLocationMatcher.coordinates(publication(longitude = null)))
        assertEquals(null, PublicationLocationMatcher.coordinates(publication(latitude = Double.NaN)))
        assertEquals(null, PublicationLocationMatcher.coordinates(publication(longitude = 181.0)))
    }

    @Test
    fun convertsIsoCountryCodeToFlag() {
        assertEquals("🇸🇳", PublicationLocationMatcher.flagEmoji("sn"))
        assertEquals("", PublicationLocationMatcher.flagEmoji("SEN"))
    }
}
