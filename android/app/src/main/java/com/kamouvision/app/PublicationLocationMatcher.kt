package com.kamouvision.app

import java.text.Normalizer
import java.util.Locale

/** Residence selected by the member; GPS coordinates are optional and never imply background tracking. */
data class UserResidence(
    val countryCode: String = "",
    val country: String = "",
    val region: String = "",
    val city: String = "",
    val commune: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null
)

enum class LocationMatchLevel {
    NONE, COUNTRY, REGION, CITY, COMMUNE
}

object PublicationLocationMatcher {
    // Territoire officiel FODEM : les 19 communes de la Ville de Dakar, pas toute la région.
    private val DAKAR_19_COMMUNES = setOf(
        "dakar plateau", "medina", "gueule tapee fass colobane", "fann point e amitie", "fann amitie point e",
        "grand dakar", "biscuiterie", "hlm", "hann bel air", "sicap liberte",
        "dieuppeul derkle", "grand yoff", "patte d oie", "parcelles assainies",
        "camberene", "yoff", "ngor", "ouakam", "mermoz sacre coeur", "goree"
    )
    /**
     * Match only on explicit structured place names/codes. A free-text address or
     * approximate GPS point is not silently promoted to a commune-level match.
     */
    fun match(publication: Opportunity, residence: UserResidence): LocationMatchLevel {
        val countryCodesConflict = publication.countryCode.isNotBlank() &&
            residence.countryCode.isNotBlank() &&
            !same(publication.countryCode, residence.countryCode)
        val publicationCountry = meaningfulCountry(publication.country)
        val residenceCountry = meaningfulCountry(residence.country)
        val countryNamesConflict = publicationCountry.isNotBlank() &&
            residenceCountry.isNotBlank() &&
            !same(publicationCountry, residenceCountry)
        if (countryCodesConflict || countryNamesConflict) return LocationMatchLevel.NONE

        // A commune/city name is not globally unique: reject conflicting parent areas
        // before matching a lower administrative level.
        val regionsConflict = publication.region.isNotBlank() &&
            residence.region.isNotBlank() && !same(publication.region, residence.region)
        if (regionsConflict) return LocationMatchLevel.NONE

        if (publication.id.startsWith("sn_fodem_dakar:")) {
            if (residence.region.isNotBlank() && !same(residence.region, "Dakar")) {
                return LocationMatchLevel.NONE
            }
            val residentCommune = normalize(residence.commune)
            if (residentCommune.isNotBlank()) {
                return if (residentCommune in DAKAR_19_COMMUNES) LocationMatchLevel.COMMUNE
                else LocationMatchLevel.NONE
            }
            val residentCity = normalize(residence.city)
            if (residentCity in DAKAR_19_COMMUNES) return LocationMatchLevel.COMMUNE
            return if (residentCity == "dakar") LocationMatchLevel.CITY else LocationMatchLevel.NONE
        }

        val citiesConflict = publication.city.isNotBlank() &&
            residence.city.isNotBlank() && !same(publication.city, residence.city)
        if (citiesConflict) return LocationMatchLevel.NONE

        if (same(publication.commune, residence.commune) &&
            publication.commune.isNotBlank() && residence.commune.isNotBlank()
        ) return LocationMatchLevel.COMMUNE

        if (same(publication.city, residence.city) &&
            publication.city.isNotBlank() && residence.city.isNotBlank()
        ) return LocationMatchLevel.CITY

        if (same(publication.region, residence.region) &&
            publication.region.isNotBlank() && residence.region.isNotBlank()
        ) return LocationMatchLevel.REGION

        val sameCountryCode = same(publication.countryCode, residence.countryCode) &&
            publication.countryCode.isNotBlank() && residence.countryCode.isNotBlank()
        val sameCountryName = publicationCountry.isNotBlank() &&
            residenceCountry.isNotBlank() && same(publicationCountry, residenceCountry)
        return if (sameCountryCode || sameCountryName) LocationMatchLevel.COUNTRY
        else LocationMatchLevel.NONE
    }

    /** Return only a complete, finite, in-range structured coordinate pair. */
    fun coordinates(publication: Opportunity): Pair<Double, Double>? {
        val lat = publication.latitude ?: return null
        val lon = publication.longitude ?: return null
        if (!lat.isFinite() || !lon.isFinite() ||
            lat !in -90.0..90.0 || lon !in -180.0..180.0
        ) return null
        return lat to lon
    }

    fun hasValidCoordinates(publication: Opportunity): Boolean =
        coordinates(publication) != null

    /** ISO 3166-1 alpha-2 country code to flag emoji; blank/invalid codes return empty. */
    fun flagEmoji(countryCode: String): String {
        val code = countryCode.trim().uppercase(Locale.ROOT)
        if (!code.matches(Regex("[A-Z]{2}"))) return ""
        return code.map { char ->
            String(Character.toChars(0x1F1E6 + (char.code - 'A'.code)))
        }.joinToString("")
    }

    private fun same(left: String, right: String): Boolean =
        normalize(left).isNotBlank() && normalize(left) == normalize(right)

    private fun meaningfulCountry(value: String): String {
        val normalized = normalize(value)
        return if (normalized in setOf("", "pays non precise", "unknown", "non renseigne")) "" else value
    }

    private fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
    }
}
