package com.kamouvision.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

class ApiHttpException(
    val statusCode: Int,
    message: String
) : IllegalStateException(message)

/**
 * A single item in the unified KAMOU VISION feed.
 * Optional structured fields keep schema-v1 feeds backward compatible.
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
    val deadline: String = "",
    val countryCode: String = "",
    val region: String = "",
    val city: String = "",
    val commune: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val authorType: String = "INSTITUTIONAL",
    val authorName: String = "",
    val ownerId: String = "",
    val contactPhone: String = "",
    val imageUrls: List<String> = emptyList()
)

object Api {
    const val OPPORTUNITIES_PATH = "/api/v1/opportunities.json"

    /** Validate a configurable API origin without credentials, query, fragment or non-standard ports. */
    fun normalizeBase(base: String): String {
        val value = base.trim().trimEnd('/')
        val uri = try { URI(value) } catch (error: Exception) {
            throw IllegalArgumentException("Adresse du serveur invalide", error)
        }
        require(uri.scheme.equals("https", ignoreCase = true)) {
            "L'adresse du serveur doit utiliser HTTPS"
        }
        require(!uri.host.isNullOrBlank() && uri.rawUserInfo == null) {
            "L'adresse du serveur doit contenir un hôte valide sans identifiants"
        }
        require(uri.rawQuery == null && uri.rawFragment == null) {
            "L'adresse du serveur ne doit contenir ni paramètres ni fragment"
        }
        require(uri.port == -1 || uri.port == 443) {
            "Seul le port HTTPS standard 443 est autorisé"
        }
        return uri.toASCIIString().trimEnd('/')
    }

    /** Accept only absolute HTTPS URLs with a real host and no embedded credentials. */
    fun isSafeHttpsUrl(value: String): Boolean {
        return try {
            val uri = URI(value.trim())
            uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() &&
                uri.rawUserInfo == null &&
                (uri.port == -1 || uri.port == 443)
        } catch (_: Exception) {
            false
        }
    }

    /** POST JSON over HTTPS. Optional Bearer token is attached only to this request. */
    fun postJson(base: String, path: String, payload: JSONObject, bearerToken: String? = null): JSONObject {
        require(path.startsWith("/") && !path.startsWith("//")) { "Chemin API invalide" }
        val clean = normalizeBase(base)
        val conn = (URL(clean + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12000
            readTimeout = 12000
            instanceFollowRedirects = false
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!bearerToken.isNullOrBlank()) {
                require(bearerToken.length <= 4096 && !bearerToken.any { it.isWhitespace() }) {
                    "Jeton d'authentification invalide"
                }
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
        }
        try {
            conn.outputStream.use { output ->
                val bytes = payload.toString().toByteArray(Charsets.UTF_8)
                require(bytes.size <= 64 * 1024) { "Données API trop volumineuses" }
                output.write(bytes)
            }
            val code = conn.responseCode
            require(code !in 300..399) { "Redirection API refusée (HTTP $code)" }
            require(conn.url.protocol.equals("https", ignoreCase = true)) { "Connexion non sécurisée refusée" }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 1024 * 1024) { "Réponse API trop volumineuse" }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }.orEmpty()
            if (code !in 200..299) {
                val detail = try { JSONObject(body).optString("detail") } catch (_: Exception) { "" }
                throw ApiHttpException(code, detail.ifBlank { "Serveur HTTP $code" })
            }
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    /** Build a validated report request for a published Senegal employer listing. */
    fun buildJobReportRequest(jobId: Long, reason: String, details: String): Pair<String, JSONObject> {
        require(jobId > 0) { "Identifiant d'annonce invalide" }
        val normalizedReason = reason.trim().uppercase(java.util.Locale.ROOT)
        require(normalizedReason in setOf("SCAM", "FALSE_INFORMATION", "DISCRIMINATION", "EXPIRED", "OTHER")) {
            "Motif de signalement non reconnu"
        }
        val cleanDetails = details.trim()
        require(cleanDetails.length <= 2000) { "Le signalement est trop long" }
        return "/api/v1/senegal/jobs/$jobId/reports" to JSONObject().apply {
            put("reason", normalizedReason)
            put("details", cleanDetails)
        }
    }

    fun reportSenegalJob(base: String, jobId: Long, reason: String, details: String): JSONObject {
        val (path, payload) = buildJobReportRequest(jobId, reason, details)
        return postJson(base, path, payload)
    }

    fun registerMember(base: String, email: String, displayName: String, password: String): JSONObject =
        postJson(base, "/api/v1/members/register", JSONObject().apply {
            put("email", email.trim())
            put("display_name", displayName.trim())
            put("password", password)
        })

    fun loginMember(base: String, email: String, password: String): String {
        val response = postJson(base, "/api/v1/members/login", JSONObject().apply {
            put("email", email.trim())
            put("password", password)
        })
        return response.optString("access_token").also {
            require(it.isNotBlank()) { "Le serveur n'a pas fourni de session" }
        }
    }

    fun createMarketplaceListing(
        base: String,
        bearerToken: String,
        payload: JSONObject
    ): JSONObject = postJson(base, "/api/v1/marketplace/listings", payload, bearerToken)

    fun uploadMarketplaceImage(
        base: String,
        bearerToken: String,
        contentType: String,
        bytes: ByteArray
    ): JSONObject {
        require(contentType in setOf("image/jpeg", "image/png", "image/webp")) {
            "Format photo non pris en charge"
        }
        require(bytes.isNotEmpty() && bytes.size <= 5 * 1024 * 1024) {
            "Chaque photo doit peser au maximum 5 Mo"
        }
        val clean = normalizeBase(base)
        val conn = (URL(clean + "/api/v1/marketplace/images").openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            connectTimeout = 15000
            readTimeout = 20000
            instanceFollowRedirects = false
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", contentType)
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setFixedLengthStreamingMode(bytes.size)
        }
        try {
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            require(code !in 300..399) { "Redirection API refusée (HTTP $code)" }
            require(conn.url.protocol.equals("https", ignoreCase = true)) {
                "Connexion non sécurisée refusée"
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 64 * 1024) { "Réponse API trop volumineuse" }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }.orEmpty()
            require(code in 200..299) {
                runCatching { JSONObject(body).optString("detail") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "Téléversement refusé (HTTP $code)"
            }
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    fun getMarketplaceImageBytes(base: String, imagePath: String): ByteArray {
        require(Regex("^/api/v1/marketplace/images/[a-f0-9]{32}\\.(jpg|png|webp)$").matches(imagePath)) {
            "Adresse de photo invalide"
        }
        val clean = normalizeBase(base)
        val conn = (URL(clean + imagePath).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 15000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "image/jpeg,image/png,image/webp")
        }
        try {
            val code = conn.responseCode
            require(code !in 300..399) { "Redirection photo refusée (HTTP $code)" }
            require(conn.url.protocol.equals("https", ignoreCase = true)) { "Connexion photo non sécurisée" }
            require(code == 200) { "Photo indisponible (HTTP $code)" }
            require(conn.contentType?.substringBefore(";") in setOf("image/jpeg", "image/png", "image/webp")) {
                "Le serveur n'a pas renvoyé une image autorisée"
            }
            return conn.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 5 * 1024 * 1024) { "Photo trop volumineuse" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    fun getMarketplaceListings(base: String): JSONObject =
        get(base, "/api/v1/marketplace/listings")

    fun getMemberListings(base: String, bearerToken: String): JSONObject =
        get(base, "/api/v1/members/listings", bearerToken)

    fun removeMemberListing(base: String, bearerToken: String, listingId: Long): JSONObject {
        require(listingId > 0) { "Identifiant d'annonce invalide" }
        return postJson(
            base,
            "/api/v1/members/listings/$listingId/remove",
            JSONObject(),
            bearerToken
        )
    }

    fun get(base: String, path: String, bearerToken: String? = null): JSONObject {
        require(path.startsWith("/") && !path.startsWith("//")) { "Chemin API invalide" }
        val clean = normalizeBase(base)
        val conn = (URL(clean + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 12000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                require(bearerToken.length <= 4096 && !bearerToken.any { it.isWhitespace() }) {
                    "Jeton d'authentification invalide"
                }
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
        }
        try {
            val code = conn.responseCode
            require(code !in 300..399) {
                "Redirection API refusée (HTTP $code)"
            }
            require(conn.url.protocol.equals("https", ignoreCase = true)) {
                "Connexion non sécurisée refusée"
            }
            if (code !in 200..299) throw IllegalStateException("Serveur HTTP $code")
            val body = conn.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 5 * 1024 * 1024) { "Réponse API trop volumineuse" }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }
}
