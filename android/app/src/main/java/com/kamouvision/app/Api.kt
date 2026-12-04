package com.kamouvision.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

 data class Opportunity(val id: String, val title: String, val employer: String, val country: String, val status: String, val url: String, val summary: String = "", val location: String = "", val lastVerifiedAt: String = "", val reviewDueAt: String = "", val publicationType: String = "INFORMATION", val category: String = "Informations", val sourceName: String = "Source non précisée", val sourceReferenceUrl: String = "", val publishedAt: String = "", val collectedAt: String = "", val deadline: String = "")

object Api {
    const val OPPORTUNITIES_PATH = "/api/v1/opportunities.json"
    fun get(base: String, path: String): JSONObject {
        val clean = base.trim().trimEnd('/')
        require(clean.startsWith("https://")) { "L'adresse du serveur doit commencer par https://" }
        val conn = (URL(clean + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 12000; readTimeout = 12000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            require(conn.url.protocol.equals("https", ignoreCase = true)) {
                "Redirection non sécurisée refusée"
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
        } finally { conn.disconnect() }
    }
}
