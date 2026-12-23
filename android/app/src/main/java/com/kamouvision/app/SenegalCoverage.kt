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
 * Localisation ponctuelle, uniquement après action explicite du candidat.
 * Essaie les fournisseurs réseau et GPS, avec délai maximal et repli sur
 * la meilleure position récente connue. Aucun suivi en arrière-plan.
 */
object SenegalLocation {
    internal fun providerCandidates(networkEnabled: Boolean, gpsEnabled: Boolean): List<String> =
        buildList {
            if (networkEnabled) add(LocationManager.NETWORK_PROVIDER)
            if (gpsEnabled) add(LocationManager.GPS_PROVIDER)
        }

    private const val CURRENT_LOCATION_TIMEOUT_MS = 15_000L
    private const val MAX_LAST_KNOWN_AGE_MS = 6 * 60 * 60 * 1000L

    fun hasPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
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

        val providers = try {
            providerCandidates(
                networkEnabled = try { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) } catch (_: Exception) { false },
                gpsEnabled = try { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) } catch (_: Exception) { false }
            )
        } catch (_: Exception) {
            emptyList()
        }
        if (providers.isEmpty()) {
            callback(lastKnown(context))
            return
        }

        val handler = android.os.Handler(Looper.getMainLooper())
        val completed = java.util.concurrent.atomic.AtomicBoolean(false)
        val listenerRef = java.util.concurrent.atomic.AtomicReference<LocationListener?>()
        val cancellationSignals = java.util.Collections.synchronizedList(
            mutableListOf<android.os.CancellationSignal>()
        )
        val finish: (Location?) -> Unit = { location ->
            if (completed.compareAndSet(false, true)) {
                handler.removeCallbacksAndMessages(null)
                cancellationSignals.forEach { runCatching { it.cancel() } }
                listenerRef.getAndSet(null)?.let { listener ->
                    runCatching { manager.removeUpdates(listener) }
                }
                callback(location ?: lastKnown(context))
            }
        }
        handler.postDelayed({ finish(lastKnown(context)) }, CURRENT_LOCATION_TIMEOUT_MS)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pending = java.util.concurrent.atomic.AtomicInteger(providers.size)
            providers.forEach { provider ->
                val signal = android.os.CancellationSignal()
                cancellationSignals.add(signal)
                try {
                    manager.getCurrentLocation(provider, signal, context.mainExecutor) { location ->
                        if (location != null) {
                            finish(location)
                        } else if (pending.decrementAndGet() == 0) {
                            finish(lastKnown(context))
                        }
                    }
                } catch (_: SecurityException) {
                    if (pending.decrementAndGet() == 0) finish(lastKnown(context))
                } catch (_: Exception) {
                    if (pending.decrementAndGet() == 0) finish(lastKnown(context))
                }
            }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    finish(location)
                }
                @Deprecated("Deprecated by Android")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            listenerRef.set(listener)
            try {
                @Suppress("DEPRECATION")
                providers.forEach { provider ->
                    manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                }
            } catch (_: SecurityException) {
                finish(lastKnown(context))
            } catch (_: Exception) {
                finish(lastKnown(context))
            }
        }
    }

    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        return try {
            val providers = manager.getProviders(true)
            providers.mapNotNull { provider ->
                try { manager.getLastKnownLocation(provider) }
                catch (_: SecurityException) { null }
            }.maxByOrNull { it.time }?.takeIf { location ->
                val age = System.currentTimeMillis() - location.time
                age in 0..MAX_LAST_KNOWN_AGE_MS
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
