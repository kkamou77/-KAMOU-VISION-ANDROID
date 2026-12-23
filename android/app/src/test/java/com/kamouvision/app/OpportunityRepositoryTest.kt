package com.kamouvision.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OpportunityRepositoryTest {
    private fun item(
        id: String = "job-1",
        title: String = "Maçon coffreur",
        url: String = "https://example.org/jobs/1",
        sourceReferenceUrl: String = ""
    ) = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("employer", "Entreprise BTP")
        .put("country", "France")
        .put("url", url)
        .put("source_reference_url", sourceReferenceUrl)

    private fun feed(vararg items: JSONObject, version: Int = 1) = JSONObject()
        .put("schema_version", version)
        .put("status", "ok")
        .put("generated_at", "2026-12-14T10:00:00Z")
        .put("items", JSONArray(items.toList()))

    @Test
    fun newerFeedCanReplaceOlderCache() {
        assertEquals(
            true,
            OpportunityRepository.isIncomingFeedNotOlder(
                "2026-12-22T10:00:00Z",
                "2026-12-23T10:00:00Z"
            )
        )
    }

    @Test
    fun olderFeedCannotReplaceNewerCache() {
        assertEquals(
            false,
            OpportunityRepository.isIncomingFeedNotOlder(
                "2026-12-23T10:00:00Z",
                "2026-12-22T10:00:00Z"
            )
        )
    }

    @Test
    fun invalidIncomingDateCannotReplaceDatedCache() {
        assertEquals(
            false,
            OpportunityRepository.isIncomingFeedNotOlder(
                "2026-12-23T10:00:00Z",
                "date-invalide"
            )
        )
    }

    @Test
    fun undatedCacheCanBeReplacedByDatedFeed() {
        assertEquals(
            true,
            OpportunityRepository.isIncomingFeedNotOlder(
                "",
                "2026-12-23T10:00:00Z"
            )
        )
    }

    @Test
    fun parsesValidOpportunity() {
        val parsed = OpportunityRepository.parse(feed(item()))
        assertEquals(1, parsed.items.size)
        assertEquals("Maçon coffreur", parsed.items.single().title)
        assertEquals("Entreprise BTP", parsed.items.single().employer)
        assertEquals("France", parsed.items.single().country)
    }

    @Test
    fun nullMetadataIsNormalizedAndCanadaIsInferredFromOfficialSource() {
        val canadianItem = item().apply {
            put("employer", JSONObject.NULL)
            put("country", JSONObject.NULL)
            put("last_verified_at", JSONObject.NULL)
            put("publication_type", "IMMIGRATION")
            put("source_name", "Canada - Immigration, Réfugiés et Citoyenneté Canada (IRCC)")
            put("source_reference_url", "https://www.canada.ca/fr/immigration-refugies-citoyennete/nouvelles/rss.html")
        }
        val parsed = OpportunityRepository.parse(feed(canadianItem)).items.single()
        assertEquals("Employeur non précisé", parsed.employer)
        assertEquals("Canada", parsed.country)
        assertEquals("", parsed.lastVerifiedAt)
        assertEquals("IMMIGRATION", parsed.publicationType)
    }

    @Test
    fun publicationTypeFilterCountsAsActiveFilterAndShowsResetAction() {
        assertTrue(
            OpportunityRepository.hasActiveOpportunityFilters(
                showTrackedOnly = false,
                showFavoritesOnly = false,
                selectedCountryFilter = "",
                selectedContentCategory = "",
                selectedPublicationType = "EMPLOI",
                selectedJobTerms = emptyList(),
                query = ""
            )
        )
    }

    @Test
    fun countryIsNotInferredFromAnUnrelatedTitleMentioningCanada() {
        val unrelatedItem = item().apply {
            put("country", JSONObject.NULL)
            put("title", "Emploi saisonnier en Europe : informations sur le Canada")
            put("source_name", "Portail général de recrutement")
            put("source_reference_url", "https://example.org/news")
        }
        val parsed = OpportunityRepository.parse(feed(unrelatedItem)).items.single()
        assertEquals("Pays non précisé", parsed.country)
    }

    @Test
    fun publicationDatesAreParsedAndMissingDatesSortLast() {
        val newest = OpportunityRepository.publicationInstant("2026-12-23T18:00:00+00:00")
        val older = OpportunityRepository.publicationInstant("2026-10-16T15:02:27+00:00")
        val missing = OpportunityRepository.publicationInstant("null")
        assertTrue(newest.isAfter(older))
        assertTrue(older.isAfter(missing))
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        assertThrows(IllegalArgumentException::class.java) {
            OpportunityRepository.parse(feed(item(), version = 2))
        }
    }

    @Test
    fun rejectsDuplicateOpportunityIds() {
        assertThrows(IllegalArgumentException::class.java) {
            OpportunityRepository.parse(feed(item(), item(title = "Autre offre")))
        }
    }

    @Test
    fun rejectsMissingIdOrTitle() {
        assertThrows(IllegalArgumentException::class.java) {
            OpportunityRepository.parse(feed(item(id = " ")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            OpportunityRepository.parse(feed(item(title = " ")))
        }
    }

    @Test
    fun rejectsInsecureOpportunityAndSourceLinks() {
        assertThrows(IllegalArgumentException::class.java) {
            OpportunityRepository.parse(feed(item(url = "http://example.org/job")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            OpportunityRepository.parse(feed(item(sourceReferenceUrl = "http://example.org/source")))
        }
    }
}
