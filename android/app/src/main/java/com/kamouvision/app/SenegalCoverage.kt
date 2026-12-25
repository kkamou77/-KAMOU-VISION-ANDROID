package com.kamouvision.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationListener
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import java.text.Normalizer
import java.util.Locale

/**
 * Base nationale de navigation administrative pour « Découvrir ensemble ».
 * La liste des communes/villes sera chargée depuis une source officielle distante
 * afin d'éviter de présenter une liste locale partielle comme exhaustive.
 */
object SenegalCoverage {
    val regions: List<String> = listOf(
        "Dakar",
        "Diourbel",
        "Fatick",
        "Kaffrine",
        "Kaolack",
        "Kédougou",
        "Kolda",
        "Louga",
        "Matam",
        "Saint-Louis",
        "Sédhiou",
        "Tambacounda",
        "Thiès",
        "Ziguinchor"
    )

    fun normalize(value: String): String =
        Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
            .replace("\\p{Mn}+".toRegex(), "")
            .lowercase(Locale.ROOT)

    private val regionCodes = listOf(
        "DK", "DB", "FK", "KA", "KL", "KE", "KD",
        "LG", "MT", "SL", "SE", "TC", "TH", "ZG"
    )

    fun regionCode(name: String): String? {
        val index = regions.indexOfFirst { normalize(it) == normalize(name) }
        return regionCodes.getOrNull(index)
    }

    fun regionName(code: String): String {
        val index = regionCodes.indexOf(code.trim().uppercase(Locale.ROOT))
        return regions.getOrNull(index) ?: code
    }

    fun searchRegions(query: String): List<String> {
        val term = normalize(query)
        if (term.isBlank()) return regions
        return regions.filter { normalize(it).contains(term) }
    }
}

/**
 * Localisation du téléphone pour la recherche de proximité.
 *
 * L'ancienne version ne sollicitait qu'un seul fournisseur (réseau en priorité).
 * Si ce fournisseur était activé mais ne renvoyait aucun fix, le GPS matériel
 * n'était jamais essayé et l'interface pouvait rester bloquée sans réponse.
 *
 * Cette implémentation sollicite tous les fournisseurs disponibles, attend un
 * délai borné, compare les positions reçues et ne réutilise qu'une position
 * récente. Elle fonctionne sans Google Play Services.
 */
object SenegalLocation {
    private const val LOCATION_TIMEOUT_MS = 20_000L
    private const val FIX_SETTLE_MS = 1_000L
    private const val NETWORK_FALLBACK_DELAY_MS = 8_000L
    private const val MAX_LAST_KNOWN_AGE_MS = 30L * 60L * 1000L

    fun hasPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    internal fun isFreshTimestamp(
        locationTimeMs: Long,
        nowMs: Long,
        maxAgeMs: Long = MAX_LAST_KNOWN_AGE_MS
    ): Boolean {
        val age = nowMs - locationTimeMs
        return age in 0..maxAgeMs
    }

    internal fun selectProviders(enabledProviders: List<String>, finePermission: Boolean): List<String> =
        enabledProviders
            .filter { it == LocationManager.NETWORK_PROVIDER || (finePermission && it == LocationManager.GPS_PROVIDER) }
            .distinct()
            .sortedBy { if (it == LocationManager.GPS_PROVIDER) 0 else 1 }

    private fun isBetter(candidate: Location, current: Location?): Boolean {
        if (current == null) return true
        val timeDelta = candidate.time - current.time
        if (timeDelta > 120_000L) return true
        if (timeDelta < -120_000L) return false
        return candidate.accuracy < current.accuracy
    }

