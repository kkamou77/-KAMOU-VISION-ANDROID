package com.kamouvision.app

import android.content.Context
import org.json.JSONObject

/**
 * Source unique des données d'opportunités pour l'écran et le travail en arrière-plan.
 * L'interface et le Worker ne doivent pas implémenter chacun leur propre parseur/cache.
 */
data class OpportunityFeed(
    val items: List<Opportunity>,
    val apiStatus: String,
    val generatedAt: String
)

data class OpportunityFetchResult(
    val feed: OpportunityFeed,
    val fallbackUsed: Boolean
)

object OpportunityRepository {
    private const val PREFS_NAME = "kamou"
    private const val CACHE_KEY = "cached_feed"

    fun fetchAndCache(context: Context, base: String): OpportunityFeed {
        val payload = Api.get(base, Api.OPPORTUNITIES_PATH)
        val feed = parse(payload)
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // Deux actualisations peuvent se terminer dans le désordre. Ne jamais
        // remplacer un cache plus récent par une réponse plus ancienne du CDN.
        synchronized(prefs) {
            val cachedPayload = prefs.getString(CACHE_KEY, null)
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
            val cachedDate = cachedPayload?.optString("generated_at").orEmpty()
            if (cachedPayload != null && !isIncomingFeedNotOlder(cachedDate, feed.generatedAt)) {
                return parse(cachedPayload)
            }
            prefs.edit().putString(CACHE_KEY, payload.toString()).apply()
        }
        return feed
    }

    /**
     * If a saved custom endpoint is unavailable, retry the public static feed.
     * A successful fallback refreshes the same cache so the screen and worker agree.
     */
    fun fetchAndCacheWithFallback(
        context: Context,
        configuredBase: String,
        publicBase: String
    ): OpportunityFetchResult {
        val sameEndpoint = try {
            Api.normalizeBase(configuredBase) == Api.normalizeBase(publicBase)
        } catch (_: Exception) {
            false
        }
        return try {
            OpportunityFetchResult(fetchAndCache(context, configuredBase), fallbackUsed = false)
        } catch (primaryError: Exception) {
            if (sameEndpoint) throw primaryError
            try {
                OpportunityFetchResult(fetchAndCache(context, publicBase), fallbackUsed = true)
            } catch (fallbackError: Exception) {
                fallbackError.addSuppressed(primaryError)
                throw fallbackError
            }
        }
    }

    fun readCached(context: Context): OpportunityFeed? {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cached = prefs.getString(CACHE_KEY, null) ?: return null
        return try {
            parse(JSONObject(cached))
        } catch (_: Exception) {
            // Un cache invalide est supprimé sans bloquer la récupération réseau.
            prefs.edit().remove(CACHE_KEY).apply()
            null
        }
    }

    /**
     * Compare les dates de génération du flux, pas les dates de publication des offres.
     * Une date entrante illisible ne peut pas écraser un cache dont la date est valide.
     */
    internal fun isIncomingFeedNotOlder(cachedGeneratedAt: String, incomingGeneratedAt: String): Boolean {
        val cached = parseFeedInstant(cachedGeneratedAt)
        val incoming = parseFeedInstant(incomingGeneratedAt)
        return when {
            cached != null && incoming != null -> !incoming.isBefore(cached)
            cached != null -> false
            incoming != null -> true
            else -> true
        }
    }

