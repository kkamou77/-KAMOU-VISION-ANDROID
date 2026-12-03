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
        private const val VOICE_REQUEST = 710
    }

    private val darkMode: Boolean get() = prefs.getBoolean("dark_mode", true)
    private val NAVY: Int get() = if (darkMode) 0xFF0D2028.toInt() else 0xFF12313A.toInt()
    private val INK: Int get() = if (darkMode) 0xFFE8EFED.toInt() else 0xFF172B32.toInt()
    private val MUTED: Int get() = if (darkMode) 0xFFB0BFBA.toInt() else 0xFF5D6C70.toInt()
    private val BG: Int get() = if (darkMode) 0xFF101B20.toInt() else 0xFFF4F7F6.toInt()
    private val GREEN: Int get() = if (darkMode) 0xFF7BD0AE.toInt() else 0xFF176B55.toInt()
    private val SURFACE: Int get() = if (darkMode) 0xFF1B2A30.toInt() else 0xFFFFFFFF.toInt()
    private val BORDER: Int get() = if (darkMode) 0xFF34464D.toInt() else 0xFFE2E9E6.toInt()
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var results: LinearLayout
    private lateinit var searchField: EditText
    private lateinit var tickerTextView: TextView
    private var opportunities: List<Opportunity> = emptyList()
    private var favoriteIds: Set<String> = emptySet()
    private var showFavoritesOnly = false
    private var showTrackedOnly = false
    private var selectedJobTerms: List<String> = emptyList()
    private var selectedCountryFilter: String = ""
    private var applicationStatuses: MutableMap<String, String> = mutableMapOf()
    private val prefs by lazy { getSharedPreferences("kamou", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if (prefs.getBoolean("dark_mode", true)) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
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

    private inner class LineIconView(
        private val iconName: String,
        tintColor: Int,
        private val iconSizeDp: Int
    ) : View(this@MainActivity) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = tintColor
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 1.9f
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }

        fun setTint(color: Int) { paint.color = color; invalidate() }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val size = dp(iconSizeDp)
            setMeasuredDimension(resolveSize(size, widthMeasureSpec), resolveSize(size, heightMeasureSpec))
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val save = canvas.save()
            canvas.scale(width / 24f, height / 24f)
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                canvas.drawLine(x1, y1, x2, y2, paint)
            fun circle(cx: Float, cy: Float, r: Float) =
                canvas.drawCircle(cx, cy, r, paint)
            fun rect(l: Float, t: Float, r: Float, b: Float, radius: Float = 2f) =
                canvas.drawRoundRect(l, t, r, b, radius, radius, paint)
            fun path(vararg points: Float) {
                val p = android.graphics.Path()
                p.moveTo(points[0], points[1])
                var i = 2
                while (i + 1 < points.size) { p.lineTo(points[i], points[i + 1]); i += 2 }
                canvas.drawPath(p, paint)
            }
            when (iconName) {
                "briefcase" -> { rect(3f, 8f, 21f, 20f); path(8f,8f,8f,5f,16f,5f,16f,8f); line(3f,13f,21f,13f); line(10f,12f,14f,12f) }
                "leaf" -> { path(4f,20f,7f,12f,12f,6f,20f,4f,18f,12f,12f,18f,4f,20f); path(6f,18f,12f,12f,18f,7f) }
                "factory" -> { path(3f,20f,3f,11f,9f,14f,9f,10f,15f,13f,15f,8f,21f,8f,21f,20f,3f,20f); line(7f,17f,7f,18f); line(12f,16f,12f,18f); line(18f,12f,18f,14f) }
                "hotel" -> { rect(5f,3f,19f,21f); line(9f,7f,9f,9f); line(15f,7f,15f,9f); line(9f,13f,9f,15f); line(15f,13f,15f,15f); line(11f,21f,11f,17f); line(13f,21f,13f,17f) }
                "truck" -> { path(2f,7f,14f,7f,14f,17f,2f,17f,2f,7f); path(14f,11f,19f,11f,22f,15f,22f,17f,14f,17f); circle(7f,18f,2f); circle(18f,18f,2f) }
                "restaurant" -> { line(5f,3f,5f,10f); line(2.5f,3f,2.5f,8f); line(7.5f,3f,7.5f,8f); line(2.5f,8f,7.5f,8f); line(5f,10f,5f,21f); path(16f,3f,16f,9f,19f,12f,19f,21f); path(16f,3f,13f,8f,13f,11f,19f,11f) }
                "learning" -> { path(2f,8f,12f,3f,22f,8f,12f,13f,2f,8f); path(6f,10f,6f,16f,12f,20f,18f,16f,18f,10f); line(22f,8f,22f,15f) }
                "globe" -> { circle(12f,12f,9f); path(3f,12f,21f,12f); path(12f,3f,8f,7f,7f,12f,8f,17f,12f,21f); path(12f,3f,16f,7f,17f,12f,16f,17f,12f,21f) }
                "verified" -> { path(12f,2f,20f,5f,19f,14f,12f,22f,5f,14f,4f,5f,12f,2f); path(8f,12f,11f,15f,16f,9f) }
                "folder" -> { path(3f,7f,10f,7f,12f,9f,21f,9f,21f,19f,3f,19f,3f,7f) }
                "home" -> { path(3f,11f,12f,3f,21f,11f); path(6f,10f,6f,21f,18f,21f,18f,10f); line(10f,21f,10f,15f); line(14f,21f,14f,15f) }
                "grid" -> { rect(3f,3f,10f,10f); rect(14f,3f,21f,10f); rect(3f,14f,10f,21f); rect(14f,14f,21f,21f) }
                "heart" -> { val p = android.graphics.Path(); p.moveTo(12f,20f); p.cubicTo(10f,18f,3f,13f,3f,8f); p.cubicTo(3f,3f,9f,2f,12f,7f); p.cubicTo(15f,2f,21f,3f,21f,8f); p.cubicTo(21f,13f,14f,18f,12f,20f); canvas.drawPath(p, paint) }
                "track" -> { circle(5f,6f,1f); circle(5f,12f,1f); circle(5f,18f,1f); line(9f,6f,21f,6f); line(9f,12f,21f,12f); line(9f,18f,21f,18f) }
                "profile" -> { circle(12f,8f,4f); path(4f,21f,5f,17f,8f,15f,16f,15f,19f,17f,20f,21f) }
                "info" -> { circle(12f,12f,9f); circle(12f,7f,0.7f); line(12f,11f,12f,17f) }
                "menu" -> { line(4f,6f,20f,6f); line(4f,12f,20f,12f); line(4f,18f,20f,18f) }
                "bell" -> { path(5f,17f,7f,15f,7f,10f,9f,6f,12f,5f,15f,6f,17f,10f,17f,15f,19f,17f,5f,17f); path(10f,20f,12f,21f,14f,20f) }
                else -> { circle(12f,12f,8f); line(12f,7f,12f,17f); line(7f,12f,17f,12f) }
            }
            canvas.restoreToCount(save)
        }
    }

    private fun lineIcon(name: String, tint: Int, sizeDp: Int = 26): LineIconView =
        LineIconView(name, tint, sizeDp)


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
            setColor(SURFACE)
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), BORDER)
        }
        layoutParams = params().apply { bottomMargin = dp(12) }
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
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else NAVY)
            backgroundTintList = android.content.res.ColorStateList.valueOf(if (primary) NAVY else if (darkMode) 0xFF304149.toInt() else 0xFFE6EEEA.toInt())
            contentDescription = label
            setOnClickListener { action() }
        }

    private fun buildUi() {
        val yellow = 0xFFFFD21F.toInt()
        val primaryText = if (darkMode) 0xFFFFFFFF.toInt() else INK
        val black = if (darkMode) 0xFF090D14.toInt() else BG
        val tileBlue = if (darkMode) 0xFF17243A.toInt() else SURFACE
        val brightBlue = if (darkMode) 0xFF174B91.toInt() else 0xFF176B55.toInt()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(black)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(18))
            setBackgroundColor(black)
        }

        val welcome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(14))
            val savedName = prefs.getString("profile_full_name", "").orEmpty().trim().split(Regex("\\s+")).firstOrNull().orEmpty()
            val greeting = if (savedName.isBlank()) "BIENVENUE SUR KAMOU VISION" else "BONJOUR, ${savedName.uppercase(Locale.ROOT)}"
            addView(text(greeting, 12f, yellow, true))
            addView(text("Votre avenir professionnel se prépare ici.", 19f, INK, true).apply {
                setPadding(0, dp(5), 0, 0)
            })
        }
        content.addView(welcome)

        val newsTicker = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(tileBlue)
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), BORDER)
            }
            addView(lineIcon("info", yellow, 20), params(dp(24), dp(24)))
            tickerTextView = text(
                "  FIL KAMOU VISION  •  Chargement du catalogue d'opportunités…  •  ",
                12f, if (darkMode) 0xFFE5EDF8.toInt() else INK, true
            ).apply {
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.MARQUEE
                marqueeRepeatLimit = -1
                isSelected = true
                setPadding(dp(5), 0, dp(5), 0)
                contentDescription = "Fil d'actualités alimenté par le catalogue public des opportunités"
            }
            addView(tickerTextView, LinearLayout.LayoutParams(0, -2, 1f))
        }
        newsTicker.setOnClickListener {
            // Aller directement à la liste, quelle que soit la taille réelle de l'écran.
            (content.parent as? ScrollView)?.smoothScrollTo(0, results.top)
        }
        newsTicker.isClickable = true
        newsTicker.contentDescription = "Ouvrir les opportunités du fil KAMOU VISION"
        content.addView(newsTicker, params().apply { bottomMargin = dp(16) })

        content.addView(text("EXPLORER LES OPPORTUNITÉS", 12f, if (darkMode) 0xFFB9C5D8.toInt() else MUTED, true).apply {
            setPadding(0, dp(4), 0, dp(10))
        })

        fun serviceTile(icon: String, label: String, action: () -> Unit): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(12), dp(6), dp(12))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(tileBlue)
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), BORDER)
                }
                isClickable = true
                isFocusable = true
                elevation = dp(3).toFloat()
                contentDescription = label
                addView(lineIcon(icon, yellow, 28), params(dp(32), dp(32)))
                addView(text(label, 12f, if (darkMode) 0xFFFFFFFF.toInt() else INK, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, 0)
                })
                setOnClickListener { action() }
            }

        fun serviceRow(items: List<Triple<String, String, () -> Unit>>) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEachIndexed { index, item ->
                val tile = serviceTile(item.first, item.second, item.third)
                row.addView(tile, LinearLayout.LayoutParams(0, dp(92), 1f).apply {
                    if (index > 0) leftMargin = dp(8)
                })
            }
            content.addView(row, params().apply { bottomMargin = dp(8) })
        }

        serviceRow(listOf(
            Triple("briefcase", "BTP", { showGuidedSearch() }),
            Triple("leaf", "Agriculture", { showGuidedSearch() }),
            Triple("factory", "Usines", { showGuidedSearch() }),
            Triple("hotel", "Hôtellerie", { showGuidedSearch() })
        ))
        serviceRow(listOf(
            Triple("truck", "Logistique", { showGuidedSearch() }),
            Triple("restaurant", "Restauration", { showGuidedSearch() }),
            Triple("learning", "Formation", { showLearningCenter() }),
            Triple("globe", "Autres métiers", { showGuidedSearch() })
        ))

        val promo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(yellow, 0xFFFFA900.toInt())
            ).apply { cornerRadius = dp(18).toFloat() }
            elevation = dp(4).toFloat()
            addView(text("KAMOU VISION • EMPLOI & MOBILITÉ", 11f, 0xFF17243A.toInt(), true))
            addView(text("Trouvez une voie légale vers votre avenir en Europe", 20f, 0xFF101722.toInt(), true).apply {
                setPadding(0, dp(8), 0, dp(8))
            })
            addView(text("Des offres à examiner, des employeurs à vérifier et des démarches expliquées.", 13f, 0xFF263348.toInt()))
            addView(Button(this@MainActivity).apply {
                text = "Découvrir les offres"
                isAllCaps = false
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(0xFFFFFFFF.toInt())
                backgroundTintList = android.content.res.ColorStateList.valueOf(brightBlue)
                setOnClickListener { showGuidedSearch() }
            }, params().apply { topMargin = dp(10) })
        }
        content.addView(promo, params().apply { topMargin = dp(8); bottomMargin = dp(18) })

        content.addView(text("PLUS AVEC KAMOU VISION", 15f, INK, true).apply {
            setPadding(0, 0, 0, dp(10))
        })

        fun infoCard(title: String, subtitle: String, icon: String, action: () -> Unit): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(tileBlue); cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), BORDER)
                }
                elevation = dp(2).toFloat()
                addView(lineIcon(icon, yellow, 25), params(dp(30), dp(30)))
                addView(text(title, 13f, INK, true).apply { setPadding(0, dp(5), 0, dp(3)) })
                addView(text(subtitle, 11f, MUTED))
                setOnClickListener { action() }
            }

        val infoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        infoRow.addView(infoCard("Offres vérifiées", "Examiner les annonces", "verified", ::refresh),
            LinearLayout.LayoutParams(0, dp(112), 1f))
        infoRow.addView(infoCard("Mon dossier", "Profil et candidatures", "folder", ::showProfileEditor),
            LinearLayout.LayoutParams(0, dp(112), 1f).apply { leftMargin = dp(8) })
        content.addView(infoRow, params().apply { bottomMargin = dp(16) })

        val guide = card().apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(tileBlue)
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), BORDER)
            }
            addView(text("CONSEILS & DÉMARCHES", 12f, yellow, true))
            addView(text("Préparez votre candidature, vérifiez l'employeur et comprenez les démarches avant tout paiement ou déplacement.", 13f, 0xFFFFFFFF.toInt()).apply {
                setPadding(0, dp(7), 0, dp(10))
            })
            addView(actionButton("Consulter les guides pays", ::showVisaGuides, false))
        }
        content.addView(guide)

        status = text("Connexion au serveur…", 13f, 0xFFFFD875.toInt(), true).apply {
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (darkMode) 0xFF282334.toInt() else SURFACE); cornerRadius = dp(11).toFloat()
            }
        }
        content.addView(status, params().apply { bottomMargin = dp(12) })

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(text("OPPORTUNITÉS D'EMPLOI", 15f, 0xFFFFFFFF.toInt(), true),
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(actionButton("Actualiser", ::refresh, false), params(dp(112), dp(44)))
        }
        content.addView(heading, params().apply { topMargin = dp(6); bottomMargin = dp(10) })

        val searchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        searchField = EditText(this).apply {
            hint = "Métier, pays ou entreprise"
            textSize = 15f
            setSingleLine(true)
            setPadding(dp(13), dp(9), dp(13), dp(9))
            setTextColor(INK)
            setHintTextColor(if (darkMode) 0xFF9BAAC0.toInt() else MUTED)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(tileBlue); cornerRadius = dp(12).toFloat()
                setStroke(dp(1), BORDER)
            }
            contentDescription = "Rechercher un métier, un pays ou une entreprise"
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderOpportunities() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        searchRow.addView(searchField, LinearLayout.LayoutParams(0, dp(52), 1f))
        searchRow.addView(actionButton("Micro", ::startVoiceSearch, false), params(dp(56), dp(52)).apply { leftMargin = dp(8) })
        content.addView(searchRow, params().apply { bottomMargin = dp(12) })

        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(results)
        content.addView(text("Les annonces doivent être vérifiées. Une offre ne garantit ni embauche ni visa. Ne payez jamais pour obtenir un emploi.", 11f, 0xFF9BAAC0.toInt()).apply {
            setPadding(0, dp(12), 0, dp(18))
        })

        scroll.addView(content)
        root.addView(buildTopBar(), params())
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(buildBottomBar(), params())
        setContentView(root)
    }

    private fun buildBottomBar(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(4), dp(5), dp(4), dp(5))
        setBackgroundColor(0xFF123F78.toInt())
        val navViews = mutableMapOf<String, LinearLayout>()
        val navIcons = mutableMapOf<String, LineIconView>()
        val navLabels = mutableMapOf<String, TextView>()
        var selectedTab = "Accueil"

        fun updateSelection() {
            navViews.forEach { (label, item) ->
                val selected = label == selectedTab
                item.background = if (selected) android.graphics.drawable.GradientDrawable().apply {
                    setColor(0xFF1D5594.toInt())
                    cornerRadius = dp(12).toFloat()
                } else null
                navIcons[label]?.setTint(if (selected) 0xFFFFD21F.toInt() else 0xFFFFFFFF.toInt())
                navLabels[label]?.setTextColor(if (selected) 0xFFFFD21F.toInt() else 0xFFE5EEFA.toInt())
                navLabels[label]?.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }

        fun navItem(label: String, icon: String, action: () -> Unit) {
            val iconView = lineIcon(icon, 0xFFFFFFFF.toInt(), 22)
            val labelView = text(label, 10f, 0xFFE5EEFA.toInt()).apply { gravity = Gravity.CENTER }
            val item = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(5), dp(2), dp(5))
                isClickable = true
                isFocusable = true
                contentDescription = label
                addView(iconView)
                addView(labelView)
                setOnClickListener {
                    selectedTab = label
                    updateSelection()
                    action()
                }
            }
            navViews[label] = item
            navIcons[label] = iconView
            navLabels[label] = labelView
            addView(item, LinearLayout.LayoutParams(0, dp(52), 1f))
        }

        navItem("Accueil", "home") { showFavoritesOnly = false; showTrackedOnly = false; refresh() }
        navItem("Offres", "grid") { showFavoritesOnly = false; showTrackedOnly = false; showGuidedSearch() }
        navItem("Favoris", "heart") { showFavoritesOnly = true; showTrackedOnly = false; renderOpportunities() }
        navItem("Suivi", "track") { showTrackedOnly = true; showFavoritesOnly = false; renderOpportunities() }
        navItem("Profil", "profile") { showProfileEditor() }
        updateSelection()
    }

    private fun buildTopBar(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(7), dp(10), dp(7))
        setBackgroundColor(0xFFFFD21F.toInt())
        val menuButton = LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER
            contentDescription = "Ouvrir le menu principal"
            isClickable = true
            isFocusable = true
            addView(lineIcon("menu", 0xFF101722.toInt(), 25))
            setOnClickListener { showMainMenu(this) }
        }
        addView(menuButton, params(dp(46), dp(48)))
        val brand = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("KAMOU VISION", 18f, 0xFF101722.toInt(), true))
            addView(text("EMPLOI • MOBILITÉ • AVENIR", 9f, 0xFF263348.toInt(), true))
        }
        addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        val alert = LinearLayout(this@MainActivity).apply {
            gravity = Gravity.CENTER
            contentDescription = "Notifications et informations"
            isClickable = true
            isFocusable = true
            addView(lineIcon("bell", 0xFF101722.toInt(), 23))
            setOnClickListener { showLearningCenter() }
        }
        addView(alert, params(dp(44), dp(48)))
    }


    private fun showMainMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        val labels = listOf(
            "Accueil", "Trouver un emploi", "Mes favoris", "Mes candidatures",
            "Mon profil", "Centre d'information et de prévention", "Visas et démarches par pays",
            "Vérifier une offre", "Aide", if (darkMode) "Mode clair" else "Mode sombre",
            "Paramètres du serveur", "Préparer mon projet de départ", "Confidentialité et effacement des données"
        )
        labels.forEachIndexed { index, label -> menu.menu.add(0, index, index, label) }
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                0 -> { showFavoritesOnly = false; showTrackedOnly = false; selectedJobTerms = emptyList(); selectedCountryFilter = ""; searchField.setText(""); content.parent?.let { (it as ScrollView).smoothScrollTo(0, 0) } }
                1 -> showGuidedSearch()
                2 -> { showFavoritesOnly = true; showTrackedOnly = false; renderOpportunities() }
                3 -> { showTrackedOnly = true; showFavoritesOnly = false; renderOpportunities() }
                4 -> showProfileEditor()
                5 -> showLearningCenter()
                6 -> showVisaGuides()
                7 -> showVerificationHelp()
                8 -> showHelp()
                9 -> { prefs.edit().putBoolean("dark_mode", !darkMode).apply(); recreate() }
                10 -> configureServer()
                11 -> showDepartureAssistant()
                12 -> showPrivacyControls()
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
        val message = "PROTECTION DES DONNÉES\n\nVotre profil, vos favoris, le suivi des candidatures et vos préférences sont conservés localement dans les données privées de l'application sur ce téléphone. Ils ne sont pas envoyés avec les demandes de consultation du catalogue public.\n\nLa synchronisation automatique consulte le catalogue public en HTTPS. Les notifications sont créées sur le téléphone. La recherche vocale peut utiliser le service de reconnaissance vocale configuré sur Android, soumis à ses propres règles.\n\nEFFACER LES DONNÉES LOCALES\nCette action supprime le profil, les favoris, les statuts de candidature, les préférences et l'adresse de serveur personnalisée enregistrés par KAMOU VISION. La synchronisation en arrière-plan sera annulée puis réinitialisée au redémarrage de l'application. Elle ne supprime pas les données déjà transmises à des sites tiers, ni l'historique du navigateur."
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
                        o.optString("last_verified_at", ""), o.optString("review_due_at", ""),
                        o.optString("published_at", "").takeUnless { it.isBlank() || it == "null" } ?: "",
                        o.optString("first_seen_at", "").takeUnless { it.isBlank() || it == "null" } ?: "",
                        o.optString("source_id", "")
                    ))
                }
                runOnUiThread {
                    opportunities = rows
                    updateNewsTicker(rows, json.optString("generated_at", ""))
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


    private fun updateNewsTicker(rows: List<Opportunity>, generatedAt: String) {
        if (!::tickerTextView.isInitialized) return
        val date = generatedAt.substringBefore("T").takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
        val pending = rows.count { it.status.contains("A_VERIFIER", true) || it.status.contains("À vérifier", true) }
        val latest = rows.take(3).joinToString("  •  ") { row ->
            "${row.title} — ${row.country}"
        }
        val message = when {
            rows.isEmpty() -> "  FIL KAMOU VISION  •  Aucune opportunité publiée dans le catalogue pour le moment  •  "
            else -> buildString {
                append("  FIL KAMOU VISION  •  ${rows.size} opportunité(s) dans le catalogue")
                if (pending > 0) append("  •  ${pending} à vérifier")
                if (!date.isNullOrBlank()) append("  •  Catalogue actualisé le ${date}")
                if (latest.isNotBlank()) append("  •  ${latest}")
                append("  •  Consultez la source avant toute candidature  •  ")
            }
        }
        tickerTextView.text = message
        tickerTextView.isSelected = true
    }

    private fun renderOpportunities() {
        if (!::results.isInitialized) return
        results.removeAllViews()
        val query = if (::searchField.isInitialized) searchField.text.toString().trim().lowercase(Locale.ROOT) else ""
        val visible = opportunities.filter { row ->
            (!showFavoritesOnly || favoriteIds.contains(row.id)) &&
                (!showTrackedOnly || applicationStatuses.containsKey(row.id)) &&
                (selectedCountryFilter.isBlank() || selectedCountryFilter.split("|").any { country -> row.country.contains(country, ignoreCase = true) }) &&
                (selectedJobTerms.isEmpty() || selectedJobTerms.any { term ->
                    listOf(row.title, row.summary, row.employer, row.location, row.country).any { value -> value.contains(term, ignoreCase = true) }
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
            results.addView(card().apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(SURFACE)
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), BORDER)
                }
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
        visible.forEach { row ->
            val item = card().apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(SURFACE)
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), BORDER)
                }
            }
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
            item.addView(text("${row.country}${if (row.location.isNotBlank()) " · ${row.location}" else ""}", 13f, MUTED).apply {
                setPadding(0, dp(10), 0, dp(4))
            })
            val statusText = if (row.status.contains("CONFIRM", true) && !row.status.contains("A_VERIFIER", true)) "Statut : ${row.status}" else "À vérifier — ne signifie pas que l'embauche ou le visa est confirmé"
            item.addView(text(statusText, 13f, if (row.status.contains("CONFIRM", true) && !row.status.contains("A_VERIFIER", true)) GREEN else if (darkMode) 0xFFFFC477.toInt() else 0xFF8A570F.toInt(), true))
            if (row.publishedAt.isNotBlank()) item.addView(text(
                "Publication : ${row.publishedAt}", 12f, MUTED
            ).apply { setPadding(0, dp(7), 0, 0) })
            if (row.firstSeenAt.isNotBlank()) item.addView(text(
                "Repérée dans la base : ${row.firstSeenAt}", 12f, MUTED
            ).apply { setPadding(0, dp(3), 0, 0) })
            val sourceLabel = when (row.sourceId) {
                "pt_iefp_nonresident" -> "Source : IEFP · rubrique candidats hors UE"
                else -> row.sourceId.takeIf { it.isNotBlank() }?.let { "Source enregistrée : $it" }.orEmpty()
            }
            if (sourceLabel.isNotBlank()) item.addView(text(
                sourceLabel, 12f, MUTED
            ).apply { setPadding(0, dp(3), 0, 0) })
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
