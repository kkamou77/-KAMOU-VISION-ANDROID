package com.kamouvision.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class Opportunity(val id: String, val title: String, val employer: String, val country: String, val status: String, val url: String, val summary: String = "", val location: String = "", val lastVerifiedAt: String = "", val reviewDueAt: String = "", val publicationType: String = "INFORMATION", val category: String = "Informations", val sourceName: String = "Source non précisée", val sourceReferenceUrl: String = "", val publishedAt: String = "", val collectedAt: String = "", val deadline: String = "")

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

    fun get(base: String, path: String): JSONObject {
        val clean = normalizeBase(base)
        val conn = (URL(clean + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 12000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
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