    private fun parseFeedInstant(value: String): java.time.Instant? {
        if (value.isBlank()) return null
        return try {
            java.time.OffsetDateTime.parse(value).toInstant()
        } catch (_: Exception) {
            try {
                java.time.Instant.parse(value)
            } catch (_: Exception) {
                try {
                    java.time.LocalDate.parse(value).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private fun cleanText(item: JSONObject, key: String, fallback: String = ""): String {
        val value = item.optString(key, "").trim()
        return if (value.isBlank() || value.equals("null", ignoreCase = true)) fallback else value
    }

    private fun inferCountry(item: JSONObject): String {
        val explicit = cleanText(item, "country")
        if (explicit.isNotBlank()) return explicit
        val evidence = listOf(
            cleanText(item, "source_name"),
            cleanText(item, "source_id"),
            cleanText(item, "source_reference_url"),
            cleanText(item, "url"),
            cleanText(item, "title"),
            cleanText(item, "summary")
        ).joinToString(" ").lowercase(java.util.Locale.ROOT)
        return when {
            "canada.ca" in evidence || "ircc" in evidence ||
                "immigration, réfugiés et citoyenneté canada" in evidence ||
                Regex("\\bcanada\\b").containsMatchIn(evidence) -> "Canada"
            else -> "Pays non précisé"
        }
    }

    internal fun hasActiveOpportunityFilters(
        showTrackedOnly: Boolean,
        showFavoritesOnly: Boolean,
        selectedCountryFilter: String,
        selectedContentCategory: String,
        selectedPublicationType: String,
        selectedJobTerms: List<String>,
        query: String
    ): Boolean =
        showTrackedOnly || showFavoritesOnly ||
            selectedCountryFilter.isNotBlank() ||
            selectedContentCategory.isNotBlank() ||
            selectedPublicationType.isNotBlank() ||
            selectedJobTerms.isNotEmpty() ||
            query.isNotBlank()

    fun publicationInstant(value: String): java.time.Instant {
        val raw = value.trim()
        if (raw.isBlank() || raw.equals("null", ignoreCase = true)) return java.time.Instant.EPOCH
        return try { java.time.OffsetDateTime.parse(raw).toInstant() }
        catch (_: Exception) {
            try { java.time.Instant.parse(raw) }
            catch (_: Exception) {
                try { java.time.LocalDate.parse(raw).atStartOfDay(java.time.ZoneOffset.UTC).toInstant() }
                catch (_: Exception) { java.time.Instant.EPOCH }
            }
        }
    }

    fun parse(payload: JSONObject): OpportunityFeed {
        require(payload.optInt("schema_version", -1) == 1) {
            "Version du format API non prise en charge"
        }
        val array = payload.optJSONArray("items")
            ?: throw IllegalStateException("Réponse API invalide : liste des publications absente")
        val items = ArrayList<Opportunity>(array.length())
        val seenIds = HashSet<String>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index)
                ?: throw IllegalStateException("Publication invalide à la position $index")
            val id = item.optString("id").trim()
            val title = item.optString("title").trim()
            val url = item.optString("url").trim()
            require(id.isNotBlank()) { "Publication sans identifiant" }
            require(title.isNotBlank()) { "Publication sans titre" }
            require(seenIds.add(id)) { "Identifiant de publication dupliqué : $id" }
            require(Api.isSafeHttpsUrl(url)) {
                "Lien de publication non sécurisé ou invalide"
            }
            val sourceReferenceUrl = item.optString("source_reference_url", "").trim()
            require(sourceReferenceUrl.isBlank() || Api.isSafeHttpsUrl(sourceReferenceUrl)) {
                "Lien de référence de source non sécurisé ou invalide"
            }
            items.add(
                Opportunity(
                    id,
                    title,
                    cleanText(item, "employer", "Employeur non précisé"),
                    inferCountry(item),
                    cleanText(item, "status", "À vérifier"),
                    url,
                    cleanText(item, "summary"),
                    cleanText(item, "location"),
                    cleanText(item, "last_verified_at"),
                    cleanText(item, "review_due_at"),
                    cleanText(item, "publication_type", "INFORMATION"),
                    cleanText(item, "category", "Informations"),
                    cleanText(item, "source_name", "Source non précisée"),
                    sourceReferenceUrl,
                    cleanText(item, "published_at"),
                    cleanText(item, "collected_at", cleanText(item, "last_seen_at")),
                    cleanText(item, "deadline")
                )
            )
        }
        return OpportunityFeed(
            items = items,
            apiStatus = payload.optString("status", ""),
            generatedAt = payload.optString("generated_at")
        )
    }
}
