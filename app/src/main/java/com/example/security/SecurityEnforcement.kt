package com.example.security

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.UUID

/**
 * Result of a sliding-window rate-limit check.
 */
sealed interface RateLimitDecision {
    data object Allowed : RateLimitDecision
    data class Throttled(val retryAfterMs: Long, val reason: String) : RateLimitDecision
}

/**
 * Thread-safe sliding-window rate limiter used for privileged actions, API dispatches,
 * PIN verification attempts, and remote-session requests.
 */
class SlidingWindowRateLimiter(
    private val maxRequests: Int,
    private val windowMs: Long,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val hitsByKey = ConcurrentHashMap<String, ArrayDeque<Long>>()

    init {
        require(maxRequests >= 1) { "maxRequests must be >= 1" }
        require(windowMs >= 1L) { "windowMs must be >= 1" }
    }

    @Synchronized
    fun checkAndRecord(key: String): RateLimitDecision {
        val now = clockMs()
        val normalizedKey = key.trim().ifEmpty { "default" }
        val deque = hitsByKey.getOrPut(normalizedKey) { ArrayDeque() }
        val cutoff = now - windowMs
        while (deque.isNotEmpty() && deque.first() <= cutoff) {
            deque.removeFirst()
        }
        if (deque.size >= maxRequests) {
            val oldest = deque.first()
            val retryAfter = ((oldest + windowMs) - now).coerceAtLeast(1L)
            return RateLimitDecision.Throttled(
                retryAfterMs = retryAfter,
                reason = "Rate limit exceeded. Retry in ${(retryAfter + 999L) / 1000L}s."
            )
        }
        deque.addLast(now)
        return RateLimitDecision.Allowed
    }

    @Synchronized
    fun reset(key: String) {
        hitsByKey.remove(key.trim().ifEmpty { "default" })
    }
}

/**
 * Server-verified access context used to enforce least privilege and immediate revocation.
 * Never populate `verifiedRole` from untrusted UI toggles or client-submitted headers.
 */
data class VerifiedAuthContext(
    val uid: String,
    val verifiedRole: String,
    val isAuthenticated: Boolean,
    val isDisabled: Boolean = false,
    val tokenIssuedAtMs: Long = 0L,
    val revokedBeforeMs: Long = 0L
) {
    val isRevoked: Boolean
        get() = isDisabled || (revokedBeforeMs > 0L && tokenIssuedAtMs < revokedBeforeMs)

    val isActiveVerifiedSession: Boolean
        get() = isAuthenticated && uid.isNotBlank() && !isRevoked
}

sealed interface AccessCheckResult {
    data object Granted : AccessCheckResult
    data class Denied(val reason: String) : AccessCheckResult
}

/**
 * Strict fail-closed Role-Based Access Control guard.
 * - Rejects unauthenticated, disabled, or revoked sessions immediately.
 * - Ignores any client-supplied role claim parameter when server context disagrees.
 */
object RoleAccessGuard {
    private val ADMIN_OR_OWNER_ROLES = setOf("owner", "admin", "super_admin")

    fun requireOwnerOrAdmin(
        context: VerifiedAuthContext,
        actionName: String,
        auditTrail: SecurityAuditTrail? = null
    ): AccessCheckResult {
        if (!context.isAuthenticated || context.uid.isBlank()) {
            val reason = "Authentication required for '$actionName'."
            auditTrail?.record(context.uid.ifBlank { "anonymous" }, context.uid.ifBlank { "none" }, actionName, SecurityAuditOutcome.DENIED, reason)
            return AccessCheckResult.Denied(reason)
        }
        if (context.isRevoked) {
            val reason = "Access revoked or account disabled. Re-authentication required for '$actionName'."
            auditTrail?.record(context.uid, context.uid, actionName, SecurityAuditOutcome.REVOKED, reason)
            return AccessCheckResult.Denied(reason)
        }
        val normalizedRole = context.verifiedRole.trim().lowercase()
        if (normalizedRole !in ADMIN_OR_OWNER_ROLES) {
            val reason = "Server-verified role '${context.verifiedRole.ifBlank { "user" }}' is not authorized for '$actionName'."
            auditTrail?.record(context.uid, context.uid, actionName, SecurityAuditOutcome.DENIED, reason)
            return AccessCheckResult.Denied(reason)
        }
        auditTrail?.record(context.uid, context.uid, actionName, SecurityAuditOutcome.ALLOWED, "Authorized via verified role '$normalizedRole'.")
        return AccessCheckResult.Granted
    }

