package com.example.gstsplit

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.splitTaxConfigStore by preferencesDataStore(name = "split_tax_config_prefs")

/**
 * Separate, backward-compatible configuration flags for split Business/Student
 * profiles, user invoice privacy, and Admin-only GST/financial reporting.
 *
 * Disabling all three flags cleanly restores legacy behavior without deleting data.
 */
data class SplitTaxConfig(
    val splitSaveEnabled: Boolean = true,
    val hideUserBills: Boolean = true,
    val adminOnlyReports: Boolean = true,
    val configVersion: Int = 1
) {
    /** True when all new split/privacy flags are turned off (legacy fallback mode). */
    val isLegacyMode: Boolean
        get() = !splitSaveEnabled && !hideUserBills && !adminOnlyReports
}

/**
 * Strict role identifiers enforced across app logic, Firebase rules, and Supabase RLS.
 * Fail-closed: only exact "admin" resolves to ADMIN; everything else defaults to USER.
 */
enum class SplitAccessRole(val code: String) {
    USER("user"),
    ADMIN("admin");

    companion object {
        fun fromCode(raw: String?): SplitAccessRole =
            if (raw?.trim().equals("admin", ignoreCase = true)) ADMIN else USER

        fun fromSession(adminUnlocked: Boolean, userRole: String?): SplitAccessRole =
            if (adminUnlocked || userRole?.trim().equals("owner", ignoreCase = true) ||
                userRole?.trim().equals("admin", ignoreCase = true)
            ) {
                ADMIN
            } else {
                USER
            }
    }
}

/**
 * Backend-style access guard — never relies on UI hiding alone.
 * All reads of gst_bills, sales_records, payout_commission_logs, and monthly GST reports
 * MUST pass through this guard before returning sensitive financial data.
 */
object SplitAccessGuard {
    fun canReadAdminFinancials(role: SplitAccessRole, config: SplitTaxConfig): Boolean =
        if (!config.adminOnlyReports) true else role == SplitAccessRole.ADMIN

    fun shouldHideBillsForCaller(role: SplitAccessRole, config: SplitTaxConfig): Boolean =
        config.hideUserBills && role != SplitAccessRole.ADMIN

    fun requireAdmin(role: SplitAccessRole, resourceName: String): Result<Unit> =
        if (role == SplitAccessRole.ADMIN) {
            Result.success(Unit)
        } else {
            Result.failure(
                SecurityException(
                    "Access denied (role=${role.code}): '$resourceName' requires role=admin."
                )
            )
        }

    fun requireSelfOrAdmin(
        actorRole: SplitAccessRole,
        actorUserId: String,
        targetUserId: String,
        resourceName: String
    ): Result<Unit> {
        if (actorRole == SplitAccessRole.ADMIN) return Result.success(Unit)
        if (actorUserId.isNotBlank() && actorUserId == targetUserId) return Result.success(Unit)
        return Result.failure(
            SecurityException(
                "Access denied: user '$actorUserId' cannot access '$resourceName' for '$targetUserId'."
            )
        )
    }
}

class SplitTaxConfigStore(private val context: Context) {

    private object Keys {
        val SPLIT_SAVE_ENABLED = booleanPreferencesKey("split_save_enabled")
        val HIDE_USER_BILLS = booleanPreferencesKey("hide_user_bills")
        val ADMIN_ONLY_REPORTS = booleanPreferencesKey("admin_only_reports")
        val CONFIG_VERSION = intPreferencesKey("config_version")
    }

    val configFlow: Flow<SplitTaxConfig> = context.splitTaxConfigStore.data.map { prefs ->
        SplitTaxConfig(
            splitSaveEnabled = prefs[Keys.SPLIT_SAVE_ENABLED] ?: true,
            hideUserBills = prefs[Keys.HIDE_USER_BILLS] ?: true,
            adminOnlyReports = prefs[Keys.ADMIN_ONLY_REPORTS] ?: true,
            configVersion = prefs[Keys.CONFIG_VERSION] ?: 1
        )
    }

    suspend fun updateFlags(
        splitSaveEnabled: Boolean,
        hideUserBills: Boolean,
        adminOnlyReports: Boolean
    ): SplitTaxConfig {
        var updated = SplitTaxConfig(splitSaveEnabled, hideUserBills, adminOnlyReports, 1)
        context.splitTaxConfigStore.edit { prefs ->
            val nextVersion = (prefs[Keys.CONFIG_VERSION] ?: 1) + 1
            prefs[Keys.SPLIT_SAVE_ENABLED] = splitSaveEnabled
            prefs[Keys.HIDE_USER_BILLS] = hideUserBills
            prefs[Keys.ADMIN_ONLY_REPORTS] = adminOnlyReports
            prefs[Keys.CONFIG_VERSION] = nextVersion
            updated = SplitTaxConfig(
                splitSaveEnabled = splitSaveEnabled,
                hideUserBills = hideUserBills,
                adminOnlyReports = adminOnlyReports,
                configVersion = nextVersion
            )
        }
        return updated
    }

    /**
     * Increments configVersion after any Business or Student profile save
     * so observers refresh profile and GST status cleanly.
     */
    suspend fun bumpConfigVersion(): Int {
        var nextVersion = 1
        context.splitTaxConfigStore.edit { prefs ->
            nextVersion = (prefs[Keys.CONFIG_VERSION] ?: 1) + 1
            prefs[Keys.CONFIG_VERSION] = nextVersion
        }
        return nextVersion
    }

    suspend fun resetToLegacyDefaults(): SplitTaxConfig =
        updateFlags(
            splitSaveEnabled = false,
            hideUserBills = false,
            adminOnlyReports = false
        )
}
