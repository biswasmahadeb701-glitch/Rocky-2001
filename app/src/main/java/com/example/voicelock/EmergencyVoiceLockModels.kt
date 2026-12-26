package com.example.voicelock

import java.security.MessageDigest
import java.util.Locale

/**
 * Exact allowed lock durations for Emergency Voice Lock.
 * Any other duration is rejected by both app policy and backend rules.
 */
enum class EmergencyLockDuration(val days: Int, val label: String) {
    FOUR_DAYS(4, "4 Days"),
    SIX_DAYS(6, "6 Days");

    val durationMillis: Long
        get() = days.toLong() * 24L * 60L * 60L * 1000L

    companion object {
        fun fromDays(days: Int): EmergencyLockDuration? =
            entries.firstOrNull { it.days == days }
    }
}

/**
 * Live countdown breakdown using server-adjusted timestamps.
 */
data class LockCountdown(
    val isActive: Boolean,
    val remainingMillis: Long,
    val days: Long,
    val hours: Long,
    val minutes: Long,
    val seconds: Long
) {
    /** Complete Private Owner Dashboard display: Days, Hours, Minutes, Seconds. */
    fun formatOwnerDetailed(): String =
        if (!isActive) "Unlocked"
        else String.format(Locale.US, "%dd : %02dh : %02dm : %02ds", days, hours, minutes, seconds)

    /** Simple Public Website countdown display: Days, Hours, Minutes only (zero private info). */
    fun formatPublicSimple(): String {
        if (!isActive) return ""
        return buildString {
            append("${days}d ${hours}h ${minutes}m")
        }
    }

    companion object {
        val INACTIVE = LockCountdown(
            isActive = false,
            remainingMillis = 0L,
            days = 0L,
            hours = 0L,
            minutes = 0L,
            seconds = 0L
        )

        fun fromExpiry(
            locked: Boolean,
            expiresAtServerEpochMs: Long,
            adjustedNowEpochMs: Long
        ): LockCountdown {
            if (!locked || expiresAtServerEpochMs <= adjustedNowEpochMs) return INACTIVE
            val remaining = (expiresAtServerEpochMs - adjustedNowEpochMs).coerceAtLeast(0L)
            val totalSeconds = remaining / 1000L
            val days = totalSeconds / 86_400L
            val hours = (totalSeconds % 86_400L) / 3_600L
            val minutes = (totalSeconds % 3_600L) / 60L
            val seconds = totalSeconds % 60L
            return LockCountdown(
                isActive = true,
                remainingMillis = remaining,
                days = days,
                hours = hours,
                minutes = minutes,
                seconds = seconds
            )
        }
    }
}

/**
 * Private Owner-only snapshot containing BOTH locked sections.
 * NEVER exposed to public visitors, regular users, or public API payloads.
 */
data class PrivateOwnerLockSnapshot(
    val ownerVerificationLocked: Boolean = false,
    val ownerVerificationExpiresAtEpochMs: Long = 0L,
    val websiteControlLocked: Boolean = false,
    val websiteControlExpiresAtEpochMs: Long = 0L,
    val durationDays: Int = 4,
    val activatedAtEpochMs: Long = 0L,
    val triggeredByPhraseHash: String = "",
    val activatedByOwnerEmail: String = "",
    val serverClockOffsetMs: Long = 0L,
    val lastSyncedAtEpochMs: Long = 0L,
    val syncSource: String = "NONE", // "SERVER_SYNCED" or "LOCAL_VERIFIED_FALLBACK"
    val voiceProfileEnrolled: Boolean = false,
    val voiceProfileHash: String = ""
) {
    fun adjustedNow(deviceNowEpochMs: Long = System.currentTimeMillis()): Long =
        deviceNowEpochMs + serverClockOffsetMs

    fun ownerVerificationCountdown(deviceNowEpochMs: Long = System.currentTimeMillis()): LockCountdown =
        LockCountdown.fromExpiry(
            locked = ownerVerificationLocked,
            expiresAtServerEpochMs = ownerVerificationExpiresAtEpochMs,
            adjustedNowEpochMs = adjustedNow(deviceNowEpochMs)
        )

    fun websiteControlCountdown(deviceNowEpochMs: Long = System.currentTimeMillis()): LockCountdown =
        LockCountdown.fromExpiry(
            locked = websiteControlLocked,
            expiresAtServerEpochMs = websiteControlExpiresAtEpochMs,
            adjustedNowEpochMs = adjustedNow(deviceNowEpochMs)
        )

    fun isAnyLockActive(deviceNowEpochMs: Long = System.currentTimeMillis()): Boolean =
        ownerVerificationCountdown(deviceNowEpochMs).isActive ||
            websiteControlCountdown(deviceNowEpochMs).isActive

    /**
     * Projects ONLY safe, non-sensitive public maintenance restriction info.
     * STRICT PRIVACY: Never leaks Owner Verification lock status, name, trigger phrase, or owner email.
     */
    fun toPublicMaintenanceView(deviceNowEpochMs: Long = System.currentTimeMillis()): PublicMaintenanceTimerState {
        val webCd = websiteControlCountdown(deviceNowEpochMs)
        return PublicMaintenanceTimerState(
            restricted = webCd.isActive,
            expiresAtServerEpochMs = if (webCd.isActive) websiteControlExpiresAtEpochMs else 0L,
            serverClockOffsetMs = serverClockOffsetMs,
            publicMessage = "Website maintenance / restriction period active"
        )
    }
}

