package com.kamouvision.app

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Versioned, user-triggered backup for local candidate data.
 * Server configuration, cached feeds, notification flags and UI preferences are excluded.
 */
object LocalBackup {
    const val FORMAT = "kamou-vision-local-backup"
    const val VERSION = 1
    const val MAX_BYTES = 2 * 1024 * 1024
    private val allowedDataKeys = setOf(
        "favorite_ids", "application_statuses", "application_updated_at",
        "offline_application_drafts", "assistant_destination"
    )

    fun export(prefs: SharedPreferences): String {
        val data = JSONObject()
        val favorites = prefs.getStringSet("favorite_ids", emptySet()) ?: emptySet()
        require(favorites.size <= 5000) { "Trop de favoris pour la sauvegarde." }
        val favoriteArray = JSONArray()
        favorites.sorted().forEach { favoriteArray.put(it) }
        data.put("favorite_ids", favoriteArray)
        data.put("application_statuses", JSONObject(prefs.getString("application_statuses", "{}") ?: "{}"))
        data.put("application_updated_at", JSONObject(prefs.getString("application_updated_at", "{}") ?: "{}"))
        val drafts = JSONArray(prefs.getString("offline_application_drafts", "[]") ?: "[]")
        require(drafts.length() <= 5000) { "Trop de candidatures préparées hors ligne." }
        data.put("offline_application_drafts", drafts)
        val profile = JSONObject()
        prefs.all.entries
            .filter { it.key.startsWith("profile_") && it.value is String }
            .sortedBy { it.key }
            .forEach { (key, value) ->
                val text = value as String
                require(text.length <= 10000) { "Un champ du profil est trop volumineux." }
                profile.put(key, text)
            }
        data.put("profile", profile)
        prefs.getString("assistant_destination", null)?.let { data.put("assistant_destination", it) }

        val result = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("created_at", System.currentTimeMillis())
            .put("data", data)
            .toString(2)
        require(result.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) {
            "La sauvegarde dépasse la taille maximale de 2 Mio."
        }
        return result
    }

    /** Validate the entire file before changing preferences. Returns imported item counts. */
    fun import(prefs: SharedPreferences, json: String): String {
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) {
            "Fichier trop volumineux (maximum 2 Mio)."
        }
        val root = JSONObject(json)
        require(root.optString("format") == FORMAT) { "Ce fichier n'est pas une sauvegarde KAMOU VISION." }
        require(root.optInt("version", -1) == VERSION) { "Version de sauvegarde non prise en charge." }
        require(root.has("created_at") && root.optLong("created_at", -1) > 0) { "Date de sauvegarde invalide." }
        val data = root.optJSONObject("data") ?: throw IllegalArgumentException("Données de sauvegarde absentes.")
        val unknown = data.keys().asSequence().filter { it !in allowedDataKeys && it != "profile" }.toList()
        require(unknown.isEmpty()) { "Le fichier contient des champs non reconnus." }

        val favArray = data.optJSONArray("favorite_ids") ?: throw IllegalArgumentException("Liste de favoris absente.")
        require(favArray.length() <= 5000) { "Trop de favoris." }
        val favorites = linkedSetOf<String>()
        for (i in 0 until favArray.length()) {
            val id = favArray.optString(i, "")
            require(id.isNotBlank() && id.length <= 512) { "Identifiant de favori invalide." }
            require(favorites.add(id)) { "Favori dupliqué." }
        }

        val statuses = data.optJSONObject("application_statuses") ?: JSONObject()
        val dates = data.optJSONObject("application_updated_at") ?: JSONObject()
        require(statuses.length() <= 5000 && dates.length() <= 5000) { "Trop d'éléments dans le suivi." }
        val drafts = data.optJSONArray("offline_application_drafts") ?: JSONArray()
        require(drafts.length() <= 5000) { "Trop de candidatures préparées hors ligne." }
        val validatedDrafts = JSONArray()
        val seenDraftIds = mutableSetOf<String>()
        val draftFields = setOf("id", "title", "employer", "country", "location", "url", "summary", "saved_at", "status")
        for (i in 0 until drafts.length()) {
            val draft = drafts.optJSONObject(i) ?: throw IllegalArgumentException("Candidature hors ligne invalide.")
            val unknownFields = draft.keys().asSequence().filter { it !in draftFields }.toList()
            require(unknownFields.isEmpty()) { "La candidature hors ligne contient des champs inconnus." }
            require(draftFields.all { draft.has(it) }) { "La candidature hors ligne est incomplète." }
            val id = draft.optString("id", "")
            require(id.isNotBlank() && id.length <= 512 && seenDraftIds.add(id)) {
                "Identifiant de candidature hors ligne invalide ou dupliqué."
            }
            for (field in draftFields - setOf("saved_at")) {
                val value = draft.optString(field, "")
                val maxLength = if (field == "summary") 10000 else if (field == "url") 2048 else 1000
                require(value.length <= maxLength) { "Champ de candidature hors ligne trop volumineux." }
            }
            val url = draft.optString("url", "")
            require(url.isBlank() || Api.isSafeHttpsUrl(url)) { "Adresse de candidature non sécurisée." }
            require(draft.optLong("saved_at", -1) > 0) { "Date de candidature hors ligne invalide." }
            validatedDrafts.put(JSONObject(draft.toString()))
        }
        val statusMap = linkedMapOf<String, String>()
        val statusKeys = statuses.keys()
        while (statusKeys.hasNext()) {
            val key = statusKeys.next()
            val value = statuses.optString(key, "")
            require(key.isNotBlank() && key.length <= 512 && value.isNotBlank() && value.length <= 80) {
                "Statut de candidature invalide."
            }
            statusMap[key] = value
        }
        val dateMap = linkedMapOf<String, Long>()
        val dateKeys = dates.keys()
        while (dateKeys.hasNext()) {
            val key = dateKeys.next()
            val value = dates.optLong(key, -1)
            require(key.isNotBlank() && key.length <= 512 && value > 0) { "Date de suivi invalide." }
            dateMap[key] = value
        }

        val profile = data.optJSONObject("profile") ?: JSONObject()
        require(profile.length() <= 80) { "Profil trop volumineux." }
        val profileValues = linkedMapOf<String, String>()
        val profileKeys = profile.keys()
        while (profileKeys.hasNext()) {
            val key = profileKeys.next()
            val value = profile.optString(key, "")
            require(key.startsWith("profile_") && key.length <= 100 && value.length <= 10000) {
                "Champ de profil invalide."
            }
            profileValues[key] = value
        }
        val destination = data.optString("assistant_destination", "")
        require(destination.length <= 500) { "Destination invalide." }

        val editor = prefs.edit()
            .putStringSet("favorite_ids", favorites)
            .putString("application_statuses", JSONObject(statusMap).toString())
            .putString("application_updated_at", JSONObject(dateMap).toString())
            .putString("offline_application_drafts", validatedDrafts.toString())
        prefs.all.keys.filter { it.startsWith("profile_") }.forEach { editor.remove(it) }
        profileValues.forEach { (key, value) -> editor.putString(key, value) }
        if (data.has("assistant_destination")) editor.putString("assistant_destination", destination)
        else editor.remove("assistant_destination")
        require(editor.commit()) { "Impossible d'enregistrer la sauvegarde sur cet appareil." }
        return "${favorites.size} favoris, ${statusMap.size} candidatures suivies, ${validatedDrafts.length()} préparations hors ligne et ${profileValues.size} champs de profil restaurés."
    }
}
