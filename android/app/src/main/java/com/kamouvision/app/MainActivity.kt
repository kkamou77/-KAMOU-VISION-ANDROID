package com.kamouvision.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.work.*
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    companion object { const val DEFAULT_API_BASE = "https://raw.githubusercontent.com/kkamou77/-KAMOU-VISION-ANDROID/main/docs" }
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var searchField: EditText
    private var opportunities: List<Opportunity> = emptyList()
    private var favoriteIds: Set<String> = emptySet()
    private var showFavoritesOnly = false
    private var showTrackedOnly = false
    private var applicationStatuses: MutableMap<String, String> = mutableMapOf()
    private val prefs by lazy { getSharedPreferences("kamou", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        favoriteIds = prefs.getStringSet("favorite_ids", emptySet())?.toSet() ?: emptySet()
        try {
            val savedStatuses = org.json.JSONObject(prefs.getString("application_statuses", "{}") ?: "{}")
            savedStatuses.keys().forEach { key -> applicationStatuses[key] = savedStatuses.optString(key) }
        } catch (_: Exception) {
            applicationStatuses.clear()
        }
        requestNotificationPermission()
        scheduleSync()
        buildUi()
        refresh()
    }

    private fun buildUi() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 30, 28, 24); setBackgroundColor(0xFFF5F7F6.toInt()) }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply { text = "KAMOU VISION"; textSize = 26f; setTextColor(0xFF0B3328.toInt()); typeface = Typeface.DEFAULT_BOLD })
        content.addView(TextView(this).apply { text = "Radar européen de l'emploi et des voies légales"; textSize = 14f; setTextColor(0xFF52645D.toInt()); setPadding(0, 4, 0, 18) })
        status = TextView(this).apply { textSize = 14f; setTextColor(0xFF8A4B08.toInt()); setPadding(16, 14, 16, 14); setBackgroundColor(0xFFFFF0D8.toInt()) }
        content.addView(status)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 14, 0, 14) }
        actions.addView(button("Actualiser", ::refresh), LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(button("Serveur", ::configureServer), LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(button("Favoris", {
            showFavoritesOnly = !showFavoritesOnly
            status.text = if (showFavoritesOnly) "Affichage des opportunités enregistrées" else "Affichage de toutes les opportunités"
            renderOpportunities()
        }), LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(button("Suivi", {
            showTrackedOnly = !showTrackedOnly
            status.text = if (showTrackedOnly) "Affichage des candidatures suivies" else "Affichage de toutes les opportunités"
            renderOpportunities()
        }), LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(actions)
        content.addView(TextView(this).apply { text = "CANDIDATURES DEPUIS L'ÉTRANGER"; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF0B3328.toInt()); setPadding(0, 8, 0, 6) })
        content.addView(TextView(this).apply {
            text = "Portugal · Le portail public IEFP propose une rubrique d'offres destinée aux candidats hors UE qui ne résident pas au Portugal. Une sélection par l'employeur et un contrat ou une promesse de contrat restent nécessaires pour demander le visa de travail."
            textSize = 13f
            setTextColor(0xFF52645D.toInt())
            setPadding(0, 0, 0, 8)
        })
        content.addView(button("Consulter les offres IEFP pour non-résidents", ::openOfficialPortugalPortal))
        content.addView(TextView(this).apply { text = "OPPORTUNITÉS DÉTECTÉES"; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF0B3328.toInt()); setPadding(0, 16, 0, 12) })
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        searchField = EditText(this).apply { hint = "Rechercher un métier, pays ou employeur"; setSingleLine(true); addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {} ; override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderOpportunities() }; override fun afterTextChanged(s: android.text.Editable?) {} }) }
        content.addView(searchField)
        content.addView(results)
        content.addView(TextView(this).apply { text = "Synchronisation périodique par Android. Les offres collectées restent à vérifier tant que les preuves relatives à l’employeur, au recrutement depuis le Sénégal et au visa ne sont pas confirmées."; textSize = 12f; setTextColor(0xFF63736C.toInt()); setPadding(0, 22, 0, 12) })
        scroll.addView(content); root.addView(scroll); setContentView(root)
    }

    private fun button(label: String, action: () -> Unit): Button = Button(this).apply { text = label; setOnClickListener { action() } }

    private fun configureServer() {
        val field = EditText(this).apply { hint = "Adresse HTTPS de l’API"; setSingleLine(true); setText(prefs.getString("api_base", DEFAULT_API_BASE)) }
        AlertDialog.Builder(this).setTitle("Adresse du serveur KAMOU").setMessage("Adresse HTTPS de l’API publique gratuite KAMOU VISION. L’adresse HTTPS gratuite est préremplie automatiquement.")
            .setView(field).setNegativeButton("Annuler", null).setPositiveButton("Enregistrer") { _, _ ->
                val value = field.text.toString().trim().trimEnd('/')
                if (value.startsWith("https://")) { prefs.edit().putString("api_base", value).apply(); refresh() }
                else status.text = "Adresse refusée : HTTPS obligatoire."
            }.show()
    }

    private fun refresh() {
        val base = (prefs.getString("api_base", DEFAULT_API_BASE) ?: DEFAULT_API_BASE).ifBlank { DEFAULT_API_BASE }
        if (base.isBlank()) {
            status.text = "Configuration de l’API gratuite KAMOU VISION indisponible."
            results.addView(TextView(this).apply { text = "Aucune offre collectée pour le moment. La connexion à l’API est configurée automatiquement."; textSize = 14f; setPadding(0, 12, 0, 12) })
            return
        }
        status.text = "Connexion au serveur…"
        Thread {
            try {
                val json = Api.get(base, Api.OPPORTUNITIES_PATH)
                val arr = json.optJSONArray("items") ?: org.json.JSONArray()
                val rows = mutableListOf<Opportunity>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    rows.add(Opportunity(
                        o.optString("id"),
                        o.optString("title", "Poste non précisé"),
                        o.optString("employer").ifBlank { "Employeur non précisé" },
                        o.optString("country").ifBlank { "Pays non précisé" },
                        o.optString("status", "À vérifier"),
                        o.optString("url", ""),
                        o.optString("summary", ""),
                        o.optString("location", ""),
                        o.optString("last_verified_at", ""),
                        o.optString("review_due_at", "")
                    ))
                }
                runOnUiThread {
                    opportunities = rows
                    val apiStatus = json.optString("status", "")
                    status.text = when {
                        rows.isEmpty() -> "Serveur connecté · Aucune annonce collectée pour le moment"
                        apiStatus == "DONNEES_A_VERIFIER" -> "Serveur connecté · ${rows.size} piste(s), à vérifier"
                        else -> "Serveur connecté · ${rows.size} opportunité(s) reçue(s)"
                    }
                    renderOpportunities()
                }
            }
            catch (e: Exception) { runOnUiThread {
                status.text = if (opportunities.isEmpty()) {
                    "Serveur indisponible : ${e.message ?: "erreur réseau"}"
                } else {
                    "Actualisation impossible · anciennes données conservées"
                }
                renderOpportunities()
            } }
        }.start()
    }

    private fun renderOpportunities() {
        results.removeAllViews()
        val query = if (::searchField.isInitialized) searchField.text.toString().trim().lowercase() else ""
        val visible = opportunities.filter { row ->
            (!showFavoritesOnly || favoriteIds.contains(row.id)) &&
                (!showTrackedOnly || applicationStatuses.containsKey(row.id)) &&
                (query.isBlank() || listOf(row.title, row.employer, row.country, row.location, row.summary).any { value -> value.lowercase().contains(query) })
        }
        if (visible.isEmpty()) {
            results.addView(TextView(this).apply { text = when {
                showTrackedOnly && applicationStatuses.isEmpty() -> "Aucune candidature suivie pour le moment."
                showFavoritesOnly && opportunities.isNotEmpty() -> "Aucun favori enregistré pour le moment."
                opportunities.isEmpty() -> "Aucune opportunité publiée pour le moment. Les annonces apparaîtront après validation des sources."
                else -> "Aucun résultat pour cette recherche."
            }; textSize = 14f; setTextColor(0xFF52645D.toInt()); setPadding(0, 12, 0, 12) })
            return
        }
        visible.forEach { row ->
                        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16, 14, 16, 14); setBackgroundColor(0xFFFFFFFF.toInt()); val p = LinearLayout.LayoutParams(-1, -2); p.bottomMargin = 12; layoutParams = p }
                        card.addView(TextView(this).apply { text = row.title; textSize = 17f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF173C30.toInt()) })
                        card.addView(TextView(this).apply { text = "${row.employer} · ${row.country}${if (row.location.isNotBlank()) "\n${row.location}" else ""}\nStatut : ${row.status}"; textSize = 13f; setTextColor(0xFF52645D.toInt()); setPadding(0, 6, 0, 0) })
                        if (row.lastVerifiedAt.isNotBlank()) card.addView(TextView(this).apply {
                            text = "Contrôle source : ${row.lastVerifiedAt}" + if (row.reviewDueAt.isNotBlank()) " · À revérifier : ${row.reviewDueAt}" else ""
                            textSize = 11f
                            setTextColor(0xFF63736C.toInt())
                            setPadding(0, 6, 0, 0)
                        })
                        if (row.summary.isNotBlank()) card.addView(TextView(this).apply { text = row.summary; textSize = 13f; setTextColor(0xFF34443D.toInt()); setPadding(0, 8, 0, 0) })
                        card.addView(TextView(this).apply { text = if (row.url.isNotBlank()) "Ouvrir l'annonce ↗" else "Lien non disponible"; textSize = 13f; setTextColor(0xFF126B50.toInt()); setPadding(0, 10, 0, 0) })
                        card.addView(button(
                            if (favoriteIds.contains(row.id)) "Retirer des favoris" else "Ajouter aux favoris"
                        ) { toggleFavorite(row.id) })
                        card.addView(button(
                            "Suivi : ${applicationStatuses[row.id] ?: "Non commencé"}"
                        ) { chooseApplicationStatus(row.id) })
                        if (row.url.startsWith("https://")) {
                            card.setOnClickListener { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(row.url))) } catch (_: Exception) { Toast.makeText(this, "Impossible d'ouvrir ce lien", Toast.LENGTH_SHORT).show() } }
                        }
                        results.addView(card)
        }
    }

    private fun openOfficialPortugalPortal() {
        val url = "https://iefponline.iefp.pt/IEFP/pesquisas/search.do?candEstadosTerceiros=true&cat=ofertaEmprego"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, "Impossible d'ouvrir le portail IEFP", Toast.LENGTH_SHORT).show()
        }
    }

    private fun chooseApplicationStatus(id: String) {
        val choices = arrayOf("Non commencé", "À étudier", "Candidature envoyée", "Entretien", "Offre reçue", "Refusée", "Abandonnée")
        val current = applicationStatuses[id]
        val selected = choices.indexOf(current ?: "Non commencé").coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Suivi de candidature")
            .setSingleChoiceItems(choices, selected) { dialog, which ->
                if (which == 0) applicationStatuses.remove(id)
                else applicationStatuses[id] = choices[which]
                val saved = org.json.JSONObject()
                applicationStatuses.forEach { (key, value) -> saved.put(key, value) }
                prefs.edit().putString("application_statuses", saved.toString()).apply()
                dialog.dismiss()
                renderOpportunities()
            }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun toggleFavorite(id: String) {
        val updated = favoriteIds.toMutableSet()
        if (!updated.add(id)) updated.remove(id)
        favoriteIds = updated.toSet()
        prefs.edit().putStringSet("favorite_ids", favoriteIds).apply()
        renderOpportunities()
    }

    private fun scheduleSync() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("kamou-background-sync", ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 501)
    }
}
