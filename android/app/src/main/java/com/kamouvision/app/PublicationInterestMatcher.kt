package com.kamouvision.app

import java.text.Normalizer
import java.util.Locale

/**
 * Notification relevance for institutional employment publications.
 * Government programmes and immigration information remain visible even when
 * a member has selected a specific job family.
 */
object PublicationInterestMatcher {
    fun matches(
        publication: Opportunity,
        selectedTerms: Set<String> = emptySet(),
        profession: String = "",
        skills: String = ""
    ): Boolean {
        val type = publication.publicationType.trim().uppercase(Locale.ROOT)
        val category = normalize(publication.category)
        val isEmployment = type == "EMPLOI" || category.contains("offres d emploi")
        if (!isEmployment) return true

        val terms = buildList {
            addAll(selectedTerms)
            addAll(tokenize(profession))
            addAll(tokenize(skills))
        }.map(::normalize).filter { it.length >= 3 }.distinct()
        if (terms.isEmpty()) return true

        val searchable = normalize(
            listOf(publication.title, publication.summary, publication.category, publication.employer)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        )
        return terms.any(searchable::contains)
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
