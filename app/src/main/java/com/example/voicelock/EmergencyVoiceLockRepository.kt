package com.example.voicelock

import com.example.emergency.EmergencyApiResult
import com.example.emergency.EmergencySession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Single source of truth for Emergency Voice Lock state across the app.
 * - Strictly enforces full owner verification for private reads, activation, deactivation, and enrollment.
 * - Projects ONLY non-sensitive maintenance timer info to public UI.
 * - Synchronizes with live HTTPS backend endpoints when configured, keepingRoom mirror in sync.
 */
class EmergencyVoiceLockRepository(
    private val dao: EmergencyLockDao
) {
    /** Private owner-only stream — MUST only be collected inside verified owner UI. */
    fun observePrivateLockState(): Flow<PrivateOwnerLockSnapshot> =
        dao.observeLockState().map { it?.toSnapshot() ?: PrivateOwnerLockSnapshot() }

    /** Public-safe stream — NEVER exposes Owner Verification status, phrases, or owner email. */
    fun observePublicMaintenanceState(): Flow<PublicMaintenanceTimerState> =
        observePrivateLockState().map { it.toPublicMaintenanceView() }

    suspend fun getSnapshot(): PrivateOwnerLockSnapshot =
        dao.getLockState()?.toSnapshot() ?: PrivateOwnerLockSnapshot()

    /**
     * Checks live public maintenance timer from backend without revealing private owner lock info.
     */
    suspend fun refreshPublicStatus(baseUrl: String): PublicMaintenanceTimerState {
        if (baseUrl.isNotBlank()) {
            val res = EmergencyVoiceLockApiClient.fetchPublicMaintenanceStatus(baseUrl)
            val remote = res.data
            if (res.success && remote != null) {
                val existing = getSnapshot()
                val merged = existing.copy(
                    websiteControlLocked = remote.restricted,
                    websiteControlExpiresAtEpochMs = remote.expiresAtServerEpochMs,
                    serverClockOffsetMs = remote.serverClockOffsetMs,
                    lastSyncedAtEpochMs = System.currentTimeMillis(),
                    syncSource = "SERVER_SYNCED"
                )
                dao.upsertLockState(merged.toEntity())
                return merged.toPublicMaintenanceView()
            }
        }
        return getSnapshot().toPublicMaintenanceView()
    }

    /**
     * Owner-only refresh of both Owner Verification Lock & Website Control Lock.
     */
    suspend fun refreshOwnerStatus(
        baseUrl: String,
        ownerSession: EmergencySession
    ): EmergencyApiResult<PrivateOwnerLockSnapshot> {
        if (!ownerSession.isFullyVerifiedOwner()) {
            return EmergencyApiResult(false, 403, null, "Full owner verification required.")
        }
        if (baseUrl.isBlank()) {
            return EmergencyApiResult(
                true,
                200,
                getSnapshot(),
                "Using local verified lock state (configure live HTTPS backend for multi-device sync)."
            )
        }
        val res = EmergencyVoiceLockApiClient.fetchOwnerLockStatus(baseUrl, ownerSession.accessToken)
        if (res.success && res.data != null) {
            dao.upsertLockState(res.data.toEntity())
        }
        return res
    }

    /**
     * Owner-only voice enrollment metadata save (stores SHA-256 hash only, never raw audio bytes).
     */
    suspend fun saveVoiceEnrollmentHash(
        ownerSession: EmergencySession,
        phraseTranscript: String
    ): EmergencyApiResult<PrivateOwnerLockSnapshot> {
        if (!ownerSession.isFullyVerifiedOwner()) {
            return EmergencyApiResult(false, 403, null, "Full owner verification required to enroll voice command.")
        }
        val match = EmergencyVoiceLockPolicy.matchEmergencyPhrase(phraseTranscript)
        if (match !is VoicePhraseMatchResult.Matched) {
            return EmergencyApiResult(
                false,
                400,
                null,
                "Please speak one of the 3 exact authorized emergency phrases to enroll your voice lock."
            )
        }
        val hash = EmergencyVoiceLockPolicy.sha256Hex("${ownerSession.accountKey}|${match.canonicalPhrase}")
        val updated = getSnapshot().copy(
            voiceProfileEnrolled = true,
            voiceProfileHash = hash,
            lastSyncedAtEpochMs = System.currentTimeMillis()
        )
        dao.upsertLockState(updated.toEntity())
        return EmergencyApiResult(true, 200, updated, "Owner emergency voice profile enrolled securely.")
    }

    /**
     * Activates BOTH Owner Verification Lock & Website Control Lock for strictly 4 or 6 days.
     * Regular customer shopping, ordering, payments, shipping, and account management remain active.
     */
    suspend fun activateByVoice(
        baseUrl: String,
        ownerSession: EmergencySession,
        transcriptCandidates: Collection<String>,
        duration: EmergencyLockDuration
    ): EmergencyApiResult<PrivateOwnerLockSnapshot> {
        if (!ownerSession.isFullyVerifiedOwner()) {
            return EmergencyApiResult(false, 403, null, "Unauthorized: Verified Owner session required.")
        }
        val match = EmergencyVoiceLockPolicy.matchEmergencyPhrase(transcriptCandidates)
        if (match !is VoicePhraseMatchResult.Matched) {
            return EmergencyApiResult(
                false,
                400,
                null,
                (match as VoicePhraseMatchResult.NoMatch).reason
            )
        }
        val existing = getSnapshot()
        val voiceHash = existing.voiceProfileHash.ifBlank {
            EmergencyVoiceLockPolicy.sha256Hex("${ownerSession.accountKey}|${match.canonicalPhrase}")
        }

        if (baseUrl.isNotBlank()) {
            val remoteRes = EmergencyVoiceLockApiClient.activateLock(
                baseUrl = baseUrl,
                ownerSession = ownerSession,
                phraseMatch = match,
                duration = duration,
                voiceProfileHash = voiceHash
            )
            if (remoteRes.success && remoteRes.data != null) {
                dao.upsertLockState(remoteRes.data.toEntity())
                return EmergencyApiResult(
                    true,
                    remoteRes.statusCode,
                    remoteRes.data,
                    "Emergency Voice Lock activated for ${duration.label} across all devices."
                )
            }
            // Fail closed on explicit server rejection (401/403/400)
            if (remoteRes.statusCode in listOf(400, 401, 403)) {
                return remoteRes
            }
        }

        // Local verified owner fallback when backend URL isn't configured or unreachable
        val now = System.currentTimeMillis()
        val adjustedNow = now + existing.serverClockOffsetMs
        val expiresAt = EmergencyVoiceLockPolicy.computeExpiryEpochMs(adjustedNow, duration)
        val activated = existing.copy(
            ownerVerificationLocked = true,
            ownerVerificationExpiresAtEpochMs = expiresAt,
            websiteControlLocked = true,
            websiteControlExpiresAtEpochMs = expiresAt,
            durationDays = duration.days,
            activatedAtEpochMs = adjustedNow,
            triggeredByPhraseHash = match.phraseSha256,
            activatedByOwnerEmail = ownerSession.email,
            lastSyncedAtEpochMs = now,
            syncSource = if (baseUrl.isBlank()) "LOCAL_VERIFIED_FALLBACK" else "LOCAL_PENDING_SERVER_SYNC",
            voiceProfileEnrolled = true,
            voiceProfileHash = voiceHash
        )
        dao.upsertLockState(activated.toEntity())
        return EmergencyApiResult(
            true,
            200,
            activated,
            if (baseUrl.isBlank()) {
                "Emergency Voice Lock activated locally for ${duration.label}. Configure live HTTPS backend URL for cross-device sync."
            } else {
                "Emergency Voice Lock activated locally for ${duration.label}. Server sync will retry when online."
            }
        )
    }

    /**
     * Allows verified Owner to deactivate the lock from any device with explicit "UNLOCK" confirmation.
     */
    suspend fun deactivateLock(
        baseUrl: String,
        ownerSession: EmergencySession,
        confirmText: String
    ): EmergencyApiResult<PrivateOwnerLockSnapshot> {
        if (!ownerSession.isFullyVerifiedOwner()) {
            return EmergencyApiResult(false, 403, null, "Unauthorized: Verified Owner session required.")
        }
        if (!EmergencyVoiceLockPolicy.validateDeactivationConfirmation(confirmText)) {
            return EmergencyApiResult(false, 400, null, "Type UNLOCK to confirm deactivating the lock.")
        }
        if (baseUrl.isNotBlank()) {
            val remoteRes = EmergencyVoiceLockApiClient.deactivateLock(baseUrl, ownerSession, confirmText)
            if (remoteRes.success && remoteRes.data != null) {
                dao.upsertLockState(remoteRes.data.toEntity())
                return EmergencyApiResult(true, remoteRes.statusCode, remoteRes.data, "Emergency lock deactivated across all devices.")
            }
            if (remoteRes.statusCode in listOf(400, 401, 403)) {
                return remoteRes
            }
        }
        val cleared = getSnapshot().copy(
            ownerVerificationLocked = false,
            ownerVerificationExpiresAtEpochMs = 0L,
            websiteControlLocked = false,
            websiteControlExpiresAtEpochMs = 0L,
            activatedAtEpochMs = 0L,
            triggeredByPhraseHash = "",
            lastSyncedAtEpochMs = System.currentTimeMillis(),
            syncSource = if (baseUrl.isBlank()) "LOCAL_VERIFIED_FALLBACK" else "LOCAL_PENDING_SERVER_SYNC"
        )
        dao.upsertLockState(cleared.toEntity())
        return EmergencyApiResult(
            true,
            200,
            cleared,
            "Emergency lock deactivated."
        )
    }
}
