package com.kamouvision.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class OpportunityMatcherTest {
    private fun opportunity(
        id: String = "job-1",
        title: String = "Maçon coffreur",
        employer: String = "Entreprise BTP",
        country: String = "France",
        url: String = "https://example.org/jobs/1",
        summary: String = "Béton armé et ferraillage"
    ) = Opportunity(
        id = id,
        title = title,
        employer = employer,
        country = country,
        status = "A_VERIFIER",
        url = url,
        summary = summary
    )

    @Test
    fun normalizesAccentsAndPunctuation() {
        assertEquals("macon coffreur ferraillage", OpportunityMatcher.normalize("Maçon—COFFREUR, ferraillage!"))
    }

    @Test
    fun returnsNullWhenProfileHasNoUsableCriteria() {
        assertNull(OpportunityMatcher.score(opportunity(), " ", " , ; \n "))
    }

    @Test
    fun givesFullScoreWhenProfessionAndAllSkillsMatch() {
        assertEquals(
            100,
            OpportunityMatcher.score(opportunity(), "Maçon coffreur", "béton armé; ferraillage")
        )
    }

    @Test
    fun scoreUsesOnlyMatchingSkillsWhenProfessionIsMissing() {
        assertEquals(
            50,
            OpportunityMatcher.score(opportunity(), "", "ferraillage; plomberie")
        )
    }

    @Test
    fun scoreIsBoundedAndDoesNotClaimVisaEligibility() {
        val score = OpportunityMatcher.score(opportunity(), "Infirmier", "soins")
        assertEquals(0, score)
    }

    @Test
    fun deduplicatesBySafeHttpsUrlCaseInsensitively() {
        val first = opportunity(id = "first", url = "https://example.org/job")
        val duplicate = opportunity(id = "second", title = "Autre titre", url = "HTTPS://EXAMPLE.ORG/job")
        val result = OpportunityMatcher.unique(listOf(first, duplicate))
        assertEquals(1, result.size)
        assertSame(first, result.single())
    }

    @Test
    fun deduplicatesUnsafeUrlByNormalizedContent() {
        val first = opportunity(id = "first", url = "http://unsafe.example/job")
        val duplicate = opportunity(id = "second", title = "MACON—COFFREUR", url = "javascript:alert(1)")
        val result = OpportunityMatcher.unique(listOf(first, duplicate))
        assertEquals(1, result.size)
        assertSame(first, result.single())
    }

    @Test
    fun keepsDifferentEmployersWithSameJobTitle() {
        val first = opportunity(
            id = "first",
            employer = "Entreprise A",
            url = "https://example.org/jobs/employer-a"
        )
        val second = opportunity(
            id = "second",
            employer = "Entreprise B",
            url = "https://example.org/jobs/employer-b"
        )
        assertEquals(2, OpportunityMatcher.unique(listOf(first, second)).size)
    }
}