    fun requestCurrent(context: Context, callback: (Location?) -> Unit) {
        if (!hasPermission(context)) {
            callback(null)
            return
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            callback(null)
            return
        }

        val mainHandler = android.os.Handler(Looper.getMainLooper())
        val completed = java.util.concurrent.atomic.AtomicBoolean(false)
        val listeners = mutableListOf<LocationListener>()
        val cancellationSignals = mutableListOf<android.os.CancellationSignal>()
        var bestFix: Location? = null

        fun finish(location: Location?) {
            if (!completed.compareAndSet(false, true)) return
            mainHandler.removeCallbacksAndMessages(null)
            listeners.forEach { listener ->
                try { manager.removeUpdates(listener) } catch (_: Exception) {}
            }
            cancellationSignals.forEach { signal ->
                try { signal.cancel() } catch (_: Exception) {}
            }
            callback(location)
        }

        val settleFix = Runnable { finish(bestFix ?: lastKnown(context)) }
        val networkFallback = Runnable { finish(bestFix ?: lastKnown(context)) }
        val timeout = Runnable { finish(bestFix ?: lastKnown(context)) }

        val finePermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val providers = try {
            selectProviders(manager.getProviders(true), finePermission)
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        if (providers.isEmpty()) {
            finish(lastKnown(context))
            return
        }

        mainHandler.postDelayed(timeout, LOCATION_TIMEOUT_MS)
        val gpsProviderAvailable = LocationManager.GPS_PROVIDER in providers

        fun acceptFix(provider: String, location: Location?) {
            if (completed.get() || location == null) return
            if (isBetter(location, bestFix)) bestFix = location
            if (provider == LocationManager.GPS_PROVIDER) {
                // Le GPS matériel est prioritaire : laisse une seconde pour
                // comparer le fix reçu avec celui du réseau.
                mainHandler.removeCallbacks(networkFallback)
                mainHandler.removeCallbacks(settleFix)
                mainHandler.postDelayed(settleFix, FIX_SETTLE_MS)
            } else if (!gpsProviderAvailable) {
                // Aucun GPS matériel activé : le réseau est le seul recours.
                mainHandler.removeCallbacks(settleFix)
                mainHandler.postDelayed(settleFix, FIX_SETTLE_MS)
            } else {
                // Le réseau sert de secours, mais on laisse jusqu'à 8 s au
                // GPS matériel pour obtenir une position plus précise.
                mainHandler.removeCallbacks(networkFallback)
                mainHandler.postDelayed(networkFallback, NETWORK_FALLBACK_DELAY_MS)
            }
        }

        var requestedAnyProvider = false
        providers.forEach { provider ->
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val cancellation = android.os.CancellationSignal()
                    cancellationSignals += cancellation
                    manager.getCurrentLocation(provider, cancellation, context.mainExecutor) { location ->
                        acceptFix(provider, location)
                    }
                } else {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) = acceptFix(provider, location)
                        @Deprecated("Deprecated by Android")
                        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                    }
                    @Suppress("DEPRECATION")
                    manager.requestLocationUpdates(provider, 1_000L, 0f, listener, Looper.getMainLooper())
                    listeners += listener
                }
                requestedAnyProvider = true
            } catch (_: SecurityException) {
                // Un fournisseur peut être refusé (notamment en localisation approximative).
                // Continuer avec l'autre au lieu d'abandonner toute la demande GPS.
            } catch (_: IllegalArgumentException) {
                // Fournisseur indisponible sur certains appareils : essayer le suivant.
            } catch (_: Exception) {
                // Ne pas bloquer la recherche si un seul fournisseur Android échoue.
            }
        }
        if (!requestedAnyProvider) finish(bestFix ?: lastKnown(context))
    }

    fun isLocationEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                manager.isLocationEnabled
            } else {
                manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        return try {
            val now = System.currentTimeMillis()
            manager.getProviders(true).mapNotNull { provider ->
                try { manager.getLastKnownLocation(provider) }
                catch (_: SecurityException) { null }
            }.filter { location ->
                isFreshTimestamp(location.time, now) &&
                    location.latitude in -90.0..90.0 &&
                    location.longitude in -180.0..180.0
            }.maxWithOrNull(
                compareBy<Location> { it.time }.thenByDescending { it.accuracy }
            )
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