/**
 * Strictly sanitized public view model — contains ZERO Owner Verification fields.
 */
data class PublicMaintenanceTimerState(
    val restricted: Boolean = false,
    val expiresAtServerEpochMs: Long = 0L,
    val serverClockOffsetMs: Long = 0L,
    val publicMessage: String = "Website maintenance / restriction period active"
) {
    fun countdown(deviceNowEpochMs: Long = System.currentTimeMillis()): LockCountdown =
        LockCountdown.fromExpiry(
            locked = restricted,
            expiresAtServerEpochMs = expiresAtServerEpochMs,
            adjustedNowEpochMs = deviceNowEpochMs + serverClockOffsetMs
        )
}

sealed interface VoicePhraseMatchResult {
    data class Matched(
        val canonicalPhrase: String,
        val phraseSha256: String
    ) : VoicePhraseMatchResult

    data class NoMatch(val reason: String) : VoicePhraseMatchResult
}

/**
 * Policy engine enforcing:
 * - Exact matching for the 3 authorized emergency voice phrases (case/punctuation normalized).
 * - Strict 4-day or 6-day lock duration cap.
 * - Strict isolation between Owner-only locked sections and always-operational customer flows.
 */
object EmergencyVoiceLockPolicy {

    /**
     * ONLY these exact three emergency phrases activate the Emergency Voice Lock.
     */
    val AUTHORIZED_EMERGENCY_PHRASES: List<String> = listOf(
        "I am Shubham and Mahadev not safe",
        "Shubham not safe",
        "I am not safe"
    )

    private val NORMALIZED_PHRASE_MAP: Map<String, String> =
        AUTHORIZED_EMERGENCY_PHRASES.associateBy { normalizeTranscript(it) }

    fun normalizeTranscript(raw: String): String =
        raw.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * Matches recognized speech transcripts strictly against the 3 exact authorized phrases.
     * Supports checking multiple recognition hypotheses returned by Android SpeechRecognizer.
     */
    fun matchEmergencyPhrase(candidates: Collection<String>): VoicePhraseMatchResult {
        for (raw in candidates) {
            val normalized = normalizeTranscript(raw)
            if (normalized.isEmpty()) continue
            val exactCanonical = NORMALIZED_PHRASE_MAP[normalized]
            if (exactCanonical != null) {
                return VoicePhraseMatchResult.Matched(
                    canonicalPhrase = exactCanonical,
                    phraseSha256 = sha256Hex(exactCanonical)
                )
            }
        }
        return VoicePhraseMatchResult.NoMatch(
            "No exact emergency command phrase recognized. Please speak clearly using a configured command."
        )
    }

    fun matchEmergencyPhrase(singleTranscript: String): VoicePhraseMatchResult =
        matchEmergencyPhrase(listOf(singleTranscript))

    fun computeServerClockOffsetMs(serverTimeEpochMs: Long, deviceNowEpochMs: Long): Long =
        if (serverTimeEpochMs > 0L) serverTimeEpochMs - deviceNowEpochMs else 0L

    fun computeExpiryEpochMs(serverNowEpochMs: Long, duration: EmergencyLockDuration): Long =
        serverNowEpochMs + duration.durationMillis

    fun validateDeactivationConfirmation(confirmText: String): Boolean =
        confirmText.trim().equals("UNLOCK", ignoreCase = true)

    fun isValidDurationDays(days: Int): Boolean =
        EmergencyLockDuration.fromDays(days) != null

    /**
     * Guard verifying whether a protected owner section is locked.
     * Customer operations (login, register, browse, orders, payments, shipping,
     * Gmail update, password update) are NEVER blocked by this lock.
     */
    fun isOwnerVerificationLocked(snapshot: PrivateOwnerLockSnapshot, nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        snapshot.ownerVerificationCountdown(nowEpochMs).isActive

    fun isWebsiteControlLocked(snapshot: PrivateOwnerLockSnapshot, nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        snapshot.websiteControlCountdown(nowEpochMs).isActive

    fun canCustomerFeatureOperate(featureKey: String): Boolean {
        // Explicit allow-list confirmation: these customer features remain 100% operational during lock.
        val normalized = featureKey.trim().lowercase(Locale.US)
        return normalized in setOf(
            "register", "login", "browse", "shopping", "cart",
            "orders", "payments", "shipping", "account_management",
            "update_gmail", "update_password"
        )
    }

    fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
