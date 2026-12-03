package com.kamouvision.app

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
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

    private val darkMode: Boolean get() = prefs.getBoolean("dark_mode", false)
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
    private var opportunities: List<Opportunity> = emptyList()
    private var favoriteIds: Set<String> = emptySet()
    private var showFavoritesOnly = false
    private var showTrackedOnly = false
    private var selectedJobTerms: List<String> = emptyList()
    private var selectedCountryFilter: String = ""
    private var applicationStatuses: MutableMap<String, String> = mutableMapOf()
    private val prefs by lazy { getSharedPreferences("kamou", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if (prefs.getBoolean("dark_mode", false)) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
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
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(18))
        }

        content.addView(buildHomeShowcase())
        content.addView(buildServiceGrid())
        content.addView(buildJourneyCard())

        val profileCard = card()
        profileCard.addView(text("VOTRE PROFIL PROFESSIONNEL", 13f, GREEN, true))
        profileCard.addView(text("Préparez vos informations pour mieux cibler les offres. Vos données restent enregistrées sur cet appareil.", 14f, INK).apply {
            setPadding(0, dp(7), 0, dp(10))
        })
        profileCard.addView(actionButton("Créer / modifier mon profil", ::showProfileEditor, true))
        content.addView(profileCard)

        status = text("Connexion au serveur…", 14f, if (darkMode) 0xFFFFC477.toInt() else 0xFF80520F.toInt(), true).apply {
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (darkMode) 0xFF49391F.toInt() else 0xFFFFF1D9.toInt()); cornerRadius = dp(12).toFloat()
            }
        }
        content.addView(status, params().apply { bottomMargin = dp(16) })

        content.addView(text("QUE VOULEZ-VOUS FAIRE ?", 13f, MUTED, true).apply {
            setPadding(0, dp(2), 0, dp(10))
        })
        val firstRow = horizontalRow()
        firstRow.addView(actionButton("⌕  Trouver un emploi", ::showGuidedSearch, true), weighted())
        firstRow.addView(actionButton("✓  Vérifier une offre", ::showVerificationHelp), weighted().apply { leftMargin = dp(8) })
        content.addView(firstRow, params().apply { bottomMargin = dp(8) })
        val secondRow = horizontalRow()
        secondRow.addView(actionButton("♡  Mes favoris", {
            showFavoritesOnly = !showFavoritesOnly
            showTrackedOnly = false
            renderOpportunities()
        }), weighted())
        secondRow.addView(actionButton("▤  Mes candidatures", {
            showTrackedOnly = !showTrackedOnly
            showFavoritesOnly = false
            renderOpportunities()
        }), weighted().apply { leftMargin = dp(8) })
        content.addView(secondRow, params().apply { bottomMargin = dp(18) })

        val helpCard = card()
        helpCard.addView(text("BESOIN D'ÊTRE GUIDÉ ?", 13f, GREEN, true))
        helpCard.addView(text("Répondez à quelques questions simples. KAMOU VISION vous aide à trouver les offres qui correspondent à votre métier.", 14f, INK).apply {
            setPadding(0, dp(7), 0, dp(12))
        })
        helpCard.addView(actionButton("Commencer la recherche guidée", ::showGuidedSearch, true))
        content.addView(helpCard)

        val learningCard = card()
        learningCard.addView(text("APPRENDRE À MIGRER LÉGALEMENT", 13f, GREEN, true))
        learningCard.addView(text("Comprenez les voies légales, préparez votre projet et apprenez à reconnaître les arnaques avant de prendre une décision importante.", 14f, INK).apply {
            setPadding(0, dp(8), 0, dp(12))
        })
        learningCard.addView(actionButton("Ouvrir le centre d'information", ::showLearningCenter, true))
        learningCard.addView(actionButton("Tester mes connaissances", ::showMigrationQuiz))
        content.addView(learningCard)

        val skillsCard = card()
        skillsCard.addView(text("VALORISER MON EXPÉRIENCE", 13f, GREEN, true))
        skillsCard.addView(text("Présentez les métiers pratiqués, les tâches maîtrisées et les preuves que vous pouvez fournir. Aucun diplôme n'est présumé.", 14f, INK).apply {
            setPadding(0, dp(8), 0, dp(12))
        })
        skillsCard.addView(actionButton("Créer mon portfolio de compétences", ::showSkillsPortfolio, true))
        skillsCard.addView(actionButton("Voir mon savoir-faire enregistré", ::showSkillsPortfolioSummary))
        content.addView(skillsCard)

        val assistantCard = card()
        assistantCard.addView(text("PRÉPARER MON PROJET DE DÉPART", 13f, GREEN, true))
        assistantCard.addView(text("Un parcours simple pour préciser votre destination, votre objectif et les premières vérifications à effectuer.", 14f, INK).apply {
            setPadding(0, dp(8), 0, dp(12))
        })
        assistantCard.addView(actionButton("Lancer mon assistant de préparation", ::showDepartureAssistant, true))
        content.addView(assistantCard)

        val portalCard = card()
        portalCard.addView(text("CANDIDATER DEPUIS L'ÉTRANGER", 13f, GREEN, true))
        portalCard.addView(text("Portugal : le portail public IEFP propose des offres destinées aux candidats hors UE qui ne résident pas au Portugal. La sélection et le contrat restent nécessaires pour demander un visa.", 14f, INK).apply {
            setPadding(0, dp(8), 0, dp(12))
        })
        portalCard.addView(actionButton("Voir les offres officielles du Portugal", ::openOfficialPortugalPortal))
        content.addView(portalCard)

        val visaCard = card()
        visaCard.addView(text("VISAS ET DÉMARCHES PAR PAYS", 13f, GREEN, true))
        visaCard.addView(text("Comprenez les étapes officielles pour travailler légalement en Europe : autorisation de travail, visa, documents et démarches après l'arrivée.", 14f, INK).apply {
            setPadding(0, dp(8), 0, dp(12))
        })
        visaCard.addView(actionButton("Consulter les guides de visa", ::showVisaGuides, true))
        content.addView(visaCard)

        val heading = horizontalRow()
        heading.addView(text("OPPORTUNITÉS D'EMPLOI", 16f, NAVY, true), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(actionButton("Actualiser", ::refresh), params(dp(112), dp(48)))
        content.addView(heading, params().apply { topMargin = dp(6); bottomMargin = dp(10) })

        val searchRow = horizontalRow()
        searchField = EditText(this).apply {
            hint = "Métier, pays ou entreprise"
            textSize = 16f
            setSingleLine(true)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(SURFACE); cornerRadius = dp(12).toFloat()
                setStroke(dp(1), BORDER)
            }
            contentDescription = "Rechercher un métier, un pays ou une entreprise"
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderOpportunities() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        searchRow.addView(searchField, LinearLayout.LayoutParams(0, dp(54), 1f))
        searchRow.addView(actionButton("🎙", ::startVoiceSearch).apply {
            contentDescription = "Rechercher en parlant"
        }, params(dp(58), dp(54)).apply { leftMargin = dp(8) })
        content.addView(searchRow, params().apply { bottomMargin = dp(12) })

        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(results)
        content.addView(text("Les annonces affichées doivent être vérifiées. Une offre ne garantit ni embauche ni visa. Ne payez jamais pour obtenir un emploi.", 12f, MUTED).apply {
            setPadding(0, dp(14), 0, dp(18))
        })

        scroll.addView(content)
        root.addView(buildTopBar(), params())
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private inner class BrandMarkView(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat(); val h = height.toFloat()
            p.color = 0xFFFFD477.toInt()
            canvas.drawCircle(w/2f, h/2f, minOf(w,h)*0.48f, p)
            p.color = 0xFF12313A.toInt()
            canvas.drawCircle(w/2f, h/2f, minOf(w,h)*0.39f, p)
            p.color = 0xFFFFD477.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = dp(2).toFloat()
            canvas.drawCircle(w/2f, h/2f, minOf(w,h)*0.27f, p)
            canvas.drawOval(w*0.34f,h*0.23f,w*0.66f,h*0.77f,p)
            canvas.drawLine(w*0.24f,h*0.5f,w*0.76f,h*0.5f,p)
            p.style = Paint.Style.FILL
            val route = Path().apply {
                moveTo(w*0.28f,h*0.64f); cubicTo(w*0.4f,h*0.47f,w*0.57f,h*0.7f,w*0.72f,h*0.34f)
            }
            p.strokeWidth = dp(2).toFloat(); p.style = Paint.Style.STROKE
            canvas.drawPath(route,p); p.style = Paint.Style.FILL
            canvas.drawCircle(w*0.72f,h*0.34f,dp(3).toFloat(),p)
        }
    }

    private inner class MissionIllustrationView(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private fun color(c: Long) { p.color = c.toInt(); p.style = Paint.Style.FILL }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat(); val h = height.toFloat()
            val sky = android.graphics.LinearGradient(0f,0f,0f,h,0xFF6EA5A0.toInt(),0xFFDAE8D5.toInt(),android.graphics.Shader.TileMode.CLAMP)
            p.shader = sky
            canvas.drawRoundRect(RectF(0f,0f,w,h),dp(17).toFloat(),dp(17).toFloat(),p)
            p.shader = null

            // Beach and calm sea with a traditional pirogue.
            color(0xFF3D9BA1); canvas.drawRect(0f,h*0.62f,w,h,p)
            color(0xFFE7C99A); canvas.drawRect(0f,h*0.78f,w,h,p)
            p.color = 0xFF2A4145.toInt()
            val boat = Path().apply { moveTo(w*.07f,h*.69f); lineTo(w*.28f,h*.69f); lineTo(w*.245f,h*.735f); lineTo(w*.105f,h*.735f); close() }
            canvas.drawPath(boat,p)
            p.color = 0xFFFFD477.toInt(); canvas.drawLine(w*.17f,h*.68f,w*.17f,h*.49f,p)
            val sail = Path().apply { moveTo(w*.175f,h*.5f); lineTo(w*.175f,h*.65f); lineTo(w*.25f,h*.63f); close() }
            canvas.drawPath(sail,p)

            // City skyline and small flags.
            color(0xFF466A70); canvas.drawRoundRect(w*.36f,h*.27f,w*.47f,h*.66f,dp(3).toFloat(),dp(3).toFloat(),p)
            color(0xFF668A86); canvas.drawRoundRect(w*.48f,h*.38f,w*.58f,h*.66f,dp(3).toFloat(),dp(3).toFloat(),p)
            color(0xFF35575E); canvas.drawRoundRect(w*.59f,h*.19f,w*.7f,h*.66f,dp(3).toFloat(),dp(3).toFloat(),p)
            color(0xFF789B91); canvas.drawRoundRect(w*.72f,h*.34f,w*.82f,h*.66f,dp(3).toFloat(),dp(3).toFloat(),p)
            p.color = 0xFFE8E5D4.toInt()
            for (x in listOf(.385f,.415f,.445f,.505f,.535f,.615f,.645f,.675f,.745f,.775f)) {
                canvas.drawRect(w*x,h*.3f,w*(x+.012f),h*.34f,p)
                canvas.drawRect(w*x,h*.41f,w*(x+.012f),h*.45f,p)
            }
            p.color = 0xFFFFD477.toInt(); canvas.drawLine(w*.64f,h*.19f,w*.64f,h*.08f,p)
            color(0xFF3B78A0); canvas.drawRect(w*.64f,h*.085f,w*.69f,h*.12f,p)

            // Construction crane and building.
            color(0xFFB8C9C0); canvas.drawRect(w*.85f,h*.42f,w*.96f,h*.69f,p)
            p.color = 0xFFFFD477.toInt(); p.strokeWidth = dp(2).toFloat()
            canvas.drawLine(w*.89f,h*.42f,w*.89f,h*.13f,p)
            canvas.drawLine(w*.78f,h*.16f,w*.98f,h*.16f,p)
            canvas.drawLine(w*.79f,h*.16f,w*.83f,h*.2f,p)
            canvas.drawLine(w*.94f,h*.16f,w*.94f,h*.32f,p)

            // Agricultural rows in the foreground.
            color(0xFF477D52)
            val field = Path().apply { moveTo(0f,h*.8f); lineTo(w,h*.8f); lineTo(w,h); lineTo(0f,h); close() }
            canvas.drawPath(field,p)
            p.color = 0xFFB9D58B.toInt(); p.strokeWidth = dp(2).toFloat()
            for(i in 0..5) {
                val y=h*(.84f+i*.027f)
                canvas.drawLine(w*.42f,y,w*.98f,y-dp(5),p)
            }
            // Education and travel symbols: open book and flight path.
            p.color = 0xFFFFF2D2.toInt()
            val book = Path().apply {
                moveTo(w*.31f,h*.86f); quadTo(w*.25f,h*.82f,w*.2f,h*.86f); lineTo(w*.2f,h*.96f)
                quadTo(w*.26f,h*.92f,w*.31f,h*.97f); close()
            }
            canvas.drawPath(book,p)
            val book2 = Path().apply {
                moveTo(w*.31f,h*.86f); quadTo(w*.37f,h*.82f,w*.42f,h*.86f); lineTo(w*.42f,h*.96f)
                quadTo(w*.36f,h*.92f,w*.31f,h*.97f); close()
            }
            canvas.drawPath(book2,p)
            p.color = 0xFF245B64.toInt(); p.strokeWidth = dp(1).toFloat()
            canvas.drawLine(w*.31f,h*.87f,w*.31f,h*.96f,p)
            p.color = 0xFFFFFFFF.toInt(); p.strokeWidth = dp(2).toFloat()
            val route=Path().apply { moveTo(w*.08f,h*.35f); quadTo(w*.22f,h*.12f,w*.38f,h*.22f) }
            canvas.drawPath(route,p)
            p.style=Paint.Style.FILL
            canvas.drawCircle(w*.08f,h*.35f,dp(3).toFloat(),p)
            canvas.drawCircle(w*.38f,h*.22f,dp(3).toFloat(),p)
        }
    }

    private fun buildHomeShowcase(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF12313A.toInt(), 0xFF1B4B50.toInt(), 0xFF245B50.toInt())
            ).apply { cornerRadius = dp(24).toFloat() }
            layoutParams = params().apply { bottomMargin = dp(16) }
        }

        panel.addView(text("EMPLOI  •  MOBILITÉ  •  ÉDUCATION", 11f, 0xFFFFD477.toInt(), true))
        panel.addView(text("Il existe d'autres chemins.", 27f, 0xFFFFFFFF.toInt(), true).apply {
            setPadding(0, dp(9), 0, dp(5))
        })
        panel.addView(text(
            "Travail, agriculture, formation et voyage légal : découvrez des étapes concrètes pour construire votre avenir.",
            14f, 0xFFE5EFEC.toInt()
        ).apply { setPadding(0, 0, 0, dp(12)) })

        panel.addView(MissionIllustrationView(this).apply {
            contentDescription = "Illustration du voyage, des destinations, de la construction, de l'agriculture et de l'éducation"
            layoutParams = params(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)).apply {
                topMargin = dp(4)
                bottomMargin = dp(10)
            }
        })

        val explore = Button(this).apply {
            text = "Découvrir les voies légales"
            textSize = 15f
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            minHeight = dp(52)
            setTextColor(0xFF12313A.toInt())
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFFFFD477.toInt())
            contentDescription = "Découvrir les informations sur les voies légales"
            setOnClickListener { showLearningCenter() }
        }
        panel.addView(explore, params().apply { topMargin = dp(4) })
        panel.addView(text("La mer ne doit plus être le seul espoir.", 14f, 0xFFFFD477.toInt(), true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        })
        animateEntrance(panel, 0L)
        return panel
    }

    private fun buildServiceGrid(): LinearLayout {
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = params().apply { bottomMargin = dp(12) }
        }
        section.addView(text("EXPLOREZ KAMOU VISION", 13f, MUTED, true).apply {
            setPadding(dp(2), 0, 0, dp(9))
        })

        val rowOne = horizontalRow()
        val employment = featureTile("briefcase", "Emploi & métiers", "Offres et secteurs", ::showGuidedSearch)
        val agriculture = featureTile("leaf", "Agriculture", "Champs, fermes, serres") { showGuidedSearch(1) }
        rowOne.addView(employment, tileParams())
        rowOne.addView(agriculture, tileParams().apply { leftMargin = dp(9) })
        section.addView(rowOne, params().apply { bottomMargin = dp(9) })

        val rowTwo = horizontalRow()
        val education = featureTile("book", "Études & formation", "Apprendre un métier", ::showLearningCenter)
        val travel = featureTile("globe", "Voyage & visas", "Comprendre les démarches", ::showVisaGuides)
        rowTwo.addView(education, tileParams())
        rowTwo.addView(travel, tileParams().apply { leftMargin = dp(9) })
        section.addView(rowTwo, params().apply { bottomMargin = dp(9) })

        val rowThree = horizontalRow()
        val safety = featureTile("shield", "Offres vérifiées", "Repérer les arnaques", ::showVerificationHelp)
        val pathway = featureTile("route", "Mon parcours", "Être guidé étape par étape", ::showDepartureAssistant)
        rowThree.addView(safety, tileParams())
        rowThree.addView(pathway, tileParams().apply { leftMargin = dp(9) })
        section.addView(rowThree)

        listOf(employment, agriculture, education, travel, safety, pathway).forEachIndexed { index, view ->
            animateEntrance(view, 70L + index * 55L)
        }
        return section
    }

    private fun tileParams() = LinearLayout.LayoutParams(0, dp(116), 1f)


    private inner class FeatureIconView(context: Context, private val iconName: String) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            paint.color = if (darkMode) 0xFFFFD477.toInt() else 0xFF176B62.toInt()
            val save = canvas.save()
            val scale = minOf(width, height) / 36f
            canvas.translate((width - 36f * scale) / 2f, (height - 36f * scale) / 2f)
            canvas.scale(scale, scale)
            when (iconName) {
                "briefcase" -> {
                    canvas.drawRoundRect(RectF(5f, 12f, 31f, 29f), 3f, 3f, paint)
                    canvas.drawRoundRect(RectF(12f, 7f, 24f, 14f), 2f, 2f, paint)
                    canvas.drawLine(5f, 19f, 31f, 19f, paint)
                }
                "leaf" -> {
                    val leaf = Path().apply { moveTo(7f, 27f); cubicTo(7f, 8f, 22f, 4f, 30f, 7f); cubicTo(30f, 23f, 20f, 31f, 7f, 27f); close() }
                    canvas.drawPath(leaf, paint)
                    canvas.drawLine(8f, 28f, 24f, 12f, paint)
                }
                "book" -> {
                    val left = Path().apply { moveTo(18f, 10f); cubicTo(13f, 7f, 8f, 8f, 5f, 11f); lineTo(5f, 28f); cubicTo(10f, 25f, 14f, 26f, 18f, 29f); close() }
                    val right = Path().apply { moveTo(18f, 10f); cubicTo(23f, 7f, 28f, 8f, 31f, 11f); lineTo(31f, 28f); cubicTo(26f, 25f, 22f, 26f, 18f, 29f); close() }
                    canvas.drawPath(left, paint); canvas.drawPath(right, paint)
                    canvas.drawLine(18f, 10f, 18f, 29f, paint)
                }
                "globe" -> {
                    canvas.drawCircle(18f, 18f, 13f, paint)
                    canvas.drawOval(RectF(12f, 5f, 24f, 31f), paint)
                    canvas.drawLine(6f, 18f, 30f, 18f, paint)
                }
                "shield" -> {
                    val shield = Path().apply { moveTo(18f, 4f); lineTo(29f, 8f); lineTo(28f, 20f); cubicTo(27f, 26f, 22f, 30f, 18f, 32f); cubicTo(14f, 30f, 9f, 26f, 8f, 20f); lineTo(7f, 8f); close() }
                    canvas.drawPath(shield, paint)
                    canvas.drawLine(12f, 18f, 16f, 22f, paint)
                    canvas.drawLine(16f, 22f, 24f, 14f, paint)
                }
                else -> {
                    val route = Path().apply { moveTo(8f, 27f); cubicTo(5f, 17f, 14f, 14f, 18f, 18f); cubicTo(23f, 24f, 30f, 20f, 28f, 9f) }
                    canvas.drawPath(route, paint)
                    canvas.drawCircle(8f, 27f, 3f, paint)
                    canvas.drawCircle(28f, 9f, 3f, paint)
                }
            }
            canvas.restoreToCount(save)
        }
    }

    private fun featureTile(
        iconName: String,
        title: String,
        subtitle: String,
        action: () -> Unit
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), dp(11), dp(10), dp(11))

        val tileShape = android.graphics.drawable.GradientDrawable().apply {
            setColor(SURFACE)
            cornerRadius = dp(17).toFloat()
            setStroke(dp(1), BORDER)
        }
        background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(
                if (darkMode) 0x33FFFFFF else 0x18000000
            ),
            tileShape,
            null
        )

        isClickable = true
        isFocusable = true
        minimumHeight = dp(116)
        accessibilityClassName = Button::class.java.name
        contentDescription = "$title. $subtitle. Ouvrir cette rubrique."
        setOnClickListener { action() }

        addView(FeatureIconView(this@MainActivity, iconName).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
            bottomMargin = dp(5)
        })
        addView(text(title, 14f, INK, true).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        addView(text(subtitle, 11f, MUTED).apply {
            setPadding(0, dp(3), 0, 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
    }

    private fun animateEntrance(view: View, delayMs: Long) {
        // Respect Android's system animation setting (including "Remove animations").
        // The content remains fully visible and usable when motion is disabled.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            view.alpha = 1f
            view.translationY = 0f
            return
        }

        view.alpha = 0f
        view.translationY = dp(12).toFloat()
        view.post {
            if (!view.isAttachedToWindow) {
                view.alpha = 1f
                view.translationY = 0f
                return@post
            }
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(320L)
                .start()
        }
    }

    private fun buildTopBar(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(18), dp(10), dp(14), dp(10))
        setBackgroundColor(NAVY)
        val brand = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(BrandMarkView(this@MainActivity), LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                rightMargin = dp(10)
            })
            val brandText = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text("KAMOU VISION", 19f, 0xFFFFFFFF.toInt(), true))
                addView(text("EMPLOI • MOBILITÉ • AVENIR", 10f, 0xFFD5AD62.toInt(), true))
            }
            addView(brandText)
        }
        addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        val menuButton = Button(this@MainActivity).apply {
            text = "☰"
            textSize = 25f
            isAllCaps = false
            contentDescription = "Ouvrir le menu principal"
            setTextColor(0xFFFFFFFF.toInt())
            backgroundTintList = android.content.res.ColorStateList.valueOf(NAVY)
            minWidth = dp(52)
            minHeight = dp(50)
            setOnClickListener { showMainMenu(this) }
        }
        addView(menuButton)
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


    private fun portfolioExamplesForTrade(trade: String): Pair<String, String> {
        val value = trade.lowercase(java.util.Locale.ROOT)
        return when {
            listOf("maçon", "coffreur", "ferrailleur", "bâtiment", "construction", "chantier").any { value.contains(it) } ->
                "Exemples : monter des murs, coffrer, ferrailler, couler du béton, lire un plan, faire des finitions." to
                    "Exemples : truelle, niveau, bétonnière, matériel de coffrage, outils de ferraillage, équipements de protection."
            listOf("agric", "ferme", "élevage", "jardin", "maraîch").any { value.contains(it) } ->
                "Exemples : semer, planter, irriguer, récolter, trier, nourrir les animaux, nettoyer les installations." to
                    "Exemples : outils agricoles, système d'irrigation, tracteur ou engins (si réellement utilisés), matériel d'élevage."
            listOf("usine", "production", "industrie", "emballage", "conditionnement").any { value.contains(it) } ->
                "Exemples : alimenter une ligne, assembler, contrôler la qualité, emballer, étiqueter, respecter une cadence." to
                    "Exemples : outils d'assemblage, appareils de mesure, machines de production (préciser lesquelles), scanner."
            listOf("cuisine", "restaurant", "hôtel", "hôtellerie", "serveur", "pâtiss").any { value.contains(it) } ->
                "Exemples : préparer les ingrédients, cuisiner, dresser, servir, accueillir, nettoyer et appliquer les règles d'hygiène." to
                    "Exemples : couteaux professionnels, four, matériel de cuisson, caisse, équipement de service."
            listOf("nettoyage", "propreté", "entretien", "ménage").any { value.contains(it) } ->
                "Exemples : nettoyer les sols, sanitaires et vitres, désinfecter, trier les déchets, entretenir les locaux." to
                    "Exemples : aspirateur, autolaveuse, nettoyeur haute pression, produits et équipements de protection."
            listOf("transport", "chauffeur", "logistique", "magasinier", "entrepôt", "livraison").any { value.contains(it) } ->
                "Exemples : réceptionner, stocker, préparer des commandes, charger, livrer, inventorier, suivre des colis." to
                    "Exemples : transpalette, chariot élévateur (si habilité), scanner, logiciel de stock, véhicule (permis requis selon le poste)."
            listOf("pêche", "marin", "poisson").any { value.contains(it) } ->
                "Exemples : préparer le matériel, participer aux opérations de pêche, trier, conserver et manutentionner les produits." to
                    "Exemples : filets, cordages, matériel de tri et de conservation, équipements de sécurité maritime."
            listOf("vente", "commerce", "accueil", "client", "service").any { value.contains(it) } ->
                "Exemples : accueillir, conseiller, présenter les produits, encaisser, ranger, gérer les demandes des clients." to
                    "Exemples : caisse, terminal de paiement, téléphone, ordinateur, outils de gestion (si utilisés)."
            else ->
                "Décrivez des tâches précises que vous avez déjà réalisées, avec des exemples concrets." to
                    "Indiquez les outils, machines et équipements que vous savez réellement utiliser."
        }
    }

    private fun showSkillsPortfolio() {
        val fields = listOf(
            "trade" to "Métier réellement pratiqué",
            "years" to "Années d'expérience (nombre)",
            "tasks" to "Tâches que je sais réellement effectuer",
            "tools" to "Outils, machines et équipements maîtrisés",
            "sectors" to "Types de chantiers ou secteurs connus",
            "evidence" to "Preuves disponibles (attestations, photos, références, certificats…)",
            "reference" to "Référence professionnelle (nom/fonction, facultatif)",
            "languages" to "Langues parlées et niveau réel (comprendre, parler, lire, écrire)",
            "digital" to "Compétences numériques (téléphone, e-mail, ordinateur, logiciels, outils numériques)",
            "safety" to "Sécurité, hygiène et prévention (consignes, équipements de protection, gestes sûrs)",
            "teamwork" to "Compétences de travail (équipe, autonomie, organisation, ponctualité) — donnez des exemples",
            "licenses" to "Permis, autorisations et habilitations réellement détenus (précisez le pays et la validité)",
            "training" to "Formations suivies et apprentissages pratiques (avec ou sans diplôme)",
            "availability" to "Disponibilité, horaires et mobilité géographique",
            "other_skills" to "Autres compétences utiles pour travailler dans un autre secteur"
        )
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        val editors = linkedMapOf<String, EditText>()
        fields.forEach { (key, hint) ->
            val editor = EditText(this).apply {
                val examples = portfolioExamplesForTrade(prefs.getString("portfolio_trade", "") ?: "")
                this.hint = when (key) {
                    "tasks" -> examples.first
                    "tools" -> examples.second
                    else -> hint
                }
                textSize = 15f
                setText(prefs.getString("portfolio_$key", ""))
                val multiLine = key in setOf(
                    "tasks", "tools", "sectors", "evidence", "languages", "digital", "safety",
                    "teamwork", "licenses", "training", "availability", "other_skills"
                )
                setSingleLine(!multiLine && key != "years")
                inputType = when {
                    key == "years" -> android.text.InputType.TYPE_CLASS_NUMBER
                    multiLine -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    else -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                }
                minLines = if (multiLine) 2 else 1
                gravity = if (minLines > 1) Gravity.TOP else Gravity.CENTER_VERTICAL
                contentDescription = hint
            }
            editors[key] = editor
            panel.addView(editor, params().apply { bottomMargin = dp(7) })
        }
        editors["trade"]?.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val examples = portfolioExamplesForTrade(s?.toString().orEmpty())
                editors["tasks"]?.hint = examples.first
                editors["tools"]?.hint = examples.second
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        val scroll = ScrollView(this).apply { addView(panel) }
        AlertDialog.Builder(this)
            .setTitle("Mon savoir-faire professionnel")
            .setMessage("Décrivez uniquement ce que vous avez réellement fait. Ces informations sont déclarées par vous et ne sont pas certifiées par KAMOU VISION.")
            .setView(scroll)
            .setNeutralButton("Voir le résumé") { _, _ -> showSkillsPortfolioSummary() }
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer") { _, _ ->
                val editor = prefs.edit()
                editors.forEach { (key, field) ->
                    editor.putString("portfolio_$key", field.text.toString().trim())
                }
                editor.putBoolean("portfolio_self_declared", true)
                editor.apply()
                Toast.makeText(this, "Votre portfolio a été enregistré sur cet appareil.", Toast.LENGTH_LONG).show()
            }
            .show()
    }

    private fun showSkillsPortfolioSummary() {
        val labels = listOf(
            "trade" to "Métier",
            "years" to "Expérience déclarée (années)",
            "tasks" to "Tâches maîtrisées",
            "tools" to "Outils et équipements",
            "sectors" to "Chantiers et secteurs",
            "evidence" to "Preuves disponibles",
            "reference" to "Référence professionnelle",
            "languages" to "Langues et niveaux déclarés",
            "digital" to "Compétences numériques",
            "safety" to "Sécurité et hygiène",
            "teamwork" to "Compétences de travail et exemples",
            "licenses" to "Permis et habilitations",
            "training" to "Formations et apprentissages",
            "availability" to "Disponibilité et mobilité",
            "other_skills" to "Autres compétences"
        )
        val details = labels.mapNotNull { (key, label) ->
            prefs.getString("portfolio_$key", "")?.takeIf { it.isNotBlank() }?.let { "$label :\n$it" }
        }
        val separator = System.lineSeparator()
        val message = if (details.isEmpty()) {
            "Votre portfolio est encore vide. Ajoutez votre métier, vos tâches et les preuves que vous pouvez présenter."
        } else {
            "PORTFOLIO PROFESSIONNEL" + separator + details.joinToString(separator + separator) +
                separator + separator + "STATUT : informations déclarées par l'utilisateur, non vérifiées par KAMOU VISION."
        }
        AlertDialog.Builder(this)
            .setTitle("Mon portfolio de compétences")
            .setMessage(message)
            .setPositiveButton("Copier le résumé") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Portfolio professionnel", message))
                Toast.makeText(this, "Résumé copié. Vérifiez-le avant de l'envoyer.", Toast.LENGTH_LONG).show()
            }
            .setNeutralButton("Partager") { _, _ ->
                val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_SUBJECT, "Mon portfolio professionnel")
                    putExtra(android.content.Intent.EXTRA_TEXT, message)
                }
                startActivity(android.content.Intent.createChooser(shareIntent, "Partager mon portfolio"))
            }
            .setNegativeButton("Modifier") { _, _ -> showSkillsPortfolio() }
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

    private fun showGuidedSearch(initialJobIndex: Int? = null) {
        val jobs = arrayOf("Bâtiment / maçonnerie", "Agriculture / élevage", "Usine / production", "Hôtellerie / restauration", "Nettoyage", "Transport / logistique", "Pêche / travail manuel", "Services / manutention", "Formation / apprentissage", "Tous les métiers")
        val jobDialog = AlertDialog.Builder(this)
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

        // The Agriculture shortcut opens directly on the agriculture pathway.
        initialJobIndex?.takeIf { it in jobs.indices }?.let { index ->
            jobDialog.listView.post {
                val list = jobDialog.listView
                if (jobDialog.isShowing && index < list.count) {
                    list.performItemClick(
                        list.getChildAt(index),
                        index,
                        list.adapter.getItemId(index)
                    )
                }
            }
        }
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
                val previousDestination = prefs.getString("assistant_destination", "").orEmpty()
                val previousObjective = prefs.getString("assistant_objective", "").orEmpty()
                val projectChanged = previousDestination != destination || previousObjective != objective
                val projectEditor = prefs.edit()
                    .putString("assistant_destination", destination)
                    .putString("assistant_objective", objective)
                if (projectChanged) {
                    (0 until 5).forEach { projectEditor.remove("journey_step_$it") }
                }
                projectEditor.apply()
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

    private fun journeyStepsFor(objective: String): Array<String> {
        return when {
            objective.contains("emploi salarié", ignoreCase = true) -> arrayOf(
                "Préciser le métier recherché, les compétences pratiques et les pays possibles",
                "Vérifier les règles officielles d'embauche d'un candidat résidant à l'étranger",
                "Identifier un employeur réel et confirmer qu'il accepte les candidatures depuis l'étranger",
                "Préparer un CV exact, les références et les preuves d'expérience demandées pour ce métier",
                "Confirmer le contrat, l'autorisation de travail, le visa, les frais et les délais auprès des autorités"
            )
            objective.contains("saisonnier", ignoreCase = true) -> arrayOf(
                "Identifier les secteurs et les périodes de travail saisonnier autorisés",
                "Vérifier le programme officiel, les quotas éventuels et les dates de candidature",
                "Contrôler l'employeur, le contrat, le salaire, le logement et les conditions de transport",
                "Préparer les documents exigés et les preuves d'expérience utiles",
                "Confirmer l'autorisation et le visa saisonnier auprès des autorités compétentes avant le départ"
            )
            objective.contains("études", ignoreCase = true) -> arrayOf(
                "Choisir une formation et vérifier que l'établissement est officiellement reconnu",
                "Confirmer les conditions d'admission, les dates et les frais directement auprès de l'établissement",
                "Établir un budget réaliste et vérifier les ressources exigées pour le séjour",
                "Préparer les justificatifs scolaires, linguistiques, d'assurance et autres pièces demandées",
                "Vérifier le visa étudiant, les règles de séjour et les limites éventuelles du travail étudiant"
            )
            objective.contains("formation", ignoreCase = true) || objective.contains("apprentissage", ignoreCase = true) -> arrayOf(
                "Choisir un métier et une formation adaptée à son niveau et à son expérience",
                "Vérifier la reconnaissance de l'organisme et la validité du programme dans le pays",
                "Confirmer les conditions d'admission, la rémunération éventuelle et le financement",
                "Préparer les preuves de compétences et les documents réellement exigés",
                "Confirmer le statut de séjour, l'autorisation de formation et les droits au travail éventuels"
            )
            objective.contains("familial", ignoreCase = true) -> arrayOf(
                "Identifier le lien familial et vérifier qu'il ouvre droit à cette procédure dans le pays",
                "Consulter les conditions officielles concernant le statut du proche et le regroupement",
                "Vérifier les conditions de ressources, logement, durée de séjour et autres critères applicables",
                "Préparer uniquement les actes et justificatifs authentiques demandés par l'autorité",
                "Confirmer la procédure, les rendez-vous, les frais et les délais auprès du consulat ou service compétent"
            )
            objective.contains("entreprendre", ignoreCase = true) || objective.contains("activité", ignoreCase = true) -> arrayOf(
                "Définir l'activité, les clients visés et un plan d'affaires réaliste",
                "Vérifier si le pays propose un statut de séjour permettant cette activité",
                "Confirmer les conditions de capital, de financement et de qualification lorsqu'elles existent",
                "Vérifier les règles d'immatriculation, fiscalité, assurance et autorisations professionnelles",
                "Confirmer la procédure de visa et de séjour avant tout investissement important"
            )
            else -> arrayOf(
                "Définir son objectif et le pays de destination",
                "Comparer les voies légales possibles pour sa nationalité et sa résidence",
                "Consulter les portails officiels et noter les conditions exactes",
                "Préparer les preuves et documents correspondant à la voie retenue",
                "Confirmer les autorisations, les frais et les conditions avant tout engagement"
            )
        }
    }

    private fun buildJourneyCard(): LinearLayout {
        val destination = prefs.getString("assistant_destination", "").orEmpty()
        val objective = prefs.getString("assistant_objective", "").orEmpty()
        val steps = journeyStepsFor(objective)
        val completed = steps.indices.count { prefs.getBoolean("journey_step_$it", false) }
        val nextStep = steps.indices.firstOrNull { !prefs.getBoolean("journey_step_$it", false) }
        val panel = card()
        panel.addView(text("MON PARCOURS", 13f, GREEN, true))
        if (destination.isBlank() || objective.isBlank()) {
            panel.addView(text(
                "Un projet clair commence par quelques étapes simples. KAMOU VISION vous aide à avancer sans brûler les étapes.",
                14f, INK
            ).apply { setPadding(0, dp(7), 0, dp(10)) })
            panel.addView(actionButton("Construire mon parcours", ::showDepartureAssistant, true))
        } else {
            panel.addView(text("$objective · $destination", 17f, INK, true).apply {
                setPadding(0, dp(7), 0, dp(4))
            })
            panel.addView(text("$completed étape(s) sur ${steps.size} validée(s)", 13f, MUTED).apply {
                setPadding(0, 0, 0, dp(8))
            })
            val progress = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = steps.size
                this.progress = completed
                progressTintList = android.content.res.ColorStateList.valueOf(GREEN)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(BORDER)
            }
            panel.addView(progress, params().apply {
                height = dp(7)
                bottomMargin = dp(8)
            })
            val nextLabel = nextStep?.let { "Prochaine étape : ${steps[it]}" }
                ?: "Toutes les étapes de cette liste sont cochées. Vérifiez que les informations sont toujours à jour."
            panel.addView(text(nextLabel, 13f, MUTED).apply {
                setPadding(0, 0, 0, dp(10))
            })
            panel.addView(actionButton("Reprendre mes étapes", ::showJourneyChecklist, true))
            panel.addView(actionButton("Modifier mon projet", ::showDepartureAssistant).apply {
                minHeight = dp(48)
            })
        }
        return panel
    }

    private fun showJourneyChecklist() {
        val destination = prefs.getString("assistant_destination", "").orEmpty()
        val objective = prefs.getString("assistant_objective", "").orEmpty()
        if (destination.isBlank() || objective.isBlank()) {
            showDepartureAssistant()
            return
        }
        val steps = journeyStepsFor(objective)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        val checks = steps.mapIndexed { index, label ->
            CheckBox(this).apply {
                text = label
                textSize = 14f
                setTextColor(INK)
                isChecked = prefs.getBoolean("journey_step_$index", false)
                setPadding(0, dp(7), 0, dp(7))
                contentDescription = "Étape ${index + 1} : $label"
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean("journey_step_$index", checked).apply()
                }
            }.also { panel.addView(it) }
        }
        val scroll = ScrollView(this).apply { addView(panel) }
        AlertDialog.Builder(this)
            .setTitle("Votre parcours · $destination")
            .setMessage("$objective\nCochez une étape uniquement lorsque vous l'avez réellement vérifiée ou terminée.")
            .setView(scroll)
            .setNegativeButton("Fermer", null)
            .setPositiveButton("Actualiser") { _, _ ->
                val done = checks.count { it.isChecked }
                Toast.makeText(this, "Progression enregistrée : $done/${steps.size} étapes.", Toast.LENGTH_LONG).show()
                recreate()
            }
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
                (selectedCountryFilter.isBlank() || selectedCountryFilter.split("|").any { country -> row.country.contains(country, ignoreCase = true) }) &&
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
            item.addView(text(statusText, 13f, if (row.status.contains("CONFIRM", true) && !row.status.contains("A_VERIFIER", true)) GREEN else if (darkMode) 0xFFFFC477.toInt() else 0xFF8A570F.toInt(), true))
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
