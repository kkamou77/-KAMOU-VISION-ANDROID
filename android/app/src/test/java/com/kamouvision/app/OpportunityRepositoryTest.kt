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
    fun parsesStructuredLocationAndAuthorMetadata() {
        val publication = item()
            .put("country_code", "SN")
            .put("region", "Dakar")
            .put("city", "Dakar")
            .put("commune", "Pikine")
            .put("latitude", 14.75)
            .put("longitude", -17.4)
            .put("author_type", "USER")
            .put("author_name", "Membre")
            .put("owner_id", "member-42")
            .put("contact_phone", "+221700000000")
            .put("image_urls", JSONArray().put("https://example.org/photo.jpg").put("http://example.org/unsafe.jpg"))
        val parsed = OpportunityRepository.parse(feed(publication)).items.single()
        assertEquals("SN", parsed.countryCode)
        assertEquals("Dakar", parsed.region)
        assertEquals("Pikine", parsed.commune)
        assertEquals(14.75, parsed.latitude!!, 0.0001)
        assertEquals(-17.4, parsed.longitude!!, 0.0001)
        assertEquals("USER", parsed.authorType)
        assertEquals("Membre", parsed.authorName)
        assertEquals("member-42", parsed.ownerId)
        assertEquals("+221700000000", parsed.contactPhone)
        assertEquals(listOf("https://example.org/photo.jpg"), parsed.imageUrls)
    }

    @Test
    fun malformedOrOutOfRangeCoordinatesAreIgnored() {
        val publication = item()
            .put("latitude", "not-a-number")
            .put("longitude", 200.0)
        val parsed = OpportunityRepository.parse(feed(publication)).items.single()
        assertEquals(null, parsed.latitude)
        assertEquals(null, parsed.longitude)
    }

    @Test
    fun nullableAndLiteralNullMetadataAreNormalized() {
        val publication = item()
            .put("published_at", JSONObject.NULL)
            .put("last_verified_at", JSONObject.NULL)
            .put("review_due_at", "null")
            .put("summary", JSONObject.NULL)
            .put("location", "null")
            .put("collected_at", JSONObject.NULL)
            .put("last_seen_at", "2026-12-29T10:00:00Z")
        val parsed = OpportunityRepository.parse(feed(publication)).items.single()
        assertEquals("", parsed.publishedAt)
        assertEquals("", parsed.lastVerifiedAt)
        assertEquals("", parsed.reviewDueAt)
        assertEquals("", parsed.summary)
        assertEquals("", parsed.location)
        assertEquals("2026-12-29T10:00:00Z", parsed.collectedAt)
    }

    @Test
    fun sparseLiveApiFeedIsNotAcceptedAsThePrimaryCatalogue() {
        val sparse = OpportunityRepository.parse(feed(item()))
        val enriched = OpportunityRepository.parse(feed(item().put("source_name", "Service public de l'emploi")))
        assertEquals(false, OpportunityRepository.hasUsableSourceMetadata(sparse))
        assertEquals(true, OpportunityRepository.hasUsableSourceMetadata(enriched))
    }

    @Test
    fun mergesPaginatedApiResultsWithoutDuplicateIds() {
        val first = feed(item(id = "job-1"), item(id = "job-2")).put("total", 3)
        val second = feed(item(id = "job-2", title = "Doublon"), item(id = "job-3"))
            .put("total", 3)
            .put("generated_at", "2026-12-14T10:01:00Z")
        val merged = OpportunityRepository.mergeApiPages(listOf(first, second))
        val parsed = OpportunityRepository.parse(merged)
        assertEquals(listOf("job-1", "job-2", "job-3"), parsed.items.map { it.id })
        assertEquals("Maçon coffreur", parsed.items[1].title)
        assertEquals(3, merged.optInt("total"))
    }

    @Test
    fun rejectsAnEmptyPageListWhenMergingApiResults() {
        assertThrows(IllegalArgumentException::class.java) {
            OpportunityRepository.mergeApiPages(emptyList())
        }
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
