package com.kamouvision.app

import android.Manifest
import android.app.NotificationChannel
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("kamou", Context.MODE_PRIVATE)
        val base = (prefs.getString("api_base", MainActivity.DEFAULT_API_BASE) ?: MainActivity.DEFAULT_API_BASE).ifBlank { MainActivity.DEFAULT_API_BASE }
        if (base.isBlank()) return Result.success()
        return try {
            val fetchResult = withContext(Dispatchers.IO) {
                OpportunityRepository.fetchAndCacheWithFallback(
                    applicationContext, base, MainActivity.DEFAULT_API_BASE
                )
            }
            val feed = fetchResult.feed
            val seen = prefs.getStringSet("seen_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
            val fresh = mutableListOf<String>()
            val firstSync = !prefs.getBoolean("has_initial_sync", false)
            val residence = UserResidence(
                countryCode = prefs.getString("profile_country_code", "").orEmpty(),
                country = prefs.getString("profile_country", "").orEmpty(),
                region = prefs.getString("profile_region", "").orEmpty(),
                city = prefs.getString("profile_city", "").orEmpty(),
                commune = prefs.getString("profile_commune", "").orEmpty()
            )
            val hasResidence = listOf(
                residence.countryCode, residence.country, residence.region,
                residence.city, residence.commune
            ).any { it.isNotBlank() }
            for (item in feed.items) {
                val id = item.id
                if (id.isNotBlank() && !seen.contains(id)) {
                    val match = PublicationLocationMatcher.match(item, residence)
                    val locationEligible = !hasResidence || when (match) {
                        LocationMatchLevel.COMMUNE, LocationMatchLevel.CITY, LocationMatchLevel.REGION -> true
                        LocationMatchLevel.COUNTRY -> residence.region.isBlank() &&
                            residence.city.isBlank() && residence.commune.isBlank()
                        LocationMatchLevel.NONE -> false
                    }
                    if (!firstSync && locationEligible) fresh.add(item.title)
                    seen.add(id)
                }
            }
            prefs.edit().putStringSet("seen_ids", seen).putBoolean("has_initial_sync", true).apply()
            if (fresh.isNotEmpty()) notifyNew(fresh.size, fresh.first())
            Result.success()
        } catch (_: Exception) { Result.retry() }
    }

    private fun notifyNew(count: Int, title: String) {
        // Android 13+ exige l'autorisation runtime ; une permission refusée
        // ne doit ni faire échouer la synchronisation ni provoquer des retries.
        if (Build.VERSION.SDK_INT >= 33 &&
            applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = NotificationManagerCompat.from(applicationContext)
        if (!manager.areNotificationsEnabled()) return

        val systemManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            systemManager.createNotificationChannel(
                NotificationChannel("opportunities", "Opportunités KAMOU VISION", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }

        val openApp = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            4101,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, "opportunities")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("KAMOU VISION : $count nouvelle(s) opportunité(s)")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$title${if (count > 1) " et ${count - 1} autre(s)" else ""}"))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(4101, notification)
        } catch (_: SecurityException) {
            // L'utilisateur peut retirer l'autorisation pendant la synchronisation.
        }
    }
}