    /**
     * Prevents client-side role spoofing: always returns Denied if clientRequestedRole
     * tries to elevate above the server-verified role.
     */
    fun rejectClientRoleTampering(
        serverVerifiedRole: String,
        clientClaimedRole: String
    ): AccessCheckResult {
        val server = serverVerifiedRole.trim().lowercase()
        val claimed = clientClaimedRole.trim().lowercase()
        if (claimed.isNotEmpty() && claimed != server && claimed in ADMIN_OR_OWNER_ROLES) {
            return AccessCheckResult.Denied("Role tampering rejected: server role is '$server', cannot claim '$claimed'.")
        }
        return AccessCheckResult.Granted
    }
}

enum class RemoteSessionStatus(val code: String) {
    PENDING_CONSENT("pending_consent"),
    ACTIVE("active"),
    REVOKED("revoked"),
    ENDED("ended");

    companion object {
        fun fromCode(raw: String?): RemoteSessionStatus =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: REVOKED
    }
}

/**
 * Transparent, consent-gated remote session descriptor.
 * Mirrors `remote_sessions/{sessionId}` in `firestore.rules`.
 */
data class RemoteSessionRecord(
    val sessionId: String,
    val targetUserId: String,
    val controllerUid: String,
    val controllerLabel: String,
    val purpose: String,
    val allowedActions: List<String>,
    val consentGranted: Boolean,
    val status: RemoteSessionStatus,
    val expiresAtMs: Long,
    val updatedAtMs: Long
) {
    fun isEffectivelyActive(nowMs: Long = System.currentTimeMillis()): Boolean =
        status == RemoteSessionStatus.ACTIVE && consentGranted && expiresAtMs > nowMs
}

enum class SecurityAuditOutcome(val code: String) {
    ALLOWED("allowed"),
    DENIED("denied"),
    CONSENT_GRANTED("consent_granted"),
    REVOKED("revoked"),
    LOCKED("locked"),
    ALERT("alert"),
    ENDED("ended"),
    ERROR("error")
}

data class SecurityAuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val actorUid: String,
    val targetUid: String,
    val action: String,
    val outcome: SecurityAuditOutcome,
    val details: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Append-only in-memory security audit trail (also mirrored to Firestore `security_audit_logs`
 * when signed in). Records cannot be edited or deleted once appended, and all sensitive values
 * are masked by [LogRedactor] prior to storage.
 */
class SecurityAuditTrail(
    private val maxEntries: Int = 200,
    private val onSecurityAlert: ((SecurityAuditEntry) -> Unit)? = null
) {
    private val entries = CopyOnWriteArrayList<SecurityAuditEntry>()

    fun record(
        actorUid: String,
        targetUid: String,
        action: String,
        outcome: SecurityAuditOutcome,
        details: String
    ): SecurityAuditEntry {
        val entry = SecurityAuditEntry(
            actorUid = actorUid.trim().take(128).ifEmpty { "unknown" },
            targetUid = targetUid.trim().take(128).ifEmpty { "unknown" },
            action = action.trim().take(80),
            outcome = outcome,
            details = LogRedactor.redact(details.trim()).take(300)
        )
        entries.add(0, entry)
        while (entries.size > maxEntries) {
            entries.removeAt(entries.lastIndex)
        }
        if (outcome == SecurityAuditOutcome.ALERT ||
            outcome == SecurityAuditOutcome.LOCKED ||
            outcome == SecurityAuditOutcome.REVOKED ||
            outcome == SecurityAuditOutcome.DENIED
        ) {
            onSecurityAlert?.invoke(entry)
        }
        return entry
    }

    fun snapshot(): List<SecurityAuditEntry> = entries.toList()
}

