package com.kamouvision.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.work.*
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    companion object {
        const val DEFAULT_API_BASE = "https://raw.githubusercontent.com/kkamou77/-KAMOU-VISION-ANDROID/main/docs"
        private const val NAVY = 0xFF12313A.toInt()
        private const val GOLD = 0xFFD5AD62.toInt()
        private const val INK = 0xFF172B32.toInt()
        private const val MUTED = 0xFF5D6C70.toInt()
        private const val BG = 0xFFF4F7F6.toInt()
        private const val GREEN = 0xFF176B55.toInt()
        private const val VOICE_REQUEST = 710
    }

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var dashboardStats: LinearLayout
    private lateinit var searchField: EditText
    private var opportunities: List<Opportunity> = emptyList()
    private var favoriteIds: Set<String> = emptySet()
    private var showFavoritesOnly = false
    private var showTrackedOnly = false
    private var selectedJobTerms: List<String> = emptyList()
    private var selectedCountryFilter: String = ""
    private var applicationStatuses: MutableMap<String, String> = mutableMapOf()
    private val prefs by lazy { getSharedPreferences("kamou", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        favoriteIds = prefs.getStringSet("favorite_ids", emptySet())?.toSet() ?: emptySet()
        try {
            val saved = org.json.JSONObject(prefs.getString("application_statuses", "{}") ?: "{}")
            saved.keys().forEach { key -> applicationStatuses[key] = saved.optString(key) }
        } catch (_: Exception) { applicationStatuses.clear() }
        requestNotificationPermission()
        scheduleSync()
        buildUi()
        refresh()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float, color: Int = INK, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    private fun params(width: Int = ViewGroup.LayoutParams.MATCH_PARENT, height: Int = ViewGroup.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(width, height)

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFFFFFFFF.toInt())
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), 0xFFE1E7EE.toInt())
        }
        elevation = dp(1).toFloat()
        layoutParams = params().apply { bottomMargin = dp(12) }
    }

    private fun actionButton(label: String, action: () -> Unit, primary: Boolean = false): Button =
        Button(this).apply {
            text = label
            textSize = 14f
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            minHeight = dp(50)
            minimumHeight = dp(50)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setTextColor(NAVY)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (primary) GOLD.toInt() else 0xFFF5F7FA.toInt())
                cornerRadius = dp(14).toFloat()
                if (!primary) setStroke(dp(1), 0xFFDCE4EC.toInt())
            }
            elevation = dp(1).toFloat()
            contentDescription = label
            setOnClickListener { action() }
        }

    private fun buildUi() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = NAVY
        window.navigationBarColor = NAVY
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(28))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(14))
        }
        val mark = text("K", 27f, GOLD, true).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(NAVY)
                setShape(android.graphics.drawable.GradientDrawable.OVAL)
                setStroke(dp(2), GOLD)
            }
            layoutParams = params(dp(54), dp(54))
        }
        topBar.addView(mark)
        val brandWords = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        brandWords.addView(text("KAMOU VISION", 19f, NAVY, true))
        brandWords.addView(text("EMPLOI • MOBILITÉ • AVENIR", 10f, MUTED, true))
        topBar.addView(brandWords, LinearLayout.LayoutParams(0, -2, 1f))
        val menuButton = TextView(this).apply {
            text = "☰"
            textSize = 28f
            setTextColor(NAVY)
            gravity = Gravity.CENTER
            contentDescription = "Ouvrir le menu principal"
            setPadding(dp(12), dp(5), dp(8), dp(5))
            setOnClickListener { showMainMenu(this) }
        }
        topBar.addView(menuButton, params(dp(52), dp(52)))
        content.addView(topBar)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(20))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(NAVY, 0xFF174C6B.toInt())
            ).apply { cornerRadius = dp(24).toFloat() }
            elevation = dp(3).toFloat()
        }
        hero.addView(text("BIENVENUE SUR", 12f, 0xFFE8C77E.toInt(), true))
        hero.addView(text("KAMOU VISION", 27f, 0xFFFFFFFF.toInt(), true).apply {
            setPadding(0, dp(3), 0, dp(5))
        })
        hero.addView(text("Découvrez les opportunités d'emploi en Europe et avancez vers un projet professionnel légal.", 15f, 0xFFF2F6FA.toInt()).apply {
            setPadding(0, 0, 0, dp(16))
        })
        hero.addView(actionButton("⌕  Explorer les offres  ›", {
            showFavoritesOnly = false
            showTrackedOnly = false
            (content.parent as? ScrollView)?.smoothScrollTo(0, results.top)
        }, true))
        content.addView(hero, params().apply { bottomMargin = dp(18) })

        status = text("Connexion au serveur…", 12f, 0xFF77551B.toInt(), true).apply {
            setPadding(dp(13), dp(11), dp(13), dp(11))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFFFFF3D9.toInt())
                cornerRadius = dp(13).toFloat()
            }
        }
        content.addView(status, params().apply { bottomMargin = dp(18) })

        val dashboardHeading = horizontalRow()
        dashboardHeading.addView(text("Votre tableau de bord", 18f, NAVY, true),
            LinearLayout.LayoutParams(0, -2, 1f))
        dashboardHeading.addView(text("EN UN COUP D'ŒIL", 9f, MUTED, true))
        content.addView(dashboardHeading, params().apply { bottomMargin = dp(10) })

        dashboardStats = horizontalRow()
        renderDashboardStats()
        content.addView(dashboardStats, params().apply { bottomMargin = dp(20) })

        content.addView(text("Accès rapide", 18f, NAVY, true).apply {
            setPadding(0, 0, 0, dp(10))
        })
        val quickRow1 = horizontalRow()
        quickRow1.addView(quickCard("⌕", "Recherche guidée") { showGuidedSearch() },
            LinearLayout.LayoutParams(0, dp(100), 1f))
        quickRow1.addView(quickCard("✓", "Vérifier une offre") { showVerificationHelp() },
            LinearLayout.LayoutParams(0, dp(100), 1f).apply { leftMargin = dp(9) })
        content.addView(quickRow1, params().apply { bottomMargin = dp(9) })

        val quickRow2 = horizontalRow()
        quickRow2.addView(quickCard("♥", "Mes favoris") {
            showFavoritesOnly = true
            showTrackedOnly = false
            renderOpportunities()
            (content.parent as? ScrollView)?.smoothScrollTo(0, results.top)
        }, LinearLayout.LayoutParams(0, dp(100), 1f))
        quickRow2.addView(quickCard("▤", "Mes candidatures") {
            showTrackedOnly = true
            showFavoritesOnly = false
            renderOpportunities()
            (content.parent as? ScrollView)?.smoothScrollTo(0, results.top)
        }, LinearLayout.LayoutParams(0, dp(100), 1f).apply { leftMargin = dp(9) })
        content.addView(quickRow2, params().apply { bottomMargin = dp(18) })

        val opportunityBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFFFFF5E2.toInt())
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), 0xFFF0D9A8.toInt())
            }
            setOnClickListener {
                showFavoritesOnly = false
                showTrackedOnly = false
                (content.parent as? ScrollView)?.smoothScrollTo(0, results.top)
            }
        }
        opportunityBanner.addView(text("✓", 24f, NAVY, true).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(GOLD.toInt())
                setShape(android.graphics.drawable.GradientDrawable.OVAL)
            }
            layoutParams = params(dp(44), dp(44))
        })
        opportunityBanner.addView(text("Pistes d'emploi à examiner\nChaque annonce doit être vérifiée", 13f, INK, true).apply {
            setPadding(dp(12), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        opportunityBanner.addView(text("›", 28f, NAVY, true))
        content.addView(opportunityBanner, params().apply { bottomMargin = dp(20) })

        val profileCard = card()
        profileCard.addView(text("VOTRE PROFIL PROFESSIONNEL", 12f, NAVY, true))
        profileCard.addView(text("Complétez vos informations pour mieux cibler les offres adaptées à votre expérience.", 14f, INK).apply {
            setPadding(0, dp(6), 0, dp(10))
        })
        profileCard.addView(actionButton("Créer / modifier mon profil", ::showProfileEditor, false))
        content.addView(profileCard)

        val portalCard = card()
        portalCard.addView(text("CANDIDATER DEPUIS L'ÉTRANGER", 12f, NAVY, true))
        portalCard.addView(text("Consultez aussi les offres officielles ouvertes aux candidats hors UE. Un recrutement et un visa restent soumis aux conditions légales.", 14f, INK).apply {
            setPadding(0, dp(6), 0, dp(10))
        })
        portalCard.addView(actionButton("Voir les offres officielles du Portugal", ::openOfficialPortugalPortal, false))
        content.addView(portalCard)

        val heading = horizontalRow()
        heading.addView(text("Offres d'emploi", 18f, NAVY, true), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(actionButton("Actualiser", ::refresh, false), params(dp(112), dp(46)))
        content.addView(heading, params().apply { topMargin = dp(8); bottomMargin = dp(10) })

        val searchRow = horizontalRow()
        searchField = EditText(this).apply {
            hint = "Métier, pays ou entreprise"
            textSize = 15f
            setSingleLine(true)
            setTextColor(INK)
            setHintTextColor(MUTED)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFFFFFFFF.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0xFFDCE4EB.toInt())
            }
            contentDescription = "Rechercher un métier, un pays ou une entreprise"
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderOpportunities() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        searchRow.addView(searchField, LinearLayout.LayoutParams(0, dp(54), 1f))
        searchRow.addView(actionButton("🎙", ::startVoiceSearch, false).apply {
            contentDescription = "Rechercher en parlant"
        }, params(dp(58), dp(54)).apply { leftMargin = dp(8) })
        content.addView(searchRow, params().apply { bottomMargin = dp(12) })

        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(results)
        content.addView(text("Les annonces affichées doivent être vérifiées. Une offre ne garantit ni embauche ni visa. Ne payez jamais pour obtenir un emploi.", 12f, MUTED).apply {
            setPadding(0, dp(14), 0, dp(18))
        })

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        androidx.core.view.ViewCompat.requestApplyInsets(root)
    }

    private fun renderDashboardStats() {
        if (!::dashboardStats.isInitialized) return
        dashboardStats.removeAllViews()
        val offersCount = opportunities.size
        val trackedCount = applicationStatuses.size
        val alertsCount = opportunities.count {
            it.status.contains("VERIF", true) || it.status.contains("A_VERIFIER", true)
        }
        dashboardStats.addView(statCard(offersCount.toString(), "Offres", "▣", NAVY),
            LinearLayout.LayoutParams(0, -2, 1f))
        dashboardStats.addView(statCard(favoriteIds.size.toString(), "Favoris", "♥", GOLD),
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(7) })
        dashboardStats.addView(statCard(trackedCount.toString(), "Suivis", "▤", NAVY),
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(7) })
        dashboardStats.addView(statCard(alertsCount.toString(), "À vérifier", "!", GOLD),
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(7) })
    }

    private fun statCard(value: String, label: String, symbol: String, accent: Int): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(11), dp(4), dp(11))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (accent == GOLD.toInt()) 0xFFFFF7E9.toInt() else 0xFFFFFFFF.toInt())
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), 0xFFE1E8EF.toInt())
            }
            addView(text(symbol, 18f, accent, true).apply { gravity = Gravity.CENTER })
            addView(text(value, 22f, INK, true).apply { gravity = Gravity.CENTER })
            addView(text(label, 10f, MUTED, true).apply { gravity = Gravity.CENTER })
        }

    private fun quickCard(symbol: String, label: String, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFFFFFFFF.toInt())
                cornerRadius = dp(17).toFloat()
                setStroke(dp(1), 0xFFE0E7EF.toInt())
            }
            elevation = dp(1).toFloat()
            addView(text(symbol, 27f, NAVY, true).apply { gravity = Gravity.CENTER })
            addView(text(label, 12f, INK, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            })
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    private fun showMainMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val items = listOf(
            "Accueil", "Offres d'emploi", "Recherche guidée", "Vérifier une offre",
            "Mes favoris", "Mes candidatures", "Mon profil", "Aide", "Configuration du serveur"
        )
        items.forEach { popup.menu.add(it) }
        popup.setOnMenuItemClickListener { item ->
            when (items.indexOf(item.title.toString())) {
                0 -> {
                    showFavoritesOnly = false
                    showTrackedOnly = false
                    searchField.setText("")
                    (content.parent as? ScrollView)?.smoothScrollTo(0, 0)
                }
                1 -> {
                    showFavoritesOnly = false
                    showTrackedOnly = false
                    (content.parent as? ScrollView)?.smoothScrollTo(0, results.top)
                }
                2 -> showGuidedSearch()
                3 -> showVerificationHelp()
                4 -> {
                    showFavoritesOnly = true
                    showTrackedOnly = false
                    renderOpportunities()
                    (content.parent as? ScrollView)?.smoothScrollTo(0, results.top)
                }
                5 -> {
                    showTrackedOnly = true
                    showFavoritesOnly = false
                    renderOpportunities()
                    (content.parent as? ScrollView)?.smoothScrollTo(0, results.top)
                }
                6 -> showProfileEditor()
                7 -> showHelp()
                8 -> configureServer()
            }
            true
        }
        popup.show()
    }

    private fun horizontalRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun weighted() = LinearLayout.LayoutParams(0, dp(62), 1f)

    private fun buildBottomNavigation(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(7), dp(8), dp(7))
        setBackgroundColor(NAVY)
        addView(navButton("Accueil") {
            showFavoritesOnly = false; showTrackedOnly = false
            searchField.setText("")
            content.parent?.let { (it as ScrollView).smoothScrollTo(0, 0) }
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        addView(navButton("Offres") {
            showFavoritesOnly = false; showTrackedOnly = false
            content.parent?.let { (it as ScrollView).smoothScrollTo(0, dp(700)) }
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        addView(navButton("Suivi") {
            showTrackedOnly = true; showFavoritesOnly = false
            renderOpportunities()
            content.parent?.let { (it as ScrollView).smoothScrollTo(0, dp(700)) }
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        addView(navButton("Aide") { showHelp() }, LinearLayout.LayoutParams(0, dp(54), 1f))
    }

    private fun navButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 13f
        setTextColor(0xFFFFFFFF.toInt())
        backgroundTintList = android.content.res.ColorStateList.valueOf(NAVY)
        minHeight = dp(48)
        setOnClickListener { action() }
    }


    private fun showProfileEditor() {
        val fields = listOf(
            "full_name" to "Nom et prénom",
            "profession" to "Métier recherché",
            "experience" to "Années d'expérience",
            "skills" to "Compétences principales",
            "languages" to "Langues parlées",
            "country" to "Pays de résidence",
            "email" to "Adresse e-mail (facultatif)",
            "phone" to "Téléphone (facultatif)"
        )
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val editors = linkedMapOf<String, EditText>()
        fields.forEach { (key, hint) ->
            val editor = EditText(this).apply {
                this.hint = hint
                textSize = 16f
                setSingleLine(key != "skills" && key != "languages")
                setText(prefs.getString("profile_$key", ""))
                inputType = when (key) {
                    "email" -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                    "phone" -> android.text.InputType.TYPE_CLASS_PHONE
                    "experience" -> android.text.InputType.TYPE_CLASS_NUMBER
                    else -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                }
                contentDescription = hint
            }
            editors[key] = editor
            container.addView(editor, params().apply { bottomMargin = dp(5) })
        }
        val scroll = ScrollView(this).apply { addView(container) }
        AlertDialog.Builder(this)
            .setTitle("Mon profil professionnel")
            .setMessage("Remplissez les champs utiles. Ne saisissez que des informations exactes.")
            .setView(scroll)
            .setNegativeButton("Annuler", null)
            .setNeutralButton("Voir mon profil") { _, _ -> showProfileSummary() }
            .setPositiveButton("Enregistrer") { _, _ ->
                val editor = prefs.edit()
                editors.forEach { (key, field) -> editor.putString("profile_$key", field.text.toString().trim()) }
                editor.apply()
                Toast.makeText(this, "Profil enregistré sur cet appareil.", Toast.LENGTH_LONG).show()
            }
            .show()
    }

    private fun showProfileSummary() {
        val labels = listOf(
            "full_name" to "Nom",
            "profession" to "Métier",
            "experience" to "Expérience",
            "skills" to "Compétences",
            "languages" to "Langues",
            "country" to "Résidence",
            "email" to "E-mail",
            "phone" to "Téléphone"
        )
        val lines = labels.mapNotNull { (key, label) ->
            prefs.getString("profile_$key", "")?.takeIf { it.isNotBlank() }?.let { "$label : $it" }
        }
        AlertDialog.Builder(this)
            .setTitle("Mon profil enregistré")
            .setMessage(if (lines.isEmpty()) "Aucune information enregistrée. Ouvrez « Créer / modifier mon profil » pour commencer." else lines.joinToString("\n\n"))
            .setPositiveButton("Fermer", null)
            .show()
    }

    private fun showGuidedSearch() {
        val jobs = arrayOf("Bâtiment / maçonnerie", "Agriculture / élevage", "Usine / production", "Hôtellerie / restauration", "Nettoyage", "Transport / logistique", "Tous les métiers")
        AlertDialog.Builder(this)
            .setTitle("1 sur 2 — Quel travail cherchez-vous ?")
            .setItems(jobs) { _, which ->
                val job = jobs[which]
                val countries = arrayOf("Tous les pays", "Italie", "Portugal", "France", "Allemagne", "Irlande", "Espagne", "Luxembourg")
                AlertDialog.Builder(this)
                    .setTitle("2 sur 2 — Dans quel pays ?")
                    .setItems(countries) { _, countryIndex ->
                        val country = countries[countryIndex]
                        selectedJobTerms = when (which) {
                            0 -> listOf("maçon", "maçonnerie", "bâtiment", "coffreur", "ferrailleur")
                            1 -> listOf("agriculture", "agricole", "élevage", "ferme", "saisonnier")
                            2 -> listOf("usine", "production", "ouvrier", "fabrication", "industrie")
                            3 -> listOf("hôtel", "restaurant", "cuisine", "serveur", "hôtellerie")
                            4 -> listOf("nettoyage", "agent", "propreté", "entretien")
                            5 -> listOf("transport", "logistique", "chauffeur", "entrepôt", "magasinier")
                            else -> emptyList()
                        }
                        selectedCountryFilter = if (country.startsWith("Tous")) "" else country
                        searchField.setText("")
                        showFavoritesOnly = false; showTrackedOnly = false
                        renderOpportunities()
                        Toast.makeText(this, "Filtres appliqués : $job · $country", Toast.LENGTH_LONG).show()
                    }
                    .setNegativeButton("Retour", null)
                    .show()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showVerificationHelp() {
        AlertDialog.Builder(this)
            .setTitle("Reconnaître une offre fiable")
            .setMessage("KAMOU VISION distingue plusieurs contrôles :\n\n• L'entreprise existe-t-elle ?\n• L'annonce est-elle encore publiée ?\n• L'employeur accepte-t-il les candidatures depuis le Sénégal ?\n• Les conditions de visa sont-elles documentées ?\n\n« À vérifier » ne signifie pas « confirmé ». Ne payez jamais un recruteur pour obtenir un emploi.")
            .setPositiveButton("J'ai compris", null)
            .show()
    }

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle("Aide KAMOU VISION")
            .setMessage("1. Choisissez « Trouver un emploi ».\n2. Sélectionnez votre métier et le pays.\n3. Ouvrez une annonce pour lire la source.\n4. Enregistrez-la dans vos favoris ou ajoutez-la au suivi.\n5. Vérifiez toujours les conditions de recrutement et de visa.")
            .setPositiveButton("Fermer", null)
            .show()
    }

    private fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Dites le métier ou le pays recherché")
        }
        try { startActivityForResult(intent, VOICE_REQUEST) }
        catch (_: Exception) { Toast.makeText(this, "La recherche vocale n'est pas disponible sur ce téléphone.", Toast.LENGTH_LONG).show() }
    }

    @Deprecated("Deprecated by Android, retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VOICE_REQUEST && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) searchField.setText(spoken)
        }
    }

    private fun configureServer() {
        val field = EditText(this).apply {
            hint = "Adresse HTTPS de l'API"; setSingleLine(true)
            setText(prefs.getString("api_base", DEFAULT_API_BASE))
        }
        AlertDialog.Builder(this)
            .setTitle("Serveur KAMOU VISION")
            .setMessage("Adresse technique réservée à la configuration.")
            .setView(field)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer") { _, _ ->
                val value = field.text.toString().trim().trimEnd('/')
                if (value.startsWith("https://")) {
                    prefs.edit().putString("api_base", value).apply(); refresh()
                } else status.text = "Adresse refusée : HTTPS obligatoire."
            }.show()
    }

    private fun refresh() {
        val base = (prefs.getString("api_base", DEFAULT_API_BASE) ?: DEFAULT_API_BASE).ifBlank { DEFAULT_API_BASE }
        status.text = "Connexion au serveur…"
        Thread {
            try {
                val json = Api.get(base, Api.OPPORTUNITIES_PATH)
                val arr = json.optJSONArray("items") ?: org.json.JSONArray()
                val rows = mutableListOf<Opportunity>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    rows.add(Opportunity(
                        o.optString("id"), o.optString("title", "Poste non précisé"),
                        o.optString("employer").ifBlank { "Employeur non précisé" },
                        o.optString("country").ifBlank { "Pays non précisé" },
                        o.optString("status", "À vérifier"), o.optString("url", ""),
                        o.optString("summary", ""), o.optString("location", ""),
                        o.optString("last_verified_at", ""), o.optString("review_due_at", "")
                    ))
                }
                runOnUiThread {
                    opportunities = rows
                    renderDashboardStats()
                    val apiStatus = json.optString("status", "")
                    status.text = when {
                        rows.isEmpty() -> "Serveur connecté · aucune annonce collectée"
                        apiStatus == "DONNEES_A_VERIFIER" -> "Serveur connecté · ${rows.size} piste(s) à vérifier"
                        else -> "Serveur connecté · ${rows.size} opportunité(s)"
                    }
                    renderOpportunities()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = if (opportunities.isEmpty()) "Serveur indisponible · vérifiez votre connexion"
                    else "Actualisation impossible · anciennes données conservées"
                    renderOpportunities()
                }
            }
        }.start()
    }

    private fun renderOpportunities() {
        if (!::results.isInitialized) return
        results.removeAllViews()
        val query = if (::searchField.isInitialized) searchField.text.toString().trim().lowercase(Locale.ROOT) else ""
        val visible = opportunities.filter { row ->
            (!showFavoritesOnly || favoriteIds.contains(row.id)) &&
                (!showTrackedOnly || applicationStatuses.containsKey(row.id)) &&
                (selectedCountryFilter.isBlank() || row.country.contains(selectedCountryFilter, ignoreCase = true)) &&
                (selectedJobTerms.isEmpty() || selectedJobTerms.any { term ->
                    listOf(row.title, row.summary, row.employer).any { value -> value.contains(term, ignoreCase = true) }
                }) &&
                (query.isBlank() || listOf(row.title, row.employer, row.country, row.location, row.summary).any { it.lowercase(Locale.ROOT).contains(query) })
        }
        if (visible.isEmpty()) {
            val message = when {
                showTrackedOnly -> "Aucune candidature suivie pour le moment. Ouvrez une offre et choisissez « Suivi »."
                showFavoritesOnly -> "Aucun favori pour le moment. Touchez le cœur d'une offre pour la garder."
                opportunities.isEmpty() -> "Aucune offre disponible pour le moment. Réessayez plus tard."
                else -> "Aucune offre ne correspond à votre recherche. Essayez un autre métier ou pays."
            }
            results.addView(card().apply { addView(text(message, 15f, MUTED)) })
            return
        }
        visible.forEach { row ->
            val item = card()
            val heading = horizontalRow()
            val initials = row.employer.trim().take(1).uppercase(Locale.ROOT).ifBlank { "E" }
            heading.addView(text(initials, 21f, 0xFFFFFFFF.toInt(), true).apply {
                gravity = Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(NAVY); cornerRadius = dp(13).toFloat()
                }
                layoutParams = params(dp(48), dp(48))
            })
            val titleBlock = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            titleBlock.addView(text(row.title, 17f, NAVY, true))
            titleBlock.addView(text("${flagFor(row.country)}  ${row.employer}", 14f, MUTED, true))
            heading.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))
            item.addView(heading)
            item.addView(text("${row.country}${if (row.location.isNotBlank()) " · ${row.location}" else ""}", 13f, MUTED).apply {
                setPadding(0, dp(10), 0, dp(4))
            })
            val statusText = if (row.status.contains("CONFIRM", true) && !row.status.contains("A_VERIFIER", true)) "Statut : ${row.status}" else "À vérifier — ne signifie pas que l'embauche ou le visa est confirmé"
            item.addView(text(statusText, 13f, if (row.status.contains("CONFIRM", true) && !row.status.contains("A_VERIFIER", true)) GREEN else 0xFF8A570F.toInt(), true))
            if (row.lastVerifiedAt.isNotBlank()) item.addView(text(
                "Dernier contrôle : ${row.lastVerifiedAt}" + if (row.reviewDueAt.isNotBlank()) " · À revoir : ${row.reviewDueAt}" else "",
                12f, MUTED
            ).apply { setPadding(0, dp(5), 0, 0) })
            if (row.summary.isNotBlank()) item.addView(text(row.summary, 14f, INK).apply {
                setPadding(0, dp(9), 0, dp(8))
            })
            if (row.url.startsWith("https://")) item.addView(actionButton("Lire l'annonce officielle", {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(row.url))) }
                catch (_: Exception) { Toast.makeText(this, "Impossible d'ouvrir ce lien", Toast.LENGTH_SHORT).show() }
            }, true).apply { layoutParams = params().apply { topMargin = dp(8); bottomMargin = dp(6) } })
            val controls = horizontalRow()
            controls.addView(actionButton(if (favoriteIds.contains(row.id)) "♥  Enregistrée" else "♡  Favoris", {
                toggleFavorite(row.id)
            }), LinearLayout.LayoutParams(0, dp(54), 1f))
            controls.addView(actionButton("Suivi : ${applicationStatuses[row.id] ?: "À faire"}", {
                chooseApplicationStatus(row.id)
            }), LinearLayout.LayoutParams(0, dp(54), 1f).apply { leftMargin = dp(8) })
            item.addView(controls)
            results.addView(item)
        }
    }

    private fun flagFor(country: String): String {
        val key = country.lowercase(Locale.ROOT)
        return when {
            key.contains("ital") -> "🇮🇹"
            key.contains("port") -> "🇵🇹"
            key.contains("fran") -> "🇫🇷"
            key.contains("allem") -> "🇩🇪"
            key.contains("irland") -> "🇮🇪"
            key.contains("esp") -> "🇪🇸"
            key.contains("lux") -> "🇱🇺"
            key.contains("belg") -> "🇧🇪"
            key.contains("pays-bas") || key.contains("holland") -> "🇳🇱"
            else -> "🌍"
        }
    }

    private fun openOfficialPortugalPortal() {
        val url = "https://iefponline.iefp.pt/IEFP/pesquisas/search.do?candEstadosTerceiros=true&cat=ofertaEmprego"
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { Toast.makeText(this, "Impossible d'ouvrir le portail IEFP", Toast.LENGTH_SHORT).show() }
    }

    private fun chooseApplicationStatus(id: String) {
        val choices = arrayOf("À étudier", "Candidature envoyée", "Entretien", "Offre reçue", "Refusée", "Abandonnée")
        val current = applicationStatuses[id]
        val selected = choices.indexOf(current).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Où en êtes-vous ?")
            .setSingleChoiceItems(choices, selected) { dialog, which ->
                applicationStatuses[id] = choices[which]
                val saved = org.json.JSONObject()
                applicationStatuses.forEach { (key, value) -> saved.put(key, value) }
                prefs.edit().putString("application_statuses", saved.toString()).apply()
                renderDashboardStats()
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
        renderDashboardStats()
        renderOpportunities()
    }

    private fun scheduleSync() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "kamou-background-sync", ExistingPeriodicWorkPolicy.UPDATE, request
        )
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 501)
    }
}
