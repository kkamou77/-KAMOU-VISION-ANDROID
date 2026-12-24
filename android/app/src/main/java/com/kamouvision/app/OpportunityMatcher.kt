package com.kamouvision.app

import java.text.Normalizer
import java.util.Locale

/**
 * Règles de recherche, de déduplication et de compatibilité des offres.
 * Cette classe ne dépend pas de l'interface Android et peut être testée en JVM.
 */
internal object OpportunityMatcher {
    fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace("\\p{Mn}+".toRegex(), "")
            .replace("[^a-z0-9]+".toRegex(), " ")
            .trim()

    /**
     * Score indicatif métier/compétences uniquement. Il ne mesure jamais
     * l'éligibilité au visa, le droit au travail ou la probabilité d'embauche.
     */
    fun score(row: Opportunity, professionValue: String, skillsValue: String): Int? {
        val profession = professionValue.trim()
        val skills = skillsValue
            .split(",", ";", "\n")
            .map { it.trim() }
            .filter { it.length >= 3 }
        if (profession.isBlank() && skills.isEmpty()) return null

        val offerText = normalize("${row.title} ${row.summary}")
        var earned = 0.0
        var available = 0.0
        if (profession.isNotBlank()) {
            available += 60.0
            val normalizedProfession = normalize(profession)
            val tokens = normalizedProfession.split(" ").filter { it.length >= 3 }.toSet()
            val coverage = if (tokens.isEmpty()) 0.0 else
                tokens.count { offerText.contains(it) }.toDouble() / tokens.size
            if (offerText.contains(normalizedProfession) || coverage >= 0.5) {
                earned += 60.0 * maxOf(coverage, 0.75)
            }
        }
        if (skills.isNotEmpty()) {
            available += 40.0
            val matched = skills.count { skill ->
                val normalizedSkill = normalize(skill)
                normalizedSkill.isNotBlank() && offerText.contains(normalizedSkill)
            }
            earned += 40.0 * matched.toDouble() / skills.size
        }
        if (available == 0.0) return null
        return (earned / available * 100.0).toInt().coerceIn(0, 100)
    }

    /** Deduplicate by validated HTTPS URL, then by normalized title/employer/country. */
    fun unique(items: List<Opportunity>): List<Opportunity> {
        val seen = linkedSetOf<String>()
        return items.filter { row ->
            val urlKey = if (Api.isSafeHttpsUrl(row.url)) {
                row.url.trim().lowercase(Locale.ROOT)
            } else ""
            val contentKey = listOf(
                normalize(row.title),
                normalize(row.employer),
                normalize(row.country)
            ).joinToString("|")
            val key = if (urlKey.isNotBlank()) "url:$urlKey" else "content:$contentKey"
            key.isNotBlank() && seen.add(key)
        }
    }
}
