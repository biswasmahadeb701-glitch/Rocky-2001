package com.example.system

import android.content.Context

/**
 * Versioned application cache manager using the `cache_v2` namespace.
 * Safely invalidates outdated pricing/catalog caches on version updates without
 * touching permanent financial records, Room tables, or encrypted credentials.
 */
object CacheVersionManager {
    const val ACTIVE_NAMESPACE = "cache_v2"
    private const val LEGACY_NAMESPACE = "cache_v1"
    private const val KEY_APP_VERSION_CODE = "cached_app_version_code"
    private const val KEY_PRICING_EPOCH = "pricing_cache_epoch"
    private const val KEY_CATALOG_EPOCH = "catalog_cache_epoch"
    private const val KEY_LAST_INVALIDATED_AT = "last_invalidated_at"
    private const val KEY_LAST_REASON = "last_invalidation_reason"

    data class CacheStatus(
        val namespace: String,
        val cachedVersionCode: Int,
        val pricingEpoch: Long,
        val catalogEpoch: Long,
        val lastInvalidatedAtMillis: Long,
        val lastReason: String,
        val migratedFromLegacy: Boolean
    )

    fun syncAndMigrate(context: Context, currentVersionCode: Int): CacheStatus {
        var migrated = false
        val legacyPrefs = context.getSharedPreferences(LEGACY_NAMESPACE, Context.MODE_PRIVATE)
        if (legacyPrefs.all.isNotEmpty()) {
            legacyPrefs.edit().clear().apply()
            migrated = true
        }

        val prefs = context.getSharedPreferences(ACTIVE_NAMESPACE, Context.MODE_PRIVATE)
        val storedVersion = prefs.getInt(KEY_APP_VERSION_CODE, 0)
        val now = System.currentTimeMillis()
        if (storedVersion != currentVersionCode || migrated) {
            val nextPricingEpoch = prefs.getLong(KEY_PRICING_EPOCH, 0L) + 1L
            val nextCatalogEpoch = prefs.getLong(KEY_CATALOG_EPOCH, 0L) + 1L
            val reason = when {
                migrated -> "Migrated from $LEGACY_NAMESPACE to $ACTIVE_NAMESPACE"
                storedVersion == 0 -> "Initialized $ACTIVE_NAMESPACE namespace"
                else -> "App updated ($storedVersion -> $currentVersionCode); stale pricing cache invalidated"
            }
            prefs.edit()
                .putInt(KEY_APP_VERSION_CODE, currentVersionCode)
                .putLong(KEY_PRICING_EPOCH, nextPricingEpoch)
                .putLong(KEY_CATALOG_EPOCH, nextCatalogEpoch)
                .putLong(KEY_LAST_INVALIDATED_AT, now)
                .putString(KEY_LAST_REASON, reason)
                .apply()
        }
        return readStatus(context, migrated)
    }

    fun invalidatePricingCache(context: Context, reason: String): CacheStatus {
        val prefs = context.getSharedPreferences(ACTIVE_NAMESPACE, Context.MODE_PRIVATE)
        val nextPricingEpoch = prefs.getLong(KEY_PRICING_EPOCH, 0L) + 1L
        val nextCatalogEpoch = prefs.getLong(KEY_CATALOG_EPOCH, 0L) + 1L
        prefs.edit()
            .putLong(KEY_PRICING_EPOCH, nextPricingEpoch)
            .putLong(KEY_CATALOG_EPOCH, nextCatalogEpoch)
            .putLong(KEY_LAST_INVALIDATED_AT, System.currentTimeMillis())
            .putString(KEY_LAST_REASON, reason.trim().ifBlank { "Manual pricing cache refresh" })
            .apply()
        return readStatus(context, false)
    }

    fun readStatus(context: Context, migratedFromLegacy: Boolean = false): CacheStatus {
        val prefs = context.getSharedPreferences(ACTIVE_NAMESPACE, Context.MODE_PRIVATE)
        return CacheStatus(
            namespace = ACTIVE_NAMESPACE,
            cachedVersionCode = prefs.getInt(KEY_APP_VERSION_CODE, 0),
            pricingEpoch = prefs.getLong(KEY_PRICING_EPOCH, 0L),
            catalogEpoch = prefs.getLong(KEY_CATALOG_EPOCH, 0L),
            lastInvalidatedAtMillis = prefs.getLong(KEY_LAST_INVALIDATED_AT, 0L),
            lastReason = prefs.getString(KEY_LAST_REASON, "Ready").orEmpty(),
            migratedFromLegacy = migratedFromLegacy
        )
    }
}
