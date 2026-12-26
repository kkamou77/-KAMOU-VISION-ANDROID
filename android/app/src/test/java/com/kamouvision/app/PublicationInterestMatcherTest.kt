package com.kamouvision.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicationInterestMatcherTest {
    private fun item(
        type: String = "EMPLOI",
        category: String = "Offres d'emploi",
        title: String = "Murare sökes till byggprojekt",
        summary: String = "Arbete med betong och formwork i Sverige",
        employer: String = "Entreprise"
    ) = Opportunity(
        id = "job-1",
        title = title,
        employer = employer,
        country = "Suède",
        status = "À vérifier",
        url = "https://example.org/job",
        summary = summary,
        publicationType = type,
        category = category
    )

    @Test
    fun emptyPreferencesKeepAllEmploymentOffers() {
        assertTrue(PublicationInterestMatcher.matches(item()))
    }

    @Test
    fun selectedJobFamilyMatchesTitleAndSummaryAcrossLanguages() {
        assertTrue(PublicationInterestMatcher.matches(item(), setOf("maçon", "murare", "coffreur")))
    }

    @Test
    fun unrelatedEmploymentOfferIsFilteredFromAlerts() {
        assertFalse(
            PublicationInterestMatcher.matches(
                item(title = "Kock sökes", summary = "Restaurant kitchen"),
                setOf("maçon", "coffreur", "ferrailleur")
            )
        )
    }

    @Test
    fun profileProfessionAndSkillsAreUsedWhenNoGuidedFilterExists() {
        assertTrue(
            PublicationInterestMatcher.matches(
                item(title = "Concrete worker"),
                profession = "Maçon coffreur-ferrailleur",
                skills = "béton armé, coffrage"
            )
        )
    }

    @Test
    fun hyphenatedProfessionalProfileIsSplitIntoUsefulSkills() {
        assertTrue(
            PublicationInterestMatcher.matches(
                item(title = "Rebar worker needed"),
                profession = "Maçon coffreur-ferrailleur"
            )
        )
    }

    @Test
    fun expiredApplicationDeadlinesAreNotEligibleForAlerts() {
        val publication = item().copy(deadline = "2026-12-25")
        assertFalse(
            PublicationInterestMatcher.isWithinApplicationWindow(
                publication,
                java.time.LocalDate.parse("2026-12-26")
            )
        )
    }

    @Test
    fun futureDeadlinesAndUnspecifiedDeadlinesRemainEligible() {
        assertTrue(
            PublicationInterestMatcher.isWithinApplicationWindow(
                item().copy(deadline = "2026-12-27"),
                java.time.LocalDate.parse("2026-12-26")
            )
        )
        assertTrue(
            PublicationInterestMatcher.isWithinApplicationWindow(
                item().copy(deadline = ""),
                java.time.LocalDate.parse("2026-12-26")
            )
        )
    }

    @Test
    fun closedStatusIsNeverEligibleForAlerts() {
        assertFalse(
            PublicationInterestMatcher.isWithinApplicationWindow(
                item().copy(status = "Clôturée"),
                java.time.LocalDate.parse("2026-12-26")
            )
        )
    }

    @Test
    fun publicProgrammesAreNotHiddenByJobFamilyFilters() {
        assertTrue(
            PublicationInterestMatcher.matches(
                item(type = "PROGRAMME_GOUVERNEMENTAL", category = "Programmes gouvernementaux"),
                setOf("maçon", "coffreur")
            )
        )
    }

    @Test
    fun municipalProgrammesAreNotHiddenByJobFamilyFilters() {
        assertTrue(
            PublicationInterestMatcher.matches(
                item(type = "PROGRAMME_MUNICIPAL", category = "Programme municipal"),
                setOf("maçon", "coffreur")
            )
        )
    }

    @Test
    fun immigrationInformationIsNotHiddenByJobFamilyFilters() {
        assertTrue(
            PublicationInterestMatcher.matches(
                item(type = "IMMIGRATION", category = "Immigration et visas"),
                setOf("maçon", "coffreur")
            )
        )
    }
}
