package com.kamouvision.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

 data class Opportunity(val id: String, val title: String, val employer: String, val country: String, val status: String, val url: String, val summary: String = "")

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
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) throw IllegalStateException("Serveur HTTP $code")
            return JSONObject(body)
        } finally { conn.disconnect() }
    }
}