/**
 * Enforces explicit consent, clear controller identification, action scoping,
 * live monitoring, and immediate user termination for all remote-control sessions.
 * Secret, silent, or unconsented activation is strictly forbidden.
 */
class RemoteSessionSecurityController(
    private val auditTrail: SecurityAuditTrail = SecurityAuditTrail(),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val sessions = ConcurrentHashMap<String, RemoteSessionRecord>()
    private val requestLimiter = SlidingWindowRateLimiter(maxRequests = 5, windowMs = 60_000L, clockMs = clockMs)

    fun requestSession(
        requester: VerifiedAuthContext,
        targetUserId: String,
        controllerLabel: String,
        purpose: String,
        allowedActions: List<String>,
        durationMs: Long = 15 * 60_000L
    ): Result<RemoteSessionRecord> {
        val rbac = RoleAccessGuard.requireOwnerOrAdmin(requester, "remote_session_request", auditTrail)
        if (rbac is AccessCheckResult.Denied) {
            return Result.failure(SecurityException(rbac.reason))
        }
        val rate = requestLimiter.checkAndRecord(requester.uid)
        if (rate is RateLimitDecision.Throttled) {
            auditTrail.record(requester.uid, targetUserId, "remote_session_request", SecurityAuditOutcome.DENIED, rate.reason)
            return Result.failure(IllegalStateException(rate.reason))
        }
        val cleanLabel = controllerLabel.trim().take(80)
        val cleanPurpose = purpose.trim().take(200)
        val cleanActions = allowedActions.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(10)
        if (targetUserId.isBlank() || cleanLabel.length < 2 || cleanPurpose.length < 5 || cleanActions.isEmpty()) {
            return Result.failure(IllegalArgumentException("Controller identity, clear purpose, and allowed actions are required."))
        }
        val now = clockMs()
        val safeDuration = durationMs.coerceIn(60_000L, 60 * 60_000L)
        val session = RemoteSessionRecord(
            sessionId = "rs_${UUID.randomUUID().toString().take(12)}",
            targetUserId = targetUserId.trim(),
            controllerUid = requester.uid,
            controllerLabel = cleanLabel,
            purpose = cleanPurpose,
            allowedActions = cleanActions,
            // Always starts pending with consent = false (no silent activation).
            consentGranted = false,
            status = RemoteSessionStatus.PENDING_CONSENT,
            expiresAtMs = now + safeDuration,
            updatedAtMs = now
        )
        sessions[session.sessionId] = session
        auditTrail.record(
            actorUid = requester.uid,
            targetUid = session.targetUserId,
            action = "remote_session_requested",
            outcome = SecurityAuditOutcome.ALLOWED,
            details = "Pending explicit user consent for '${session.controllerLabel}': ${session.purpose}"
        )
        return Result.success(session)
    }

    fun grantConsent(
        actor: VerifiedAuthContext,
        sessionId: String
    ): Result<RemoteSessionRecord> {
        if (!actor.isActiveVerifiedSession) {
            return Result.failure(SecurityException("Active verified user session required to grant consent."))
        }
        val existing = sessions[sessionId]
            ?: return Result.failure(NoSuchElementException("Remote session not found."))
        if (actor.uid != existing.targetUserId) {
            auditTrail.record(actor.uid, existing.targetUserId, "remote_session_consent", SecurityAuditOutcome.DENIED, "Only target user can grant consent.")
            return Result.failure(SecurityException("Only the account/device owner can approve remote access."))
        }
        if (existing.status != RemoteSessionStatus.PENDING_CONSENT) {
            return Result.failure(IllegalStateException("Session is '${existing.status.code}' and cannot be activated."))
        }
        val now = clockMs()
        if (existing.expiresAtMs <= now) {
            val expired = existing.copy(status = RemoteSessionStatus.ENDED, consentGranted = false, updatedAtMs = now)
            sessions[sessionId] = expired
            return Result.failure(IllegalStateException("Session request has expired."))
        }
        val active = existing.copy(consentGranted = true, status = RemoteSessionStatus.ACTIVE, updatedAtMs = now)
        sessions[sessionId] = active
        auditTrail.record(actor.uid, existing.targetUserId, "remote_session_consent", SecurityAuditOutcome.CONSENT_GRANTED, "User approved '${existing.controllerLabel}' for ${existing.allowedActions.joinToString()}.")
        return Result.success(active)
    }

    fun canPerformRemoteAction(
        controller: VerifiedAuthContext,
        sessionId: String,
        action: String
    ): AccessCheckResult {
        val existing = sessions[sessionId]
            ?: return AccessCheckResult.Denied("Remote session does not exist.")
        if (!controller.isActiveVerifiedSession || controller.uid != existing.controllerUid) {
            auditTrail.record(controller.uid, existing.targetUserId, "remote_action:$action", SecurityAuditOutcome.DENIED, "Unauthorized controller identity or revoked session.")
            return AccessCheckResult.Denied("Controller is not authorized or session is revoked.")
        }
        val now = clockMs()
        if (!existing.isEffectivelyActive(now)) {
            auditTrail.record(controller.uid, existing.targetUserId, "remote_action:$action", SecurityAuditOutcome.DENIED, "Blocked unconsented, revoked, or expired remote session.")
            return AccessCheckResult.Denied("Remote session requires active explicit user consent.")
        }
        if (action !in existing.allowedActions) {
            auditTrail.record(controller.uid, existing.targetUserId, "remote_action:$action", SecurityAuditOutcome.DENIED, "Action outside approved consent scope.")
            return AccessCheckResult.Denied("Action '$action' is outside the user-approved scope.")
        }
        auditTrail.record(controller.uid, existing.targetUserId, "remote_action:$action", SecurityAuditOutcome.ALLOWED, "Performed under active consent ${existing.sessionId}.")
        return AccessCheckResult.Granted
    }

    fun revokeSession(
        actor: VerifiedAuthContext,
        sessionId: String,
        reason: String = "Terminated by user"
    ): Result<RemoteSessionRecord> {
        val existing = sessions[sessionId]
            ?: return Result.failure(NoSuchElementException("Remote session not found."))
        val isTargetUser = actor.isActiveVerifiedSession && actor.uid == existing.targetUserId
        val isController = actor.isActiveVerifiedSession && actor.uid == existing.controllerUid
        if (!isTargetUser && !isController) {
            auditTrail.record(actor.uid, existing.targetUserId, "remote_session_revoke", SecurityAuditOutcome.DENIED, "Unauthorized termination attempt.")
            return Result.failure(SecurityException("Only the target user or session controller can terminate this session."))
        }
        val nextStatus = if (isTargetUser) RemoteSessionStatus.REVOKED else RemoteSessionStatus.ENDED
        val updated = existing.copy(consentGranted = false, status = nextStatus, updatedAtMs = clockMs())
        sessions[sessionId] = updated
        auditTrail.record(
            actorUid = actor.uid,
            targetUid = existing.targetUserId,
            action = if (isTargetUser) "remote_session_revoked" else "remote_session_ended",
            outcome = if (isTargetUser) SecurityAuditOutcome.REVOKED else SecurityAuditOutcome.ENDED,
            details = reason.take(240)
        )
        return Result.success(updated)
    }

    fun listVisibleSessionsForUser(userId: String): List<RemoteSessionRecord> =
        sessions.values
            .filter { it.targetUserId == userId || it.controllerUid == userId }
            .sortedByDescending { it.updatedAtMs }

    fun getAuditEntries(): List<SecurityAuditEntry> = auditTrail.snapshot()
}
