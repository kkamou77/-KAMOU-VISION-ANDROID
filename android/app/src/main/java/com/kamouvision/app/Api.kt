package com.kamouvision.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class Opportunity(val id: String, val title: String, val employer: String, val country: String, val status: String, val url: String, val summary: String = "", val location: String = "", val lastVerifiedAt: String = "", val reviewDueAt: String = "", val publicationType: String = "INFORMATION", val category: String = "Informations", val sourceName: String = "Source non précisée", val sourceReferenceUrl: String = "", val publishedAt: String = "", val collectedAt: String = "", val deadline: String = "", val countryCode: String = "", val region: String = "", val city: String = "", val commune: String = "", val latitude: Double? = null, val longitude: Double? = null, val authorType: String = "INSTITUTIONAL", val authorName: String = "", val ownerId: String = "", val contactPhone: String = "", val imageUrls: List<String> = emptyList())

object Api {
    const val OPPORTUNITIES_PATH = "/api/v1/opportunities"
    const val PUBLIC_OPPORTUNITIES_PATH = "/api/v1/opportunities.json"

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
                throw IllegalStateException(detail.ifBlank { "Serveur HTTP $code" })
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

    fun buildEmployerRegistrationRequest(email: String, companyName: String, password: String): Pair<String, JSONObject> {
        val cleanEmail = email.trim().lowercase(java.util.Locale.ROOT)
        require(cleanEmail.length in 6..254 && Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(cleanEmail)) { "Adresse e-mail invalide" }
        val cleanCompany = companyName.trim()
        require(cleanCompany.length in 2..120) { "Nom d'entreprise invalide" }
        require(password.length in 12..128) { "Le mot de passe doit contenir au moins 12 caractères" }
        return "/api/v1/employers/register" to JSONObject().apply {
            put("email", cleanEmail); put("company_name", cleanCompany); put("password", password)
        }
    }

    fun registerEmployer(base: String, email: String, companyName: String, password: String): JSONObject {
        val (path, payload) = buildEmployerRegistrationRequest(email, companyName, password)
        return postJson(base, path, payload)
    }

    fun buildEmployerLoginRequest(email: String, password: String): Pair<String, JSONObject> {
        val cleanEmail = email.trim().lowercase(java.util.Locale.ROOT)
        require(cleanEmail.length in 6..254 && Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(cleanEmail)) { "Adresse e-mail invalide" }
        require(password.isNotEmpty() && password.length <= 128) { "Mot de passe invalide" }
        return "/api/v1/employers/login" to JSONObject().apply {
            put("email", cleanEmail); put("password", password)
        }
    }

    fun loginEmployer(base: String, email: String, password: String): JSONObject {
        val (path, payload) = buildEmployerLoginRequest(email, password)
        return postJson(base, path, payload)
    }

    fun buildEmployerJobRequest(
        title: String, regionCode: String, city: String, description: String,
        latitude: Double? = null, longitude: Double? = null
    ): Pair<String, JSONObject> {
        val cleanTitle = title.trim(); val cleanCity = city.trim(); val cleanDescription = description.trim()
        require(cleanTitle.length in 3..120) { "Titre d'annonce invalide" }
        require(regionCode in setOf("DK","DB","FK","KA","KL","KE","KD","LG","MT","SL","SE","TC","TH","ZG")) { "Code de région inconnu" }
        require(cleanCity.length in 2..100) { "Ville invalide" }
        require(cleanDescription.length in 20..5000) { "Description trop courte ou trop longue" }
        require((latitude == null) == (longitude == null)) { "Latitude et longitude doivent être fournies ensemble" }
        if (latitude != null && longitude != null) require(
            latitude.isFinite() && longitude.isFinite() && latitude in 12.0..17.5 && longitude in -18.0..-11.0
        ) { "Les coordonnées doivent correspondre à un lieu situé au Sénégal" }
        return "/api/v1/employers/jobs" to JSONObject().apply {
            put("title", cleanTitle); put("region_code", regionCode); put("city", cleanCity); put("description", cleanDescription)
            if (latitude != null && longitude != null) { put("latitude", latitude); put("longitude", longitude) }
        }
    }

    fun createEmployerJob(
        base: String, token: String, title: String, regionCode: String, city: String,
        description: String, latitude: Double? = null, longitude: Double? = null
    ): JSONObject {
        require(token.isNotBlank()) { "Session employeur requise" }
        val (path, payload) = buildEmployerJobRequest(title, regionCode, city, description, latitude, longitude)
        return postJson(base, path, payload, token)
    }

    fun listEmployerJobs(base: String, token: String): JSONObject {
        require(token.isNotBlank()) { "Session employeur requise" }
        return get(base, "/api/v1/employers/jobs", token)
    }

    fun buildSenegalJobsPath(
        regionCode: String? = null, city: String? = null, query: String? = null,
        latitude: Double? = null, longitude: Double? = null, radiusKm: Int = 25, limit: Int = 50
    ): String {
        require((latitude == null) == (longitude == null)) { "Latitude et longitude doivent être fournies ensemble" }
        require(radiusKm in 1..100 && limit in 1..100) { "Paramètres de recherche invalides" }
        if (latitude != null && longitude != null) require(
            latitude.isFinite() && longitude.isFinite() && latitude in 12.0..17.5 && longitude in -18.0..-11.0
        ) { "Position hors du Sénégal" }
        val params = mutableListOf<String>()
        regionCode?.trim()?.takeIf { it.isNotEmpty() }?.let {
            require(it in setOf("DK","DB","FK","KA","KL","KE","KD","LG","MT","SL","SE","TC","TH","ZG")) { "Code de région inconnu" }
            params += "region_code=" + java.net.URLEncoder.encode(it, "UTF-8")
        }
        city?.trim()?.takeIf { it.isNotEmpty() }?.let {
            require(it.length in 2..100) { "Ville invalide" }
            params += "city=" + java.net.URLEncoder.encode(it, "UTF-8")
        }
        query?.trim()?.takeIf { it.isNotEmpty() }?.let {
            require(it.length in 2..120) { "Recherche trop courte ou trop longue" }
            params += "q=" + java.net.URLEncoder.encode(it, "UTF-8")
        }
        if (latitude != null && longitude != null) {
            params += "latitude=" + latitude.toString()
            params += "longitude=" + longitude.toString()
            params += "radius_km=" + radiusKm.toString()
        }
        params += "limit=" + limit.toString()
        return "/api/v1/senegal/jobs?" + params.joinToString("&")
    }

    fun searchSenegalJobs(
        base: String, regionCode: String? = null, city: String? = null, query: String? = null,
        latitude: Double? = null, longitude: Double? = null, radiusKm: Int = 25, limit: Int = 50
    ): JSONObject = get(base, buildSenegalJobsPath(regionCode, city, query, latitude, longitude, radiusKm, limit))

}
