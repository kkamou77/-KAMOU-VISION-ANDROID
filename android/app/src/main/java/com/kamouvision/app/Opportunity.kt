package com.kamouvision.app

/**
 * Modèle métier indépendant du transport HTTP et de l'interface Android.
 *
 * Les valeurs par défaut préservent la compatibilité avec les anciennes réponses
 * et les constructions existantes. La validation des données entrantes reste
 * centralisée dans OpportunityRepository.
 */
data class Opportunity(
    val id: String,
    val title: String,
    val employer: String,
    val country: String,
    val status: String,
    val url: String,
    val summary: String = "",
    val location: String = "",
    val lastVerifiedAt: String = "",
    val reviewDueAt: String = "",
    val publicationType: String = "INFORMATION",
    val category: String = "Informations",
    val sourceName: String = "Source non précisée",
    val sourceReferenceUrl: String = "",
    val publishedAt: String = "",
    val collectedAt: String = "",
    val deadline: String = ""
)
