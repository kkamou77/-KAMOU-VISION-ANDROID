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

    private const val API_PAGE_SIZE = 200
    private const val MAX_API_ITEMS = 2000

    fun fetchAndCache(context: Context, base: String, path: String = Api.OPPORTUNITIES_PATH): OpportunityFeed {
        val payload = if (path == Api.OPPORTUNITIES_PATH) fetchAllApiPages(base) else Api.get(base, path)
        val feed = parse(payload)
        // An empty or incomplete live feed is not a useful cache: keep an older
        // enriched cache, but discard a previously cached sparse or invalid response.
        if (feed.items.isEmpty()) {
            discardUnusableCache(context)
            return feed
        }
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (path == Api.OPPORTUNITIES_PATH && !hasUsableSourceMetadata(feed)) {
            discardUnusableCache(context)
            return feed
        }

        // Deux actualisations peuvent se terminer dans le désordre. Ne jamais
        // remplacer un cache plus récent par une réponse plus ancienne du CDN.
        synchronized(prefs) {
            val cachedPayload = prefs.getString(CACHE_KEY, null)
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
            val cachedFeed = cachedPayload?.let { runCatching { parse(it) }.getOrNull() }
            if (cachedPayload != null && cachedFeed == null) {
                prefs.edit().remove(CACHE_KEY).apply()
            }
            val cachedDate = cachedFeed?.generatedAt.orEmpty()
            if (cachedFeed != null && !isIncomingFeedNotOlder(cachedDate, feed.generatedAt)) {
                return cachedFeed
            }
            prefs.edit().putString(CACHE_KEY, payload.toString()).apply()
        }
        return feed
    }

    internal fun hasUsableSourceMetadata(feed: OpportunityFeed): Boolean =
        feed.items.isNotEmpty() && feed.items.none { it.sourceName == "Source non précisée" }

    private fun discardUnusableCache(context: Context) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cachedPayload = prefs.getString(CACHE_KEY, null)
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
        val cachedFeed = cachedPayload?.let { runCatching { parse(it) }.getOrNull() }
        if (cachedPayload != null && (cachedFeed == null || !hasUsableSourceMetadata(cachedFeed))) {
            prefs.edit().remove(CACHE_KEY).apply()
        }
    }

    private fun fetchAllApiPages(base: String): JSONObject {
        val pages = mutableListOf<JSONObject>()
        var offset = 0
        var expectedTotal = Int.MAX_VALUE
        while (offset < MAX_API_ITEMS) {
            val page = Api.get(base, "${Api.OPPORTUNITIES_PATH}?limit=$API_PAGE_SIZE&offset=$offset")
            val items = page.optJSONArray("items")
                ?: throw IllegalStateException("Réponse API invalide : liste des publications absente")
            if (pages.isEmpty()) expectedTotal = page.optInt("total", items.length())
            pages.add(page)
            val pageSize = items.length()
            if (pageSize == 0) break
            offset += pageSize
            if (pageSize < API_PAGE_SIZE || offset >= expectedTotal) break
        }
        return mergeApiPages(pages)
    }

    internal fun mergeApiPages(pages: List<JSONObject>): JSONObject {
        require(pages.isNotEmpty()) { "Aucune page API à fusionner" }
        val first = pages.first()
        val merged = org.json.JSONArray()
        val seen = HashSet<String>()
        pages.forEach { page ->
            val items = page.optJSONArray("items")
                ?: throw IllegalStateException("Page API invalide : liste des publications absente")
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index)
                    ?: throw IllegalStateException("Publication invalide dans une page API")
                val id = textValue(item, "id")
                if (id.isBlank() || seen.add(id)) merged.put(item)
            }
        }
        return JSONObject()
            .put("schema_version", first.optInt("schema_version", -1))
            .put("status", textValue(first, "status"))
            .put("generated_at", textValue(first, "generated_at"))
            .put("total", first.optInt("total", merged.length()))
            .put("items", merged)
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
        if (sameEndpoint) {
            return OpportunityFetchResult(
                fetchAndCache(context, publicBase, Api.PUBLIC_OPPORTUNITIES_PATH),
                fallbackUsed = false
            )
        }
        return try {
            val liveFeed = fetchAndCache(context, configuredBase)
            if (liveFeed.items.isNotEmpty() && hasUsableSourceMetadata(liveFeed)) {
                OpportunityFetchResult(liveFeed, fallbackUsed = false)
            } else {
                OpportunityFetchResult(fetchAndCache(context, publicBase, Api.PUBLIC_OPPORTUNITIES_PATH), fallbackUsed = true)
            }
        } catch (primaryError: Exception) {
            try {
                OpportunityFetchResult(fetchAndCache(context, publicBase, Api.PUBLIC_OPPORTUNITIES_PATH), fallbackUsed = true)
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

    private fun parseCoordinate(item: JSONObject, key: String, minimum: Double, maximum: Double): Double? {
        val value = (item.opt(key) as? Number)?.toDouble() ?: return null
        return value.takeIf { it.isFinite() && it in minimum..maximum }
    }

    private fun textValue(payload: JSONObject, key: String, fallback: String = ""): String {
        val value = payload.opt(key) ?: return fallback
        if (value == JSONObject.NULL) return fallback
        val normalized = value.toString().trim()
        return if (normalized.equals("null", ignoreCase = true) ||
            normalized.equals("undefined", ignoreCase = true)
        ) fallback else normalized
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
            val id = textValue(item, "id")
            val title = textValue(item, "title")
            val url = textValue(item, "url")
            require(id.isNotBlank()) { "Publication sans identifiant" }
            require(title.isNotBlank()) { "Publication sans titre" }
            require(seenIds.add(id)) { "Identifiant de publication dupliqué : $id" }
            require(Api.isSafeHttpsUrl(url)) {
                "Lien de publication non sécurisé ou invalide"
            }
            val sourceReferenceUrl = textValue(item, "source_reference_url")
            require(sourceReferenceUrl.isBlank() || Api.isSafeHttpsUrl(sourceReferenceUrl)) {
                "Lien de référence de source non sécurisé ou invalide"
            }
            items.add(
                Opportunity(
                    id,
                    title,
                    textValue(item, "employer").ifBlank { "Employeur non précisé" },
                    textValue(item, "country").ifBlank { "Pays non précisé" },
                    textValue(item, "status", "À vérifier").ifBlank { "À vérifier" },
                    url,
                    textValue(item, "summary"),
                    textValue(item, "location"),
                    textValue(item, "last_verified_at"),
                    textValue(item, "review_due_at"),
                    textValue(item, "publication_type", "INFORMATION").ifBlank { "INFORMATION" },
                    textValue(item, "category", "Informations").ifBlank { "Informations" },
                    textValue(item, "source_name", "Source non précisée").ifBlank { "Source non précisée" },
                    sourceReferenceUrl,
                    textValue(item, "published_at"),
                    textValue(item, "collected_at", textValue(item, "last_seen_at")),
                    textValue(item, "deadline"),
                    countryCode = textValue(item, "country_code"),
                    region = textValue(item, "region"),
                    city = textValue(item, "city"),
                    commune = textValue(item, "commune"),
                    latitude = parseCoordinate(item, "latitude", -90.0, 90.0),
                    longitude = parseCoordinate(item, "longitude", -180.0, 180.0),
                    authorType = textValue(item, "author_type", "INSTITUTIONAL").ifBlank { "INSTITUTIONAL" },
                    authorName = textValue(item, "author_name"),
                    ownerId = textValue(item, "owner_id"),
                    contactPhone = textValue(item, "contact_phone"),
                    imageUrls = item.optJSONArray("image_urls")?.let { images ->
                        buildList { for (imageIndex in 0 until images.length()) {
                            val imageUrl = images.optString(imageIndex).trim()
                            if (imageUrl.isNotBlank() && Api.isSafeHttpsUrl(imageUrl)) add(imageUrl)
                        } }
                    } ?: emptyList()
                )
            )
        }
        return OpportunityFeed(
            items = items,
            apiStatus = textValue(payload, "status"),
            generatedAt = textValue(payload, "generated_at")
        )
    }
}
