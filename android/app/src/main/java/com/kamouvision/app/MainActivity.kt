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
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import java.util.Locale
import java.text.Normalizer
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    companion object {
        const val DEFAULT_API_BASE = "https://raw.githubusercontent.com/kkamou77/-KAMOU-VISION-ANDROID/main/docs"
        private const val VOICE_REQUEST = 710
        private const val BACKUP_EXPORT_REQUEST = 711
        private const val BACKUP_IMPORT_REQUEST = 712
        private const val MARKETPLACE_IMAGES_REQUEST = 713
    }

    private val darkMode: Boolean get() = true
    // Identité KAMOU VISION : bleu profond, blanc et or.
    private val NAVY: Int get() = 0xFF123F78.toInt()
    private val INK: Int get() = 0xFFFFFFFF.toInt()
    private val MUTED: Int get() = 0xFFC5D0DF.toInt()
    private val BG: Int get() = 0xFF071B3D.toInt()
    private val GOLD: Int get() = 0xFFD6B45A.toInt()
    private val SURFACE: Int get() = 0xFF102D55.toInt()
    private val BORDER: Int get() = 0xFF37669B.toInt()
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private val dashboardValues = mutableListOf<TextView>()
    private lateinit var results: LinearLayout
    private lateinit var homeBannerFlipper: ViewFlipper
    private lateinit var searchField: EditText
    private var opportunities: List<Opportunity> = emptyList()
    private var favoriteIds: Set<String> = emptySet()
    private var likedOpportunityIds: Set<String> = emptySet()
    private var showFavoritesOnly = false
    private var showTrackedOnly = false
    private var selectedJobTerms: List<String> = emptyList()
    private var selectedCountryFilter: String = ""
    private var selectedContentCategory: String = ""
    private var applicationStatuses: MutableMap<String, String> = mutableMapOf()
    private val applicationUpdatedAt = mutableMapOf<String, Long>()
    private val prefs by lazy { getSharedPreferences("kamou", Context.MODE_PRIVATE) }
    private var followedCommunityGroupIds: Set<String> = emptySet()
    // Jeton employeur conservé uniquement en mémoire, jamais en clair dans SharedPreferences.
    private var employerAccessToken: String = ""
    // Session membre gardée en mémoire uniquement pendant l’exécution de l’application.
    private var memberAccessToken: String = ""
    private val marketplaceImageUris = mutableListOf<Uri>()
    private var marketplaceImagePreview: TextView? = null
    private var pendingLocationAction: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = NAVY
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        window.decorView.systemUiVisibility = 0
        favoriteIds = prefs.getStringSet("favorite_ids", emptySet())?.toSet() ?: emptySet()
        likedOpportunityIds = prefs.getStringSet("liked_opportunity_ids", emptySet())?.toSet() ?: emptySet()
        followedCommunityGroupIds = prefs.getStringSet("followed_community_group_ids", emptySet())?.toSet() ?: emptySet()
        memberAccessToken = SecureSessionStore.read(this)
        selectedJobTerms = prefs.getStringSet("profile_interest_terms", emptySet())?.toList() ?: emptyList()
        try {
            val saved = org.json.JSONObject(prefs.getString("application_statuses", "{}") ?: "{}")
            saved.keys().forEach { key -> applicationStatuses[key] = saved.optString(key) }
        } catch (_: Exception) { applicationStatuses.clear() }
        try {
            val dates = org.json.JSONObject(prefs.getString("application_updated_at", "{}") ?: "{}")
            dates.keys().forEach { key -> applicationUpdatedAt[key] = dates.optLong(key) }
        } catch (_: Exception) { applicationUpdatedAt.clear() }
        scheduleSync()
        buildUi()
        restoreCachedFeed()
        refresh()
        requestNotificationPermission()
    }

    @Deprecated("Deprecated by Android")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 714 || requestCode == 715) {
            val action = pendingLocationAction
            pendingLocationAction = null
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                action?.invoke()
            } else {
                Toast.makeText(this, "La localisation est facultative. Vous pouvez continuer en choisissant une région et une ville.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float, color: Int = INK, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = Typeface.create(if (bold) "sans-serif-semibold" else "sans-serif", Typeface.NORMAL)
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    private fun params(width: Int = ViewGroup.LayoutParams.MATCH_PARENT, height: Int = ViewGroup.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(width, height)

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(SURFACE)
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), BORDER)
        }
        layoutParams = params().apply { bottomMargin = dp(12) }
    }

    private fun actionButton(label: String, action: () -> Unit, primary: Boolean = false): Button =
        Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            minHeight = dp(46)
            minimumHeight = dp(46)
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setTextColor(if (primary) NAVY else INK)
            backgroundTintList = android.content.res.ColorStateList.valueOf(if (primary) GOLD else NAVY)
            val actionIcon = when {
                label.contains("explorer", true) || label.contains("rechercher", true) -> R.drawable.ic_nav_search
                label.contains("actualiser", true) || label.contains("rafraîchir", true) -> R.drawable.ic_nav_tracking
                label.contains("profil", true) -> R.drawable.ic_nav_profile
                label.contains("notification", true) || label.contains("alerte", true) -> R.drawable.ic_nav_bell
                label.contains("favori", true) -> R.drawable.ic_nav_favorites
                label.contains("suivi", true) || label.contains("candidature", true) -> R.drawable.ic_nav_tracking
                else -> 0
            }
            if (actionIcon != 0) {
                val iconDrawable = resources.getDrawable(actionIcon, theme).mutate()
                iconDrawable?.setTint(if (primary) NAVY else GOLD)
                setCompoundDrawablesRelativeWithIntrinsicBounds(iconDrawable, null, null, null)
                compoundDrawablePadding = dp(7)
            }
            contentDescription = label
            setOnClickListener { action() }
        }

    private fun buildSocialDestination(title: String, subtitle: String, description: String, actionLabel: String, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(SURFACE)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), BORDER)
            }
            contentDescription = title
            addView(text(subtitle.uppercase(Locale.FRANCE), 10.5f, GOLD, true))
            addView(text(title, 17f, INK, true).apply { setPadding(0, dp(5), 0, dp(5)) })
            addView(text(description, 12.5f, MUTED))
            addView(actionButton(actionLabel, action).apply { setPadding(dp(4), dp(8), dp(4), dp(2)) })
        }

    private fun scrollToSocialDestination(title: String) {
        val scroll = content.parent as? ScrollView ?: return
        for (index in 0 until content.childCount) {
            val child = content.getChildAt(index)
            if (child.contentDescription == title) {
                scroll.smoothScrollTo(0, child.top)
                return
            }
        }
    }

    private fun buildBrandHeader(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(2), dp(2), dp(2), dp(2))
        val logo = ImageView(this@MainActivity).apply {
            setImageResource(R.drawable.ic_kamou_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Logo KAMOU VISION"
        }
        addView(logo, LinearLayout.LayoutParams(dp(48), dp(48)))
        val brand = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
            addView(text("KAMOU VISION", 19f, INK, true))
            addView(text("Voir loin. Trouver juste.", 11f, GOLD, false))
        }
        addView(brand, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            // Android 15 impose l'affichage bord à bord : garder l'en-tête,
            // les découpes latérales et la navigation hors des barres système.
            setOnApplyWindowInsetsListener { view, insets ->
                val safe = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars() or
                            android.view.WindowInsets.Type.displayCutout()
                    )
                    // Le clavier peut dépasser la barre de navigation. Garder les
                    // champs de recherche accessibles sans additionner les deux marges.
                    val imeBottom = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
                    intArrayOf(bars.left, bars.top, bars.right, maxOf(bars.bottom, imeBottom))
                } else {
                    @Suppress("DEPRECATION")
                    intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                }
                // Avant Android 15, le décor peut déjà réserver la barre supérieure.
                val top = if (Build.VERSION.SDK_INT >= 35) safe[1] else 0
                view.setPadding(safe[0], top, safe[2], safe[3] + dp(6))
                insets
            }
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(22))
        }
        dashboardValues.clear()

        // En-tête de marque inspiré de l’identité institutionnelle KAMOU VISION.
        content.addView(buildBrandHeader(), params().apply { bottomMargin = dp(12) })

        // Initialise le carrousel avant son démarrage en fin de construction de l’écran.
        content.addView(buildHomeBannerCarousel(), params().apply { bottomMargin = dp(12) })
        content.addView(buildSocialStories(), params().apply { bottomMargin = dp(12) })
        content.addView(buildSocialComposer(), params().apply { bottomMargin = dp(14) })
        content.addView(text("FIL D’ACTUALITÉ KAMOU VISION", 15f, INK, true).apply {
            setPadding(dp(2), dp(2), 0, dp(9))
        })

        // Recherche placée tôt dans le parcours, avec recherche vocale conservée.
        content.addView(text("QUE RECHERCHEZ-VOUS ?", 12f, 0xFFD4AF37.toInt(), true).apply {
            setPadding(dp(2), dp(5), 0, dp(8))
        })
        val searchRow = horizontalRow()
        searchField = EditText(this).apply {
            hint = "Métier, pays, visa, formation…"
            textSize = 15f
            setSingleLine(true)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { view, actionId, _ ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH ||
                    actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                ) {
                    val keyboard = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    keyboard.hideSoftInputFromWindow(view.windowToken, 0)
                    scrollToOpportunityResults()
                    true
                } else false
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setTextColor(INK)
            setHintTextColor(MUTED)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(SURFACE)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0xFFD4AF37.toInt())
            }
            contentDescription = "Rechercher un métier, un pays ou une entreprise"
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (!s.isNullOrBlank()) {
                        selectedJobTerms = emptyList()
                        selectedCountryFilter = ""
                        selectedContentCategory = ""
                        showFavoritesOnly = false
                        showTrackedOnly = false
                    }
                    renderOpportunities()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        searchRow.addView(searchField, LinearLayout.LayoutParams(0, dp(54), 1f))
        searchRow.addView(headerIconButton(R.drawable.ic_nav_mic, "Recherche vocale") { startVoiceSearch() }.apply {
            background = android.graphics.drawable.GradientDrawable().apply { setColor(SURFACE); cornerRadius = dp(14).toFloat(); setStroke(dp(1), BORDER) }
        }, params(dp(54), dp(54)).apply { leftMargin = dp(8) })
        content.addView(searchRow, params().apply { bottomMargin = dp(16) })

        // Indicateurs regroupés sur une seule ligne au lieu de multiplier les panneaux.
        content.addView(text("MON ESPACE", 16f, INK, true).apply {
            setPadding(dp(2), dp(13), 0, dp(9))
        })
        val dashboardRow = horizontalRow()
        listOf("Offres", "Favoris", "Suivis", "À vérifier").forEachIndexed { index, label ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(3), dp(11), dp(3), dp(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(SURFACE)
                    cornerRadius = dp(15).toFloat()
                    setStroke(dp(1), BORDER)
                }
            }
            val statIcons = listOf(
                R.drawable.ic_stat_offers,
                R.drawable.ic_nav_favorites,
                R.drawable.ic_nav_tracking,
                R.drawable.ic_stat_review
            )
            tile.addView(ImageView(this).apply {
                setImageResource(statIcons[index])
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = null
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { bottomMargin = dp(1) })
            val value = text("0", 19f, 0xFFD4AF37.toInt(), true)
            dashboardValues.add(value)
            tile.addView(value)
            tile.addView(text(label, 9.5f, MUTED, true).apply { gravity = Gravity.CENTER })
            tile.isClickable = true
            tile.isFocusable = true
            tile.contentDescription = "$label. Ouvrir cette rubrique."
            tile.setOnClickListener {
                when (index) {
                    0 -> {
                        showFavoritesOnly = false; showTrackedOnly = false
                        selectedJobTerms = emptyList(); selectedCountryFilter = ""; selectedContentCategory = ""
                        searchField.setText("")
                        renderOpportunities()
                    }
                    1 -> {
                        showFavoritesOnly = true; showTrackedOnly = false
                        selectedJobTerms = emptyList(); selectedCountryFilter = ""; selectedContentCategory = ""
                        searchField.setText("")
                        renderOpportunities()
                    }
                    2 -> {
                        showTrackedOnly = true; showFavoritesOnly = false
                        selectedJobTerms = emptyList(); selectedCountryFilter = ""; selectedContentCategory = ""
                        searchField.setText("")
                        renderOpportunities()
                    }
                    3 -> showVerificationHelp()
                }
                if (index != 3) scrollToOpportunityResults()
            }
            dashboardRow.addView(tile, LinearLayout.LayoutParams(0, dp(76), 1f).apply {
                if (index > 0) leftMargin = dp(6)
            })
        }
        content.addView(dashboardRow, params().apply { bottomMargin = dp(14) })

        val profileCard = card()
        profileCard.addView(text("MON PROJET PROFESSIONNEL", 12f, 0xFFD4AF37.toInt(), true))
        val completion = profileCompletionPercent()
        profileCard.addView(text(
            if (completion == 0) "Commencez votre projet professionnel" else "Votre profil : $completion % complété",
            17f, INK, true
        ).apply { setPadding(0, dp(6), 0, dp(5)) })
        profileCard.addView(text(
            if (completion == 0) "Indiquez votre métier, votre expérience et le pays où vous souhaitez travailler pour recevoir des offres mieux ciblées."
            else "Complétez vos compétences et vos langues pour affiner les résultats.",
            12f, MUTED
        ).apply { setPadding(0, 0, 0, dp(8)) })
        profileCard.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = profileCompletionPercent()
            progressTintList = android.content.res.ColorStateList.valueOf(0xFFD4AF37.toInt())
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(BORDER)
        }, params().apply { bottomMargin = dp(10) })
        profileCard.addView(actionButton("Modifier mon profil", ::showProfileEditor, true))
        content.addView(profileCard)

        val discoverCard = card()
        discoverCard.addView(text("DÉCOUVRIR ENSEMBLE · SÉNÉGAL", 12f, GOLD, true))
        discoverCard.addView(text("Emplois, employeurs et chantiers dans les 14 régions, de Dakar à Ziguinchor.", 14f, INK, true).apply {
            setPadding(0, dp(6), 0, dp(8))
        })
        discoverCard.addView(text("Choisissez une région et une ville, ou utilisez le GPS pour rechercher les annonces proches.", 12f, MUTED).apply {
            setPadding(0, 0, 0, dp(9))
        })
        discoverCard.addView(actionButton("Découvrir les emplois au Sénégal", ::showDiscoverTogether, true))
        content.addView(discoverCard, params().apply { topMargin = dp(12); bottomMargin = dp(12) })

        // Etat de synchronisation visible, sans prendre la place d'une grande carte.
        status = text("Connexion au serveur…", 12f, 0xFFF0D99A.toInt(), true).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(BG)
                cornerRadius = dp(11).toFloat()
                setStroke(dp(1), 0xFF8C742D.toInt())
            }
        }
        // Le statut réseau reste visible : l'utilisateur sait si le flux vient réellement d'être chargé.
        status.visibility = View.VISIBLE
        content.addView(status, params().apply { bottomMargin = dp(8) })

        val heading = horizontalRow()
        heading.addView(text("FIL INTERNATIONAL", 16f, INK, true), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(actionButton("Actualiser", ::refresh), params(dp(112), dp(46)))
        content.addView(heading, params().apply { bottomMargin = dp(8) })
        content.addView(actionButton("Offres en direct — Portugal (candidats hors UE)", ::openLiveIefpPortal, true),
            params().apply { bottomMargin = dp(10) })
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(results)
        content.addView(text("Les publications doivent être vérifiées auprès de leur source. Une annonce ne garantit ni embauche ni visa. Ne payez jamais pour obtenir un emploi.", 11f, MUTED).apply {
            setPadding(dp(2), dp(10), dp(2), dp(18))
        })

        val alerts = card()
        alerts.addView(text("CENTRE D’ALERTES", 12f, 0xFFD4AF37.toInt(), true))
        alerts.addView(text("Retrouvez les rappels de candidatures et les notifications importantes.", 13f, INK).apply {
            setPadding(0, dp(6), 0, dp(10))
        })
        alerts.addView(actionButton("Consulter mes notifications", ::showNotificationCenter))
        content.addView(alerts, params().apply { bottomMargin = dp(14) })

        content.addView(buildSocialDestination(
            "ESPACE VIDÉOS",
            "Vidéos et témoignages",
            "Un espace pour découvrir des conseils métiers, des témoignages de travailleurs, des présentations de formations et des informations utiles. Les vidéos seront publiées ici après connexion du service média.",
            "Comprendre l'espace vidéos"
        ) {
            showSocialModule("Espace vidéos", "Cet espace est préparé. La lecture, l'envoi et l'hébergement des vidéos nécessitent encore le service média.")
        }, params().apply { bottomMargin = dp(12) })

        content.addView(buildSocialDestination(
            "GROUPES COMMUNAUTAIRES",
            "Groupes et entraide",
            "Des communautés seront organisées par métier, pays, formation et projet professionnel pour faciliter les échanges entre membres.",
            "Découvrir les groupes"
        ) {
            showCommunityGroupsDialog()
        }, params().apply { bottomMargin = dp(16) })

        scroll.addView(content)
        root.addView(buildTopBar(), params())
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(buildBottomNavigation(), params())
        setContentView(root)
        root.requestApplyInsets()
        // onResume pilote le défilement ; aucune animation avant le premier plan.
    }

    private fun showDiscoverTogether() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(10))
            setBackgroundColor(BG)
        }
        panel.addView(text("DÉCOUVRIR ENSEMBLE", 19f, INK, true))
        panel.addView(text("Trouver un employeur ou un emploi dans toutes les régions du Sénégal.", 13f, MUTED))
        panel.addView(actionButton("Je cherche un emploi", { showSenegalJobSearch() }, true))
        panel.addView(actionButton("Je suis employeur – préparer une annonce", { showEmployerWorkspace() }))
        panel.addView(text("GPS facultatif : vous pouvez aussi choisir une région et saisir une ville.", 11f, GOLD))
        AlertDialog.Builder(this).setView(panel).setNegativeButton("Fermer", null).show()
    }

    private fun chooseSenegalLocality(cityField: EditText, regionSpinner: Spinner? = null) {
        val query = cityField.text.toString().trim()
        if (query.length < 2) {
            Toast.makeText(this, "Saisissez au moins deux lettres pour rechercher une ville ou une commune.", Toast.LENGTH_LONG).show()
            return
        }
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        Thread {
            try {
                // Référentiel géographique issu du RGPH-5 2023 de l'ANSD,
                // diffusé par 221 sous licence CC-BY 4.0.
                val cacheKey = "senegal_geo_search_" + SenegalCoverage.normalize(query)
                val cacheTimeKey = "${cacheKey}_at"
                val cachedJson = prefs.getString(cacheKey, null)
                val cachedAt = prefs.getLong(cacheTimeKey, 0L)
                val response = if (!cachedJson.isNullOrBlank() &&
                    System.currentTimeMillis() - cachedAt < 30L * 24 * 60 * 60 * 1000) {
                    org.json.JSONObject(cachedJson)
                } else {
                    val employerApi = prefs.getString("employer_api_base", "").orEmpty()
                    val fresh = if (employerApi.isNotBlank()) {
                        Api.get(employerApi, "/api/v1/senegal/localities?q=$encoded&level=commune,ville&limit=100")
                    } else {
                        val communeResults = Api.get("https://apps.orvlabs.com", "/v1/geographie?q=$encoded&level=commune&per_page=100")
                        val cityResults = Api.get("https://apps.orvlabs.com", "/v1/geographie?q=$encoded&level=ville&per_page=100")
                        org.json.JSONObject().put("items", org.json.JSONArray().apply {
                            listOf(communeResults, cityResults).forEach { result ->
                                val entries = result.optJSONArray("data") ?: org.json.JSONArray()
                                for (index in 0 until entries.length()) put(entries.getJSONObject(index))
                            }
                        })
                    }
                    prefs.edit().putString(cacheKey, fresh.toString())
                        .putLong(cacheTimeKey, System.currentTimeMillis()).apply()
                    fresh
                }
                val data = response.optJSONArray("items")
                    ?: response.optJSONArray("data")
                    ?: org.json.JSONArray()
                val matches = (0 until data.length()).mapNotNull { index ->
                    data.optJSONObject(index)?.let { item ->
                        val level = item.optString("level")
                        if (level == "commune" || level == "ville") item else null
                    }
                }
                runOnUiThread {
                    if (matches.isEmpty()) {
                        Toast.makeText(this, "Aucune commune ou ville trouvée. Vous pouvez saisir le nom manuellement.", Toast.LENGTH_LONG).show()
                        return@runOnUiThread
                    }
                    val labels = matches.map { item ->
                        val name = item.optString("name").ifBlank { item.optString("name_source") }
                        val level = if (item.optString("level") == "ville") "Ville" else "Commune"
                        "$name · $level"
                    }.toTypedArray()
                    AlertDialog.Builder(this)
                        .setTitle("Villes et communes du Sénégal")
                        .setItems(labels) { _, which ->
                            val selected = matches[which]
                            val name = selected.optString("name").ifBlank { selected.optString("name_source") }
                            cityField.setText(name)
                            val id = selected.optString("id")
                            if (regionSpinner != null && id.isNotBlank()) {
                                Thread {
                                    try {
                                        val detailKey = "senegal_geo_place_" + id
                                        val detailTimeKey = "${detailKey}_at"
                                        val cachedDetail = prefs.getString(detailKey, null)
                                        val cachedDetailAt = prefs.getLong(detailTimeKey, 0L)
                                        val detail = if (!cachedDetail.isNullOrBlank() &&
                                            System.currentTimeMillis() - cachedDetailAt < 30L * 24 * 60 * 60 * 1000) {
                                            org.json.JSONObject(cachedDetail)
                                        } else {
                                            Api.get("https://apps.orvlabs.com", "/v1/geographie/" + java.net.URLEncoder.encode(id, "UTF-8")).also { fresh ->
                                                prefs.edit().putString(detailKey, fresh.toString())
                                                    .putLong(detailTimeKey, System.currentTimeMillis()).apply()
                                            }
                                        }
                                        val ancestors = detail.optJSONArray("ancestors") ?: org.json.JSONArray()
                                        var regionName = ""
                                        for (index in 0 until ancestors.length()) {
                                            val ancestor = ancestors.optJSONObject(index) ?: continue
                                            if (ancestor.optString("level") == "region") {
                                                regionName = ancestor.optString("name").ifBlank { ancestor.optString("name_source") }
                                                break
                                            }
                                        }
                                        if (regionName.isNotBlank()) runOnUiThread {
                                            val adapter = regionSpinner.adapter
                                            for (index in 0 until (adapter?.count ?: 0)) {
                                                if (SenegalCoverage.normalize(adapter?.getItem(index)?.toString().orEmpty()) ==
                                                    SenegalCoverage.normalize(regionName)) {
                                                    regionSpinner.setSelection(index)
                                                    break
                                                }
                                            }
                                        }
                                    } catch (_: Exception) {
                                        // La ville reste sélectionnée même si le rattachement régional est indisponible.
                                    }
                                }.start()
                            }
                        }
                        .setNegativeButton("Fermer", null)
                        .show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    Toast.makeText(this, error.message ?: "Répertoire géographique temporairement indisponible. Vous pouvez saisir la ville manuellement.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun showSenegalJobSearch() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(4))
        }
        var nearbyLatitude: Double? = null
        var nearbyLongitude: Double? = null
        val regions = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Toutes les régions") + SenegalCoverage.regions
            )
        }
        val city = EditText(this).apply { hint = "Ville ou commune"; setSingleLine(true) }
        val profession = EditText(this).apply { hint = "Métier recherché"; setSingleLine(true) }
        layout.addView(text("Région", 12f, GOLD, true))
        layout.addView(regions, params())
        layout.addView(city, params())
        layout.addView(actionButton("Choisir une ville ou commune", { chooseSenegalLocality(city, regions) }))
        layout.addView(text("Répertoire ANSD · RGPH-5 2023 · via 221 · licence CC-BY 4.0", 10f, MUTED))
        layout.addView(profession, params())
        layout.addView(actionButton("Utiliser ma position GPS", {
            val locate = {
                SenegalLocation.requestCurrent(this) { location ->
                    if (location != null) {
                        nearbyLatitude = location.latitude
                        nearbyLongitude = location.longitude
                        Toast.makeText(this, "Position obtenue. Appuyez sur Rechercher pour consulter les offres dans un rayon de 25 km si le service est connecté.", Toast.LENGTH_LONG).show()
                    } else {
                        nearbyLatitude = null
                        nearbyLongitude = null
                        Toast.makeText(this, "Position indisponible : choisissez une région et une ville.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            if (!SenegalLocation.hasPermission(this)) {
                pendingLocationAction = locate
                requestPermissions(
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 714
                )
            } else locate()
        }))
        layout.addView(actionButton("Voir la ville ou ma position sur la carte", {
            val query = if (nearbyLatitude != null && nearbyLongitude != null) {
                "geo:${nearbyLatitude},${nearbyLongitude}?q=${nearbyLatitude},${nearbyLongitude}&z=13"
            } else {
                val selectedRegion = regions.selectedItem?.toString().orEmpty()
                val selectedCity = city.text.toString().trim()
                if (selectedCity.isBlank() && selectedRegion == "Toutes les régions") {
                    Toast.makeText(this, "Choisissez une région ou saisissez une ville.", Toast.LENGTH_SHORT).show()
                    return@actionButton
                }
                val place = listOf(selectedCity, selectedRegion.takeUnless { it == "Toutes les régions" }, "Sénégal")
                    .filterNotNull().filter { it.isNotBlank() }.joinToString(", ")
                "geo:0,0?q=" + java.net.URLEncoder.encode(place, "UTF-8")
            }
            try {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(query)), "Ouvrir la carte"))
            } catch (_: Exception) {
                Toast.makeText(this, "Aucune application de cartographie disponible.", Toast.LENGTH_LONG).show()
            }
        }))
        AlertDialog.Builder(this).setTitle("Emplois dans tout le Sénégal").setView(layout)
            .setPositiveButton("Rechercher") { _, _ ->
                val selectedRegion = regions.selectedItem?.toString().orEmpty()
                val selectedCity = city.text.toString().trim()
                val selectedProfession = profession.text.toString().trim()
                val base = prefs.getString("employer_api_base", "").orEmpty()
                val regionCode = if (selectedRegion == "Toutes les régions") null else SenegalCoverage.regionCode(selectedRegion)
                if (base.isBlank() || (selectedRegion != "Toutes les régions" && regionCode == null)) {
                    Toast.makeText(this, "Le service d'annonces du Sénégal n'est pas encore connecté. La recherche manuelle reste disponible dès que le serveur sera hébergé.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val queryParts = mutableListOf<String>()
                if (regionCode != null) queryParts.add("region_code=" + java.net.URLEncoder.encode(regionCode, "UTF-8"))
                if (selectedCity.isNotBlank()) queryParts.add("city=" + java.net.URLEncoder.encode(selectedCity, "UTF-8"))
                if (selectedProfession.isNotBlank()) queryParts.add("q=" + java.net.URLEncoder.encode(selectedProfession, "UTF-8"))
                if (nearbyLatitude != null && nearbyLongitude != null) {
                    queryParts.add("latitude=" + nearbyLatitude)
                    queryParts.add("longitude=" + nearbyLongitude)
                    queryParts.add("radius_km=25")
                }
                Thread {
                    try {
                        val response = Api.get(base, "/api/v1/senegal/jobs" + if (queryParts.isEmpty()) "" else "?" + queryParts.joinToString("&"))
                        val items = response.optJSONArray("items") ?: org.json.JSONArray()
                        runOnUiThread {
                            if (items.length() == 0) {
                                AlertDialog.Builder(this)
                                    .setTitle("Résultats au Sénégal")
                                    .setMessage("Aucune annonce publiée ne correspond à ces critères pour le moment.")
                                    .setPositiveButton("Fermer", null)
                                    .show()
                            } else {
                                val labels = Array(items.length()) { index ->
                                    val item = items.optJSONObject(index) ?: org.json.JSONObject()
                                    item.optString("title", "Poste") + " — " +
                                        item.optString("company_name", "Employeur") + "\\n" +
                                        item.optString("city", "") + " (" + item.optString("region_code", "") + ")" +
                                        if (item.has("distance_km")) " · " + item.optDouble("distance_km").toString() + " km" else ""
                                }
                                AlertDialog.Builder(this)
                                    .setTitle("Annonces publiées : " + items.length())
                                    .setItems(labels) { _, which ->
                                        val item = items.optJSONObject(which) ?: return@setItems
                                        val detailText = buildString {
                                            append(item.optString("company_name", "Employeur"))
                                            append("\n")
                                            append(item.optString("city", ""))
                                            append(" · région ")
                                            append(item.optString("region_code", ""))
                                            if (item.has("distance_km")) {
                                                append("\nDistance : ")
                                                append(item.optDouble("distance_km").toString())
                                                append(" km à vol d'oiseau")
                                            }
                                            append("\n\n")
                                            append(item.optString("description"))
                                        }
                                        val jobId = item.optLong("id", -1L)
                                        val detailDialog = AlertDialog.Builder(this)
                                            .setTitle(item.optString("title"))
                                            .setMessage(detailText)
                                            .setPositiveButton("Fermer", null)
                                        if (jobId > 0L) {
                                            detailDialog.setNegativeButton("Signaler cette annonce") { _, _ ->
                                                showSenegalJobReportDialog(base, jobId)
                                            }
                                        }
                                        val latitude = item.optDouble("latitude", Double.NaN)
                                        val longitude = item.optDouble("longitude", Double.NaN)
                                        if (latitude.isFinite() && longitude.isFinite()) {
                                            detailDialog.setNeutralButton("Voir le chantier sur la carte") { _, _ ->
                                                val mapUri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude")
                                                try {
                                                    startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, mapUri), "Ouvrir la carte"))
                                                } catch (_: Exception) {
                                                    Toast.makeText(this, "Aucune application de cartographie disponible.", Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        }
                                        detailDialog.show()
                                    }
                                    .setPositiveButton("Fermer", null)
                                    .show()
                            }
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            Toast.makeText(this, error.message ?: "Recherche impossible pour le moment.", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }.setNegativeButton("Fermer", null).show()
    }


    private fun showEmployerWorkspace() {
        val options = arrayOf(
            "Créer un compte employeur",
            "Se connecter",
            "Publier une annonce",
            "Mes annonces",
            "Mes brouillons locaux",
            "Configurer le serveur employeur"
        )
        AlertDialog.Builder(this)
            .setTitle("Espace employeur")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showEmployerAccountForm(register = true)
                    1 -> showEmployerAccountForm(register = false)
                    2 -> {
                        if (employerAccessToken.isBlank()) {
                            Toast.makeText(this, "Connectez-vous d'abord à votre compte employeur.", Toast.LENGTH_LONG).show()
                            showEmployerAccountForm(register = false)
                        } else showEmployerJobComposer()
                    }
                    3 -> {
                        if (employerAccessToken.isBlank()) {
                            Toast.makeText(this, "Connectez-vous d'abord à votre compte employeur.", Toast.LENGTH_LONG).show()
                            showEmployerAccountForm(register = false)
                        } else showEmployerListings()
                    }
                    4 -> showEmployerDraftWorkspace()
                    5 -> configureEmployerServer()
                }
            }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun configureEmployerServer() {
        val field = EditText(this).apply {
            hint = "https://api.votre-domaine.sn"
            setSingleLine(true)
            setText(prefs.getString("employer_api_base", ""))
        }
        AlertDialog.Builder(this)
            .setTitle("Connexion au service employeurs")
            .setMessage("Saisissez l'adresse HTTPS du serveur KAMOU VISION. Ce service n'est pas encore hébergé publiquement.")
            .setView(field)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer") { _, _ ->
                try {
                    val base = Api.normalizeBase(field.text.toString())
                    prefs.edit().putString("employer_api_base", base).apply()
                    employerAccessToken = ""
                    Toast.makeText(this, "Adresse du service employeurs enregistrée.", Toast.LENGTH_LONG).show()
                    showEmployerWorkspace()
                } catch (error: Exception) {
                    Toast.makeText(this, error.message ?: "Adresse HTTPS invalide.", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun showEmployerAccountForm(register: Boolean) {
        val base = prefs.getString("employer_api_base", "").orEmpty()
        if (base.isBlank()) {
            AlertDialog.Builder(this)
                .setTitle("Serveur employeur non configuré")
                .setMessage("L'espace employeur est préparé, mais le serveur n'est pas encore hébergé. Configurez son adresse HTTPS lorsque celle-ci sera disponible. Vous pouvez continuer à enregistrer des brouillons sur ce téléphone.")
                .setPositiveButton("Configurer") { _, _ -> configureEmployerServer() }
                .setNegativeButton("Brouillons locaux") { _, _ -> showEmployerDraftWorkspace() }
                .setNeutralButton("Fermer", null)
                .show()
            return
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val company = EditText(this).apply {
            hint = "Nom de l'entreprise"
            setSingleLine(true)
            visibility = if (register) View.VISIBLE else View.GONE
        }
        val email = EditText(this).apply {
            hint = "Adresse e-mail"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setSingleLine(true)
        }
        val password = EditText(this).apply {
            hint = "Mot de passe (12 caractères minimum)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        if (register) layout.addView(company, params())
        layout.addView(email, params())
        layout.addView(password, params())
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (register) "Créer un compte employeur" else "Connexion employeur")
            .setView(layout)
            .setPositiveButton(if (register) "Créer le compte" else "Se connecter", null)
            .setNegativeButton("Annuler", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val emailValue = email.text.toString().trim()
                val passwordValue = password.text.toString()
                val companyValue = company.text.toString().trim()
                if (emailValue.isBlank() || passwordValue.isBlank() || (register && companyValue.isBlank())) {
                    Toast.makeText(this, "Complétez les champs obligatoires.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                if (register && passwordValue.length < 12) {
                    Toast.makeText(this, "Le mot de passe doit contenir au moins 12 caractères.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                Thread {
                    try {
                        if (register) {
                            Api.postJson(base, "/api/v1/employers/register", org.json.JSONObject().apply {
                                put("email", emailValue)
                                put("company_name", companyValue)
                                put("password", passwordValue)
                            })
                        }
                        val login = Api.postJson(base, "/api/v1/employers/login", org.json.JSONObject().apply {
                            put("email", emailValue)
                            put("password", passwordValue)
                        })
                        val token = login.getString("access_token")
                        runOnUiThread {
                            employerAccessToken = token
                            prefs.edit()
                                .putString("employer_email", emailValue)
                                .putString("employer_company", companyValue)
                                .apply()
                            Toast.makeText(this, if (register) "Compte créé et connexion établie." else "Connexion réussie.", Toast.LENGTH_LONG).show()
                            dialog.dismiss()
                            showEmployerJobComposer()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            Toast.makeText(this, error.message ?: "Connexion au serveur impossible.", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private fun showEmployerJobComposer() {
        val base = prefs.getString("employer_api_base", "").orEmpty()
        val token = employerAccessToken
        if (base.isBlank() || token.isBlank()) {
            Toast.makeText(this, "Connexion employeur requise.", Toast.LENGTH_LONG).show()
            return
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val job = EditText(this).apply { hint = "Poste à pourvoir"; setSingleLine(true) }
        val region = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, SenegalCoverage.regions)
        }
        val city = EditText(this).apply { hint = "Ville ou commune"; setSingleLine(true) }
        val details = EditText(this).apply {
            hint = "Description du poste, nombre de postes, salaire et conditions"
            minLines = 3
            gravity = Gravity.TOP
        }
        var worksiteLatitude: Double? = null
        var worksiteLongitude: Double? = null
        var locationRequestVersion = 0
        val gpsStatus = text("Aucune position GPS partagée.", 12f, GOLD, true)
        layout.addView(text("Entreprise : " + prefs.getString("employer_company", "Compte employeur"), 12f, GOLD, true))
        layout.addView(job, params())
        layout.addView(text("Région du lieu de travail", 12f, GOLD, true))
        layout.addView(region, params())
        layout.addView(city, params())
        layout.addView(actionButton("Choisir une ville ou commune", { chooseSenegalLocality(city, region) }))
        layout.addView(details, params())
        layout.addView(gpsStatus, params())
        layout.addView(actionButton("Ajouter la position GPS du chantier (facultatif)", {
            val requestVersion = ++locationRequestVersion
            val locateWorksite = {
                SenegalLocation.requestCurrent(this) { location ->
                    if (requestVersion != locationRequestVersion) return@requestCurrent
                    if (location != null && location.hasAccuracy() && location.accuracy <= 100f) {
                        worksiteLatitude = location.latitude
                        worksiteLongitude = location.longitude
                        gpsStatus.text = "Position GPS du chantier sélectionnée. Précision estimée : ${location.accuracy.toInt()} m."
                        Toast.makeText(this, "Position GPS ajoutée comme lieu de travail.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Position indisponible. Vous pouvez saisir la ville sans GPS.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            if (!SenegalLocation.hasPermission(this)) {
                pendingLocationAction = locateWorksite
                requestPermissions(
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 715
                )
            } else locateWorksite()
        }))
        layout.addView(actionButton("Retirer la position GPS", {
            locationRequestVersion++
            pendingLocationAction = null
            worksiteLatitude = null
            worksiteLongitude = null
            gpsStatus.text = "Aucune position GPS partagée."
        }))
        val dialog = AlertDialog.Builder(this)
            .setTitle("Nouvelle annonce")
            .setMessage("Toute annonce est contrôlée avant sa publication.")
            .setView(layout)
            .setPositiveButton("Envoyer pour vérification", null)
            .setNegativeButton("Annuler", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = job.text.toString().trim()
                val cityName = city.text.toString().trim()
                val description = details.text.toString().trim()
                if (title.length < 3 || cityName.length < 2 || description.length < 20) {
                    Toast.makeText(this, "Indiquez le poste, la ville et une description d'au moins 20 caractères.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val regionCode = SenegalCoverage.regionCode(region.selectedItem?.toString().orEmpty())
                if (regionCode == null) {
                    Toast.makeText(this, "Région non reconnue.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                Thread {
                    try {
                        val result = Api.postJson(base, "/api/v1/employers/jobs", org.json.JSONObject().apply {
                            put("title", title)
                            put("region_code", regionCode)
                            put("city", cityName)
                            put("description", description)
                            if (worksiteLatitude != null && worksiteLongitude != null) {
                                put("latitude", worksiteLatitude!!)
                                put("longitude", worksiteLongitude!!)
                            }
                        }, token)
                        runOnUiThread {
                            Toast.makeText(this, "Annonce reçue. Statut : " + result.optString("status", "PENDING_REVIEW") + ". Elle n'est pas encore publique.", Toast.LENGTH_LONG).show()
                            dialog.dismiss()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            Toast.makeText(this, error.message ?: "Envoi impossible.", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private fun showEmployerListings() {
        val base = prefs.getString("employer_api_base", "").orEmpty()
        val token = employerAccessToken
        if (base.isBlank() || token.isBlank()) {
            Toast.makeText(this, "Connexion employeur requise.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Chargement de vos annonces…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val response = Api.get(base, "/api/v1/employers/jobs", token)
                val items = response.optJSONArray("items") ?: org.json.JSONArray()
                runOnUiThread {
                    if (items.length() == 0) {
                        AlertDialog.Builder(this)
                            .setTitle("Mes annonces")
                            .setMessage("Vous n'avez pas encore envoyé d'annonce à la vérification. Vos brouillons locaux restent séparés.")
                            .setPositiveButton("Créer une annonce") { _, _ -> showEmployerJobComposer() }
                            .setNegativeButton("Fermer", null)
                            .show()
                        return@runOnUiThread
                    }
                    val labels = Array(items.length()) { index ->
                        val item = items.optJSONObject(index) ?: org.json.JSONObject()
                        val statusLabel = when (item.optString("status")) {
                            "PENDING_REVIEW" -> "En vérification"
                            "PUBLISHED" -> "Publiée"
                            "REJECTED" -> "Refusée"
                            else -> item.optString("status", "Statut inconnu")
                        }
                        item.optString("title", "Annonce") + " · " +
                            item.optString("city", "Ville") + " · " + statusLabel
                    }
                    AlertDialog.Builder(this)
                        .setTitle("Mes annonces · " + items.length())
                        .setItems(labels) { _, which ->
                            val item = items.optJSONObject(which) ?: return@setItems
                            val statusLabel = when (item.optString("status")) {
                                "PENDING_REVIEW" -> "En attente de vérification"
                                "PUBLISHED" -> "Publiée et visible dans la recherche"
                                "REJECTED" -> "Refusée par la modération"
                                else -> item.optString("status", "Statut inconnu")
                            }
                            val details = item.optString("description")
                            val message = buildString {
                                append(statusLabel)
                                append("\n")
                                append(item.optString("city"))
                                append(" · ")
                                append(SenegalCoverage.regionName(item.optString("region_code")))
                                if (details.isNotBlank()) {
                                    append("\n\n")
                                    append(details)
                                }
                            }
                            AlertDialog.Builder(this)
                                .setTitle(item.optString("title", "Annonce"))
                                .setMessage(message)
                                .setPositiveButton("Fermer", null)
                                .show()
                        }
                        .setPositiveButton("Nouvelle annonce") { _, _ -> showEmployerJobComposer() }
                        .setNegativeButton("Fermer", null)
                        .show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    Toast.makeText(this, error.message ?: "Impossible de charger vos annonces.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun showEmployerDraftWorkspace() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        fun field(hintText: String) = EditText(this).apply { hint = hintText; setSingleLine(true) }
        val company = field("Nom de l'entreprise / employeur")
        val job = field("Poste à pourvoir")
        val region = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, SenegalCoverage.regions)
        }
        val city = field("Ville ou commune")
        val details = EditText(this).apply {
            hint = "Description, nombre de postes, salaire et contact"
            minLines = 3
            gravity = Gravity.TOP
        }
        layout.addView(company, params())
        layout.addView(job, params())
        layout.addView(text("Région du lieu de travail", 12f, GOLD, true))
        layout.addView(region, params())
        layout.addView(city, params())
        layout.addView(actionButton("Choisir une ville ou commune", { chooseSenegalLocality(city, region) }))
        layout.addView(details, params())
        val dialog = AlertDialog.Builder(this).setTitle("Préparer une annonce employeur").setView(layout)
            .setPositiveButton("Enregistrer le brouillon", null)
            .setNeutralButton("Mes brouillons", null)
            .setNegativeButton("Annuler", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val companyName = company.text.toString().trim()
                val jobTitle = job.text.toString().trim()
                val cityName = city.text.toString().trim()
                if (companyName.isBlank() || jobTitle.isBlank() || cityName.isBlank()) {
                    Toast.makeText(this, "Renseignez l'employeur, le poste et la ville.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val selectedImages = marketplaceImageUris.toList()
                val payload = org.json.JSONObject().apply {
                    put("company", companyName)
                    put("job", jobTitle)
                    put("region", region.selectedItem?.toString().orEmpty())
                    put("city", cityName)
                    put("details", details.text.toString().trim())
                    put("saved_at", System.currentTimeMillis())
                    put("status", "DRAFT_LOCAL")
                }
                val drafts = org.json.JSONArray(prefs.getString("employer_announcement_drafts", "[]") ?: "[]")
                drafts.put(payload)
                prefs.edit().putString("employer_announcement_drafts", drafts.toString()).apply()
                Toast.makeText(this, "Brouillon enregistré sur ce téléphone. Il n'est pas encore publié ni visible par les travailleurs.", Toast.LENGTH_LONG).show()
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val drafts = org.json.JSONArray(prefs.getString("employer_announcement_drafts", "[]") ?: "[]")
                if (drafts.length() == 0) {
                    Toast.makeText(this, "Aucun brouillon enregistré.", Toast.LENGTH_SHORT).show()
                } else {
                    val labels = Array(drafts.length()) { index ->
                        val item = drafts.optJSONObject(index) ?: org.json.JSONObject()
                        item.optString("job", "Poste") + " – " + item.optString("city", "Ville") +
                            " (" + item.optString("company", "Employeur") + ")"
                    }
                    AlertDialog.Builder(this).setTitle("Brouillons sur ce téléphone")
                        .setItems(labels) { _, which ->
                            val item = drafts.optJSONObject(which) ?: return@setItems
                            Toast.makeText(this, item.optString("region") + " – " + item.optString("details"), Toast.LENGTH_LONG).show()
                        }.setPositiveButton("Fermer", null).show()
                }
            }
        }
        dialog.show()
    }

    // Bandeau Stories : présentation sociale horizontale, prête à être reliée au stockage média.
    private fun showStoryDraftComposer() {
        val editor = EditText(this).apply {
            hint = "Écrivez le texte de votre Story…"
            minLines = 3
            maxLines = 5
            setTextColor(INK)
            setHintTextColor(MUTED)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(SURFACE)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), BORDER)
            }
            setText(prefs.getString("social_story_draft", "") ?: "")
        }
        AlertDialog.Builder(this)
            .setTitle("Préparer une Story")
            .setMessage("Rédigez votre texte. Il sera enregistré sur ce téléphone comme brouillon ; la diffusion sera disponible après connexion du service média.")
            .setView(editor)
            .setNegativeButton("Annuler", null)
            .setNeutralButton("Effacer") { _, _ ->
                prefs.edit().remove("social_story_draft").apply()
                Toast.makeText(this, "Brouillon de Story effacé", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Enregistrer") { _, _ ->
                prefs.edit().putString("social_story_draft", editor.text?.toString()?.trim().orEmpty()).apply()
                Toast.makeText(this, "Brouillon de Story enregistré", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun buildSocialStories(): LinearLayout {
        val section = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        section.addView(text("STORIES", 12f, GOLD, true).apply { setPadding(dp(2), 0, 0, dp(8)) })
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val scroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        }
        val entries = listOf(
            "＋" to "Votre story", "KV" to "KAMOU", "BTP" to "Métiers", "🌍" to "Mobilité", "🎓" to "Formation", "💼" to "Emploi"
        )
        entries.forEachIndexed { index, entry ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(7), dp(5), dp(7), dp(4))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (index == 0) {
                        showStoryDraftComposer()
                    } else {
                        val category = entry.second
                        showSocialModule("Stories $category", "Les Stories $category apparaîtront ici lorsque le service média KAMOU VISION sera connecté. Préparez votre propre Story depuis « Votre story ».")
                    }
                }
            }
            val avatar = text(entry.first, 16f, if (index == 0) GOLD else INK, true).apply {
                gravity = Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(if (index == 0) NAVY else 0xFF173A60.toInt())
                    setStroke(dp(2), if (index == 0) GOLD else 0xFF6F91B8.toInt())
                }
            }
            tile.addView(avatar, LinearLayout.LayoutParams(dp(54), dp(54)))
            tile.addView(text(entry.second, 10f, MUTED, true).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, dp(5), 0, 0)
            })
            strip.addView(tile, LinearLayout.LayoutParams(dp(72), dp(91)))
        }
        section.addView(scroller, params())
        return section
    }

    // Carte de composition sociale ; aucune publication n'est envoyée tant que le backend n'est pas prêt.
    private fun showSocialPostComposer() {
        val editor = EditText(this).apply {
            hint = "Que souhaitez-vous partager avec la communauté ?"
            minLines = 4
            maxLines = 7
            setTextColor(INK)
            setHintTextColor(MUTED)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(SURFACE)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), BORDER)
            }
            setText(prefs.getString("social_post_draft", "") ?: "")
        }
        AlertDialog.Builder(this)
            .setTitle("Nouvelle publication")
            .setMessage("Votre texte sera conservé comme brouillon sur cet appareil. La publication en ligne sera activée avec le service communautaire.")
            .setView(editor)
            .setNegativeButton("Annuler", null)
            .setNeutralButton("Effacer le brouillon") { _, _ ->
                prefs.edit().remove("social_post_draft").apply()
                Toast.makeText(this, "Brouillon effacé", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Enregistrer le brouillon") { _, _ ->
                prefs.edit().putString("social_post_draft", editor.text?.toString()?.trim().orEmpty()).apply()
                Toast.makeText(this, "Brouillon enregistré sur cet appareil", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun readMarketplaceImage(uri: Uri): Pair<String, ByteArray> {
        val rawType = contentResolver.getType(uri)?.lowercase(Locale.ROOT).orEmpty()
        val contentType = when (rawType) {
            "image/jpg", "image/jpeg" -> "image/jpeg"
            "image/png" -> "image/png"
            "image/webp" -> "image/webp"
            else -> throw IllegalArgumentException("Choisissez une photo JPEG, PNG ou WebP.")
        }
        val bytes = java.io.ByteArrayOutputStream()
        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= 5 * 1024 * 1024) { "Chaque photo doit peser au maximum 5 Mo." }
                bytes.write(buffer, 0, count)
            }
        } ?: throw IllegalArgumentException("Impossible de lire cette photo.")
        return contentType to bytes.toByteArray()
    }

    private fun showMarketplaceComposer() {
        marketplaceImageUris.clear()
        marketplaceImagePreview = null
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        fun field(hintText: String, inputType: Int = android.text.InputType.TYPE_CLASS_TEXT): EditText =
            EditText(this).apply {
                hint = hintText
                this.inputType = inputType
                setSingleLine(inputType != (android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE))
                setTextColor(INK)
                setHintTextColor(MUTED)
            }
        val title = field("Titre : réfrigérateur à vendre")
        val category = field("Catégorie : objets, maison, véhicule, service…")
        val description = field("Description de l’annonce")
        description.minLines = 3
        description.maxLines = 5
        description.setSingleLine(false)
        description.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val price = field("Prix (facultatif)", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val currency = field("Devise (XOF par défaut)")
        currency.setText("XOF")
        val countryCode = field("Code pays ISO (SN, FR, IT…)")
        countryCode.setText("SN")
        val country = field("Pays")
        country.setText("Sénégal")
        val region = field("Région")
        val city = field("Ville")
        val commune = field("Commune / quartier")
        val phone = field("Téléphone de contact (facultatif)", android.text.InputType.TYPE_CLASS_PHONE)
        val displayName = field("Votre nom public")
        val email = field("Votre adresse e-mail", android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val password = field("Mot de passe (12 caractères minimum)", android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
        var latitude: Double? = null
        var longitude: Double? = null
        val gpsStatus = text("Localisation GPS facultative : non utilisée", 11f, MUTED)
        listOf(
            title, category, description, price, currency, countryCode, country,
            region, city, commune, phone, displayName, email, password
        ).forEach { form.addView(it, params().apply { bottomMargin = dp(3) }) }
        val imagePreview = text("Aucune photo sélectionnée (5 maximum, 5 Mo par photo)", 11f, MUTED)
        marketplaceImagePreview = imagePreview
        form.addView(actionButton("Choisir des photos dans la galerie", {
            val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            startActivityForResult(picker, MARKETPLACE_IMAGES_REQUEST)
        }))
        form.addView(imagePreview)
        form.addView(actionButton("Ajouter ma position GPS (facultatif)", {
            val locate = {
                SenegalLocation.requestCurrent(this) { location ->
                    if (location != null) {
                        latitude = location.latitude
                        longitude = location.longitude
                        gpsStatus.text = "Position ajoutée à l’annonce"
                        gpsStatus.setTextColor(GOLD)
                    } else {
                        latitude = null
                        longitude = null
                        gpsStatus.text = "Position indisponible : la ville et la commune restent utilisables"
                    }
                }
            }
            if (!SenegalLocation.hasPermission(this)) {
                pendingLocationAction = locate
                requestPermissions(
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 714
                )
            } else locate()
        }))
        form.addView(gpsStatus)
        val scroll = ScrollView(this).apply { addView(form) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Publier une annonce")
            .setMessage("Vendez un objet, proposez un service ou publiez une annonce. La localisation est saisie manuellement ; le GPS est facultatif.")
            .setView(scroll)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Envoyer pour validation", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val cleanTitle = title.text.toString().trim()
                val cleanDescription = description.text.toString().trim()
                val cleanCity = city.text.toString().trim()
                val code = countryCode.text.toString().trim().uppercase(Locale.ROOT)
                val cleanEmail = email.text.toString().trim()
                val cleanPassword = password.text.toString()
                if (cleanTitle.length < 3 || category.text.isNullOrBlank() ||
                    cleanDescription.length < 10 || cleanCity.length < 2 ||
                    country.text.isNullOrBlank() || !code.matches(Regex("[A-Z]{2}")) ||
                    cleanEmail.isBlank() || cleanPassword.length < 12
                ) {
                    Toast.makeText(this, "Complétez le titre, la catégorie, la description, le pays, la ville et vos identifiants.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val priceValue = price.text.toString().trim().takeIf { it.isNotBlank() }?.toDoubleOrNull()
                if (price.text.isNotBlank() && (priceValue == null || priceValue < 0)) {
                    price.error = "Prix invalide"
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                val base = (prefs.getString("api_base", DEFAULT_API_BASE) ?: DEFAULT_API_BASE).ifBlank { DEFAULT_API_BASE }
                val usesStaticFeed = runCatching {
                    Api.normalizeBase(base) == Api.normalizeBase(DEFAULT_API_BASE)
                }.getOrDefault(false)
                if (usesStaticFeed) {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                    Toast.makeText(
                        this,
                        "Le serveur de publication n'est pas encore configuré. L'adresse actuelle ne sert que le flux public.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }
                val selectedImages = marketplaceImageUris.toList()
                val cleanDisplayName = displayName.text.toString().trim().ifBlank { "Membre KAMOU VISION" }
                val payload = org.json.JSONObject().apply {
                    put("title", cleanTitle)
                    put("category", category.text.toString().trim())
                    put("description", cleanDescription)
                    if (priceValue != null) put("price", priceValue)
                    put("currency", currency.text.toString().trim().uppercase(Locale.ROOT).ifBlank { "XOF" })
                    put("country_code", code)
                    put("country", country.text.toString().trim())
                    put("region", region.text.toString().trim())
                    put("city", cleanCity)
                    put("commune", commune.text.toString().trim())
                    put("contact_phone", phone.text.toString().trim())
                    if (latitude != null && longitude != null) {
                        put("latitude", latitude!!)
                        put("longitude", longitude!!)
                    }
                }
                Thread {
                    try {
                        var token = memberAccessToken
                        if (token.isBlank()) {
                            try {
                                Api.registerMember(base, cleanEmail, cleanDisplayName, cleanPassword)
                            } catch (error: ApiHttpException) {
                                if (error.statusCode != 409) throw error
                                // Seul un compte déjà existant passe directement par la connexion.
                            }
                            token = Api.loginMember(base, cleanEmail, cleanPassword)
                            memberAccessToken = token
                            SecureSessionStore.save(this, token)
                        }
                        fun uploadAndPublish(sessionToken: String): org.json.JSONObject {
                            val uploadedImages = org.json.JSONArray()
                            selectedImages.forEach { imageUri ->
                                val (mimeType, imageBytes) = readMarketplaceImage(imageUri)
                                val upload = Api.uploadMarketplaceImage(base, sessionToken, mimeType, imageBytes)
                                uploadedImages.put(upload.getString("image_url"))
                            }
                            payload.put("image_urls", uploadedImages)
                            return Api.createMarketplaceListing(base, sessionToken, payload)
                        }
                        val result = try {
                            uploadAndPublish(token)
                        } catch (error: ApiHttpException) {
                            if (error.statusCode != 401) throw error
                            // Renouvelle une session expirée/révoquée une seule fois avec les identifiants saisis.
                            token = Api.loginMember(base, cleanEmail, cleanPassword)
                            memberAccessToken = token
                            SecureSessionStore.save(this, token)
                            uploadAndPublish(token)
                        }
                        runOnUiThread {
                            dialog.dismiss()
                            Toast.makeText(this, result.optString("message", "Annonce envoyée pour modération."), Toast.LENGTH_LONG).show()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            Toast.makeText(this, error.message ?: "Publication impossible. Vérifiez le serveur et vos identifiants.", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private fun showMyMarketplaceListings() {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val email = EditText(this).apply {
            hint = "Adresse e-mail du compte"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setSingleLine(true)
            setTextColor(INK)
            setHintTextColor(MUTED)
        }
        val password = EditText(this).apply {
            hint = "Mot de passe"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setTextColor(INK)
            setHintTextColor(MUTED)
        }
        form.addView(email)
        form.addView(password)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Mes annonces")
            .setMessage("Connectez-vous pour consulter vos annonces et retirer celles que vous ne souhaitez plus afficher.")
            .setView(form)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Afficher mes annonces", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val cleanEmail = email.text.toString().trim()
                val cleanPassword = password.text.toString()
                if (cleanEmail.isBlank() || cleanPassword.isBlank()) {
                    Toast.makeText(this, "Saisissez votre adresse e-mail et votre mot de passe.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                val base = (prefs.getString("api_base", DEFAULT_API_BASE) ?: DEFAULT_API_BASE).ifBlank { DEFAULT_API_BASE }
                val usesStaticFeed = runCatching {
                    Api.normalizeBase(base) == Api.normalizeBase(DEFAULT_API_BASE)
                }.getOrDefault(false)
                if (usesStaticFeed) {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                    Toast.makeText(this, "Le serveur des comptes et des annonces n'est pas encore configuré.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                Thread {
                    try {
                        var token = memberAccessToken
                        val listings = if (token.isNotBlank()) {
                            try {
                                Api.getMemberListings(base, token)
                            } catch (error: ApiHttpException) {
                                if (error.statusCode != 401) throw error
                                token = Api.loginMember(base, cleanEmail, cleanPassword)
                                memberAccessToken = token
                                SecureSessionStore.save(this, token)
                                Api.getMemberListings(base, token)
                            }
                        } else {
                            token = Api.loginMember(base, cleanEmail, cleanPassword)
                            memberAccessToken = token
                            SecureSessionStore.save(this, token)
                            Api.getMemberListings(base, token)
                        }
                        runOnUiThread {
                            dialog.dismiss()
                            val items = listings.optJSONArray("items")
                            val list = LinearLayout(this).apply {
                                orientation = LinearLayout.VERTICAL
                                setPadding(dp(14), dp(10), dp(14), dp(10))
                            }
                            if (items == null || items.length() == 0) {
                                list.addView(text("Vous n'avez pas encore publié d'annonce.", 14f, MUTED))
                            } else {
                                for (index in 0 until items.length()) {
                                    val item = items.optJSONObject(index) ?: continue
                                    val listingId = item.optLong("id", -1L)
                                    val row = LinearLayout(this).apply {
                                        orientation = LinearLayout.VERTICAL
                                        setPadding(dp(10), dp(10), dp(10), dp(10))
                                        background = android.graphics.drawable.GradientDrawable().apply {
                                            setColor(SURFACE)
                                            cornerRadius = dp(12).toFloat()
                                            setStroke(dp(1), BORDER)
                                        }
                                    }
                                    row.addView(text(item.optString("title"), 15f, INK, true))
                                    row.addView(text(
                                        listOf(item.optString("commune"), item.optString("city"), item.optString("country"))
                                            .filter { it.isNotBlank() }.distinct().joinToString(", "),
                                        12f, MUTED
                                    ))
                                    val removed = !item.isNull("removed_at") && item.has("removed_at")
                                    val state = text(
                                        if (removed) "Annonce retirée" else "Statut : ${item.optString("status")}",
                                        12f, if (removed) MUTED else GOLD, true
                                    )
                                    row.addView(state)
                                    if (!removed && listingId > 0) {
                                        lateinit var removeButton: View
                                        removeButton = actionButton("Retirer cette annonce", {
                                            AlertDialog.Builder(this)
                                                .setTitle("Retirer l'annonce ?")
                                                .setMessage("Elle ne sera plus visible dans le fil public.")
                                                .setNegativeButton("Garder", null)
                                                .setPositiveButton("Retirer") { _, _ ->
                                                    removeButtonSafe(base, token, listingId, state) {
                                                        state.text = "Annonce retirée"
                                                        state.setTextColor(MUTED)
                                                        removeButton.visibility = View.GONE
                                                    }
                                                }
                                                .show()
                                        })
                                        row.addView(removeButton)
                                    }
                                    list.addView(row, params().apply { bottomMargin = dp(8) })
                                }
                            }
                            val scroll = ScrollView(this).apply { addView(list) }
                            AlertDialog.Builder(this)
                                .setTitle("Mes annonces (${items?.length() ?: 0})")
                                .setView(scroll)
                                .setPositiveButton("Fermer", null)
                                .show()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            Toast.makeText(this, error.message ?: "Impossible de charger vos annonces.", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private fun removeButtonSafe(
        base: String,
        token: String,
        listingId: Long,
        state: TextView,
        onRemoved: () -> Unit
    ) {
        Thread {
            try {
                Api.removeMemberListing(base, token, listingId)
                runOnUiThread { onRemoved() }
            } catch (error: Exception) {
                runOnUiThread {
                    Toast.makeText(this, error.message ?: "Retrait impossible.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun buildSocialComposer(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(SURFACE)
            cornerRadius = dp(17).toFloat()
            setStroke(dp(1), BORDER)
        }
        addView(text("Partager une information avec la communauté", 14f, INK, true))
        val actions = horizontalRow().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val labels = listOf("Photo / vidéo", "Créer une publication", "Groupe")
        labels.forEachIndexed { index, label ->
            val button = TextView(this@MainActivity).apply {
                text = label
                textSize = 10.5f
                gravity = Gravity.CENTER
                setTextColor(if (index == 1) GOLD else MUTED)
                setPadding(dp(5), dp(8), dp(5), dp(8))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    when (index) {
                        0 -> showSocialModule("Photo et vidéo", "L'ajout de médias sera activé après connexion du service de stockage. Vous pouvez déjà préparer le texte de votre publication.")
                        1 -> showSocialPostComposer()
                        2 -> scrollToSocialDestination("GROUPES COMMUNAUTAIRES")
                    }
                }
            }
            actions.addView(button, LinearLayout.LayoutParams(0, dp(38), 1f))
        }
        addView(actions)
        addView(actionButton("Vendre un objet / publier une annonce", { showMarketplaceComposer() }, primary = true).apply {
            setTextSize(13f)
        }, params().apply { topMargin = dp(8) })
        addView(actionButton("Mes annonces", { showMyMarketplaceListings() }).apply {
            setTextSize(13f)
        }, params().apply { topMargin = dp(6) })
    }

    private fun buildHomeBannerCarousel(): ViewFlipper {
        homeBannerFlipper = ViewFlipper(this).apply {
            setFlipInterval(6200)
            setInAnimation(this@MainActivity, android.R.anim.slide_in_left)
            setOutAnimation(this@MainActivity, android.R.anim.fade_out)
            setAutoStart(false)
            isFocusable = true
            contentDescription = "Actualités et annonces défilantes automatiquement"
        }
        updateHomeBanners()
        return homeBannerFlipper.apply {
            layoutParams = params().apply { bottomMargin = dp(14) }
        }
    }

    private fun buildHomeBannerCard(label: String, headline: String, detail: String, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(15), dp(16), dp(15))
            background = android.graphics.drawable.GradientDrawable().apply {
                orientation = android.graphics.drawable.GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(SURFACE, BG)
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), GOLD)
            }
            isClickable = true
            isFocusable = true
            contentDescription = "$label. $headline. $detail"
            setOnClickListener { action() }
            val copy = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
            }
            copy.addView(text(label, 11f, GOLD, true))
            copy.addView(text(headline, 17f, INK, true).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(6), 0, dp(4))
            })
            copy.addView(text(detail, 12f, MUTED).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            copy.addView(text("TOUCHER POUR CONSULTER  →", 10f, GOLD, true).apply {
                setPadding(0, dp(8), 0, 0)
            })
            addView(copy, LinearLayout.LayoutParams(0, -1, 1f))
            val illustration = when {
                label.contains("PUBLICATION", true) -> R.drawable.ic_banner_job
                label.contains("INFORMATIONS", true) -> R.drawable.ic_banner_legal
                else -> R.drawable.ic_banner_profile
            }
            addView(ImageView(this@MainActivity).apply {
                setImageResource(illustration)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = null
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(76), dp(76)).apply { leftMargin = dp(8) })
        }

    private fun updateHomeBanners() {
        if (!::homeBannerFlipper.isInitialized) return
        val wasFlipping = homeBannerFlipper.isFlipping
        val previousPage = homeBannerFlipper.displayedChild
        homeBannerFlipper.stopFlipping()
        homeBannerFlipper.removeAllViews()
        val latest = opportunities
            .filter { it.title.isNotBlank() }
            .sortedByDescending { it.publishedAt }
            .take(3)
        latest.forEach { row ->
            val detail = listOf(row.country, row.employer).filter { it.isNotBlank() }.joinToString(" · ")
                .ifBlank { "Publication à consulter et à vérifier auprès de la source" }
            homeBannerFlipper.addView(
                buildHomeBannerCard("PUBLICATION RÉCENTE", row.title, detail, ::scrollToOpportunityFeed),
                android.widget.FrameLayout.LayoutParams(-1, dp(166))
            )
        }
        homeBannerFlipper.addView(
            buildHomeBannerCard(
                "INFORMATIONS ET DÉMARCHES",
                "Comprendre les voies légales de mobilité",
                "Visas, permis de travail, programmes publics et démarches officielles.",
                ::showVisaGuides
            ),
            android.widget.FrameLayout.LayoutParams(-1, dp(166))
        )
        homeBannerFlipper.addView(
            buildHomeBannerCard(
                "VOTRE ESPACE PERSONNEL",
                "Suivre vos favoris et candidatures",
                "${favoriteIds.size} favori(s) · ${applicationStatuses.size} candidature(s) suivie(s)",
                ::showNotificationCenter
            ),
            android.widget.FrameLayout.LayoutParams(-1, dp(166))
        )
        if (homeBannerFlipper.childCount > 0) {
            homeBannerFlipper.displayedChild = previousPage.coerceAtMost(homeBannerFlipper.childCount - 1)
        }
        if (wasFlipping && !isFinishing && !isDestroyed && android.animation.ValueAnimator.areAnimatorsEnabled()) homeBannerFlipper.startFlipping()
    }

    override fun onResume() {
        super.onResume()
        if (::homeBannerFlipper.isInitialized && homeBannerFlipper.childCount > 1 && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            homeBannerFlipper.startFlipping()
        }
    }

    override fun onPause() {
        if (::homeBannerFlipper.isInitialized) homeBannerFlipper.stopFlipping()
        super.onPause()
    }

    private fun scrollToOpportunityResults() {
        if (!::results.isInitialized) return
        val scroll = content.parent as? ScrollView ?: return
        scroll.post { scroll.smoothScrollTo(0, results.top) }
    }

    private fun scrollToOpportunityFeed() {
        if (::results.isInitialized) renderOpportunities()
        scrollToOpportunityResults()
    }


    /**
     * Maquette A : grille de rubriques en cartes, placée sous le bandeau d'accueil.
     * Les raccourcis restent accessibles sans ouvrir le menu ni lancer une recherche.
     */
    private fun homeShortcutGrid(): LinearLayout {
        val section = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = params().apply { bottomMargin = dp(12) } }
        section.addView(text("DÉCOUVRIR KAMOU VISION", 13f, GOLD, true).apply { setPadding(dp(2), 0, 0, dp(9)) })
        fun tile(icon: Int, title: String, subtitle: String, action: () -> Unit) = homeShortcutCard(icon, title, subtitle, action)
        fun pair(left: View, right: View) {
            val row = horizontalRow()
            row.addView(left, LinearLayout.LayoutParams(0, dp(112), 1f))
            row.addView(right, LinearLayout.LayoutParams(0, dp(112), 1f).apply { leftMargin = dp(9) })
            section.addView(row, params().apply { bottomMargin = dp(9) })
        }
        pair(tile(R.drawable.ic_nav_search, "Découvrir ensemble", "Employeurs et emplois au Sénégal", ::showDiscoverTogether), tile(R.drawable.ic_shortcut_leaf, "Agriculture", "Choisir le secteur", ::showGuidedSearch))
        pair(tile(R.drawable.ic_nav_search, "Emploi & métiers", "Offres par pays", ::showGuidedSearch), tile(R.drawable.ic_shortcut_book, "Espace employeur", "Préparer une annonce", ::showEmployerWorkspace))
        pair(tile(R.drawable.ic_shortcut_book, "Études & formation", "Apprendre un métier", ::showLearningCenter), tile(R.drawable.ic_shortcut_plane, "Voyage & visas", "Démarches officielles", ::showVisaGuides))
        pair(tile(R.drawable.ic_shortcut_shield, "Offres à vérifier", "Éviter les arnaques", ::showVerificationHelp), tile(R.drawable.ic_shortcut_route, "Mon parcours", "Préparer mon projet", ::showDepartureAssistant))
        return section
    }

    private fun homeShortcutCard(icon: Int, title: String, subtitle: String, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(12), dp(11), dp(11))
            background = android.graphics.drawable.GradientDrawable().apply { setColor(SURFACE); cornerRadius = dp(18).toFloat(); setStroke(dp(1), BORDER) }
            isClickable = true; isFocusable = true; contentDescription = "$title. $subtitle."; setOnClickListener { action() }
            addView(ImageView(this@MainActivity).apply {
                setImageResource(icon); scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(11) })
            val copy = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            copy.addView(text(title, 14f, INK, true))
            copy.addView(text(subtitle, 11f, MUTED).apply { setPadding(0, dp(3), 0, 0) })
            addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        }

    private fun updateDashboardStats() {
        if (dashboardValues.size < 4) return
        dashboardValues[0].text = opportunities.size.toString()
        dashboardValues[1].text = favoriteIds.size.toString()
        dashboardValues[2].text = applicationStatuses.size.toString()
        dashboardValues[3].text = opportunities.count { it.status.contains("verif", ignoreCase = true) || it.status.contains("vérif", ignoreCase = true) || it.lastVerifiedAt.isBlank() }.toString()
        updateHomeBanners()
    }

    private fun buildTopBar(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(7), dp(8), dp(7))
        setBackgroundColor(NAVY)
        val logo = ImageView(this@MainActivity).apply {
            setImageResource(R.drawable.ic_kamou_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0xFF07090D.toInt())
                setStroke(dp(1), GOLD)
            }
            contentDescription = "Logo rond KAMOU VISION — communauté et progression"
        }
        addView(logo, LinearLayout.LayoutParams(dp(46), dp(46)).apply { rightMargin = dp(9) })
        val brand = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("KAMOU VISION", 16f, INK, true))
            addView(text("EMPLOI • MOBILITÉ • AVENIR", 8.5f, GOLD, true))
        }
        addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        addView(headerIconButton(R.drawable.ic_nav_bell, "Ouvrir le centre de notifications") { showNotificationCenter() }, params(dp(40), dp(44)))
        addView(headerIconButton(R.drawable.ic_nav_menu, "Ouvrir le menu principal") { showMainMenu(this) }, params(dp(40), dp(44)))
    }

    private fun headerIconButton(icon: Int, description: String, action: () -> Unit): ImageView =
        ImageView(this).apply {
            setImageResource(icon); scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(9), dp(9), dp(9), dp(9)); contentDescription = description
            isClickable = true; isFocusable = true; setOnClickListener { action() }
        }

    private fun buildBrandTicker(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(11), dp(7), dp(11), dp(7))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(SURFACE)
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), BORDER)
        }
        addView(text("K", 16f, GOLD, true).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(NAVY)
                setStroke(dp(1), GOLD)
            }
        }, LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(9) })
        val ticker = TextView(this@MainActivity).apply {
            text = "KAMOU VISION  •  EMPLOI INTERNATIONAL  •  OFFRES BTP  •  AGRICULTURE  •  FORMATION  •  VISAS ET DÉMARCHES LÉGALES  •  ACTUALITÉS OFFICIELLES  •  "
            textSize = 11f
            setTextColor(INK)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.MARQUEE
            marqueeRepeatLimit = -1
            isSelected = true
            contentDescription = "Informations défilantes KAMOU VISION"
        }
        addView(ticker, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun showMainMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        val labels = listOf(
            "Découvrir ensemble — Sénégal", "Emploi et opportunités", "Mes candidatures", "Mon profil",
            "Mobilité et visas", "Formation et informations", "Plus…"
        )
        labels.forEachIndexed { index, label -> menu.menu.add(0, index, index, label) }
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                0 -> showDiscoverTogether()
                1 -> showGuidedSearch()
                2 -> {
                    showTrackedOnly = true; showFavoritesOnly = false
                    selectedJobTerms = emptyList(); selectedCountryFilter = ""; selectedContentCategory = ""
                    searchField.setText(""); renderOpportunities(); scrollToOpportunityResults()
                }
                3 -> showProfileEditor()
                4 -> showVisaGuides()
                5 -> showLearningCenter()
                6 -> showMoreMenu(anchor)
            }
            true
        }
        menu.show()
    }

    private fun showMoreMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        val labels = listOf("Mes favoris", "Vérifier une offre", "Centre de notifications",
            "Préparer mon projet de départ", "Aide", "Confidentialité", "Sauvegarde des données",
            "Candidatures préparées hors ligne")
        labels.forEachIndexed { index, label -> menu.menu.add(0, index, index, label) }
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                0 -> {
                    showFavoritesOnly = true; showTrackedOnly = false
                    selectedJobTerms = emptyList(); selectedCountryFilter = ""; selectedContentCategory = ""
                    searchField.setText(""); renderOpportunities(); scrollToOpportunityResults()
                }
                1 -> showVerificationHelp()
                2 -> showNotificationCenter()
                3 -> showDepartureAssistant()
                4 -> showHelp()
                5 -> showPrivacyControls()
                6 -> showBackupOptions()
                7 -> showOfflineApplicationDrafts()
            }
            true
        }
        menu.show()
    }

    private fun showCommunityGroupsDialog() {
        val groups = listOf(
            Triple("btp-gros-oeuvre", "BTP — Gros œuvre", "Maçons, coffreurs, ferrailleurs et ouvriers du béton armé."),
            Triple("emploi-europe", "Emploi en Europe", "Offres, démarches légales et préparation des candidatures."),
            Triple("france-btp", "BTP en France", "Recrutement, entreprises et informations sur les démarches de travail."),
            Triple("italie-travail", "Travail en Italie", "Emploi, agriculture, construction et procédures officielles."),
            Triple("formation-metiers", "Formations et métiers", "Apprentissage, perfectionnement et reconnaissance des compétences."),
            Triple("entraide-candidats", "Entraide des candidats", "Conseils pratiques, retours d'expérience et préparation des dossiers.")
        )
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }
        list.addView(actionButton("Proposer un groupe", ::showCommunityGroupProposalComposer, primary = true),
            params().apply { bottomMargin = dp(10) })
        list.addView(actionButton("Mes propositions enregistrées", ::showCommunityGroupProposals),
            params().apply { bottomMargin = dp(10) })
        groups.forEach { group ->
            val (id, title, description) = group
            val followed = followedCommunityGroupIds.contains(id)
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), dp(11), dp(13), dp(11))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(SURFACE)
                    cornerRadius = dp(13).toFloat()
                    setStroke(dp(1), BORDER)
                }
            }
            item.addView(text(title, 15f, INK, true))
            item.addView(text(description, 12.5f, MUTED).apply {
                setPadding(0, dp(4), 0, dp(7))
            })
            lateinit var followButton: Button
            followButton = actionButton(
                if (followed) "Suivi sur cet appareil ✓" else "Suivre ce groupe",
                {
                    val updated = followedCommunityGroupIds.toMutableSet()
                    val nowFollowed = if (updated.contains(id)) {
                        updated.remove(id)
                        false
                    } else {
                        updated.add(id)
                        true
                    }
                    followedCommunityGroupIds = updated.toSet()
                    prefs.edit().putStringSet("followed_community_group_ids", followedCommunityGroupIds).apply()
                    followButton.text = if (nowFollowed) "Suivi sur cet appareil ✓" else "Suivre ce groupe"
                    followButton.setTextColor(if (nowFollowed) GOLD else INK)
                }
            )
            followButton.setTextColor(if (followed) GOLD else INK)
            item.addView(followButton)
            list.addView(item, params().apply { bottomMargin = dp(8) })
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            addView(list)
        }
        AlertDialog.Builder(this)
            .setTitle("Groupes KAMOU VISION")
            .setMessage("Choisissez les communautés à suivre. Le suivi est enregistré localement ; l'adhésion publique et les discussions seront disponibles après connexion du serveur communautaire.")
            .setView(scroll)
            .setPositiveButton("Fermer", null)
            .show()
    }

    private fun showCommunityGroupProposals() {
        val proposals = try {
            org.json.JSONArray(prefs.getString("community_group_proposals", "[]") ?: "[]")
        } catch (_: Exception) {
            org.json.JSONArray()
        }
        if (proposals.length() == 0) {
            AlertDialog.Builder(this)
                .setTitle("Mes propositions")
                .setMessage("Aucune proposition enregistrée sur cet appareil pour le moment.")
                .setPositiveButton("Fermer", null)
                .setNeutralButton("Proposer un groupe") { _, _ -> showCommunityGroupProposalComposer() }
                .show()
            return
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), dp(5), dp(3), dp(5))
        }
        for (index in 0 until proposals.length()) {
            val proposal = proposals.optJSONObject(index) ?: continue
            val title = proposal.optString("title", "Groupe sans nom")
            val description = proposal.optString("description", "")
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(SURFACE)
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), BORDER)
                }
            }
            item.addView(text(title, 14f, INK, true))
            if (description.isNotBlank()) {
                item.addView(text(description, 12f, MUTED).apply {
                    setPadding(0, dp(4), 0, dp(6))
                })
            }
            item.addView(text("Brouillon privé · non publié", 10.5f, GOLD, true))
            item.addView(actionButton("Supprimer ce brouillon", action = {
                AlertDialog.Builder(this)
                    .setTitle("Supprimer la proposition ?")
                    .setMessage("Cette suppression concerne uniquement le brouillon enregistré sur ce téléphone.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Supprimer") { _, _ ->
                        val current = try {
                            org.json.JSONArray(prefs.getString("community_group_proposals", "[]") ?: "[]")
                        } catch (_: Exception) {
                            org.json.JSONArray()
                        }
                        val updated = org.json.JSONArray()
                        for (position in 0 until current.length()) {
                            if (position != index) updated.put(current.optJSONObject(position))
                        }
                        prefs.edit().putString("community_group_proposals", updated.toString()).apply()
                        Toast.makeText(this, "Brouillon supprimé.", Toast.LENGTH_SHORT).show()
                        showCommunityGroupProposals()
                    }
                    .show()
            }))
            list.addView(item, params().apply { bottomMargin = dp(8) })
        }
        AlertDialog.Builder(this)
            .setTitle("Mes propositions (${proposals.length()})")
            .setMessage("Ces propositions sont privées et enregistrées uniquement sur cet appareil.")
            .setView(ScrollView(this).apply { addView(list) })
            .setPositiveButton("Fermer", null)
            .setNeutralButton("Nouvelle proposition") { _, _ -> showCommunityGroupProposalComposer() }
            .show()
    }

    private fun showCommunityGroupProposalComposer() {
        val titleInput = EditText(this).apply {
            hint = "Nom du groupe"
            setSingleLine(true)
            setTextColor(INK)
            setHintTextColor(MUTED)
        }
        val descriptionInput = EditText(this).apply {
            hint = "Décrivez le thème et l'objectif du groupe"
            minLines = 3
            maxLines = 5
            setTextColor(INK)
            setHintTextColor(MUTED)
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            addView(titleInput, params().apply { bottomMargin = dp(8) })
            addView(descriptionInput, params())
        }
        AlertDialog.Builder(this)
            .setTitle("Proposer une communauté")
            .setMessage("Votre proposition sera enregistrée comme brouillon sur ce téléphone. Elle ne sera pas publiée ni envoyée aux autres membres.")
            .setView(form)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer le brouillon") { _, _ ->
                val title = titleInput.text?.toString()?.trim().orEmpty()
                val description = descriptionInput.text?.toString()?.trim().orEmpty()
                if (title.isBlank()) {
                    Toast.makeText(this, "Ajoutez un nom de groupe.", Toast.LENGTH_SHORT).show()
                } else {
                    val proposals = try {
                        org.json.JSONArray(prefs.getString("community_group_proposals", "[]") ?: "[]")
                    } catch (_: Exception) {
                        org.json.JSONArray()
                    }
                    proposals.put(org.json.JSONObject().apply {
                        put("title", title)
                        put("description", description)
                        put("created_at", System.currentTimeMillis())
                    })
                    prefs.edit().putString("community_group_proposals", proposals.toString()).apply()
                    Toast.makeText(this, "Proposition enregistrée sur ce téléphone.", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun showSocialModule(title: String, detail: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(detail)
            .setPositiveButton("D'accord", null)
            .show()
    }

    private fun horizontalRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun weighted() = LinearLayout.LayoutParams(0, dp(62), 1f)

    private fun buildBottomNavigation(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(5), dp(4), dp(5), dp(4))
        setBackgroundColor(SURFACE)
        addView(navButton(R.drawable.ic_nav_home, "Accueil") {
            showFavoritesOnly = false; showTrackedOnly = false
            selectedJobTerms = emptyList(); selectedCountryFilter = ""; selectedContentCategory = ""
            searchField.setText("")
            content.parent?.let { (it as ScrollView).smoothScrollTo(0, 0) }
        }, LinearLayout.LayoutParams(0, dp(56), 1f))
        addView(navButton(R.drawable.ic_nav_video, "Vidéos") {
            scrollToSocialDestination("ESPACE VIDÉOS")
        }, LinearLayout.LayoutParams(0, dp(56), 1f))
        addView(navButton(R.drawable.ic_nav_groups, "Groupes") {
            scrollToSocialDestination("GROUPES COMMUNAUTAIRES")
        }, LinearLayout.LayoutParams(0, dp(56), 1f))
        addView(navButton(R.drawable.ic_nav_bell, "Alertes") {
            showNotificationCenter()
        }, LinearLayout.LayoutParams(0, dp(56), 1f))
        addView(navButton(R.drawable.ic_nav_menu, "Menu") {
            showMainMenu(this)
        }, LinearLayout.LayoutParams(0, dp(56), 1f))
    }

    private fun navButton(icon: Int, label: String, action: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            isClickable = true; isFocusable = true; contentDescription = "Navigation: $label"; setOnClickListener { action() }
            addView(ImageView(this@MainActivity).apply {
                setImageResource(icon); scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(22), dp(22)))
            addView(text(label, 10f, INK, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(1), 0, 0); contentDescription = "Navigation: $label" })
        }

    private fun profileCompletionPercent(): Int {
        val required = listOf("full_name", "profession", "experience", "skills", "languages", "nationality", "country")
        val completed = required.count { !prefs.getString("profile_$it", "").isNullOrBlank() }
        return (completed * 100) / required.size
    }

    private fun showNotificationCenter() {
        val notices = mutableListOf<String>()
        applicationStatuses.forEach { (id, stage) ->
            val title = opportunities.firstOrNull { it.id == id }?.title ?: "Offre enregistrée"
            val changedAt = applicationUpdatedAt[id]?.let { java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(java.util.Date(it)) } ?: "Date non renseignée"
            notices.add("Candidature — $title\nStatut actuel : $stage\nDernière mise à jour : $changedAt")
        }
        opportunities.filter { it.status.contains("A_VERIFIER", true) || it.status.contains("À VÉRIFIER", true) ||
            it.lastVerifiedAt.isBlank() }.take(10).forEach { row ->
            notices.add("Vérification requise — ${row.title}\n${row.employer} · ${row.country}")
        }
        val profilePercent = profileCompletionPercent()
        if (profilePercent < 100) notices.add("Profil à compléter — votre profil est rempli à $profilePercent %. Ajoutez les informations manquantes.")
        val body = if (notices.isEmpty()) {
            "Vous n'avez pas encore de notification. Enregistrez une candidature, complétez votre profil ou consultez les offres à vérifier."
        } else notices.distinct().joinToString("\n\n")
        AlertDialog.Builder(this)
            .setTitle("Centre de notifications")
            .setMessage(body)
            .setPositiveButton("Fermer", null)
            .setNeutralButton("Voir mes candidatures") { _, _ ->
                showTrackedOnly = true
                showFavoritesOnly = false
                renderOpportunities()
                scrollToOpportunityResults()
            }
            .show()
    }

    private fun showProfileEditor() {
        val fields = listOf(
            "full_name" to "Nom et prénom",
            "profession" to "Métier recherché",
            "experience" to "Années d'expérience",
            "skills" to "Compétences principales",
            "languages" to "Langues parlées",
            "nationality" to "Nationalité",
            "country" to "Pays de résidence actuel",
            "country_code" to "Code pays ISO (SN, FR, IT…)",
            "region" to "Région de résidence",
            "city" to "Ville de résidence pour les alertes locales",
            "commune" to "Commune / quartier de résidence",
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
                recreate()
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
            "nationality" to "Nationalité",
            "country" to "Résidence actuelle",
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
        val jobs = arrayOf("Bâtiment / maçonnerie", "Agriculture / élevage", "Usine / production", "Hôtellerie / restauration", "Nettoyage", "Transport / logistique", "Pêche / travail manuel", "Services / manutention", "Formation / apprentissage", "Tous les métiers")
        AlertDialog.Builder(this)
            .setTitle("1 sur 2 — Quel travail cherchez-vous ?")
            .setItems(jobs) { _, which ->
                val job = jobs[which]
                val countries = listOf(
                    "Afrique du Sud", "Algérie", "Allemagne", "Arabie saoudite", "Australie", "Autriche", "Belgique", "Bénin", "Botswana", "Brésil", "Burkina Faso", "Cameroun", "Canada", "Chili", "Chine", "Chypre", "Colombie", "Comores", "Congo", "Corée du Sud", "Côte d'Ivoire", "Croatie", "Danemark", "Égypte", "Émirats arabes unis", "Espagne", "Estonie", "États-Unis", "Éthiopie", "Finlande", "France", "Gabon", "Gambie", "Ghana", "Grèce", "Guinée", "Inde", "Irlande", "Islande", "Italie", "Japon", "Kenya", "Lettonie", "Libéria", "Libye", "Lituanie", "Luxembourg", "Madagascar", "Malaisie", "Malawi", "Mali", "Malte", "Maroc", "Maurice", "Mauritanie", "Mexique", "Mozambique", "Namibie", "Niger", "Nigeria", "Norvège", "Nouvelle-Zélande", "Ouganda", "Pays-Bas", "Pologne", "Portugal", "Qatar", "Royaume-Uni", "Rwanda", "Sénégal", "Sierra Leone", "Singapour", "Somalie", "Soudan", "Suède", "Suisse", "Tanzanie", "Tchad", "Tchéquie", "Togo", "Tunisie", "Turquie", "Zambie", "Zimbabwe"
                )
                val regions = linkedMapOf(
                    "Tous les pays" to countries,
                    "Afrique" to countries.filter { it in setOf("Afrique du Sud", "Algérie", "Bénin", "Botswana", "Burkina Faso", "Cameroun", "Comores", "Congo", "Côte d'Ivoire", "Égypte", "Éthiopie", "Gabon", "Gambie", "Ghana", "Guinée", "Kenya", "Libéria", "Libye", "Madagascar", "Malawi", "Mali", "Maroc", "Maurice", "Mauritanie", "Mozambique", "Namibie", "Niger", "Nigeria", "Ouganda", "Rwanda", "Sénégal", "Sierra Leone", "Somalie", "Soudan", "Tanzanie", "Tchad", "Togo", "Tunisie", "Zambie", "Zimbabwe") },
                    "Europe" to countries.filter { it in setOf("Allemagne", "Autriche", "Belgique", "Chypre", "Croatie", "Danemark", "Espagne", "Estonie", "Finlande", "France", "Grèce", "Irlande", "Islande", "Italie", "Lettonie", "Lituanie", "Luxembourg", "Malte", "Norvège", "Pays-Bas", "Pologne", "Portugal", "Royaume-Uni", "Suède", "Suisse", "Tchéquie", "Turquie") },
                    "Amériques" to countries.filter { it in setOf("Brésil", "Canada", "Chili", "Colombie", "États-Unis", "Mexique") },
                    "Asie" to countries.filter { it in setOf("Arabie saoudite", "Chine", "Corée du Sud", "Émirats arabes unis", "Inde", "Japon", "Malaisie", "Qatar", "Singapour") },
                    "Océanie" to countries.filter { it in setOf("Australie", "Nouvelle-Zélande") }
                )
                val entries = mutableListOf("Tous les pays").apply {
                    addAll(listOf("Afrique — tous les pays", "Europe — tous les pays", "Amériques — tous les pays", "Asie — tous les pays", "Océanie — tous les pays"))
                    addAll(countries)
                }
                val panel = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(18), dp(8), dp(18), dp(8))
                }
                val filter = EditText(this).apply {
                    hint = "Rechercher un pays…"
                    setSingleLine(true)
                    textSize = 16f
                }
                val list = ListView(this)
                val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, entries)
                list.adapter = adapter
                panel.addView(filter)
                panel.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(420)))
                val dialog = AlertDialog.Builder(this)
                    .setTitle("2 sur 2 — Choisissez un pays ou une région")
                    .setView(panel)
                    .setNegativeButton("Annuler", null)
                    .create()
                fun applyCountry(selection: String) {
                    // Keep multilingual terms because official feeds often retain the employer's language.
                    selectedJobTerms = when (which) {
                        0 -> listOf(
                            "maçon", "maçonnerie", "bâtiment", "coffreur", "ferrailleur", "gros œuvre",
                            "construction", "mason", "bricklayer", "concrete worker", "formwork", "rebar",
                            "murare", "betongarbetare", "armerare", "muratore", "carpentiere",
                            "pedreiro", "cofrador", "armador", "construção"
                        )
                        1 -> listOf(
                            "agriculture", "agricole", "agricoltura", "élevage", "ferme", "saisonnier",
                            "farm worker", "farm labourer", "greenhouse", "livestock", "agricultural worker"
                        )
                        2 -> listOf(
                            "usine", "production", "ouvrier", "fabrication", "industrie", "factory",
                            "manufacturing", "warehouse", "packaging", "lagermedarbetare", "lagerarbetare"
                        )
                        3 -> listOf(
                            "hôtel", "hotel", "restaurant", "cuisine", "serveur", "hôtellerie",
                            "hospitality", "waiter", "chef", "kock", "kitchen"
                        )
                        4 -> listOf(
                            "nettoyage", "agent", "propreté", "entretien", "cleaning", "cleaner",
                            "lokalvård", "städtjänst", "janitor"
                        )
                        5 -> listOf(
                            "transport", "logistique", "chauffeur", "entrepôt", "magasinier",
                            "logistics", "driver", "warehouse worker", "forklift", "truck driver"
                        )
                        6 -> listOf(
                            "pêche", "marin", "poisson", "aquaculture", "manutention", "fishing",
                            "fishery", "fish processing", "seafood", "maritime"
                        )
                        7 -> listOf(
                            "service", "manutention", "emballage", "conditionnement", "préparateur",
                            "agent", "handling", "packer", "packing", "general worker"
                        )
                        8 -> listOf(
                            "formation", "apprentissage", "alternance", "stage", "apprenti",
                            "training", "apprenticeship", "apprentice", "vocational"
                        )
                        else -> emptyList()
                    }
                    prefs.edit()
                        .putStringSet("profile_interest_terms", selectedJobTerms.toSet())
                        .putString("profile_interest_label", job)
                        .apply()
                    selectedCountryFilter = when {
                        selection == "Tous les pays" -> ""
                        selection.endsWith(" — tous les pays") -> {
                            val region = selection.substringBefore(" —")
                            regions[region]?.joinToString("|") ?: ""
                        }
                        else -> selection
                    }
                    searchField.setText("")
                    showFavoritesOnly = false
                    showTrackedOnly = false
                    renderOpportunities()
                    Toast.makeText(this, "Filtres appliqués : $job · $selection", Toast.LENGTH_LONG).show()
                }
                list.setOnItemClickListener { _, _, position, _ ->
                    applyCountry(adapter.getItem(position).orEmpty())
                    dialog.dismiss()
                }
                filter.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) { adapter.filter.filter(text) }
                    override fun afterTextChanged(editable: android.text.Editable?) {}
                })
                dialog.show()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }


    private fun showDepartureAssistant() {
        val destinationField = EditText(this).apply {
            hint = "Ex. : Italie, Canada, Portugal…"
            setSingleLine(true)
            textSize = 16f
            setText(prefs.getString("assistant_destination", ""))
            contentDescription = "Pays de destination souhaité"
        }
        val nationality = prefs.getString("profile_nationality", "").orEmpty().ifBlank { "Non renseignée" }
        val residence = prefs.getString("profile_country", "").orEmpty().ifBlank { "Non renseigné" }
        val profession = prefs.getString("profile_profession", "").orEmpty().ifBlank { "Non renseigné" }
        val experience = prefs.getString("profile_experience", "").orEmpty().ifBlank { "Non renseignée" }
        AlertDialog.Builder(this)
            .setTitle("Préparons votre projet — 1/2")
            .setMessage("Votre profil actuel :\nNationalité : $nationality\nRésidence : $residence\nMétier : $profession\nExpérience : $experience ans\n\nIndiquez le pays qui vous intéresse. Vous pourrez modifier votre profil à tout moment.")
            .setView(destinationField)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Continuer") { _, _ ->
                val destination = destinationField.text.toString().trim()
                if (destination.isBlank()) {
                    Toast.makeText(this, "Indiquez un pays pour continuer.", Toast.LENGTH_LONG).show()
                    showDepartureAssistant()
                } else {
                    prefs.edit().putString("assistant_destination", destination).apply()
                    showDepartureObjective(destination)
                }
            }
            .show()
    }

    private fun showDepartureObjective(destination: String) {
        val objectives = arrayOf("Trouver un emploi salarié", "Travail saisonnier", "Études", "Formation ou apprentissage", "Regroupement familial (si éligible)", "Créer une activité / entreprendre", "Je ne sais pas encore")
        AlertDialog.Builder(this)
            .setTitle("Votre objectif — 2/2")
            .setItems(objectives) { _, which ->
                val objective = objectives[which]
                val profession = prefs.getString("profile_profession", "").orEmpty().ifBlank { "À préciser dans votre profil" }
                val experience = prefs.getString("profile_experience", "").orEmpty().ifBlank { "À préciser" }
                val nationality = prefs.getString("profile_nationality", "").orEmpty().ifBlank { "À préciser" }
                val residence = prefs.getString("profile_country", "").orEmpty().ifBlank { "À préciser" }
                val common = "\n\nPREMIÈRES ÉTAPES\n1. Vérifier que cette voie existe pour votre nationalité et votre résidence légale.\n2. Consulter le portail officiel du pays et l'autorité consulaire compétente.\n3. Vérifier les conditions exactes, les documents, les frais et les délais avant toute démarche.\n4. Ne payer personne pour une promesse d'emploi ou de visa garanti."
                val objectiveSteps = when (which) {
                    0 -> "Rechercher un employeur identifiable, vérifier que le poste accepte les candidatures depuis l'étranger et confirmer qui doit demander l'autorisation de travail."
                    1 -> "Vérifier le programme saisonnier, les périodes de recrutement, le contrat, les conditions de logement et l'autorisation requise."
                    2 -> "Vérifier l'établissement reconnu, l'admission, les ressources exigées, l'assurance et les conditions de travail autorisées pour les étudiants."
                    3 -> "Vérifier la reconnaissance de la formation, les conditions d'admission, le financement et le statut de séjour correspondant."
                    4 -> "Vérifier le lien familial reconnu par la loi, les conditions de revenus ou de logement éventuelles et la procédure officielle. Cette voie n'est pas ouverte à toutes les situations."
                    5 -> "Vérifier les règles d'immatriculation, les autorisations professionnelles, les ressources, la fiscalité et le titre de séjour permettant l'activité."
                    else -> "Comparer les voies légales disponibles avant de choisir. Ne vous engagez pas financièrement tant que les conditions officielles ne sont pas confirmées."
                }
                val summary = "PROJET À EXAMINER\nDestination : $destination\nObjectif : $objective\nNationalité : $nationality\nRésidence actuelle : $residence\nMétier déclaré : $profession\nExpérience déclarée : $experience\n\nVÉRIFICATIONS PRIORITAIRES\n$objectiveSteps$common\n\nIMPORTANT\nCe parcours est une aide générale. Il ne confirme pas votre éligibilité et ne garantit ni emploi, ni visa, ni entrée dans le pays. Les règles varient selon votre situation et peuvent changer."
                AlertDialog.Builder(this)
                    .setTitle("Votre feuille de route")
                    .setMessage(summary)
                    .setPositiveButton("Voir les guides par pays") { _, _ -> showVisaGuides() }
                    .setNeutralButton("Modifier mon profil") { _, _ -> showProfileEditor() }
                    .setNegativeButton("Fermer", null)
                    .show()
            }
            .setNegativeButton("Retour") { _, _ -> showDepartureAssistant() }
            .show()
    }

    private fun showMigrationQuiz() {
        data class Question(val title: String, val answers: List<String>, val correct: Int, val explanation: String)
        val questions = listOf(
            Question("Un visa touristique autorise-t-il automatiquement à travailler ?", listOf("Oui, dans tous les pays", "Non, il faut un statut qui autorise le travail", "Oui, si l'employeur est d'accord"), 1,
                "Un visa de visite ne donne pas automatiquement le droit de travailler. Il faut vérifier le statut et les autorisations applicables dans le pays concerné."),
            Question("Qui doit parfois demander l'autorisation de travail avant le visa ?", listOf("L'employeur", "Un passeur", "Un recruteur qui promet un départ garanti"), 0,
                "Dans plusieurs procédures, l'employeur doit obtenir une autorisation ou effectuer une démarche préalable. Cela dépend du pays et du type d'emploi."),
            Question("Un intermédiaire promet un visa garanti contre un paiement immédiat. Que faire ?", listOf("Payer rapidement", "Envoyer son passeport original", "Vérifier l'entreprise et la procédure auprès des autorités officielles"), 2,
                "Aucun intermédiaire ne peut garantir une décision de visa. Vérifiez l'entreprise, le contrat, les coordonnées et les frais sur les sources officielles."),
            Question("Une offre d'emploi signifie-t-elle que le visa sera accordé ?", listOf("Oui, automatiquement", "Non, les autorités examinent les conditions et le dossier", "Oui, si l'offre est publiée sur Internet"), 1,
                "Une offre ne garantit ni l'autorisation de travail ni le visa. Le poste, l'employeur, la catégorie et la situation du candidat doivent répondre aux règles."),
            Question("Quelle est la meilleure première étape avant un projet de départ ?", listOf("Payer un intermédiaire", "Voyager d'abord et chercher ensuite", "Identifier une voie légale et vérifier les règles officielles"), 2,
                "Commencez par une voie légale adaptée à votre profil, puis vérifiez les conditions sur le portail gouvernemental du pays de destination.")
        )
        fun askQuestion(index: Int, score: Int) {
            if (index >= questions.size) {
                val result = when {
                    score == questions.size -> "Excellent : vous avez retenu les principaux réflexes de prudence."
                    score >= 3 -> "Bon début : relisez les explications des questions manquées et vérifiez toujours les règles officielles."
                    else -> "Prenez le temps de parcourir le Centre d'information avant d'engager des démarches ou de payer qui que ce soit."
                }
                AlertDialog.Builder(this)
                    .setTitle("Résultat : $score/${questions.size}")
                    .setMessage("$result\n\nVotre résultat est pédagogique. Il ne constitue ni une évaluation juridique ni une garantie d'éligibilité à un visa.")
                    .setPositiveButton("Revoir les informations") { _, _ -> showLearningCenter() }
                    .setNegativeButton("Terminer", null)
                    .show()
                return
            }
            val q = questions[index]
            var selected = -1
            AlertDialog.Builder(this)
                .setTitle("Question ${index + 1}/${questions.size}\n${q.title}")
                .setSingleChoiceItems(q.answers.toTypedArray(), -1) { _, which -> selected = which }
                .setPositiveButton("Valider") { _, _ ->
                    if (selected < 0) {
                        Toast.makeText(this, "Choisissez une réponse pour continuer.", Toast.LENGTH_SHORT).show()
                        askQuestion(index, score)
                    } else {
                        val correct = selected == q.correct
                        AlertDialog.Builder(this)
                            .setTitle(if (correct) "Bonne réponse" else "À retenir")
                            .setMessage(q.explanation)
                            .setPositiveButton("Continuer") { _, _ -> askQuestion(index + 1, score + if (correct) 1 else 0) }
                            .show()
                    }
                }
                .setNegativeButton("Quitter", null)
                .show()
        }
        askQuestion(0, 0)
    }

    private fun showTrainingOpportunities() {
        selectedJobTerms = listOf("formation", "apprentissage", "alternance", "stage", "apprenti", "perfectionnement")
        selectedCountryFilter = ""
        selectedContentCategory = ""
        showFavoritesOnly = false
        showTrackedOnly = false
        if (::searchField.isInitialized) searchField.setText("")
        renderOpportunities()
        scrollToOpportunityFeed()
    }

    private fun showLearningCenter() {
        val topics = arrayOf(
            "1. Les voies légales de mobilité",
            "2. Comprendre visa et autorisation de travail",
            "3. Préparer son projet et ses documents",
            "4. Reconnaître les arnaques et faux recruteurs",
            "5. Les dangers des routes irrégulières",
            "6. Mes étapes avant de partir",
            "7. Trouver une formation ou un apprentissage"
        )
        val explanations = arrayOf(
            "Il existe plusieurs voies possibles selon le pays et votre situation : emploi salarié avec autorisation, travail saisonnier, études, formation ou apprentissage, mobilité pour certaines professions, regroupement familial lorsque les conditions sont réunies et autres programmes prévus par la loi.\n\nAucune voie n'est automatique. Vérifiez toujours les critères officiels du pays de destination, votre nationalité, votre résidence légale et votre situation personnelle.",
            "Un visa d'entrée, une autorisation de travail et un titre de séjour sont des documents différents. Selon le pays, l'employeur doit parfois demander une autorisation avant que le candidat dépose sa demande de visa. Dans d'autres cas, une procédure particulière s'applique.\n\nNe voyagez pas avec un visa de tourisme en pensant qu'il autorise automatiquement à travailler. Consultez la fiche du pays et son portail gouvernemental.",
            "Préparez un passeport valide, un CV exact, les preuves de vos expériences, diplômes ou formations, références professionnelles si disponibles, et les documents demandés pour la procédure visée. Faites traduire ou légaliser les documents uniquement lorsque l'autorité compétente l'exige.\n\nNe fournissez jamais de faux diplôme, faux contrat ou fausse expérience. Les exigences varient selon le pays, le métier et le type de visa.",
            "Méfiez-vous des promesses de visa garanti, des contrats sans employeur identifiable, des adresses électroniques douteuses, des demandes de paiement sur un compte personnel et des pressions pour payer immédiatement.\n\nVérifiez l'existence de l'entreprise dans les registres officiels, contactez-la par ses coordonnées publiques et confirmez l'offre auprès de l'employeur. Un paiement à un intermédiaire ne garantit ni emploi ni visa. Ne remettez pas votre passeport original à un recruteur.",
            "Les traversées maritimes et les trajets clandestins dans le désert exposent à des risques graves : noyade, déshydratation, violences, exploitation, abandon et disparition. Les passeurs ne garantissent ni sécurité ni arrivée.\n\nCette application encourage les démarches légales et la recherche d'informations fiables. Si une personne est en danger immédiat, contactez les services d'urgence ou les autorités compétentes du lieu où elle se trouve.",
            "Avant tout départ : 1) identifier une voie légale adaptée ; 2) vérifier les règles sur un site gouvernemental ; 3) vérifier l'employeur et le contrat ; 4) confirmer l'autorisation et le visa requis ; 5) calculer les frais réels et prévoir un budget ; 6) conserver des copies de ses documents et les coordonnées utiles.\n\nNe démissionnez pas, ne vendez pas vos biens et ne payez pas de frais importants sur la base d'une simple promesse.",
            "Recherchez des formations professionnelles, apprentissages, stages et possibilités de perfectionnement. Vérifiez auprès de l'organisme les conditions d'admission, la durée, le coût, la langue, les documents et le financement. Pour une formation à l'étranger, vérifiez séparément les conditions de séjour et de travail. Les résultats du flux ne garantissent ni admission ni prise en charge."
        )
        AlertDialog.Builder(this)
            .setTitle("Centre d'information KAMOU VISION")
            .setItems(topics) { _, index ->
                AlertDialog.Builder(this)
                    .setTitle(topics[index])
                    .setMessage(explanations[index] + "\n\nÀ retenir : les règles changent et dépendent de chaque pays. Cette information est pédagogique et ne remplace pas une décision officielle ni un conseil juridique adapté.")
                    .setPositiveButton("Compris", null)
                    .setNeutralButton("Voir les démarches par pays") { _, _ -> showVisaGuides() }
                    .apply { if (index == 6) setNegativeButton("Voir les formations") { _, _ -> showTrainingOpportunities() } }
                    .show()
            }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun showVisaGuides() {
        data class Guide(val country: String, val steps: String, val documents: String, val officialUrl: String)
        val guides = listOf(
            Guide("Union européenne — règles communes", "L'Union européenne propose des catégories communes pour certains travailleurs non européens (travailleurs hautement qualifiés, saisonniers, chercheurs, étudiants et autres catégories). Chaque État membre reste responsable de la décision individuelle et des procédures nationales. L'Irlande et le Danemark ont des régimes particuliers pour plusieurs règles européennes. Pour une démarche concrète, sélectionner ensuite le pays membre concerné.", "Passeport, offre ou contrat, preuves de qualification, justificatifs de la catégorie choisie et documents nationaux demandés. Les exigences, frais et délais sont déterminés par le pays et le type de séjour.", "https://home-affairs.ec.europa.eu/policies/migration-and-asylum/eu-immigration-portal_en?prefLang=fr"),
            Guide("Italie",
                "1. Trouver un employeur prêt à recruter un candidat hors UE.\n2. Lorsque la procédure relève des quotas, l'employeur demande l'autorisation de travail (nulla osta) auprès du Sportello Unico per l'Immigrazione.\n3. Après l'autorisation, demander le visa national de travail auprès de l'autorité consulaire italienne compétente.\n4. Après l'entrée en Italie, accomplir les formalités de séjour dans les délais officiels.",
                "Passeport valide, formulaire et photo, justificatifs demandés par le consulat, autorisation de travail et documents liés au contrat. La liste exacte dépend du type de travail et du rendez-vous consulaire.",
                "https://vistoperitalia.esteri.it/"),
            Guide("Portugal",
                "1. Obtenir une offre d'emploi, un contrat ou une promesse d'embauche conforme à la catégorie de visa.\n2. Déposer une demande de visa national de travail auprès du poste consulaire compétent, avec les justificatifs exigés.\n3. Après l'arrivée, suivre la procédure de résidence auprès de l'autorité portugaise compétente (AIMA), selon les instructions du visa.",
                "Passeport, formulaire, photo, contrat ou promesse d'embauche, justificatifs de logement et de moyens lorsque requis, assurance et autres pièces indiquées par le consulat. Les exigences varient selon la catégorie.",
                "https://vistos.mne.gov.pt/en/"),
            Guide("France",
                "1. L'employeur doit normalement obtenir l'autorisation de travail avant la demande de visa, sauf exception prévue par les règles.\n2. Une fois l'autorisation accordée, déposer la demande de visa de long séjour adaptée au contrat et au poste.\n3. Après l'arrivée, valider le visa ou demander le titre de séjour selon la mention portée sur le visa.",
                "Passeport, formulaire, photo, autorisation de travail, contrat ou justificatifs professionnels et pièces spécifiques indiquées par France-Visas.",
                "https://www.france-visas.gouv.fr/activite-salariee"),
            Guide("Allemagne",
                "1. Obtenir une offre d'emploi concrète et vérifier que le poste et les qualifications correspondent à une catégorie de séjour pour emploi.\n2. Vérifier si la reconnaissance du diplôme ou de la qualification professionnelle est obligatoire pour le métier.\n3. Déposer la demande de visa national avant le départ, avec les justificatifs du poste et, si nécessaire, l'accord de l'autorité compétente.\n4. Après l'arrivée, accomplir les formalités auprès du service des étrangers.",
                "Passeport, contrat ou offre ferme, preuves de qualification et d'expérience, reconnaissance professionnelle si exigée, assurance et formulaires consulaires. Les exigences dépendent du métier et de la voie choisie.",
                "https://www.make-it-in-germany.com/en/visa-residence"),
            Guide("Espagne",
                "1. L'employeur en Espagne doit généralement demander l'autorisation initiale de résidence et de travail pour le salarié non européen.\n2. Après décision favorable, déposer la demande de visa de travail auprès du consulat compétent dans le délai applicable.\n3. Après l'entrée, effectuer les formalités d'enregistrement et de carte de séjour lorsque requises.",
                "Passeport, autorisation de travail, contrat, certificats et documents demandés par le consulat. Certains métiers réglementés exigent une reconnaissance ou une autorisation professionnelle.",
                "https://www.inclusion.gob.es/en/web/migraciones/w/autorizacion-inicial-de-residencia-temporal-y-trabajo-por-cuenta-ajena-hi-16-"),
            Guide("Belgique",
                "1. L'employeur introduit généralement une demande de permis unique auprès de la région compétente pour un emploi de plus de 90 jours.\n2. Les autorités régionales et fédérales examinent les conditions de travail et de séjour.\n3. Après décision positive, le candidat demande le visa D si celui-ci est requis, puis accomplit les formalités communales après l'arrivée.",
                "Passeport, contrat, documents d'identité, diplômes ou preuves d'expérience si demandés, certificat médical et extrait de casier selon les règles applicables.",
                "https://www.workinginbelgium.be/fr/home.html"),
            Guide("Luxembourg",
                "1. Avant l'entrée, l'employeur doit accomplir les démarches préalables applicables, notamment la déclaration du poste vacant à l'ADEM lorsque requise.\n2. Le candidat non européen doit obtenir l'autorisation de séjour temporaire avant de venir travailler.\n3. Si un visa est requis, demander le visa D après l'autorisation.\n4. Après l'arrivée, faire la déclaration d'arrivée et demander le titre de séjour dans les délais prévus.",
                "Passeport, contrat de travail, autorisation de séjour temporaire, justificatifs d'identité et pièces demandées par les autorités luxembourgeoises.",
                "https://guichet.public.lu/fr/citoyens/immigration/vivre/non-luxembourg/immigration/pays-tiers/salarie/salarie-pays-tiers.html"),
            Guide("Irlande",
                "1. L'employeur et le poste doivent répondre aux critères d'un type de permis de travail irlandais.\n2. Obtenir le permis de travail avant de commencer l'emploi.\n3. Vérifier séparément si un visa d'entrée est exigé selon la nationalité.\n4. Après l'arrivée, s'enregistrer auprès des services d'immigration dans les conditions indiquées.",
                "Passeport, contrat ou offre d'emploi, permis de travail, justificatifs professionnels et documents exigés pour la demande de visa et l'enregistrement.",
                "https://enterprise.gov.ie/en/what-we-do/workplace-and-skills/employment-permits/"),
            Guide("Australie", "La voie de travail dépend du visa : parrainage par un employeur, métier qualifié ou autre catégorie. Vérifier l'éligibilité, le sponsor et les conditions directement auprès du Department of Home Affairs avant toute démarche.", "Passeport, offre ou nomination d'employeur selon la catégorie, preuves de compétences et d'expérience, anglais, santé et antécédents lorsque requis. La liste dépend du visa.", "https://immi.homeaffairs.gov.au/visas/working-in-australia"),
            Guide("Canada", "Vérifier si le poste exige une étude d'impact sur le marché du travail (EIMT/LMIA) ou relève d'une exemption. L'employeur et le candidat suivent ensuite la procédure de permis de travail applicable. Les voies et critères varient selon le programme.", "Passeport, offre d'emploi, numéro ou copie de l'EIMT ou preuve d'exemption lorsque requis, qualifications, biométrie et examens éventuels.", "https://www.canada.ca/en/immigration-refugees-citizenship/services/work-canada.html"),
            Guide("Nouvelle-Zélande", "La voie fréquente pour un emploi salarié est l'Accredited Employer Work Visa : vérifier l'accréditation de l'employeur, l'offre et les exigences du poste avant la demande.", "Passeport, offre d'un employeur accrédité, preuve d'expérience ou qualification, santé et casier judiciaire selon le cas.", "https://www.immigration.govt.nz/new-zealand-visas/visas/visa/accredited-employer-work-visa"),
            Guide("Royaume-Uni", "Pour le travail salarié qualifié, vérifier la catégorie de visa, l'éligibilité du métier, le salaire applicable et le sponsor agréé. L'offre seule ne garantit pas l'obtention du visa.", "Passeport, certificat de parrainage (CoS), preuve d'anglais et justificatifs financiers ou autres selon la catégorie.", "https://www.gov.uk/browse/visas-immigration/work-visas"),
            Guide("États-Unis", "Les possibilités d'emploi dépendent fortement de la catégorie de visa et, dans de nombreux cas, d'une pétition ou d'un parrainage de l'employeur. Vérifier la catégorie et la procédure auprès des autorités américaines.", "Passeport, pétition ou documents de l'employeur lorsque requis, formulaires consulaires et justificatifs propres à la catégorie.", "https://travel.state.gov/content/travel/en/us-visas/employment.html"),
            Guide("Pays-Bas", "Pour de nombreux emplois de ressortissants hors UE, l'employeur doit demander un permis de travail (TWV) ou un permis combiné de séjour et de travail (GVVA). Des exceptions existent selon la catégorie.", "Passeport, contrat, documents de l'employeur et justificatifs propres au permis ou à la catégorie de séjour.", "https://ind.nl/en/residence-permits/work"),
            Guide("Autriche", "Les ressortissants de pays tiers peuvent relever notamment de la Red-White-Red Card ou d'autres titres. Vérifier les critères de qualification, points, salaire et offre selon la catégorie.", "Passeport, offre ou contrat si exigé, diplômes, expérience, documents personnels et preuves demandées pour la catégorie.", "https://www.migration.gv.at/en/types-of-immigration/permanent-immigration/"),
            Guide("Danemark", "Les voies de travail comprennent des régimes liés au salaire, aux métiers en demande et à certains emplois. Vérifier la liste et les conditions actuelles auprès de SIRI avant de signer ou déposer un dossier.", "Passeport, contrat, salaire et conditions de travail, diplômes ou expérience selon le régime.", "https://www.nyidanmark.dk/en-GB/You-want-to-apply/Work"),
            Guide("Finlande", "Le titre de séjour pour travail dépend du type d'emploi. Certains dossiers nécessitent une décision partielle de l'autorité de l'emploi ; d'autres suivent des catégories spécifiques.", "Passeport, offre ou contrat, justificatifs de qualification, conditions salariales et formulaires propres à la demande.", "https://migri.fi/en/working-in-finland"),
            Guide("Suède", "En règle générale, un permis de travail doit être demandé et accordé avant le départ, avec une offre respectant les conditions suédoises et les exigences d'assurance et de salaire.", "Passeport, contrat, offre conforme, assurances et justificatifs complémentaires demandés par l'Agence suédoise des migrations.", "https://www.migrationsverket.se/en/you-want-to-apply/work.html"),
            Guide("Norvège", "La plupart des travailleurs venant de pays hors UE/EEE doivent obtenir un permis de séjour pour travail. La catégorie dépend notamment des qualifications et de la nature du poste.", "Passeport, offre concrète, qualifications ou expérience correspondant au poste et documents exigés par l'UDI.", "https://www.udi.no/en/want-to-apply/work-immigration/"),
            Guide("Japon", "Le travail est autorisé selon un statut de résidence correspondant à l'activité. Selon le cas, un certificat d'éligibilité peut être demandé avant le visa.", "Passeport, formulaire, photo, certificat d'éligibilité lorsqu'il est requis, contrat et justificatifs du statut demandé.", "https://www.moj.go.jp/isa/applications/status/index.html"),
            Guide("Singapour", "L'employeur demande le permis adapté (par exemple Work Permit, S Pass ou Employment Pass). Les critères dépendent du secteur, du salaire, du profil et des règles applicables.", "Passeport, offre et demande déposée par l'employeur, qualifications et documents exigés pour le type de pass.", "https://www.mom.gov.sg/passes-and-permits"),
            Guide("Afrique du Sud", "Le travail d'un ressortissant étranger exige normalement un visa ou statut autorisant l'emploi. Les catégories, compétences recherchées et démarches relèvent du Department of Home Affairs.", "Passeport, offre ou contrat, qualifications, documents de police et médicaux et pièces exigées selon la catégorie.", "https://www.dha.gov.za/"),
            Guide("Tchéquie", "Les ressortissants hors UE peuvent notamment relever de l'Employee Card ou d'une autre autorisation adaptée. Vérifier les conditions du poste, de l'employeur et de la demande.", "Passeport, contrat ou accord préalable, numéro de poste vacant lorsque requis, qualifications et documents de séjour.", "https://workinczechia.gov.cz/"),
            Guide("Estonie", "Les possibilités dépendent de l'enregistrement de l'emploi, de la durée du séjour et du titre de séjour requis. Vérifier la catégorie et les conditions auprès des autorités estoniennes.", "Passeport, offre ou contrat, preuve de qualification et documents liés au séjour selon la procédure.", "https://workinestonia.com/"),
            Guide("Suisse", "L'accès au marché du travail est soumis à des règles spécifiques pour les ressortissants hors UE/AELE, avec conditions de qualification, intérêt économique et quotas selon les cas. L'employeur joue un rôle central.", "Passeport, contrat, CV, diplômes et preuves d'expérience ; pièces complémentaires selon l'autorisation cantonale.", "https://www.ch.ch/en/work/working-in-switzerland-as-a-foreign-national/")
        )
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        val filter = EditText(this).apply {
            hint = "Rechercher un pays ou une région…"
            setSingleLine(true)
            textSize = 16f
        }
        val list = ListView(this)
        val names = guides.map { it.country }
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names)
        list.adapter = adapter
        panel.addView(filter)
        panel.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(440)))
        val picker = AlertDialog.Builder(this)
            .setTitle("Guides officiels par pays")
            .setMessage("Recherchez une destination puis ouvrez sa fiche.")
            .setView(panel)
            .setNegativeButton("Fermer", null)
            .create()
        fun openGuide(guide: Guide) {
            val nationality = prefs.getString("profile_nationality", "").orEmpty().ifBlank { "Non renseignée" }
            val residence = prefs.getString("profile_country", "").orEmpty().ifBlank { "Non renseigné" }
            val message = "${guide.steps}\n\nVOTRE SITUATION\nNationalité : $nationality\nPays de résidence : $residence\n\nDOCUMENTS À PRÉPARER\n${guide.documents}\n\nÀ VÉRIFIER AVANT DE COMMENCER\n• La catégorie de visa correspond-elle à votre objectif ?\n• Votre nationalité et votre résidence permettent-elles de déposer dans ce consulat ?\n• L'employeur et le contrat sont-ils vérifiables ?\n• Les frais, délais, quotas et documents sont-ils confirmés par une source officielle ?\n\nIMPORTANT\nCette fiche est un repère général, pas une confirmation d'éligibilité. Les règles peuvent changer. Ne payez jamais un intermédiaire pour garantir un emploi ou un visa.\n\nSource officielle : ouvrez le portail indiqué."
            AlertDialog.Builder(this)
                .setTitle("Guide — ${guide.country}")
                .setMessage(message)
                .setPositiveButton("Ouvrir le site officiel") { _, _ ->
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(guide.officialUrl))) }
                    catch (_: Exception) { Toast.makeText(this, "Impossible d'ouvrir le site officiel", Toast.LENGTH_LONG).show() }
                }
                .setNeutralButton("Retour aux pays") { _, _ -> showVisaGuides() }
                .setNegativeButton("Fermer", null)
                .show()
        }
        list.setOnItemClickListener { _, _, position, _ ->
            val selectedName = adapter.getItem(position)
            guides.firstOrNull { it.country == selectedName }?.let { openGuide(it) }
            picker.dismiss()
        }
        filter.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) { adapter.filter.filter(text) }
            override fun afterTextChanged(editable: android.text.Editable?) {}
        })
        picker.show()
    }

    private fun showVerificationHelp() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        fun field(hintText: String, singleLine: Boolean = true) = EditText(this).apply {
            hint = hintText
            textSize = 15f
            setSingleLine(singleLine)
            contentDescription = hintText
        }
        val employer = field("Nom exact de l'entreprise")
        val country = field("Pays du poste")
        val offerUrl = field("Lien de l'annonce ou du site officiel")
        val contact = field("E-mail ou téléphone professionnel")
        val payment = CheckBox(this).apply {
            text = "On me demande de payer pour obtenir le poste, le contrat ou un entretien"
            textSize = 14f
            contentDescription = text.toString()
        }
        val guarantee = CheckBox(this).apply {
            text = "Quelqu'un me garantit le visa ou le départ"
            textSize = 14f
            contentDescription = text.toString()
        }
        val urgency = CheckBox(this).apply {
            text = "On me presse de payer ou d'envoyer mes documents immédiatement"
            textSize = 14f
            contentDescription = text.toString()
        }
        val unverifiable = CheckBox(this).apply {
            text = "Je ne trouve pas de coordonnées indépendantes pour vérifier l'entreprise"
            textSize = 14f
            contentDescription = text.toString()
        }
        panel.addView(text("Renseignez les informations que vous possédez. Ne saisissez pas de numéro de passeport, de mot de passe ou de donnée bancaire.", 13f, MUTED))
        listOf(employer, country, offerUrl, contact).forEach {
            panel.addView(it, params().apply { topMargin = dp(7) })
        }
        panel.addView(text("SIGNES D'ALERTE À SIGNALER", 13f, GOLD, true).apply {
            setPadding(0, dp(12), 0, dp(4))
        })
        listOf(payment, guarantee, urgency, unverifiable).forEach { panel.addView(it) }
        val scroll = ScrollView(this).apply { addView(panel) }
        AlertDialog.Builder(this)
            .setTitle("Pré-vérifier une offre")
            .setMessage("Cet outil repère des signaux d'alerte. Il ne consulte pas les registres en direct et ne certifie ni l'entreprise, ni l'offre, ni le visa.")
            .setView(scroll)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Analyser les signaux") { _, _ ->
                val name = employer.text.toString().trim()
                val destination = country.text.toString().trim()
                val link = offerUrl.text.toString().trim()
                val details = contact.text.toString().trim()
                val alerts = mutableListOf<String>()
                if (payment.isChecked) alerts.add("Demande d'argent liée à l'embauche : signal d'alerte majeur.")
                if (guarantee.isChecked) alerts.add("Promesse de visa ou de départ garanti : aucune personne ne peut garantir la décision des autorités.")
                if (urgency.isChecked) alerts.add("Pression pour agir rapidement : prenez le temps de vérifier.")
                if (unverifiable.isChecked) alerts.add("Coordonnées indépendantes de l'entreprise introuvables.")
                if (link.isNotBlank() && !link.startsWith("https://", true)) alerts.add("Le lien fourni n'utilise pas HTTPS. Cela ne prouve pas une fraude, mais ne transmettez aucune donnée.")
                if (details.contains("@gmail.", true) || details.contains("@hotmail.", true) || details.contains("@outlook.", true) || details.contains("@yahoo.", true)) {
                    alerts.add("Adresse e-mail grand public : demandez une confirmation par un canal officiel de l'entreprise.")
                }
                val missing = mutableListOf<String>()
                if (name.isBlank()) missing.add("nom légal de l'entreprise")
                if (destination.isBlank()) missing.add("pays du poste")
                if (link.isBlank()) missing.add("lien officiel de l'annonce ou de l'entreprise")
                if (details.isBlank()) missing.add("coordonnées professionnelles vérifiables")
                val level = when {
                    payment.isChecked || guarantee.isChecked -> "RISQUE ÉLEVÉ — interrompez tout paiement et vérifiez auprès d'une source indépendante."
                    alerts.isNotEmpty() -> "PRUDENCE RENFORCÉE — plusieurs points doivent être clarifiés avant toute transmission de documents."
                    missing.isNotEmpty() -> "INFORMATIONS INSUFFISANTES — la vérification ne peut pas encore être menée correctement."
                    else -> "CONTRÔLES À EFFECTUER — aucun signal majeur n'a été déclaré, mais l'offre n'est pas certifiée."
                }
                val report = buildString {
                    appendLine("PRÉ-VÉRIFICATION KAMOU VISION")
                    appendLine("Entreprise : ${name.ifBlank { "non renseignée" }}")
                    appendLine("Pays : ${destination.ifBlank { "non renseigné" }}")
                    appendLine("Lien : ${link.ifBlank { "non renseigné" }}")
                    appendLine("Contact : ${details.ifBlank { "non renseigné" }}")
                    appendLine()
                    appendLine(level)
                    appendLine()
                    appendLine("SIGNES À EXAMINER")
                    if (alerts.isEmpty()) appendLine("- Aucun signal d'alerte déclaré dans ce formulaire.")
                    else alerts.forEach { appendLine("- $it") }
                    if (missing.isNotEmpty()) {
                        appendLine()
                        appendLine("INFORMATIONS MANQUANTES")
                        missing.forEach { appendLine("- $it") }
                    }
                    appendLine()
                    appendLine("PROCHAINES VÉRIFICATIONS")
                    appendLine("1. Rechercher l'entreprise dans le registre officiel du pays.")
                    appendLine("2. Contacter l'entreprise avec les coordonnées publiées sur son propre site officiel, pas celles du message reçu.")
                    appendLine("3. Vérifier l'annonce sur le site public de recrutement ou auprès du service RH.")
                    appendLine("4. Confirmer auprès de l'autorité d'immigration la procédure et le permis nécessaires.")
                    appendLine("5. Ne jamais payer pour obtenir un emploi, un entretien ou un visa garanti.")
                    appendLine()
                    appendLine("Ce rapport est une aide à la vigilance, pas une enquête ni une certification.")
                }
                AlertDialog.Builder(this)
                    .setTitle("Résultat de la pré-vérification")
                    .setMessage(report)
                    .setPositiveButton("Fermer", null)
                    .setNeutralButton("Copier le rapport") { _, _ ->
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Rapport KAMOU VISION", report))
                        Toast.makeText(this, "Rapport copié", Toast.LENGTH_SHORT).show()
                    }
                    .show()
            }
            .show()
    }

    private fun showPrivacyControls() {
        val message = "PROTECTION DES DONNÉES\\n\\nVotre profil, vos favoris, le suivi des candidatures et vos préférences sont conservés localement dans les données privées de l'application sur ce téléphone. Ils ne sont pas envoyés avec les demandes de consultation du catalogue public.\\n\\nLa synchronisation automatique consulte le catalogue public en HTTPS. Les notifications sont créées sur le téléphone. La recherche vocale peut utiliser le service de reconnaissance vocale configuré sur Android, soumis à ses propres règles.\\n\\nEFFACER LES DONNÉES LOCALES\\nCette action supprime le profil, les favoris, les statuts de candidature, les préférences et l'adresse de serveur personnalisée enregistrés par KAMOU VISION. La synchronisation en arrière-plan sera annulée puis réinitialisée au redémarrage de l'application. Elle ne supprime pas les données déjà transmises à des sites tiers, ni l'historique du navigateur."
        AlertDialog.Builder(this)
            .setTitle("Confidentialité et données")
            .setMessage(message)
            .setNegativeButton("Fermer", null)
            .setPositiveButton("Effacer mes données") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("Confirmer l'effacement")
                    .setMessage("Confirmez-vous la suppression du profil, des favoris, du suivi et des préférences enregistrés sur ce téléphone ? Cette action est irréversible.")
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Confirmer l'effacement") { _, _ ->
                        WorkManager.getInstance(this).cancelUniqueWork("kamou-background-sync")
                        prefs.edit().clear().commit()
                        favoriteIds = emptySet()
                        applicationStatuses.clear()
                        showFavoritesOnly = false
                        showTrackedOnly = false
                        selectedJobTerms = emptyList()
                        selectedCountryFilter = ""
                        Toast.makeText(this, "Les données locales de KAMOU VISION ont été effacées.", Toast.LENGTH_LONG).show()
                        recreate()
                    }
                    .show()
            }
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

    private fun showBackupOptions() {
        AlertDialog.Builder(this)
            .setTitle("Sauvegarde locale")
            .setMessage("Exportez vos favoris, candidatures suivies et profil dans un fichier JSON. La restauration remplace ces données locales. Les paramètres du serveur et les offres en cache ne sont pas inclus.")
            .setPositiveButton("Exporter") { _, _ ->
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, "kamou-vision-backup.json")
                }
                startActivityForResult(intent, BACKUP_EXPORT_REQUEST)
            }
            .setNeutralButton("Restaurer") { _, _ ->
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                }
                startActivityForResult(intent, BACKUP_IMPORT_REQUEST)
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun readBackup(uri: Uri): String {
        val output = java.io.ByteArrayOutputStream()
        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= LocalBackup.MAX_BYTES) { "Fichier trop volumineux (maximum 2 Mio)." }
                output.write(buffer, 0, count)
            }
        } ?: throw IllegalArgumentException("Impossible d'ouvrir le fichier.")
        return output.toString("UTF-8")
    }

    private fun writeBackup(uri: Uri, content: String) {
        contentResolver.openOutputStream(uri, "wt")?.use { output ->
            output.write(content.toByteArray(Charsets.UTF_8))
            output.flush()
        } ?: throw IllegalArgumentException("Impossible d'écrire le fichier.")
    }

    @Deprecated("Deprecated by Android, retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == VOICE_REQUEST) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) searchField.setText(spoken)
            return
        }
        if (requestCode == MARKETPLACE_IMAGES_REQUEST) {
            val selected = mutableListOf<Uri>()
            val clip = data?.clipData
            if (clip != null) {
                for (index in 0 until minOf(clip.itemCount, 5)) {
                    selected.add(clip.getItemAt(index).uri)
                }
            } else {
                data?.data?.let { selected.add(it) }
            }
            marketplaceImageUris.clear()
            marketplaceImageUris.addAll(selected.distinct().take(5))
            marketplaceImageUris.forEach { selectedUri ->
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        selectedUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            marketplaceImagePreview?.text = if (marketplaceImageUris.isEmpty()) {
                "Aucune photo sélectionnée"
            } else {
                "${marketplaceImageUris.size} photo(s) sélectionnée(s) · JPEG, PNG ou WebP · 5 Mo maximum chacune"
            }
            return
        }
        val uri = data?.data ?: return
        try {
            when (requestCode) {
                BACKUP_EXPORT_REQUEST -> {
                    writeBackup(uri, LocalBackup.export(prefs))
                    Toast.makeText(this, "Sauvegarde exportée.", Toast.LENGTH_LONG).show()
                }
                BACKUP_IMPORT_REQUEST -> {
                    val summary = LocalBackup.import(prefs, readBackup(uri))
                    Toast.makeText(this, summary, Toast.LENGTH_LONG).show()
                    recreate()
                }
            }
        } catch (error: Exception) {
            Toast.makeText(this, error.message ?: "Opération de sauvegarde impossible.", Toast.LENGTH_LONG).show()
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
                try {
                    val value = Api.normalizeBase(field.text.toString())
                    prefs.edit().putString("api_base", value).apply()
                    refresh()
                } catch (error: IllegalArgumentException) {
                    status.text = error.message ?: "Adresse HTTPS refusée."
                }
            }.show()
    }

    private fun restoreCachedFeed() {
        val feed = OpportunityRepository.readCached(this) ?: return
        opportunities = uniqueOpportunities(feed.items)
        val generatedAt = feed.generatedAt
            .replace("T", " ").take(19).ifBlank { "date inconnue" }
        status.text = "Offres enregistrées sur cet appareil"
        renderOpportunities()
    }

    private fun loadMarketplaceThumbnail(base: String, imagePath: String, target: ImageView) {
        Thread {
            try {
                val bytes = Api.getMarketplaceImageBytes(base, imagePath)
                val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw IllegalArgumentException("Image illisible")
                runOnUiThread {
                    target.setImageBitmap(bitmap)
                    target.contentDescription = "Photo de l'annonce"
                }
            } catch (_: Exception) {
                runOnUiThread {
                    target.contentDescription = "Photo indisponible"
                }
            }
        }.start()
    }

    private fun fetchMarketplaceOpportunities(base: String): List<Opportunity> {
        val payload = Api.getMarketplaceListings(base)
        val items = payload.optJSONArray("items") ?: return emptyList()
        val mapped = ArrayList<Opportunity>(items.length())
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            val id = item.optLong("id", -1L)
            val title = item.optString("title").trim()
            if (id <= 0 || title.isBlank()) continue
            val city = item.optString("city").trim()
            val commune = item.optString("commune").trim()
            val region = item.optString("region").trim()
            val country = item.optString("country").trim()
            val location = listOf(commune, city, region, country)
                .filter { it.isNotBlank() }.distinct().joinToString(", ")
            val lat = if (item.has("latitude") && !item.isNull("latitude")) item.optDouble("latitude").takeIf { it.isFinite() } else null
            val lon = if (item.has("longitude") && !item.isNull("longitude")) item.optDouble("longitude").takeIf { it.isFinite() } else null
            val price = if (item.has("price") && !item.isNull("price")) {
                val amount = item.optDouble("price")
                if (amount.isFinite()) " · ${java.lang.String.format(java.util.Locale.FRANCE, "%,.0f", amount)} ${item.optString("currency", "XOF")}" else ""
            } else ""
            val description = item.optString("description").trim()
            val images = item.optJSONArray("image_urls")
            val imageUrls = buildList {
                if (images != null) {
                    for (imageIndex in 0 until images.length()) {
                        val imagePath = images.optString(imageIndex).trim()
                        if (imagePath.startsWith("/api/v1/marketplace/images/")) add(imagePath)
                    }
                }
            }.take(5)
            val imageCount = imageUrls.size
            mapped.add(
                Opportunity(
                    id = "member-marketplace-$id",
                    title = title,
                    employer = item.optString("seller_name").ifBlank { "Membre KAMOU VISION" },
                    country = country,
                    status = "PUBLIÉE",
                    url = "",
                    summary = description + price + if (imageCount > 0) " · $imageCount photo(s)" else "",
                    location = location,
                    publicationType = "MEMBER_LISTING",
                    category = item.optString("category").ifBlank { "Annonces des membres" },
                    sourceName = "Marketplace KAMOU VISION",
                    publishedAt = item.optLong("created_at", 0L).takeIf { it > 0 }?.let {
                        java.time.Instant.ofEpochSecond(it).toString()
                    }.orEmpty(),
                    countryCode = item.optString("country_code"),
                    region = region,
                    city = city,
                    commune = commune,
                    latitude = lat,
                    longitude = lon,
                    authorType = "MEMBER",
                    authorName = item.optString("seller_name"),
                    ownerId = "",
                    contactPhone = item.optString("contact_phone"),
                    imageUrls = imageUrls
                )
            )
        }
        return mapped
    }

    private fun refresh() {
        val base = (prefs.getString("api_base", DEFAULT_API_BASE) ?: DEFAULT_API_BASE).ifBlank { DEFAULT_API_BASE }
        status.text = "Connexion au serveur…"
        Thread {
            try {
                val fetchResult = OpportunityRepository.fetchAndCacheWithFallback(this, base, DEFAULT_API_BASE)
                val feed = fetchResult.feed
                // Marketplace is additive: a marketplace outage never hides official opportunities.
                val marketplace = runCatching { fetchMarketplaceOpportunities(base) }.getOrElse { emptyList() }
                val combined = uniqueOpportunities(feed.items + marketplace)
                runOnUiThread {
                    opportunities = combined
                    val generatedAt = feed.generatedAt
                        .replace("T", " ").take(19).ifBlank { "date inconnue" }
                    val updatedLabel = generatedAt.takeIf { it != "date inconnue" }?.let { " · $it UTC" }.orEmpty()
                    val total = combined.size
                    val memberCount = marketplace.size
                    status.text = when {
                        fetchResult.fallbackUsed -> "Flux public chargé · $total publications dont $memberCount annonces de membres$updatedLabel"
                        total == 0 -> "Aucune publication disponible$updatedLabel"
                        else -> "Connexion Internet OK · $total publications dont $memberCount annonces de membres$updatedLabel"
                    }
                    renderOpportunities()
                }
            } catch (e: Exception) {
                val reason = (e.localizedMessage ?: e.javaClass.simpleName)
                    .replace("\\s+".toRegex(), " ")
                    .take(140)
                runOnUiThread {
                    status.text = if (opportunities.isEmpty()) {
                        "Connexion impossible : $reason"
                    } else {
                        "Actualisation impossible : $reason · anciennes données conservées"
                    }
                    renderOpportunities()
                }
            }
        }.start()
    }

    // La date de publication ne prouve pas qu'une annonce est encore ouverte.
    // Les informations anciennes ou sans date sont signalées pour éviter une fausse impression d'actualité.
    private fun publicationFreshnessLabel(value: String): String {
        if (value.isBlank()) return "Date inconnue — vérifier la source avant toute démarche"
        val publishedAt = try {
            java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli()
        } catch (_: Exception) {
            try { java.time.Instant.parse(value).toEpochMilli() }
            catch (_: Exception) {
                try {
                    java.time.LocalDate.parse(value).atStartOfDay(java.time.ZoneOffset.UTC)
                        .toInstant().toEpochMilli()
                } catch (_: Exception) {
                    return "Date illisible — vérifier la source"
                }
            }
        }
        val ageMillis = System.currentTimeMillis() - publishedAt
        if (ageMillis < -24L * 60L * 60L * 1000L) {
            return "Date future — vérifier la source"
        }
        val ageDays = (ageMillis.coerceAtLeast(0L) / (24L * 60L * 60L * 1000L)).toInt()
        return when {
            ageDays > 30 -> "Information ancienne ($ageDays jours) — revérifier avant d'agir"
            ageDays > 7 -> "Publication datant de $ageDays jours — vérifier qu'elle est toujours valable"
            else -> "Publication récente — vérifier le statut actuel"
        }
    }

    private fun normalizeMatchText(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace("\\p{Mn}+".toRegex(), "")
            .replace("[^a-z0-9]+".toRegex(), " ")
            .trim()

    // Estimation indicative basée uniquement sur le métier et les compétences renseignés.
    private fun opportunityMatchScore(row: Opportunity): Int? {
        val profession = prefs.getString("profile_profession", "").orEmpty().trim()
        val skills = prefs.getString("profile_skills", "").orEmpty()
            .split(",", ";", "\n")
            .map { it.trim() }
            .filter { it.length >= 3 }
        if (profession.isBlank() && skills.isEmpty()) return null

        val offerText = normalizeMatchText("${row.title} ${row.summary}")
        var earned = 0.0
        var available = 0.0
        if (profession.isNotBlank()) {
            available += 60.0
            val normalizedProfession = normalizeMatchText(profession)
            val tokens = normalizedProfession.split(" ").filter { it.length >= 3 }.toSet()
            val coverage = if (tokens.isEmpty()) 0.0 else tokens.count { offerText.contains(it) }.toDouble() / tokens.size
            if (offerText.contains(normalizedProfession) || coverage >= 0.5) earned += 60.0 * maxOf(coverage, 0.75)
        }
        if (skills.isNotEmpty()) {
            available += 40.0
            val matched = skills.count { skill ->
                val normalizedSkill = normalizeMatchText(skill)
                normalizedSkill.isNotBlank() && offerText.contains(normalizedSkill)
            }
            earned += 40.0 * matched.toDouble() / skills.size
        }
        if (available == 0.0) return null
        return (earned / available * 100.0).toInt().coerceIn(0, 100)
    }
    private fun uniqueOpportunities(items: List<Opportunity>): List<Opportunity> {
        val seen = linkedSetOf<String>()
        return items.filter { row ->
            val urlKey = if (Api.isSafeHttpsUrl(row.url)) row.url.trim().lowercase(Locale.ROOT) else ""
            val contentKey = listOf(
                normalizeMatchText(row.title),
                normalizeMatchText(row.employer),
                normalizeMatchText(row.country)
            ).joinToString("|")
            val key = when {
                urlKey.isNotBlank() -> "url:$urlKey"
                row.id.startsWith("member-marketplace-") -> "id:${row.id}"
                else -> "content:$contentKey"
            }
            key.isNotBlank() && seen.add(key)
        }
    }

    private fun renderOpportunities() {
        updateDashboardStats()
        if (!::results.isInitialized) return
        results.removeAllViews()
        val query = if (::searchField.isInitialized) normalizeMatchText(searchField.text.toString().trim()) else ""
        val queryTerms = query.split(" ").filter { it.isNotBlank() }

        // Navigation par pays : tous les pays présents dans le flux restent accessibles.
        val countries = opportunities.map { it.country }.filter { it.isNotBlank() }.distinct().sorted()
        if (countries.isNotEmpty()) {
            val countryRow = horizontalRow()
            countryRow.addView(actionButton("Tous les pays (${opportunities.size})", {
                selectedCountryFilter = ""
                renderOpportunities()
            }, selectedCountryFilter.isBlank()), LinearLayout.LayoutParams(-2, dp(48)).apply { rightMargin = dp(6) })
            countries.forEach { country ->
                val count = opportunities.count { it.country == country }
                countryRow.addView(actionButton("$country ($count)", {
                    selectedCountryFilter = country
                    showFavoritesOnly = false
                    showTrackedOnly = false
                    selectedJobTerms = emptyList()
                    renderOpportunities()
                }, selectedCountryFilter == country), LinearLayout.LayoutParams(-2, dp(48)).apply { rightMargin = dp(6) })
            }
            results.addView(text("PAR PAYS", 12f, MUTED, true).apply { setPadding(0, 0, 0, dp(6)) })
            results.addView(countryRow, params().apply { bottomMargin = dp(12) })
        }

        val categories = opportunities.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
        if (categories.isNotEmpty()) {
            val categoryRow = horizontalRow()
            categoryRow.addView(actionButton("Tout (${opportunities.size})", {
                selectedContentCategory = ""
                renderOpportunities()
            }, selectedContentCategory.isBlank()), LinearLayout.LayoutParams(-2, dp(48)).apply { rightMargin = dp(6) })
            categories.forEach { category ->
                val count = opportunities.count { it.category == category }
                categoryRow.addView(actionButton("$category ($count)", {
                    selectedContentCategory = category
                    showFavoritesOnly = false
                    showTrackedOnly = false
                    renderOpportunities()
                }, selectedContentCategory == category), LinearLayout.LayoutParams(-2, dp(48)).apply { rightMargin = dp(6) })
            }
            results.addView(text("PAR TYPE DE PUBLICATION", 12f, MUTED, true).apply { setPadding(0, 0, 0, dp(6)) })
            results.addView(categoryRow, params().apply { bottomMargin = dp(12) })
        }

        val visible = opportunities.filter { row ->
            (selectedContentCategory.isBlank() || row.category == selectedContentCategory) &&
                (!showFavoritesOnly || favoriteIds.contains(row.id)) &&
                (!showTrackedOnly || applicationStatuses.containsKey(row.id)) &&
                (selectedCountryFilter.isBlank() || selectedCountryFilter.split("|").any { country -> row.country.contains(country, ignoreCase = true) }) &&
                (selectedJobTerms.isEmpty() || selectedJobTerms.any { term ->
                    val normalizedTerm = normalizeMatchText(term)
                    listOf(row.title, row.summary, row.employer).any { value ->
                        normalizeMatchText(value).contains(normalizedTerm)
                    }
                }) &&
                (queryTerms.isEmpty() || run {
                    val searchable = normalizeMatchText(
                        listOf(row.title, row.employer, row.country, row.location, row.summary, row.id, row.category, row.sourceName, row.publicationType).joinToString(" ")
                    )
                    queryTerms.all { term -> searchable.contains(term) }
                })
        }
        if (visible.isEmpty()) {
            val message = when {
                showTrackedOnly -> "Aucune candidature suivie pour le moment. Ouvrez une offre et choisissez « Suivi »."
                showFavoritesOnly -> "Aucun favori pour le moment. Touchez le cœur d'une offre pour la garder."
                opportunities.isEmpty() -> "Aucune publication disponible pour le moment. Réessayez plus tard."
                else -> "Aucune publication ne correspond à votre recherche. Essayez un autre métier ou pays."
            }
            results.addView(card().apply {
                addView(text(message, 15f, MUTED))
                val hasFilters = showTrackedOnly || showFavoritesOnly || selectedCountryFilter.isNotBlank() ||
                    selectedContentCategory.isNotBlank() || selectedJobTerms.isNotEmpty() || query.isNotBlank()
                if (hasFilters) addView(actionButton("Effacer les filtres et voir toutes les offres", {
                    showTrackedOnly = false
                    showFavoritesOnly = false
                    selectedCountryFilter = ""
                    selectedContentCategory = ""
                    selectedJobTerms = emptyList()
                    searchField.setText("")
                    renderOpportunities()
                }, true).apply { layoutParams = params().apply { topMargin = dp(12) } })
            })
            return
        }
        val hasMatchingProfile = prefs.getString("profile_profession", "").orEmpty().isNotBlank() ||
            prefs.getString("profile_skills", "").orEmpty().isNotBlank()
        val rankedVisible = if (hasMatchingProfile) {
            visible.sortedByDescending { opportunityMatchScore(it) ?: -1 }
        } else visible
        if (hasMatchingProfile && rankedVisible.isNotEmpty()) {
            results.addView(text(
                "CLASSEMENT PAR COMPATIBILITÉ",
                12f, GOLD, true
            ).apply { setPadding(dp(2), dp(2), 0, dp(9)) })
            results.addView(text(
                "Les offres avec le meilleur score apparaissent en premier. Ce classement évalue uniquement le métier et les compétences, pas l'éligibilité au visa.",
                12f, MUTED
            ).apply { setPadding(dp(2), 0, 0, dp(12)) })
        }
        rankedVisible.forEach { row ->
            val item = card()
            val heading = horizontalRow()
            val initials = row.employer.trim().take(1).uppercase(Locale.ROOT).ifBlank { "E" }
            heading.addView(text(initials, 18f, INK, true).apply {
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
            titleBlock.addView(text(row.title, 16f, INK, true))
            val countryLine = horizontalRow().apply { gravity = Gravity.CENTER_VERTICAL }
            countryLine.addView(countryBadge(row.country), params(dp(30), dp(26)).apply { rightMargin = dp(7) })
            countryLine.addView(text(row.employer, 14f, MUTED, true))
            titleBlock.addView(countryLine)
            heading.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))
            item.addView(heading)
            item.addView(text(row.category.uppercase(Locale.ROOT), 11f, GOLD, true).apply {
                setPadding(0, dp(9), 0, dp(3))
            })
            item.addView(text("Source : ${row.sourceName}", 12f, MUTED).apply {
                setPadding(0, 0, 0, dp(3))
            })
            val publicationDateLabel = if (row.publishedAt.isBlank()) {
                "Date de publication : non communiquée par la source"
            } else {
                "Date de publication : ${row.publishedAt.replace("T", " ").take(16)}"
            }
            item.addView(text(publicationDateLabel, 12f, MUTED).apply {
                setPadding(0, 0, 0, dp(3))
            })
            if (row.authorType.equals("MEMBER", ignoreCase = true) && row.contactPhone.isNotBlank()) {
                item.addView(actionButton("Contacter le vendeur", {
                    val cleanPhone = row.contactPhone.trim()
                    try {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", cleanPhone, null)))
                    } catch (_: Exception) {
                        Toast.makeText(this, "Impossible d'ouvrir le composeur téléphonique.", Toast.LENGTH_LONG).show()
                    }
                }, true).apply { layoutParams = params().apply { topMargin = dp(6); bottomMargin = dp(6) } })
            }
            val freshnessLabel = publicationFreshnessLabel(row.publishedAt)
            val freshnessColor = if (freshnessLabel.startsWith("Information ancienne") ||
                freshnessLabel.startsWith("Date inconnue")) {
                0xFFD4AF37.toInt()
            } else GOLD
            item.addView(text(freshnessLabel, 12f, freshnessColor, true).apply {
                setPadding(0, 0, 0, dp(5))
            })
            if (row.deadline.isNotBlank()) {
                val deadlineDate = try { java.time.LocalDate.parse(row.deadline) } catch (_: Exception) { null }
                val deadlinePassed = deadlineDate?.isBefore(java.time.LocalDate.now()) == true
                val deadlineLabel = if (deadlinePassed) {
                    "Échéance annoncée dépassée : ${row.deadline} — vérifier la source officielle"
                } else {
                    "Échéance annoncée : ${row.deadline}"
                }
                val deadlineColor = if (deadlinePassed) {
                    0xFFD4AF37.toInt()
                } else MUTED
                item.addView(text(deadlineLabel, 12f, deadlineColor, deadlinePassed).apply {
                    setPadding(0, 0, 0, dp(5))
                })
            }
            val offerLocation = row.location.trim()
            val placeLabel = offerLocation.ifBlank { "Ville ou adresse non précisée" }
            item.addView(text("📍 $placeLabel · ${row.country}", 13f, INK, true).apply {
                setPadding(0, dp(10), 0, dp(4))
                contentDescription = "Lieu de travail : $placeLabel, ${row.country}"
            })
            val coordinates = Regex("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*[,;]\\s*(-?\\d+(?:\\.\\d+)?)\\s*$").matchEntire(offerLocation)
            val parsedLat = coordinates?.groupValues?.get(1)?.toDoubleOrNull()
            val parsedLon = coordinates?.groupValues?.get(2)?.toDoubleOrNull()
            val lat = row.latitude ?: parsedLat
            val lon = row.longitude ?: parsedLon
            val exact = lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0
            if (offerLocation.isNotBlank()) {
                val mapQuery = if (exact) "$lat,$lon" else "$offerLocation, ${row.country}"
                val mapUri = if (exact) Uri.parse("geo:$lat,$lon?q=$lat,$lon") else Uri.parse("geo:0,0?q=" + Uri.encode(mapQuery))
                item.addView(text(if (exact) "Coordonnées GPS communiquées" else "Repérage par lieu indiqué — position exacte non confirmée", 11f, MUTED))
                item.addView(actionButton("Voir sur la carte", {
                    try {
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, mapUri), "Ouvrir le lieu de travail"))
                    } catch (_: Exception) {
                        Toast.makeText(this, "Aucune application de cartographie disponible.", Toast.LENGTH_LONG).show()
                    }
                }))
            } else {
                item.addView(text("GPS non communiqué par la source", 11f, MUTED))
            }
            if (row.authorType.equals("MEMBER", ignoreCase = true) && row.imageUrls.isNotEmpty()) {
                val photoStrip = android.widget.HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    setPadding(0, dp(8), 0, dp(8))
                }
                val photoRow = horizontalRow()
                row.imageUrls.take(5).forEachIndexed { imageIndex, imagePath ->
                    val thumbnail = ImageView(this).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setBackgroundColor(SURFACE)
                        contentDescription = "Photo ${imageIndex + 1} de l'annonce"
                    }
                    photoRow.addView(thumbnail, LinearLayout.LayoutParams(dp(112), dp(112)).apply {
                        rightMargin = dp(8)
                    })
                    loadMarketplaceThumbnail(
                        (prefs.getString("api_base", DEFAULT_API_BASE) ?: DEFAULT_API_BASE).ifBlank { DEFAULT_API_BASE },
                        imagePath,
                        thumbnail
                    )
                }
                photoStrip.addView(photoRow)
                item.addView(photoStrip)
            }
            opportunityMatchScore(row)?.let { score ->
                item.addView(text("Compatibilité indicative avec votre profil : $score %", 13f, GOLD, true).apply {
                    setPadding(0, dp(4), 0, dp(5))
                })
                item.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = score
                    progressTintList = android.content.res.ColorStateList.valueOf(GOLD)
                    progressBackgroundTintList = android.content.res.ColorStateList.valueOf(BORDER)
                }, params().apply { bottomMargin = dp(8) })
            }
            val isGovernmentProgram = row.publicationType == "PROGRAMME_GOUVERNEMENTAL"
            val isMunicipalProgram = row.publicationType == "PROGRAMME_MUNICIPAL"
            val normalizedProgramStatus = normalizeMatchText(row.status)
            val isMunicipalProgramClosed = normalizedProgramStatus.contains("clot") ||
                normalizedProgramStatus.contains("closed") || normalizedProgramStatus.contains("expired")
            val isMunicipalProgramPastDeadline = normalizedProgramStatus == "a reverifier" ||
                normalizedProgramStatus.contains("expire")
            if (isMunicipalProgram) {
                item.addView(text("PROGRAMME MUNICIPAL", 11f, GOLD, true).apply {
                    setPadding(0, dp(3), 0, dp(5))
                })
            }
            val statusText = when {
                row.authorType.equals("MEMBER", ignoreCase = true) ->
                    "Annonce publiée après modération — confirmer la disponibilité avec le vendeur"
                isMunicipalProgram && isMunicipalProgramClosed ->
                    "Programme municipal clôturé — consulter la source pour les prochaines sessions"
                isMunicipalProgram && isMunicipalProgramPastDeadline ->
                    "Date limite annoncée passée — vérifier le statut sur le portail municipal"
                isMunicipalProgram ->
                    "Programme municipal — vérifier le public visé, la commune, les conditions et les dates"
                isGovernmentProgram && row.status == "A_REVÉRIFIER" ->
                    "Échéance annoncée passée — statut actuel à confirmer sur la source officielle"
                isGovernmentProgram && row.status == "OUVERT_AUX_EMPLOYEURS" ->
                    "Démarche ouverte aux employeurs — le travailleur ne dépose pas lui-même la demande"
                row.status.contains("CONFIRM", true) && !row.status.contains("A_VERIFIER", true) ->
                    "Statut : ${row.status}"
                else -> "À vérifier — ne signifie pas que l'embauche ou le visa est confirmé"
            }
            val statusColor = if (row.authorType.equals("MEMBER", ignoreCase = true) ||
                isMunicipalProgram ||
                (isGovernmentProgram && row.status == "OUVERT_AUX_EMPLOYEURS") ||
                (row.status.contains("CONFIRM", true) && !row.status.contains("A_VERIFIER", true))) {
                GOLD
            } else 0xFFD4AF37.toInt()
            item.addView(text(statusText, 13f, statusColor, true))
            if (row.lastVerifiedAt.isNotBlank()) {
                item.addView(text(
                    "Dernière vérification de la fiche : ${row.lastVerifiedAt}" + if (row.reviewDueAt.isNotBlank()) " · Prochaine révision : ${row.reviewDueAt}" else "",
                    12f, MUTED
                ).apply { setPadding(0, dp(5), 0, 0) })
            } else {
                item.addView(text(
                    "Contrôle humain de cette publication : non effectué",
                    12f, 0xFFD4AF37.toInt(), true
                ).apply { setPadding(0, dp(5), 0, 0) })
            }
            if (row.lastVerifiedAt.isBlank() && row.collectedAt.isNotBlank()) {
                val collectedAtLabel = if (row.collectedAt.contains("T")) {
                    "${row.collectedAt.replace("T", " ").take(16)} UTC"
                } else row.collectedAt
                item.addView(text(
                    "Collectée automatiquement le : $collectedAtLabel",
                    12f, MUTED
                ).apply { setPadding(0, dp(3), 0, 0) })
            }
            if (row.summary.isNotBlank()) {
                val summaryView = text(row.summary, 14f, INK).apply {
                    maxLines = 3
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(9), 0, dp(4))
                }
                item.addView(summaryView)
                if (row.summary.length > 150) {
                    val expandLabel = text("Lire la suite", 12f, GOLD, true).apply {
                        setPadding(0, dp(3), 0, dp(8))
                        isClickable = true
                        isFocusable = true
                        contentDescription = "Développer le descriptif de l'offre"
                    }
                    expandLabel.setOnClickListener {
                        val expanded = summaryView.maxLines == 3
                        summaryView.maxLines = if (expanded) Int.MAX_VALUE else 3
                        summaryView.ellipsize = if (expanded) null else android.text.TextUtils.TruncateAt.END
                        expandLabel.text = if (expanded) "Réduire" else "Lire la suite"
                        expandLabel.contentDescription = if (expanded) "Réduire le descriptif de l'offre" else "Développer le descriptif de l'offre"
                    }
                    item.addView(expandLabel)
                } else {
                    summaryView.setPadding(0, dp(9), 0, dp(8))
                }
            }
            if (Api.isSafeHttpsUrl(row.url)) {
                val isJobOffer = row.publicationType.equals("EMPLOI", ignoreCase = true) ||
                    row.publicationType.equals("OFFRE_EMPLOI", ignoreCase = true)
                val officialButton = actionButton(
                    if (isJobOffer) "Ouvrir l'offre pour candidater" else "Consulter la source officielle",
                    { openExternalPage(row.url, if (isJobOffer) "Candidater sur le site officiel" else "Ouvrir la source officielle") },
                    true
                )
                officialButton.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_nav_external, 0, 0, 0)
                item.addView(officialButton.apply { layoutParams = params().apply { topMargin = dp(8); bottomMargin = dp(6) } })
                if (isJobOffer) {
                    item.addView(text("La candidature se fait sur le site officiel. KAMOU VISION ne transmet pas votre CV à votre place.", 11f, MUTED)
                        .apply { setPadding(0, 0, 0, dp(6)) })
                    item.addView(actionButton("Préparer hors connexion", {
                        saveOfflineApplication(row)
                    }))
                }
            }
            val socialActions = horizontalRow()
            val liked = likedOpportunityIds.contains(row.id)
            val likeButton = actionButton(if (liked) "J’aime ✓" else "J’aime", {
                toggleOpportunityLike(row.id)
            })
            likeButton.setTextColor(if (liked) GOLD else INK)
            socialActions.addView(likeButton, LinearLayout.LayoutParams(0, dp(46), 1f))
            val commentButton = actionButton("Commenter", {
                showOpportunityCommentDraft(row.id, row.title)
            })
            socialActions.addView(commentButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(6) })
            val shareButton = actionButton("Partager", {
                shareOpportunity(row.title, row.employer, row.country, row.summary, row.url)
            })
            socialActions.addView(shareButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply { leftMargin = dp(6) })
            item.addView(socialActions)

            val controls = horizontalRow()
            val favoriteButton = actionButton(if (favoriteIds.contains(row.id)) "Enregistrée" else "Favoris", {
                toggleFavorite(row.id)
            })
            favoriteButton.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_nav_favorites, 0, 0, 0)
            controls.addView(favoriteButton, LinearLayout.LayoutParams(0, dp(54), 1f))
            val trackingButton = actionButton("Suivi : ${applicationStatuses[row.id] ?: "À faire"}", {
                chooseApplicationStatus(row.id)
            })
            trackingButton.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_nav_tracking, 0, 0, 0)
            controls.addView(trackingButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply { leftMargin = dp(8) })
            item.addView(controls)
            results.addView(item)
        }
    }

    private fun showSenegalJobReportDialog(base: String, jobId: Long) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val reasons = listOf(
            "Arnaque ou demande d'argent" to "SCAM",
            "Informations fausses" to "FALSE_INFORMATION",
            "Discrimination" to "DISCRIMINATION",
            "Annonce expirée" to "EXPIRED",
            "Autre problème" to "OTHER"
        )
        val reasonPicker = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                reasons.map { it.first }
            )
        }
        val details = EditText(this).apply {
            hint = "Précisions facultatives (2 000 caractères maximum)"
            minLines = 3
            maxLines = 5
            setTextColor(INK)
            setHintTextColor(MUTED)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        layout.addView(text("Pourquoi signalez-vous cette annonce ?", 13f, GOLD, true))
        layout.addView(reasonPicker, params())
        layout.addView(details, params())
        val dialog = AlertDialog.Builder(this)
            .setTitle("Signaler une annonce")
            .setMessage("Votre signalement sera examiné. L'annonce ne sera pas retirée automatiquement.")
            .setView(layout)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Envoyer", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val reason = reasons.getOrNull(reasonPicker.selectedItemPosition)?.second ?: "OTHER"
                val note = details.text?.toString()?.trim().orEmpty()
                if (note.length > 2000) {
                    details.error = "Maximum 2 000 caractères"
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                Thread {
                    try {
                        Api.reportSenegalJob(base, jobId, reason, note)
                        runOnUiThread {
                            dialog.dismiss()
                            Toast.makeText(this, "Signalement envoyé. Merci de contribuer à la fiabilité des annonces.", Toast.LENGTH_LONG).show()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            Toast.makeText(this, error.message ?: "Envoi du signalement impossible.", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
        }
        dialog.show()
    }

    private fun shareOpportunity(title: String, employer: String, country: String, summary: String, url: String) {
        val message = buildString {
            append(title)
            if (employer.isNotBlank()) append("\nEmployeur : $employer")
            if (country.isNotBlank()) append("\nPays : $country")
            if (summary.isNotBlank()) append("\n\n$summary")
            if (Api.isSafeHttpsUrl(url)) append("\n\nAnnonce : $url")
            append("\n\nPartagé depuis KAMOU VISION")
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, message)
        }
        try {
            startActivity(Intent.createChooser(intent, "Partager cette publication"))
        } catch (_: Exception) {
            Toast.makeText(this, "Aucune application de partage disponible", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleOpportunityLike(id: String) {
        likedOpportunityIds = if (likedOpportunityIds.contains(id)) likedOpportunityIds - id else likedOpportunityIds + id
        prefs.edit().putStringSet("liked_opportunity_ids", likedOpportunityIds).apply()
        renderOpportunities()
    }

    private fun showOpportunityCommentDraft(id: String, title: String) {
        val key = "social_comment_$id"
        val editor = EditText(this).apply {
            hint = "Écrivez un commentaire ou une question…"
            minLines = 3
            maxLines = 6
            setTextColor(INK)
            setHintTextColor(MUTED)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(SURFACE)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), BORDER)
            }
            setText(prefs.getString(key, "") ?: "")
        }
        AlertDialog.Builder(this)
            .setTitle("Commenter")
            .setMessage("Publication : $title\nLe commentaire sera enregistré sur ce téléphone. Les échanges publics seront activés avec le service communautaire.")
            .setView(editor)
            .setNegativeButton("Fermer", null)
            .setNeutralButton("Effacer") { _, _ ->
                prefs.edit().remove(key).apply()
                Toast.makeText(this, "Brouillon de commentaire effacé", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Enregistrer") { _, _ ->
                prefs.edit().putString(key, editor.text?.toString()?.trim().orEmpty()).apply()
                Toast.makeText(this, "Commentaire enregistré comme brouillon", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun countryBadge(country: String): TextView {
        val key = normalizeMatchText(country)
        val codes = mapOf(
            "albanie" to "AL",
            "andorre" to "AD",
            "armenie" to "AM",
            "autriche" to "AT",
            "azerbaidjan" to "AZ",
            "belgique" to "BE",
            "bielorussie" to "BY",
            "bosnie herzegovine" to "BA",
            "bulgarie" to "BG",
            "chypre" to "CY",
            "croatie" to "HR",
            "danemark" to "DK",
            "espagne" to "ES",
            "estonie" to "EE",
            "finlande" to "FI",
            "france" to "FR",
            "georgie" to "GE",
            "allemagne" to "DE",
            "grece" to "GR",
            "hongrie" to "HU",
            "irlande" to "IE",
            "islande" to "IS",
            "italie" to "IT",
            "kosovo" to "XK",
            "lettonie" to "LV",
            "liechtenstein" to "LI",
            "lituanie" to "LT",
            "luxembourg" to "LU",
            "malte" to "MT",
            "moldavie" to "MD",
            "monaco" to "MC",
            "montenegro" to "ME",
            "norvege" to "NO",
            "pays bas" to "NL",
            "hollande" to "NL",
            "pologne" to "PL",
            "portugal" to "PT",
            "roumanie" to "RO",
            "royaume uni" to "GB",
            "angleterre" to "GB",
            "ecosse" to "GB",
            "galles" to "GB",
            "irlande du nord" to "GB",
            "serbie" to "RS",
            "slovaquie" to "SK",
            "slovenie" to "SI",
            "suede" to "SE",
            "suisse" to "CH",
            "tchequie" to "CZ",
            "republique tcheque" to "CZ",
            "macedoine du nord" to "MK",
            "ukraine" to "UA",
            "senegal" to "SN",
            "mauritanie" to "MR",
            "turquie" to "TR",
            "russie" to "RU",
            "saint marin" to "SM",
            "vatican" to "VA"
        )
        val code = codes[key] ?: country.trim().uppercase(Locale.ROOT).takeIf { it.length == 2 && it.all { ch -> ch in 'A'..'Z' } }
        val flag = if (code == null || code == "EU" || code == "XK") "🌍" else code.map { ch ->
            String(Character.toChars(0x1F1E6 + (ch - 'A')))
        }.joinToString("")
        return text(flag, 22f, INK, false).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                setColor(NAVY)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), GOLD)
            }
            contentDescription = if (code == null) "Pays non identifié : $country" else "Drapeau du pays : $country"
        }
    }

    private fun openExternalPage(url: String, chooserTitle: String) {
        if (!Api.isSafeHttpsUrl(url)) {
            Toast.makeText(this, "Lien externe invalide ou non sécurisé", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        try {
            startActivity(Intent.createChooser(intent, chooserTitle))
        } catch (_: Exception) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            AlertDialog.Builder(this)
                .setTitle("Aucun navigateur disponible")
                .setMessage("Installez ou activez un navigateur Internet, puis réessayez. Vous pouvez aussi copier le lien officiel.")
                .setNeutralButton("Copier le lien") { _, _ ->
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Lien officiel", url))
                    Toast.makeText(this, "Lien copié", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Fermer", null)
                .show()
        }
    }

    private fun openLiveIefpPortal() {
        openExternalPage(
            "https://iefponline.iefp.pt/IEFP/pesquisas/search.do?candEstadosTerceiros=true&cat=ofertaEmprego",
            "Offres actuelles du portail officiel IEFP"
        )
    }

    private fun openOfficialPortugalPortal() {
        openLiveIefpPortal()
    }

    /**
     * Enregistre localement les informations nécessaires pour reprendre une candidature
     * sans connexion. Aucun CV ni formulaire n'est envoyé avant l'ouverture du site employeur.
     */
    private fun saveOfflineApplication(row: Opportunity) {
        if (!Api.isSafeHttpsUrl(row.url)) {
            Toast.makeText(this, "Lien officiel invalide : préparation impossible.", Toast.LENGTH_LONG).show()
            return
        }
        val drafts = try {
            org.json.JSONArray(prefs.getString("offline_application_drafts", "[]") ?: "[]")
        } catch (_: Exception) {
            org.json.JSONArray()
        }
        val draft = org.json.JSONObject().apply {
            put("id", row.id)
            put("title", row.title)
            put("employer", row.employer)
            put("country", row.country)
            put("location", row.location)
            put("url", row.url)
            put("summary", row.summary)
            put("saved_at", System.currentTimeMillis())
            put("status", "A_PREPARER_HORS_LIGNE")
        }
        var existingIndex = -1
        for (index in 0 until drafts.length()) {
            if (drafts.optJSONObject(index)?.optString("id") == row.id) {
                existingIndex = index
                break
            }
        }
        if (existingIndex >= 0) drafts.put(existingIndex, draft) else drafts.put(draft)

        applicationStatuses[row.id] = "À préparer hors ligne"
        applicationUpdatedAt[row.id] = System.currentTimeMillis()
        val savedStatuses = org.json.JSONObject()
        applicationStatuses.forEach { (key, value) -> savedStatuses.put(key, value) }
        val savedDates = org.json.JSONObject()
        applicationUpdatedAt.forEach { (key, value) -> savedDates.put(key, value) }
        prefs.edit()
            .putString("offline_application_drafts", drafts.toString())
            .putString("application_statuses", savedStatuses.toString())
            .putString("application_updated_at", savedDates.toString())
            .apply()

        Toast.makeText(
            this,
            "Préparation enregistrée sur ce téléphone. Une connexion Internet sera nécessaire pour envoyer la candidature sur le site officiel.",
            Toast.LENGTH_LONG
        ).show()
        renderOpportunities()
    }

    private fun showOfflineApplicationDrafts() {
        val drafts = try {
            org.json.JSONArray(prefs.getString("offline_application_drafts", "[]") ?: "[]")
        } catch (_: Exception) {
            org.json.JSONArray()
        }
        if (drafts.length() == 0) {
            AlertDialog.Builder(this)
                .setTitle("Candidatures préparées hors ligne")
                .setMessage("Aucune candidature préparée sur ce téléphone. Depuis une offre d'emploi, choisissez « Préparer hors connexion » pour conserver ses informations.")
                .setPositiveButton("Fermer", null)
                .show()
            return
        }
        val labels = Array(drafts.length()) { index ->
            val item = drafts.optJSONObject(index) ?: org.json.JSONObject()
            item.optString("title", "Offre enregistrée") + " · " +
                item.optString("country", "Pays non précisé")
        }
        AlertDialog.Builder(this)
            .setTitle("Préparations hors ligne · ${drafts.length()}")
            .setItems(labels) { _, which ->
                val item = drafts.optJSONObject(which) ?: return@setItems
                val details = buildString {
                    append(item.optString("title"))
                    append("\n")
                    append(item.optString("employer"))
                    append(" · ")
                    append(item.optString("location"))
                    append(" · ")
                    append(item.optString("country"))
                    val summary = item.optString("summary")
                    if (summary.isNotBlank()) {
                        append("\n\n")
                        append(summary)
                    }
                    append("\n\nEnregistrée sur ce téléphone. La candidature n'a pas été envoyée.")
                    append("\nUne connexion Internet est nécessaire pour continuer sur le site officiel.")
                }
                val url = item.optString("url")
                val id = item.optString("id")
                AlertDialog.Builder(this)
                    .setTitle("Préparation de candidature")
                    .setMessage(details)
                    .setPositiveButton("Ouvrir le site officiel") { _, _ ->
                        openExternalPage(url, "Continuer la candidature sur le site officiel")
                    }
                    .setNeutralButton("Supprimer") { _, _ ->
                        val current = try {
                            org.json.JSONArray(prefs.getString("offline_application_drafts", "[]") ?: "[]")
                        } catch (_: Exception) {
                            org.json.JSONArray()
                        }
                        val updated = org.json.JSONArray()
                        for (index in 0 until current.length()) {
                            val candidate = current.optJSONObject(index) ?: continue
                            if (candidate.optString("id") != id) updated.put(candidate)
                        }
                        prefs.edit().putString("offline_application_drafts", updated.toString()).apply()
                        if (applicationStatuses[id] == "À préparer hors ligne") {
                            applicationStatuses.remove(id)
                            applicationUpdatedAt.remove(id)
                            val savedStatuses = org.json.JSONObject()
                            applicationStatuses.forEach { (key, value) -> savedStatuses.put(key, value) }
                            val savedDates = org.json.JSONObject()
                            applicationUpdatedAt.forEach { (key, value) -> savedDates.put(key, value) }
                            prefs.edit()
                                .putString("application_statuses", savedStatuses.toString())
                                .putString("application_updated_at", savedDates.toString())
                                .apply()
                        }
                        Toast.makeText(this, "Préparation supprimée de ce téléphone.", Toast.LENGTH_SHORT).show()
                        showOfflineApplicationDrafts()
                        renderOpportunities()
                    }
                    .setNegativeButton("Fermer", null)
                    .show()
            }
            .setPositiveButton("Fermer", null)
            .show()
    }

    private fun chooseApplicationStatus(id: String) {
        val choices = arrayOf("À étudier", "Candidature envoyée", "Entretien", "Offre reçue", "Refusée", "Abandonnée")
        val current = applicationStatuses[id]
        val selected = choices.indexOf(current).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Où en êtes-vous ?")
            .setSingleChoiceItems(choices, selected) { dialog, which ->
                applicationStatuses[id] = choices[which]
                applicationUpdatedAt[id] = System.currentTimeMillis()
                val saved = org.json.JSONObject()
                applicationStatuses.forEach { (key, value) -> saved.put(key, value) }
                val dates = org.json.JSONObject()
                applicationUpdatedAt.forEach { (key, value) -> dates.put(key, value) }
                prefs.edit()
                    .putString("application_statuses", saved.toString())
                    .putString("application_updated_at", dates.toString())
                    .apply()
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
        val workManager = WorkManager.getInstance(this)
        val network = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        // Déclenche une synchronisation dès l'ouverture, sans attendre
        // le prochain cycle périodique. KEEP évite d'empiler les demandes.
        val immediate = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network)
            .build()
        workManager.enqueueUniqueWork(
            "kamou-background-sync-now",
            ExistingWorkPolicy.KEEP,
            immediate
        )

        // Le cycle persistant continue même lorsque l'activité est fermée.
        val periodic = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(network)
            .build()
        workManager.enqueueUniquePeriodicWork(
            "kamou-background-sync",
            ExistingPeriodicWorkPolicy.UPDATE,
            periodic
        )
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
            prefs.getBoolean("notification_permission_asked", false)
        ) return

        AlertDialog.Builder(this)
            .setTitle("Recevoir les alertes KAMOU VISION")
            .setMessage("Autorisez les notifications pour être informé des nouvelles publications et des mises à jour importantes. Vous pourrez modifier ce choix dans les paramètres du téléphone.")
            .setPositiveButton("Autoriser") { _, _ ->
                prefs.edit().putBoolean("notification_permission_asked", true).apply()
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 501)
            }
            .setNegativeButton("Plus tard") { dialog, _ ->
                prefs.edit().putBoolean("notification_permission_asked", true).apply()
                dialog.dismiss()
            }
            .show()
    }
}
