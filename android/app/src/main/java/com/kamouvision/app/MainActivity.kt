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
import java.text.Normalizer
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    companion object {
        const val DEFAULT_API_BASE = "https://raw.githubusercontent.com/kkamou77/-KAMOU-VISION-ANDROID/main/docs"
        private const val VOICE_REQUEST = 710
        private const val BACKUP_EXPORT_REQUEST = 711
        private const val BACKUP_IMPORT_REQUEST = 712
    }

    private val darkMode: Boolean get() = prefs.getBoolean("dark_mode", true)
    private val NAVY: Int get() = if (darkMode) 0xFF0B3D2E.toInt() else 0xFF174C38.toInt()
    private val INK: Int get() = if (darkMode) 0xFFF8F6E7.toInt() else 0xFF1F1F1F.toInt()
    private val MUTED: Int get() = if (darkMode) 0xFFC3D3CB.toInt() else 0xFF66716D.toInt()
    private val BG: Int get() = if (darkMode) 0xFF071A14.toInt() else 0xFFF8F6E7.toInt()
    private val GREEN: Int get() = if (darkMode) 0xFF45C987.toInt() else 0xFF1B8F5A.toInt()
    private val SURFACE: Int get() = if (darkMode) 0xFF102C22.toInt() else 0xFFFFFFFF.toInt()
    private val BORDER: Int get() = if (darkMode) 0xFF315344.toInt() else 0xFFE5E3D7.toInt()
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private val dashboardValues = mutableListOf<TextView>()
    private lateinit var results: LinearLayout
    private lateinit var homeBannerFlipper: ViewFlipper
    private lateinit var searchField: EditText
    private var opportunities: List<Opportunity> = emptyList()
    private var favoriteIds: Set<String> = emptySet()
    private var showFavoritesOnly = false
    private var showTrackedOnly = false
    private var selectedJobTerms: List<String> = emptyList()
    private var selectedCountryFilter: String = ""
    private var selectedContentCategory: String = ""
    private var applicationStatuses: MutableMap<String, String> = mutableMapOf()
    private val applicationUpdatedAt = mutableMapOf<String, Long>()
    private val prefs by lazy { getSharedPreferences("kamou", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if (prefs.getBoolean("dark_mode", true)) R.style.AppThemeDark else R.style.AppTheme)
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = NAVY
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window.decorView.systemUiVisibility = if (darkMode) 0 else
                (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility = if (darkMode) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        favoriteIds = prefs.getStringSet("favorite_ids", emptySet())?.toSet() ?: emptySet()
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
        root.post {
            if (!prefs.getBoolean("quick_profile_seen", false)) showQuickProfileSetup()
            else requestNotificationPermission()
        }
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
        setPadding(dp(18), dp(18), dp(18), dp(18))
        elevation = dp(2).toFloat()
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(SURFACE)
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), BORDER)
        }
        layoutParams = params().apply { bottomMargin = dp(15) }
    }

    private fun actionButton(label: String, action: () -> Unit, primary: Boolean = false): Button =
        Button(this).apply {
            text = label
            textSize = 15f
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            minHeight = dp(58)
            minimumHeight = dp(58)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setTextColor(if (primary && darkMode) 0xFF09261C.toInt() else if (primary) 0xFFFFFFFF.toInt() else if (darkMode) INK else NAVY)
            backgroundTintList = android.content.res.ColorStateList.valueOf(if (primary && darkMode) 0xFF45C987.toInt() else if (primary) NAVY else if (darkMode) 0xFF183A2D.toInt() else 0xFFEAE8DC.toInt())
            contentDescription = label
            setOnClickListener { action() }
        }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            // Keep the app header below Android's status bar on devices with edge-to-edge layouts.
            val statusBarId = resources.getIdentifier("status_bar_height", "dimen", "android")
            val statusBarHeight = if (statusBarId > 0) resources.getDimensionPixelSize(statusBarId) else dp(24)
            setPadding(0, statusBarHeight, 0, 0)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false; overScrollMode = View.OVER_SCROLL_NEVER }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(28)) }
        dashboardValues.clear()
        root.addView(buildTopBar(), params())
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(buildBottomNavigation(), params())

        val intro = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(20))
            background = android.graphics.drawable.GradientDrawable().apply {
                orientation = android.graphics.drawable.GradientDrawable.Orientation.TL_BR
                colors = if (darkMode) intArrayOf(0xFF123D2D.toInt(), 0xFF071A14.toInt()) else intArrayOf(0xFF174C38.toInt(), 0xFF0B3023.toInt())
                cornerRadius = dp(26).toFloat(); setStroke(dp(1), 0xFF4A9B70.toInt())
            }
        }
        intro.addView(text("K VOYAGE & OPPORTUNITÉS", 11f, 0xFFB9E7C9.toInt(), true))
        intro.addView(text("Votre prochain\nprojet commence ici.", 27f, 0xFFFFFFFF.toInt(), true).apply { setPadding(0, dp(9), 0, dp(8)); setLineSpacing(dp(3).toFloat(), 1f) })
        intro.addView(text("Emploi • Formation • Mobilité légale", 14f, 0xFFE8F2E9.toInt()).apply { setPadding(0, 0, 0, dp(16)) })
        intro.addView(actionButton("Découvrir les opportunités  →", { scroll.smoothScrollTo(0, dp(900)); searchField.requestFocus() }, true))
        content.addView(intro, params().apply { bottomMargin = dp(18) })
        content.addView(buildHomeBannerCarousel())

        val searchTitle = horizontalRow()
        searchTitle.addView(text("TROUVER UNE OPPORTUNITÉ", 13f, GREEN, true), LinearLayout.LayoutParams(0, -2, 1f))
        searchTitle.addView(text("Recherche rapide", 11f, MUTED))
        content.addView(searchTitle, params().apply { topMargin = dp(5); bottomMargin = dp(9) })
        val searchPanel = card()
        val searchRow = horizontalRow()
        searchField = EditText(this).apply {
            hint = "Métier, pays, entreprise, visa…"; textSize = 15f; setSingleLine(true)
            setPadding(dp(15), dp(10), dp(15), dp(10)); setTextColor(INK); setHintTextColor(MUTED)
            background = android.graphics.drawable.GradientDrawable().apply { setColor(BG); cornerRadius = dp(15).toFloat(); setStroke(dp(1), BORDER) }
            contentDescription = "Rechercher un métier, un pays ou une entreprise"
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (!s.isNullOrBlank()) { selectedJobTerms = emptyList(); selectedCountryFilter = ""; showFavoritesOnly = false; showTrackedOnly = false }
                    renderOpportunities()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        searchRow.addView(searchField, LinearLayout.LayoutParams(0, dp(54), 1f))
        searchRow.addView(actionButton("🎙", ::startVoiceSearch), params(dp(58), dp(54)).apply { leftMargin = dp(8) })
        searchPanel.addView(searchRow); content.addView(searchPanel)

        content.addView(text("EXPLORER PAR UNIVERS", 13f, GREEN, true).apply { setPadding(dp(2), dp(7), 0, dp(10)) })
        content.addView(homeShortcutGrid())
        content.addView(text("VOTRE ESPACE", 17f, INK, true).apply { setPadding(dp(2), dp(8), 0, dp(10)) })
        val dashboardRow = horizontalRow()
        listOf("Offres", "Favoris", "Suivis", "À vérifier").forEachIndexed { index, label ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(4), dp(12), dp(4), dp(11))
                background = android.graphics.drawable.GradientDrawable().apply { setColor(SURFACE); cornerRadius = dp(17).toFloat(); setStroke(dp(1), BORDER) }
            }
            val value = text("0", 22f, GREEN, true); dashboardValues.add(value); tile.addView(value)
            tile.addView(text(label, 10f, MUTED, true).apply { gravity = Gravity.CENTER })
            dashboardRow.addView(tile, LinearLayout.LayoutParams(0, dp(78), 1f).apply { if (index > 0) leftMargin = dp(7) })
        }
        content.addView(dashboardRow, params().apply { bottomMargin = dp(18) })

        val profileCard = card()
        profileCard.addView(text("MON PROJET PROFESSIONNEL", 12f, GREEN, true))
        val profileReady = profileCompletionPercent() == 100
        profileCard.addView(text(
            if (profileReady) "Votre profil est prêt. Les offres peuvent être mieux adaptées à votre parcours."
            else "Indiquez votre métier, le pays visé et votre expérience pour recevoir des offres plus adaptées.",
            13f, MUTED
        ).apply { setPadding(0, dp(6), 0, dp(8)) })
        profileCard.addView(text(
            if (profileReady) "Vos 3 informations principales sont enregistrées"
            else "3 informations simples pour commencer",
            17f, INK, true
        ).apply { setPadding(0, 0, 0, dp(8)) })
        profileCard.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = profileCompletionPercent()
            progressTintList = android.content.res.ColorStateList.valueOf(GREEN); progressBackgroundTintList = android.content.res.ColorStateList.valueOf(BORDER)
        }, params().apply { bottomMargin = dp(12) })
        profileCard.addView(actionButton(if (profileReady) "Modifier mon profil" else "Renseigner mes 3 informations  →", {
            if (profileReady) showProfileEditor() else showQuickProfileSetup()
        }, true)); content.addView(profileCard)

        val feedHeading = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        feedHeading.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("LE FIL INTERNATIONAL", 17f, INK, true))
            addView(text("Offres, programmes et informations à vérifier", 12f, MUTED).apply { setPadding(0, dp(3), 0, 0) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        feedHeading.addView(actionButton("Actualiser", ::refresh), params(dp(108), dp(46)))
        content.addView(feedHeading, params().apply { topMargin = dp(18); bottomMargin = dp(10) })
        status = text("Nous préparons les dernières informations…", 12f, MUTED, true).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply { setColor(SURFACE); cornerRadius = dp(12).toFloat(); setStroke(dp(1), BORDER) }
        }
        content.addView(status, params().apply { bottomMargin = dp(12) })
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; content.addView(results)
        content.addView(text("Important : chaque annonce doit être vérifiée auprès de sa source. Une publication ne garantit ni embauche ni visa. Ne payez jamais pour obtenir un emploi.", 11f, MUTED).apply { setPadding(dp(2), dp(12), dp(2), dp(16)) })
        val alerts = card()
        alerts.addView(text("CENTRE D’ALERTES", 12f, GREEN, true))
        alerts.addView(text("Suivez les rappels de candidatures et les notifications importantes.", 13f, INK).apply { setPadding(0, dp(6), 0, dp(10)) })
        alerts.addView(actionButton("Ouvrir mes notifications  →", ::showNotificationCenter)); content.addView(alerts)
        setContentView(root)
        homeBannerFlipper.startFlipping()
    }

    private fun buildHomeBannerCarousel(): ViewFlipper {
        homeBannerFlipper = ViewFlipper(this).apply {
            setFlipInterval(6200)
            // Avoid overlapping outgoing/incoming cards during automatic transitions.
            // A clean instant swap is more reliable on devices with slower rendering.
            inAnimation = null
            outAnimation = null
            setAutoStart(true)
            isFocusable = true
            contentDescription = "Actualités et annonces défilantes automatiquement"
        }
        updateHomeBanners()
        return homeBannerFlipper.apply {
            layoutParams = params().apply { bottomMargin = dp(14) }
        }
    }

    private fun buildHomeBannerCard(
        label: String,
        headline: String,
        detail: String,
        action: () -> Unit,
        photoUrl: String? = null,
        photoCredit: String = ""
    ): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(19), dp(16), dp(16), dp(16))
            background = android.graphics.drawable.GradientDrawable().apply {
                orientation = android.graphics.drawable.GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(0xFF0B3D2E.toInt(), 0xFF071A14.toInt())
                cornerRadius = dp(23).toFloat()
                setStroke(dp(1), 0xFF1B8F5A.toInt())
            }
            isClickable = true
            isFocusable = true
            contentDescription = "$label. $headline. $detail"
            setOnClickListener { action() }
            val copy = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
            }
            copy.addView(text(label, 11f, 0xFF45C987.toInt(), true))
            copy.addView(text(headline, 17f, 0xFFFFFFFF.toInt(), true).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(6), 0, dp(4))
            })
            copy.addView(text(detail, 12f, 0xFFF8F6E7.toInt()).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            copy.addView(text("TOUCHER POUR CONSULTER  →", 10f, 0xFF45C987.toInt(), true).apply {
                setPadding(0, dp(8), 0, 0)
            })
            addView(copy, LinearLayout.LayoutParams(0, -1, 1f))
            val illustration = when {
                label.contains("PUBLICATION", true) || label.contains("BTP", true) -> R.drawable.ic_banner_job
                label.contains("INFORMATIONS", true) || label.contains("MOBILITÉ", true) -> R.drawable.ic_banner_legal
                else -> R.drawable.ic_banner_profile
            }
            val visual = FrameLayout(this@MainActivity).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFF183A2D.toInt())
                    cornerRadius = dp(15).toFloat()
                }
                clipToOutline = true
            }
            val photo = ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(illustration)
                contentDescription = if (photoUrl != null) "Photographie illustrative — $label" else null
                importantForAccessibility = if (photoUrl != null) View.IMPORTANT_FOR_ACCESSIBILITY_YES else View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            visual.addView(photo, FrameLayout.LayoutParams(-1, -1))
            if (photoUrl != null) PhotoLoader.load(this@MainActivity, photoUrl, photo)
            if (photoCredit.isNotBlank()) {
                visual.addView(TextView(this@MainActivity).apply {
                    text = photoCredit
                    textSize = 8f
                    setTextColor(0xFFFFFFFF.toInt())
                    setPadding(dp(5), dp(3), dp(5), dp(3))
                    setBackgroundColor(0x99071914.toInt())
                    gravity = Gravity.CENTER
                }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))
            }
            addView(visual, LinearLayout.LayoutParams(dp(128), dp(124)).apply { leftMargin = dp(10) })
        }

    private fun updateHomeBanners() {
        if (!::homeBannerFlipper.isInitialized) return
        homeBannerFlipper.removeAllViews()
        // N'afficher dans le carrousel que des publications datées de moins de 30 jours.
        // Les dates inconnues, illisibles ou futures restent dans le fil avec leur avertissement,
        // mais ne sont jamais présentées comme des nouveautés sur l'accueil.
        val latest = opportunities
            .filter { row ->
                row.title.isNotBlank() &&
                    !publicationFreshnessLabel(row.publishedAt).startsWith("Information ancienne") &&
                    !publicationFreshnessLabel(row.publishedAt).startsWith("Date inconnue") &&
                    !publicationFreshnessLabel(row.publishedAt).startsWith("Date illisible") &&
                    !publicationFreshnessLabel(row.publishedAt).startsWith("Date future")
            }
            .sortedByDescending { it.publishedAt }
            .take(3)
        latest.forEach { row ->
            val published = row.publishedAt.replace("T", " ").take(16)
            val detail = listOf(row.country, row.employer, if (published.isNotBlank()) "Publiée le $published" else "")
                .filter { it.isNotBlank() }.joinToString(" · ")
                .ifBlank { "Publication à consulter et à vérifier auprès de la source" }
            homeBannerFlipper.addView(
                buildHomeBannerCard("PUBLICATION RÉCENTE", row.title, detail, ::scrollToOpportunityFeed),
                android.widget.FrameLayout.LayoutParams(-1, dp(184))
            )
        }
        // Photographies éditoriales Pexels : visuels illustratifs, indépendants des annonces réelles.
        homeBannerFlipper.addView(
            buildHomeBannerCard(
                "BTP & EMPLOI",
                "Des métiers qui construisent l’avenir",
                "Maçonnerie, coffrage, ferraillage et gros œuvre.",
                ::scrollToOpportunityFeed,
                "https://images.pexels.com/photos/18283441/pexels-photo-18283441/free-photo-of-workers-laying-out-concrete-reinforcements-at-the-construction-site.jpeg?auto=compress&dpr=1&h=750&w=1260",
                "Photo : Wolfgang Weiser · Pexels"
            ),
            android.widget.FrameLayout.LayoutParams(-1, dp(166))
        )
        homeBannerFlipper.addView(
            buildHomeBannerCard(
                "MOBILITÉ INTERNATIONALE",
                "Préparer un départ dans les règles",
                "Visas, permis de travail et démarches officielles.",
                ::showVisaGuides,
                "https://images.pexels.com/photos/38876595/pexels-photo-38876595/free-photo-of-airplanes-at-airport-terminal-and-runway.jpeg?auto=compress&dpr=1&h=750&w=1260",
                "Photo : Guohua Song · Pexels"
            ),
            android.widget.FrameLayout.LayoutParams(-1, dp(166))
        )
        homeBannerFlipper.addView(
            buildHomeBannerCard(
                "FORMATION & APPRENTISSAGE",
                "Développer ses compétences",
                "Ateliers pratiques, métiers techniques et apprentissage.",
                ::showVisaGuides,
                "https://images.pexels.com/photos/16850246/pexels-photo-16850246/free-photo-of-people-working-in-a-workshop.jpeg?auto=compress&dpr=1&h=750&w=1260",
                "Photo : Safari Consoler · Pexels"
            ),
            android.widget.FrameLayout.LayoutParams(-1, dp(166))
        )
        homeBannerFlipper.addView(
            buildHomeBannerCard(
                "AGRICULTURE & SAISONNIER",
                "Découvrir les emplois agricoles",
                "Serres, récoltes et activités de terrain.",
                ::scrollToOpportunityFeed,
                "https://images.pexels.com/photos/15682913/pexels-photo-15682913/free-photo-of-people-working-in-poly-tunnel.jpeg?auto=compress&dpr=1&h=750&w=1260",
                "Photo : Jonathan Borba · Pexels"
            ),
            android.widget.FrameLayout.LayoutParams(-1, dp(166))
        )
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
    }

    private fun scrollToOpportunityFeed() {
        if (::results.isInitialized) renderOpportunities()
        (content.parent as? ScrollView)?.smoothScrollTo(0, dp(760))
    }


    /**
     * Maquette A : grille de rubriques en cartes, placée sous le bandeau d'accueil.
     * Les raccourcis restent accessibles sans ouvrir le menu ni lancer une recherche.
     */
    private fun homeShortcutGrid(): LinearLayout {
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = params().apply { bottomMargin = dp(12) }
        }
        section.addView(text("DÉCOUVRIR KAMOU VISION", 13f, GREEN, true).apply {
            setPadding(dp(2), 0, 0, dp(9))
        })

        fun tile(symbol: String, title: String, subtitle: String, action: () -> Unit) =
            homeShortcutCard(symbol, title, subtitle, action)

        fun addPair(left: View, right: View) {
            val row = horizontalRow()
            row.addView(left, LinearLayout.LayoutParams(0, dp(112), 1f))
            row.addView(right, LinearLayout.LayoutParams(0, dp(112), 1f).apply {
                leftMargin = dp(9)
            })
            section.addView(row, params().apply { bottomMargin = dp(9) })
        }

        addPair(
            tile("⌕", "Emploi & métiers", "Offres par pays", ::showGuidedSearch),
            tile("♧", "Agriculture", "Choisir le secteur", ::showGuidedSearch)
        )
        addPair(
            tile("▤", "Études & formation", "Apprendre un métier", ::showLearningCenter),
            tile("◎", "Voyage & visas", "Démarches officielles", ::showVisaGuides)
        )
        addPair(
            tile("✓", "Offres à vérifier", "Éviter les arnaques", ::showVerificationHelp),
            tile("↗", "Mon parcours", "Préparer mon projet", ::showDepartureAssistant)
        )
        return section
    }

    private fun homeShortcutCard(
        symbol: String,
        title: String,
        subtitle: String,
        action: () -> Unit
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(15), dp(14), dp(13), dp(13))
        elevation = dp(1).toFloat()
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(SURFACE)
            cornerRadius = dp(21).toFloat()
            setStroke(dp(1), BORDER)
        }
        isClickable = true
        isFocusable = true
        contentDescription = "$title. $subtitle."
        setOnClickListener { action() }
        val iconWell = FrameLayout(this@MainActivity).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (darkMode) 0xFF183A2D.toInt() else 0xFFEAF3EC.toInt())
                cornerRadius = dp(13).toFloat()
            }
            addView(text(symbol, 23f, GREEN, true).apply {
                gravity = Gravity.CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(dp(42), dp(42)))
        }
        addView(iconWell, params(dp(42), dp(42)).apply { bottomMargin = dp(9) })
        addView(text(title, 14f, INK, true).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        addView(text(subtitle, 11f, MUTED).apply {
            setPadding(0, dp(3), 0, 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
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
        setPadding(dp(14), dp(8), dp(12), dp(8))
        elevation = dp(5).toFloat()
        setBackgroundColor(NAVY)

        val logo = ImageView(this@MainActivity).apply {
            setImageResource(R.drawable.ic_kamou_vision_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Logo KAMOU VISION"
        }
        addView(logo, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            rightMargin = dp(9)
        })

        val brand = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(text("KAMOU VISION", 17f, 0xFFFFFFFF.toInt(), true).apply {
                maxLines = 1
                includeFontPadding = false
            })
            addView(text("VOYAGE • EMPLOI • MOBILITÉ", 9f, 0xFFC3EBD4.toInt(), true).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                setPadding(0, dp(3), 0, 0)
            })
        }
        addView(brand, LinearLayout.LayoutParams(0, -2, 1f))

        fun headerAction(glyph: String, description: String, action: () -> Unit): TextView =
            TextView(this@MainActivity).apply {
                text = glyph
                textSize = if (glyph == "☰") 24f else 20f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextColor(0xFFFFFFFF.toInt())
                contentDescription = description
                isClickable = true
                isFocusable = true
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (darkMode) 0xFF174C38.toInt() else 0xFF245A43.toInt())
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), if (darkMode) 0xFF2B7254.toInt() else 0xFF3B765A.toInt())
                }
                setOnClickListener { action() }
            }

        addView(headerAction("🔔", "Ouvrir le centre de notifications", ::showNotificationCenter),
            LinearLayout.LayoutParams(dp(42), dp(42)).apply { leftMargin = dp(6) })
        addView(headerAction("☰", "Ouvrir le menu principal") { showMainMenu(this) },
            LinearLayout.LayoutParams(dp(42), dp(42)).apply { leftMargin = dp(7) })
    }

    private fun showMainMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 0, 0, "Accueil")
        menu.menu.add(0, 1, 1, "Explorer les opportunités")
        menu.menu.add(0, 2, 2, "Mes favoris")
        menu.menu.add(0, 3, 3, "Mes candidatures")
        menu.menu.add(0, 4, 4, "Mon profil")
        val more = menu.menu.addSubMenu(0, 5, 5, "Plus")
        more.add(1, 10, 0, "Études et formations")
        more.add(1, 11, 1, "Visas et démarches")
        more.add(1, 12, 2, "Vérifier une offre")
        more.add(1, 13, 3, "Centre d'aide")
        more.add(1, 14, 4, "Notifications")
        more.add(1, 15, 5, if (darkMode) "Passer en mode clair" else "Passer en mode sombre")
        more.add(1, 16, 6, "Réglages")
        more.add(1, 17, 7, "Préparer mon départ")
        more.add(1, 18, 8, "Confidentialité")
        more.add(1, 19, 9, "Sauvegarde des données")
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                0 -> { showFavoritesOnly = false; showTrackedOnly = false; selectedJobTerms = emptyList(); selectedCountryFilter = ""; searchField.setText(""); content.parent?.let { (it as ScrollView).smoothScrollTo(0, 0) } }
                1 -> showGuidedSearch()
                2 -> { showFavoritesOnly = true; showTrackedOnly = false; renderOpportunities() }
                3 -> { showTrackedOnly = true; showFavoritesOnly = false; renderOpportunities() }
                4 -> showProfileEditor()
                10 -> showLearningCenter()
                11 -> showVisaGuides()
                12 -> showVerificationHelp()
                13 -> showHelp()
                14 -> showNotificationCenter()
                15 -> { prefs.edit().putBoolean("dark_mode", !darkMode).apply(); recreate() }
                16 -> configureServer()
                17 -> showDepartureAssistant()
                18 -> showPrivacyControls()
                19 -> showBackupOptions()
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        menu.show()
    }

    private fun horizontalRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun weighted() = LinearLayout.LayoutParams(0, dp(62), 1f)

    private fun buildBottomNavigation(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(5), dp(7), dp(5), dp(7))
        setBackgroundColor(NAVY)
        addView(navButton("⌂\nAccueil") {
            showFavoritesOnly = false; showTrackedOnly = false
            searchField.setText("")
            content.parent?.let { (it as ScrollView).smoothScrollTo(0, 0) }
        }, LinearLayout.LayoutParams(0, dp(62), 1f))
        addView(navButton("⌕\nChercher") {
            searchField.requestFocus()
            content.parent?.let { (it as ScrollView).smoothScrollTo(0, dp(700)) }
        }, LinearLayout.LayoutParams(0, dp(62), 1f))
        addView(navButton("♡\nFavoris") {
            showFavoritesOnly = true; showTrackedOnly = false
            renderOpportunities()
            content.parent?.let { (it as ScrollView).smoothScrollTo(0, dp(700)) }
        }, LinearLayout.LayoutParams(0, dp(62), 1f))
        addView(navButton("▤\nSuivi") {
            showTrackedOnly = true; showFavoritesOnly = false
            renderOpportunities()
            content.parent?.let { (it as ScrollView).smoothScrollTo(0, dp(700)) }
        }, LinearLayout.LayoutParams(0, dp(62), 1f))
        addView(navButton("♙\nProfil") { showProfileEditor() },
            LinearLayout.LayoutParams(0, dp(62), 1f))
    }

    private fun navButton(label: String, action: () -> Unit): LinearLayout {
        val parts = label.split("\n", limit = 2)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(1), dp(3), dp(1), dp(3))
            background = android.graphics.drawable.GradientDrawable().apply { setColor(NAVY); cornerRadius = dp(10).toFloat() }
            isClickable = true
            isFocusable = true
            contentDescription = parts.lastOrNull().orEmpty()
            addView(text(parts.firstOrNull().orEmpty(), 21f, 0xFFE4C878.toInt(), true).apply { gravity = Gravity.CENTER })
            addView(text(parts.lastOrNull().orEmpty(), 10f, 0xFFFFFFFF.toInt(), true).apply {
                gravity = Gravity.CENTER; includeFontPadding = false; maxLines = 1
            })
            setOnClickListener { action() }
        }
    }

    private fun profileCompletionPercent(): Int {
        val required = listOf("profession", "target_country", "experience")
        val completed = required.count { !prefs.getString("profile_$it", "").isNullOrBlank() }
        return (completed * 100) / required.size
    }

    private fun showQuickProfileSetup() {
        val fields = listOf(
            "profession" to "Quel métier recherchez-vous ?",
            "target_country" to "Dans quel pays souhaitez-vous travailler ?",
            "experience" to "Combien d'années d'expérience avez-vous ?"
        )
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        val editors = linkedMapOf<String, EditText>()
        fields.forEach { (key, hint) ->
            val field = EditText(this).apply {
                this.hint = hint; textSize = 16f; setSingleLine(true)
                setText(prefs.getString("profile_$key", ""))
                inputType = if (key == "experience") android.text.InputType.TYPE_CLASS_NUMBER
                    else android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            }
            editors[key] = field
            panel.addView(field, params().apply { bottomMargin = dp(8) })
        }
        AlertDialog.Builder(this)
            .setTitle("Commençons par votre projet")
            .setMessage("Répondez à ces 3 questions. Vous pourrez compléter le reste plus tard.")
            .setView(panel)
            .setNegativeButton("Plus tard") { _, _ ->
                prefs.edit().putBoolean("quick_profile_seen", true).apply()
                requestNotificationPermission()
            }
            .setOnCancelListener {
                prefs.edit().putBoolean("quick_profile_seen", true).apply()
                requestNotificationPermission()
            }
            .setPositiveButton("Enregistrer") { _, _ ->
                val editor = prefs.edit().putBoolean("quick_profile_seen", true)
                editors.forEach { (key, field) -> editor.putString("profile_$key", field.text.toString().trim()) }
                editor.apply()
                Toast.makeText(this, "Votre projet est enregistré.", Toast.LENGTH_SHORT).show()
                recreate()
            }
            .show()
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
        if (profileCompletionPercent() < 100) notices.add("Complétez votre projet — ajoutez votre métier, le pays visé et votre expérience pour recevoir des informations plus adaptées.")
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
                content.parent?.let { (it as ScrollView).smoothScrollTo(0, dp(900)) }
            }
            .show()
    }

    private fun showProfileEditor() {
        val fields = listOf(
            "full_name" to "Nom et prénom",
            "profession" to "Métier recherché",
            "target_country" to "Pays où vous souhaitez travailler",
            "experience" to "Années d'expérience",
            "skills" to "Compétences principales",
            "languages" to "Langues parlées",
            "nationality" to "Nationalité",
            "country" to "Pays de résidence actuel",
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
                    selectedJobTerms = when (which) {
                        0 -> listOf("maçon", "maçonnerie", "bâtiment", "coffreur", "ferrailleur")
                        1 -> listOf("agriculture", "agricole", "élevage", "ferme", "saisonnier")
                        2 -> listOf("usine", "production", "ouvrier", "fabrication", "industrie")
                        3 -> listOf("hôtel", "restaurant", "cuisine", "serveur", "hôtellerie")
                        4 -> listOf("nettoyage", "agent", "propreté", "entretien")
                        5 -> listOf("transport", "logistique", "chauffeur", "entrepôt", "magasinier")
                        6 -> listOf("pêche", "marin", "poisson", "aquaculture", "manutention")
                        7 -> listOf("service", "manutention", "emballage", "conditionnement", "préparateur", "agent")
                        8 -> listOf("formation", "apprentissage", "alternance", "stage", "apprenti")
                        else -> emptyList()
                    }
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

    private fun showLearningCenter() {
        val topics = arrayOf(
            "1. Les voies légales de mobilité",
            "2. Comprendre visa et autorisation de travail",
            "3. Préparer son projet et ses documents",
            "4. Reconnaître les arnaques et faux recruteurs",
            "5. Les dangers des routes irrégulières",
            "6. Mes étapes avant de partir"
        )
        val explanations = arrayOf(
            "Il existe plusieurs voies possibles selon le pays et votre situation : emploi salarié avec autorisation, travail saisonnier, études, formation ou apprentissage, mobilité pour certaines professions, regroupement familial lorsque les conditions sont réunies et autres programmes prévus par la loi.\n\nAucune voie n'est automatique. Vérifiez toujours les critères officiels du pays de destination, votre nationalité, votre résidence légale et votre situation personnelle.",
            "Un visa d'entrée, une autorisation de travail et un titre de séjour sont des documents différents. Selon le pays, l'employeur doit parfois demander une autorisation avant que le candidat dépose sa demande de visa. Dans d'autres cas, une procédure particulière s'applique.\n\nNe voyagez pas avec un visa de tourisme en pensant qu'il autorise automatiquement à travailler. Consultez la fiche du pays et son portail gouvernemental.",
            "Préparez un passeport valide, un CV exact, les preuves de vos expériences, diplômes ou formations, références professionnelles si disponibles, et les documents demandés pour la procédure visée. Faites traduire ou légaliser les documents uniquement lorsque l'autorité compétente l'exige.\n\nNe fournissez jamais de faux diplôme, faux contrat ou fausse expérience. Les exigences varient selon le pays, le métier et le type de visa.",
            "Méfiez-vous des promesses de visa garanti, des contrats sans employeur identifiable, des adresses électroniques douteuses, des demandes de paiement sur un compte personnel et des pressions pour payer immédiatement.\n\nVérifiez l'existence de l'entreprise dans les registres officiels, contactez-la par ses coordonnées publiques et confirmez l'offre auprès de l'employeur. Un paiement à un intermédiaire ne garantit ni emploi ni visa. Ne remettez pas votre passeport original à un recruteur.",
            "Les traversées maritimes et les trajets clandestins dans le désert exposent à des risques graves : noyade, déshydratation, violences, exploitation, abandon et disparition. Les passeurs ne garantissent ni sécurité ni arrivée.\n\nCette application encourage les démarches légales et la recherche d'informations fiables. Si une personne est en danger immédiat, contactez les services d'urgence ou les autorités compétentes du lieu où elle se trouve.",
            "Avant tout départ : 1) identifier une voie légale adaptée ; 2) vérifier les règles sur un site gouvernemental ; 3) vérifier l'employeur et le contrat ; 4) confirmer l'autorisation et le visa requis ; 5) calculer les frais réels et prévoir un budget ; 6) conserver des copies de ses documents et les coordonnées utiles.\n\nNe démissionnez pas, ne vendez pas vos biens et ne payez pas de frais importants sur la base d'une simple promesse."
        )
        AlertDialog.Builder(this)
            .setTitle("Centre d'information KAMOU VISION")
            .setItems(topics) { _, index ->
                AlertDialog.Builder(this)
                    .setTitle(topics[index])
                    .setMessage(explanations[index] + "\n\nÀ retenir : les règles changent et dépendent de chaque pays. Cette information est pédagogique et ne remplace pas une décision officielle ni un conseil juridique adapté.")
                    .setPositiveButton("Compris", null)
                    .setNeutralButton("Voir les démarches par pays") { _, _ -> showVisaGuides() }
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
        panel.addView(text("SIGNES D'ALERTE À SIGNALER", 13f, GREEN, true).apply {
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
        opportunities = feed.items
        val generatedAt = feed.generatedAt
            .replace("T", " ").take(19).ifBlank { "date inconnue" }
        status.text = "Vos informations enregistrées sont affichées. Mise à jour en cours."
        renderOpportunities()
    }

    private fun refresh() {
        val base = (prefs.getString("api_base", DEFAULT_API_BASE) ?: DEFAULT_API_BASE).ifBlank { DEFAULT_API_BASE }
        status.text = "Connexion au serveur…"
        Thread {
            try {
                val fetchResult = OpportunityRepository.fetchAndCacheWithFallback(this, base, DEFAULT_API_BASE)
                val feed = fetchResult.feed
                runOnUiThread {
                    opportunities = feed.items
                    val generatedAt = feed.generatedAt
                        .replace("T", " ").take(19).ifBlank { "date inconnue" }
                    status.text = when {
                        fetchResult.fallbackUsed -> "Les informations publiques sont affichées."
                        feed.items.isEmpty() -> "Aucune nouvelle information pour le moment."
                        else -> "${feed.items.size} informations disponibles. Vérifiez chaque annonce avant de postuler."
                    }
                    renderOpportunities()
                }
            } catch (e: Exception) {
                val reason = (e.localizedMessage ?: e.javaClass.simpleName)
                    .replace("\\s+".toRegex(), " ")
                    .take(140)
                runOnUiThread {
                    status.text = if (opportunities.isEmpty()) {
                        "Impossible de charger les informations. Vérifiez votre connexion Internet."
                    } else {
                        "La mise à jour a échoué. Les informations déjà affichées sont conservées."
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
                val hasFilters = showTrackedOnly || showFavoritesOnly || selectedCountryFilter.isNotBlank() || selectedJobTerms.isNotEmpty() || query.isNotBlank()
                if (hasFilters) addView(actionButton("Effacer les filtres et voir toutes les offres", {
                    showTrackedOnly = false
                    showFavoritesOnly = false
                    selectedCountryFilter = ""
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
                12f, GREEN, true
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
            titleBlock.addView(text(row.title, 17f, INK, true))
            titleBlock.addView(text("${flagFor(row.country)}  ${row.employer}", 14f, MUTED, true))
            heading.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))
            item.addView(heading)
            item.addView(text(row.category.uppercase(Locale.ROOT), 11f, GREEN, true).apply {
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
            val freshnessLabel = publicationFreshnessLabel(row.publishedAt)
            val freshnessColor = if (freshnessLabel.startsWith("Information ancienne") ||
                freshnessLabel.startsWith("Date inconnue")) {
                if (darkMode) 0xFFFFC58A.toInt() else 0xFF87552E.toInt()
            } else GREEN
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
                    if (darkMode) 0xFFFFC58A.toInt() else 0xFF87552E.toInt()
                } else MUTED
                item.addView(text(deadlineLabel, 12f, deadlineColor, deadlinePassed).apply {
                    setPadding(0, 0, 0, dp(5))
                })
            }
            item.addView(text("${row.country}${if (row.location.isNotBlank()) " · ${row.location}" else ""}", 13f, MUTED).apply {
                setPadding(0, dp(10), 0, dp(4))
            })
            opportunityMatchScore(row)?.let { score ->
                item.addView(text("Compatibilité indicative avec votre profil : $score %", 13f, GREEN, true).apply {
                    setPadding(0, dp(4), 0, dp(5))
                })
                item.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = score
                    progressTintList = android.content.res.ColorStateList.valueOf(GREEN)
                    progressBackgroundTintList = android.content.res.ColorStateList.valueOf(BORDER)
                }, params().apply { bottomMargin = dp(8) })
            }
            val isGovernmentProgram = row.publicationType == "PROGRAMME_GOUVERNEMENTAL"
            val statusText = when {
                isGovernmentProgram && row.status == "A_REVÉRIFIER" ->
                    "Échéance annoncée passée — statut actuel à confirmer sur la source officielle"
                isGovernmentProgram && row.status == "OUVERT_AUX_EMPLOYEURS" ->
                    "Démarche ouverte aux employeurs — le travailleur ne dépose pas lui-même la demande"
                row.status.contains("CONFIRM", true) && !row.status.contains("A_VERIFIER", true) ->
                    "Statut : ${row.status}"
                else -> "À vérifier — ne signifie pas que l'embauche ou le visa est confirmé"
            }
            val statusColor = if ((isGovernmentProgram && row.status == "OUVERT_AUX_EMPLOYEURS") ||
                (row.status.contains("CONFIRM", true) && !row.status.contains("A_VERIFIER", true))) {
                GREEN
            } else if (darkMode) 0xFFFFC58A.toInt() else 0xFF87552E.toInt()
            item.addView(text(statusText, 13f, statusColor, true))
            if (row.lastVerifiedAt.isNotBlank()) {
                item.addView(text(
                    "Dernière vérification de la fiche : ${row.lastVerifiedAt}" + if (row.reviewDueAt.isNotBlank()) " · Prochaine révision : ${row.reviewDueAt}" else "",
                    12f, MUTED
                ).apply { setPadding(0, dp(5), 0, 0) })
            } else {
                item.addView(text(
                    "Contrôle humain de cette publication : non effectué",
                    12f, if (darkMode) 0xFFFFC58A.toInt() else 0xFF87552E.toInt(), true
                ).apply { setPadding(0, dp(5), 0, 0) })
            }
            if (row.lastVerifiedAt.isBlank() && row.collectedAt.isNotBlank()) {
                val collectedAtLabel = try {
                    java.time.OffsetDateTime.parse(row.collectedAt)
                        .atZoneSameInstant(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm", Locale.FRANCE))
                } catch (_: Exception) {
                    try {
                        java.time.LocalDate.parse(row.collectedAt)
                            .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRANCE))
                    } catch (_: Exception) {
                        row.collectedAt.take(10)
                    }
                }
                item.addView(text(
                    "Ajoutée le : $collectedAtLabel",
                    12f, MUTED
                ).apply { setPadding(0, dp(3), 0, 0) })
            }
            if (row.summary.isNotBlank()) item.addView(expandableSummary(row.summary))
            if (Api.isSafeHttpsUrl(row.url)) item.addView(actionButton("Lire l'annonce officielle", {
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

    private fun expandableSummary(summary: String): LinearLayout {
        val fullText = summary.trim()
        val preview = text(fullText, 14f, INK).apply {
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(9), 0, dp(8))
            addView(preview)
            if (fullText.length > 150) {
                var expanded = false
                addView(text("Lire la suite", 12f, GREEN, true).apply {
                    setPadding(0, dp(4), 0, 0)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        expanded = !expanded
                        preview.maxLines = if (expanded) Int.MAX_VALUE else 3
                        preview.ellipsize = if (expanded) null else android.text.TextUtils.TruncateAt.END
                        text = if (expanded) "Lire moins" else "Lire la suite"
                    }
                })
            }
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
