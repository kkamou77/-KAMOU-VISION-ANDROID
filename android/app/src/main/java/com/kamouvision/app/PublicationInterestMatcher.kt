package com.kamouvision.app

import java.text.Normalizer
import java.util.Locale
import java.time.LocalDate

/**
 * Notification relevance for institutional employment publications.
 * Government programmes and immigration information remain visible even when
 * a member has selected a specific job family.
 */
object PublicationInterestMatcher {
    private val BTP_SYNONYMS = listOf(
        setOf("maçon", "mason", "bricklayer", "murare", "muratore", "pedreiro", "concrete worker", "betongarbetare"),
        setOf("coffreur", "formwork", "formworker", "cofrador", "carpintero de encofrado"),
        setOf("ferrailleur", "rebar", "steel fixer", "armador", "armerare")
    )
    /** Source prefix is present only on feed IDs shaped as "source:id". */
    internal fun sourceKey(id: String): String? {
        val separator = id.indexOf(':')
        return if (separator > 0 && separator < id.lastIndex) id.substring(0, separator) else null
    }

    /** A newly activated source is baselined once, avoiding alerts for its historical feed backlog. */
    fun newSourceBaselines(publications: List<Opportunity>, seenIds: Set<String>): Set<String> {
        val previouslySeenSources = seenIds.mapNotNull(::sourceKey).toSet()
        return publications.mapNotNull { sourceKey(it.id) }
            .filter { it !in previouslySeenSources }
            .toSet()
    }

    /** General FODEM news remains visible in the feed but only municipal programmes alert. */
    fun isNotificationTypeEligible(publication: Opportunity): Boolean =
        !(publication.id.startsWith("sn_fodem_dakar:") &&
            publication.publicationType != "PROGRAMME_MUNICIPAL")

    fun matches(
        publication: Opportunity,
        selectedTerms: Set<String> = emptySet(),
        profession: String = "",
        skills: String = ""
    ): Boolean {
        if (!isNotificationTypeEligible(publication)) return false
        val type = publication.publicationType.trim().uppercase(Locale.ROOT)
        val category = normalize(publication.category)
        val isEmployment = type == "EMPLOI" || category.contains("offres d emploi")
        if (!isEmployment) return true

        val terms = buildList {
            addAll(selectedTerms)
            addAll(tokenize(profession))
            addAll(tokenize(skills))
        }.map(::normalize).filter { it.length >= 3 }.toMutableSet()
        if (terms.isEmpty()) return true
        // A French profile can match the employer's language in international feeds.
        BTP_SYNONYMS.forEach { group ->
            val normalizedGroup = group.map(::normalize)
            if (normalizedGroup.any { it in terms }) terms.addAll(normalizedGroup)
        }

        val searchable = normalize(
            listOf(publication.title, publication.summary, publication.category, publication.employer)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        )
        return terms.any(searchable::contains)
    }

    /** Recherche guidée avec le même vocabulaire multilingue que les alertes. */
    fun matchesSelectedTerms(publication: Opportunity, selectedTerms: Set<String>): Boolean {
        val terms = selectedTerms.map(::normalize)
            .filter { it.length >= 3 }
            .toMutableSet()
        if (terms.isEmpty()) return true
        BTP_SYNONYMS.forEach { group ->
            val normalizedGroup = group.map(::normalize)
            if (normalizedGroup.any { it in terms }) terms.addAll(normalizedGroup)
        }
        val searchable = normalize(
            listOf(publication.title, publication.summary, publication.category, publication.employer)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        )
        return terms.any(searchable::contains)
    }

    /**
     * Score de compatibilité indicatif cohérent avec le moteur d'alertes :
     * les synonymes BTP multilingues sont pris en compte et le score reflète
     * la couverture réelle, sans plancher artificiel qui gonflerait les résultats.
     */
    fun compatibilityScore(
        publication: Opportunity,
        profession: String,
        skills: String
    ): Int? {
        val professionTokens = tokenize(profession)
            .map(::normalize)
            .filter { it.length >= 3 }
            .distinct()
        val skillTokens = skills.split(Regex("[,;|/\\n]+"))
            .map(::normalize)
            .filter { it.length >= 3 }
            .distinct()
        if (professionTokens.isEmpty() && skillTokens.isEmpty()) return null

        val searchable = normalize(
            listOf(publication.title, publication.summary, publication.category, publication.employer)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        )
        var available = 0.0
        var earned = 0.0

        if (professionTokens.isNotEmpty()) {
            available += 60.0
            val matched = professionTokens.count { token ->
                val synonymGroup = BTP_SYNONYMS.firstOrNull { group ->
                    group.any { normalize(it) == token }
                }
                if (synonymGroup == null) token in searchable
                else synonymGroup.any { normalize(it) in searchable }
            }
            earned += 60.0 * matched.toDouble() / professionTokens.size
        }

        if (skillTokens.isNotEmpty()) {
            available += 40.0
            val matched = skillTokens.count { token -> token in searchable }
            earned += 40.0 * matched.toDouble() / skillTokens.size
        }
        return (earned / available * 100.0).toInt().coerceIn(0, 100)
    }

    /** Do not notify about a publication whose application deadline/status is closed. */
    fun isWithinApplicationWindow(
        publication: Opportunity,
        today: LocalDate = LocalDate.now()
    ): Boolean {
        val status = normalize(publication.status)
        if (status in setOf("closed", "cloture", "cloturee", "expire", "expiree", "rejected", "rejete")) {
            return false
        }
        val deadline = publication.deadline.trim().take(10)
        if (deadline.isBlank()) return true
        val date = runCatching { LocalDate.parse(deadline) }.getOrNull() ?: return true
        return !date.isBefore(today)
    }

    private fun tokenize(value: String): List<String> =
        value.split(Regex("[,;|/\\n-]+"))
            .flatMap { part -> part.trim().split(Regex("\\s+")) }
            .filter { it.isNotBlank() }

    private fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
    }
}
