package com.kamouvision.app

import org.junit.Assert.assertEquals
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
    fun guidedSearchTermsAreCombinedWithSavedProfileInterests() {
        assertTrue(
            PublicationInterestMatcher.matches(
                item(title = "Maçon coffreur recherché"),
                selectedTerms = setOf("coffreur", "maçon"),
                profession = "Cuisinier"
            )
        )
        assertFalse(
            PublicationInterestMatcher.matches(
                item(title = "Soudeur recherché", summary = "Assemblage métallique"),
                selectedTerms = setOf("coffreur", "maçon"),
                profession = "Cuisinier"
            )
        )
    }

    @Test
    fun guidedSearchUsesBtpSynonymsAcrossLanguages() {
        assertTrue(PublicationInterestMatcher.matchesSelectedTerms(
            item(title = "Murare sökes till byggprojekt"),
            setOf("maçon", "coffreur", "ferrailleur")
        ))
        assertTrue(PublicationInterestMatcher.matchesSelectedTerms(
            item(title = "Rebar worker needed"),
            setOf("ferrailleur")
        ))
        assertFalse(PublicationInterestMatcher.matchesSelectedTerms(
            item(title = "Chef cuisinier recherché", summary = "Service en cuisine"),
            setOf("maçon", "coffreur", "ferrailleur")
        ))
    }

    @Test
    fun compatibilityScoreUsesMultilingualBtpSynonyms() {
        val score = PublicationInterestMatcher.compatibilityScore(
            item(title = "Murare sökes till byggprojekt", summary = "Arbete med betong"),
            profession = "Maçon coffreur-ferrailleur",
            skills = ""
        )
        assertTrue(score != null && score > 0)
        assertTrue(score != null && score < 60)
    }

    @Test
    fun compatibilityScoreDoesNotArtificiallyInflatePartialProfessionMatches() {
        val score = PublicationInterestMatcher.compatibilityScore(
            item(title = "Maçon recherché", summary = "Travail sur chantier"),
            profession = "Maçon coffreur",
            skills = ""
        )
        assertTrue(score != null)
        org.junit.Assert.assertEquals(50, score ?: -1)
    }

    @Test
    fun compatibilityScoreWeightsSkillsAndProfessionAndReturnsNullWithoutProfile() {
        val publication = item(title = "Maçon recherché", summary = "Travail avec béton armé")
        assertEquals(80, PublicationInterestMatcher.compatibilityScore(
            publication,
            profession = "Maçon",
            skills = "béton armé, coffrage"
        ) ?: -1)
        assertEquals(null, PublicationInterestMatcher.compatibilityScore(
            publication,
            profession = "",
            skills = ""
        ))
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
    fun newlyAddedFeedSourceIsBaselinedWithoutHistoricalAlerts() {
        val items = listOf(
            item().copy(id = "sn_fodem_dakar:old-1"),
            item().copy(id = "sn_fodem_dakar:old-2"),
            item().copy(id = "eu_eures_news:seen-1")
        )
        assertTrue(
            PublicationInterestMatcher.newSourceBaselines(items, setOf("eu_eures_news:seen-0"))
                .contains("sn_fodem_dakar")
        )
        assertFalse(
            PublicationInterestMatcher.newSourceBaselines(items, setOf("sn_fodem_dakar:old-0"))
                .contains("sn_fodem_dakar")
        )
    }

    @Test
    fun ordinaryPublicationIdsAreNotMistakenForNewFeedSources() {
        val items = listOf(item().copy(id = "job-1"), item().copy(id = "job-2"))
        assertTrue(PublicationInterestMatcher.newSourceBaselines(items, emptySet()).isEmpty())
    }

    @Test
    fun sourceKeyExistsOnlyForPrefixedFeedIds() {
        assertTrue(PublicationInterestMatcher.sourceKey("sn_fodem_dakar:123") == "sn_fodem_dakar")
        assertTrue(PublicationInterestMatcher.sourceKey("job-123") == null)
        assertTrue(PublicationInterestMatcher.sourceKey(":123") == null)
    }

    @Test
    fun genericFodemNewsIsVisibleButDoesNotTriggerLocalProgramAlerts() {
        assertFalse(
            PublicationInterestMatcher.isNotificationTypeEligible(
                item(type = "INFORMATION", category = "Actualités municipales")
                    .copy(id = "sn_fodem_dakar:news-1")
            )
        )
        assertTrue(
            PublicationInterestMatcher.isNotificationTypeEligible(
                item(type = "PROGRAMME_MUNICIPAL", category = "Programme municipal")
                    .copy(id = "sn_fodem_dakar:programme-1")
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
