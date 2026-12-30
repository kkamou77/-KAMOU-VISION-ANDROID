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
 * Accès prudent à la dernière position connue.
 * L'écran appelant doit demander explicitement ACCESS_COARSE_LOCATION
 * ou ACCESS_FINE_LOCATION avant d'appeler lastKnown().
 */
object SenegalLocation {
    internal fun orderedProviders(hasFinePermission: Boolean, enabledProviders: Set<String>): List<String> {
        val preferred = if (hasFinePermission)
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        else listOf(LocationManager.NETWORK_PROVIDER)
        return preferred.filter { it in enabledProviders }
    }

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
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (!hasPermission(context) || manager == null) {
            callback(null)
            return
        }
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val enabledProviders = try { manager.getProviders(true).toSet() } catch (_: Exception) { emptySet() }
        val providers = orderedProviders(fine, enabledProviders)
        val handler = android.os.Handler(Looper.getMainLooper())
        var finished = false
        fun finish(location: Location?) {
            if (finished) return
            finished = true
            callback(location?.takeIf { isFreshLocation(it.time) } ?: lastKnown(context))
        }
        fun attempt(index: Int) {
            if (finished) return
            if (index >= providers.size) {
                finish(null)
                return
            }
            val provider = providers[index]
            var completed = false
            var listener: LocationListener? = null
            val signal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                android.os.CancellationSignal() else null
            lateinit var timeout: Runnable
            fun next(location: Location?) {
                if (completed || finished) return
                completed = true
                handler.removeCallbacks(timeout)
                signal?.cancel()
                listener?.let { try { manager.removeUpdates(it) } catch (_: Exception) {} }
                if (location != null) finish(location) else attempt(index + 1)
            }
            timeout = Runnable { next(null) }
            handler.postDelayed(timeout, if (provider == LocationManager.GPS_PROVIDER) 15_000L else 10_000L)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    manager.getCurrentLocation(provider, signal, context.mainExecutor) { next(it) }
                } else {
                    val activeListener = object : LocationListener {
                        override fun onLocationChanged(location: Location) { next(location) }
                        @Deprecated("Deprecated by Android")
                        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) { next(null) }
                    }
                    listener = activeListener
                    @Suppress("DEPRECATION")
                    manager.requestSingleUpdate(provider, activeListener, Looper.getMainLooper())
                }
            } catch (_: Exception) { next(null) }
        }
        attempt(0)
    }

    internal fun isFreshLocation(locationTimeMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val age = nowMillis - locationTimeMillis
        return age in 0..(2 * 60 * 1000L)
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
                isFreshLocation(location.time)
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
