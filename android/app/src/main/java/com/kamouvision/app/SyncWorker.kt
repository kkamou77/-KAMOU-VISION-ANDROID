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
            // Public member listings are polled independently; an unavailable marketplace
            // endpoint must not block institutional opportunity synchronization.
            val marketplacePayload = withContext(Dispatchers.IO) {
                runCatching { Api.getMarketplaceListings(base) }.getOrNull()
            }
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
            val interestTerms = prefs.getStringSet("profile_interest_terms", emptySet())?.toSet() ?: emptySet()
            val profileProfession = prefs.getString("profile_profession", "").orEmpty()
            val profileSkills = prefs.getString("profile_skills", "").orEmpty()
            val sourceBaselines = PublicationInterestMatcher.newSourceBaselines(feed.items, seen)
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
                    val notificationTypeEligible =
                        PublicationInterestMatcher.isNotificationTypeEligible(item)
                    val interestEligible = notificationTypeEligible &&
                        PublicationInterestMatcher.matches(item, interestTerms, profileProfession, profileSkills) &&
                        PublicationInterestMatcher.isWithinApplicationWindow(item)
                    val sourceBaseline = id.substringBefore(':') in sourceBaselines
                    if (!firstSync && !sourceBaseline && locationEligible && interestEligible) {
                        fresh.add(item.title)
                        seen.add(id)
                    } else if (firstSync || sourceBaseline || !notificationTypeEligible) {
                        // Évite les alertes historiques lors de l'activation d'une source et les actualités hors programme.
                        seen.add(id)
                    } else if (locationEligible && interestEligible) {
                        seen.add(id)
                    }
                }
            }

            val listingArray = marketplacePayload?.optJSONArray("items")
            if (listingArray != null) {
                for (index in 0 until listingArray.length()) {
                    val listing = listingArray.optJSONObject(index) ?: continue
                    val listingId = listing.optLong("id", -1L)
                    val title = listing.optString("title").trim()
                    if (listingId <= 0 || title.isBlank()) continue
                    val id = "member-marketplace-$listingId"
                    if (seen.contains(id)) continue
                    val publication = Opportunity(
                        id = id,
                        title = title,
                        employer = listing.optString("seller_name"),
                        country = listing.optString("country"),
                        status = "PUBLIÉE",
                        url = "",
                        location = listOf(
                            listing.optString("commune"),
                            listing.optString("city"),
                            listing.optString("region"),
                            listing.optString("country")
                        ).filter { it.isNotBlank() }.distinct().joinToString(", "),
                        countryCode = listing.optString("country_code"),
                        region = listing.optString("region"),
                        city = listing.optString("city"),
                        commune = listing.optString("commune"),
                        latitude = if (!listing.isNull("latitude")) listing.optDouble("latitude").takeIf { it.isFinite() } else null,
                        longitude = if (!listing.isNull("longitude")) listing.optDouble("longitude").takeIf { it.isFinite() } else null,
                        authorType = "MEMBER",
                        authorName = listing.optString("seller_name")
                    )
                    val match = PublicationLocationMatcher.match(publication, residence)
                    val locationEligible = !hasResidence || when (match) {
                        LocationMatchLevel.COMMUNE, LocationMatchLevel.CITY, LocationMatchLevel.REGION -> true
                        LocationMatchLevel.COUNTRY -> residence.region.isBlank() &&
                            residence.city.isBlank() && residence.commune.isBlank()
                        LocationMatchLevel.NONE -> false
                    }
                    if (!firstSync && locationEligible) {
                        fresh.add("Annonce locale : $title")
                        seen.add(id)
                    } else if (firstSync) {
                        seen.add(id)
                    }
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
