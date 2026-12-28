package com.kamouvision.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationListener
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean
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
 * Accès prudent à la dernière position connue.
 * L'écran appelant doit demander explicitement ACCESS_COARSE_LOCATION
 * ou ACCESS_FINE_LOCATION avant d'appeler lastKnown().
 */
object SenegalLocation {
    private const val LOCATION_TIMEOUT_MS = 15_000L
    private const val MAX_LAST_KNOWN_AGE_MS = 30 * 60 * 1000L

    fun hasPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    /** Pure timestamp check, kept separate so freshness rules can be unit-tested. */
    internal fun isRecentLocationTimestamp(locationTimeMs: Long, nowMs: Long, maxAgeMs: Long = MAX_LAST_KNOWN_AGE_MS): Boolean {
        val age = nowMs - locationTimeMs
        return maxAgeMs >= 0 && age in 0..maxAgeMs
    }

    /**
     * Obtain one current fix only after an explicit user action.
     * Every path completes once, times out after 15 seconds, and falls back only
     * to a last-known fix no older than 30 minutes. No background updates are kept.
     */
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
        val provider = try {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
                .firstOrNull { manager.isProviderEnabled(it) }
        } catch (_: Exception) { null }
        if (provider == null) {
            callback(lastKnown(context))
            return
        }

        val handler = Handler(Looper.getMainLooper())
        val completed = AtomicBoolean(false)
        var cancellationSignal: CancellationSignal? = null
        var listener: LocationListener? = null
        lateinit var timeout: Runnable
        fun finish(location: Location?) {
            if (!completed.compareAndSet(false, true)) return
            handler.removeCallbacks(timeout)
            try { cancellationSignal?.cancel() } catch (_: Exception) {}
            try { listener?.let { manager.removeUpdates(it) } } catch (_: Exception) {}
            val now = System.currentTimeMillis()
            val fresh = location?.takeIf { isRecentLocationTimestamp(it.time, now) }
            callback(fresh ?: lastKnown(context))
        }
        timeout = Runnable { finish(null) }
        handler.postDelayed(timeout, LOCATION_TIMEOUT_MS)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val signal = CancellationSignal()
                cancellationSignal = signal
                manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                    finish(location)
                }
            } else {
                @Suppress("DEPRECATION")
                val singleListener = object : LocationListener {
                    override fun onLocationChanged(location: Location) = finish(location)
                    @Deprecated("Deprecated by Android")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) = finish(null)
                }
                listener = singleListener
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(provider, singleListener, Looper.getMainLooper())
            }
        } catch (_: SecurityException) {
            finish(null)
        } catch (_: Exception) {
            finish(null)
        }
    }

    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        return try {
            val now = System.currentTimeMillis()
            val providers = manager.getProviders(true)
            providers.mapNotNull { provider ->
                try { manager.getLastKnownLocation(provider) }
                catch (_: SecurityException) { null }
            }.maxByOrNull { it.time }?.takeIf { location ->
                isRecentLocationTimestamp(location.time, now)
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}


/** Configuration explicite du service local d'annonces employeurs.
 * Aucune adresse API publique ne doit être utilisée comme serveur employeur par défaut.
 */
object SenegalEmployerServiceConfig {
    fun configuredBase(savedBase: String?): String? {
        val value = savedBase?.trim().orEmpty()
        if (value.isBlank()) return null
        return Api.normalizeBase(value)
    }
}
