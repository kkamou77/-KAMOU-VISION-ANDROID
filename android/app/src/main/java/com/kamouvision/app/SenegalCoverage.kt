package com.kamouvision.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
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
    fun hasPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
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
                age in 0..(6 * 60 * 60 * 1000L)
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
