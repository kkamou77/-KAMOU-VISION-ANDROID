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
    private const val LOCATION_TIMEOUT_MS = 20_000L
    private const val MAX_LOCATION_AGE_MS = 2 * 60 * 1000L
    private const val MAX_ACCEPTABLE_ACCURACY_METERS = 5_000f
    private const val PREFERRED_ACCURACY_METERS = 100f

    fun hasPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    /** Pure checks kept separate so freshness and accuracy rules can be unit-tested. */
    internal fun isRecentLocationTimestamp(
        locationTimeMs: Long,
        nowMs: Long,
        maxAgeMs: Long = MAX_LOCATION_AGE_MS
    ): Boolean {
        val age = nowMs - locationTimeMs
        return maxAgeMs >= 0 && age in 0..maxAgeMs
    }

    internal fun isAcceptableAccuracy(accuracyMeters: Float, hasAccuracy: Boolean = true): Boolean =
        hasAccuracy && accuracyMeters.isFinite() &&
            accuracyMeters >= 1f && accuracyMeters <= MAX_ACCEPTABLE_ACCURACY_METERS

    private fun isUsableLocation(location: Location, nowMs: Long): Boolean =
        isRecentLocationTimestamp(location.time, nowMs) &&
            isAcceptableAccuracy(location.accuracy, location.hasAccuracy())

    /**
     * Gets one recent fix after an explicit user action.
     * All enabled non-passive providers are tried; the most accurate usable fix wins.
     * The operation completes once, after a maximum of 20 seconds. A cached fix is
     * accepted only when it is at most two minutes old and its accuracy is known.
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

        val providers = try {
            manager.getProviders(true)
                .filter { it != LocationManager.PASSIVE_PROVIDER }
                .distinct()
        } catch (_: Exception) {
            emptyList()
        }
        if (providers.isEmpty()) {
            callback(lastKnown(context))
            return
        }

        val handler = Handler(Looper.getMainLooper())
        val completed = AtomicBoolean(false)
        val pendingProviders = providers.toMutableSet()
        val cancellationSignals = mutableListOf<CancellationSignal>()
        val listeners = mutableListOf<LocationListener>()
        var bestLocation: Location? = null
        lateinit var timeout: Runnable

        fun finish() {
            if (!completed.compareAndSet(false, true)) return
            handler.removeCallbacks(timeout)
            cancellationSignals.forEach { signal ->
                try { signal.cancel() } catch (_: Exception) {}
            }
            listeners.forEach { listener ->
                try { manager.removeUpdates(listener) } catch (_: Exception) {}
            }
            val now = System.currentTimeMillis()
            val result = bestLocation?.takeIf { isUsableLocation(it, now) } ?: lastKnown(context)
            callback(result)
        }

        fun consider(location: Location?) {
            if (location == null || completed.get()) return
            val now = System.currentTimeMillis()
            if (!isUsableLocation(location, now)) return
            val currentBest = bestLocation
            if (currentBest == null ||
                location.accuracy < currentBest.accuracy ||
                (location.accuracy == currentBest.accuracy && location.time > currentBest.time)
            ) {
                bestLocation = location
            }
            if (location.accuracy <= PREFERRED_ACCURACY_METERS) finish()
        }

        fun providerFinished(provider: String) {
            pendingProviders.remove(provider)
            if (pendingProviders.isEmpty()) finish()
        }

        timeout = Runnable { finish() }
        handler.postDelayed(timeout, LOCATION_TIMEOUT_MS)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            providers.forEach { provider ->
                if (completed.get()) return@forEach
                try {
                    val signal = CancellationSignal()
                    cancellationSignals += signal
                    manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                        if (completed.get()) return@getCurrentLocation
                        consider(location)
                        providerFinished(provider)
                    }
                } catch (_: SecurityException) {
                    providerFinished(provider)
                } catch (_: Exception) {
                    providerFinished(provider)
                }
            }
        } else {
            providers.forEach { provider ->
                if (completed.get()) return@forEach
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (completed.get()) return
                        consider(location)
                        providerFinished(provider)
                    }

                    @Deprecated("Deprecated by Android")
                    override fun onStatusChanged(
                        providerName: String?,
                        status: Int,
                        extras: android.os.Bundle?
                    ) {}

                    override fun onProviderEnabled(providerName: String) {}

                    override fun onProviderDisabled(providerName: String) {
                        if (!completed.get()) providerFinished(provider)
                    }
                }
                listeners += listener
                try {
                    @Suppress("DEPRECATION")
                    manager.requestLocationUpdates(
                        provider, 0L, 0f, listener, Looper.getMainLooper()
                    )
                } catch (_: SecurityException) {
                    providerFinished(provider)
                } catch (_: Exception) {
                    providerFinished(provider)
                }
            }
            if (pendingProviders.isEmpty()) finish()
        }
    }

    /** Returns the best recent cached fix, never an unknown-accuracy or stale fix. */
    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        return try {
            val now = System.currentTimeMillis()
            manager.getProviders(true)
                .filter { it != LocationManager.PASSIVE_PROVIDER }
                .mapNotNull { provider ->
                    try { manager.getLastKnownLocation(provider) }
                    catch (_: SecurityException) { null }
                    catch (_: Exception) { null }
                }
                .filter { isUsableLocation(it, now) }
                .minWithOrNull(
                    compareBy<Location> { it.accuracy }.thenByDescending { it.time }
                )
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
