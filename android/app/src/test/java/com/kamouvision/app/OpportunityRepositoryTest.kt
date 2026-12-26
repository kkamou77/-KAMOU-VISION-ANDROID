package com.kamouvision.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
    fun parsesOptionalStructuredLocationAndUserPublisherFields() {
        val listing = item()
            .put("country_code", "sn")
            .put("region", "Dakar")
            .put("city", "Dakar")
            .put("commune", "Médina")
            .put("latitude", 14.675)
            .put("longitude", -17.438)
            .put("author_type", "USER")
            .put("author_name", "Vendeur")
            .put("owner_id", "member-42")

        val parsed = OpportunityRepository.parse(feed(listing)).items.single()
        assertEquals("SN", parsed.countryCode)
        assertEquals("Dakar", parsed.region)
        assertEquals("Dakar", parsed.city)
        assertEquals("Médina", parsed.commune)
        assertEquals(14.675, parsed.latitude!!, 0.000001)
        assertEquals(-17.438, parsed.longitude!!, 0.000001)
        assertEquals("USER", parsed.authorType)
        assertEquals("Vendeur", parsed.authorName)
        assertEquals("member-42", parsed.ownerId)
    }

    @Test
    fun oldFeedWithoutStructuredLocationRemainsCompatible() {
        val parsed = OpportunityRepository.parse(feed(item())).items.single()
        assertEquals("", parsed.countryCode)
        assertEquals("", parsed.city)
        assertEquals(null, parsed.latitude)
        assertEquals("INSTITUTIONAL", parsed.authorType)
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
