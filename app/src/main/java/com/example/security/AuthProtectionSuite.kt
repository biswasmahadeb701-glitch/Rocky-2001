package com.example.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Redacts passwords, bearer tokens, session cookies, API keys, OTPs, PINs,
 * and recovery codes before any message enters logs or persistent audit trails.
 */
object LogRedactor {
    private val BEARER_REGEX = Regex("(?i)(Bearer\\s+)[A-Za-z0-9._~+/=-]{6,}")
    private val AUTH_HEADER_REGEX = Regex("(?i)(Authorization\\s*[:=]\\s*)([^\\r\\n,;]+)")
    private val COOKIE_HEADER_REGEX = Regex("(?i)((?:Set-)?Cookie\\s*[:=]\\s*)([^\\r\\n]+)")
    private val JSON_SECRET_REGEX = Regex(
        "(?i)(\"(?:password|passcode|pin|otp|totp|token|accessToken|refreshToken|sessionToken|idToken|apiKey|api_key|secret|privateKey|recoveryCode|recovery_code|githubToken|bearerToken)\"\\s*:\\s*\")([^\"]*)(\")"
    )
    private val KV_SECRET_REGEX = Regex(
        "(?i)\\b(password|passcode|pin|otp|totp|token|access_token|refresh_token|session_token|api_key|apikey|secret|recovery_code|cookie)\\s*=\\s*([^\\s&,;\"']+)"
    )
    private val KNOWN_PREFIX_TOKEN_REGEX = Regex("\\b(ghp_[A-Za-z0-9]{12,}|github_pat_[A-Za-z0-9_]{12,}|AIza[0-9A-Za-z_-]{16,}|sk-[A-Za-z0-9_-]{16,})\\b")

    fun redact(raw: String): String {
        if (raw.isBlank()) return raw
        var sanitized = raw
        sanitized = BEARER_REGEX.replace(sanitized) { "${it.groupValues[1]}[REDACTED]" }
        sanitized = AUTH_HEADER_REGEX.replace(sanitized) { "${it.groupValues[1]}[REDACTED]" }
        sanitized = COOKIE_HEADER_REGEX.replace(sanitized) { "${it.groupValues[1]}[REDACTED]" }
        sanitized = JSON_SECRET_REGEX.replace(sanitized) { "${it.groupValues[1]}[REDACTED]${it.groupValues[3]}" }
        sanitized = KV_SECRET_REGEX.replace(sanitized) { "${it.groupValues[1]}=[REDACTED]" }
        sanitized = KNOWN_PREFIX_TOKEN_REGEX.replace(sanitized, "[REDACTED_KEY]")
        return sanitized
    }
}

/**
 * Backend cookie policy specification for cookie-based web sessions.
 * Enforces HTTPS-only transmission, script invisibility, and strict CSRF protection.
 */
data class SecureCookiePolicy(
    val name: String = "subhom_session",
    val httpOnly: Boolean = true,
    val secure: Boolean = true,
    val sameSite: String = "Strict",
    val path: String = "/",
    val maxAgeSeconds: Long = 900L
) {
    init {
        require(name.isNotBlank() && !name.contains(';') && !name.contains('=')) { "Invalid cookie name." }
        require(httpOnly) { "Session cookies must set HttpOnly." }
        require(secure) { "Session cookies must set Secure (HTTPS-only)." }
        require(sameSite in setOf("Strict", "Lax", "None")) { "Unsupported SameSite attribute." }
        require(maxAgeSeconds > 0L) { "maxAgeSeconds must be positive." }
    }

    fun toSetCookieHeader(value: String): String {
        val safeVal = value.trim()
        require(safeVal.isNotEmpty() && !safeVal.contains(';') && !safeVal.contains('\r') && !safeVal.contains('\n')) {
            "Invalid cookie value."
        }
        return "$name=$safeVal; Path=$path; Max-Age=$maxAgeSeconds; HttpOnly; Secure; SameSite=$sameSite"
    }
}

sealed interface PasswordPolicyResult {
    data object Valid : PasswordPolicyResult
    data class Rejected(val reason: String) : PasswordPolicyResult
}

/**
 * Evaluates password and PIN strength using length-first OWASP guidance, common/breached
 * blocklists, sequential/repeated-pattern checks, and privacy-preserving SHA-1 k-anonymity
 * prefix generation (never transmits plaintext passwords to external services).
 */
object PasswordPolicyValidator {
    const val MIN_PASSWORD_LENGTH = 12
    const val MAX_PASSWORD_LENGTH = 128

    private val COMMON_BREACHED_PASSWORDS = setOf(
        "123456", "12345678", "123456789", "1234567890", "password", "password1", "password123",
        "qwerty", "qwerty123", "qwertyuiop", "admin", "admin123", "administrator", "letmein",
        "welcome", "welcome123", "iloveyou", "abc123", "monkey", "dragon", "sunshine", "princess",
        "football", "master", "shadow", "passw0rd", "p@ssword", "p@ssw0rd", "trustno1", "subhom",
        "subhom123", "market123", "bazaar123", "000000", "111111", "654321", "123123"
    )

    private val COMMON_WEAK_PINS = setOf(
        "0000", "1111", "2222", "3333", "4444", "5555", "6666", "7777", "8888", "9999",
        "1234", "4321", "1212", "1122", "2580", "0852", "1357", "2468", "1004", "2000",
        "2001", "2024", "2025", "2026", "000000", "111111", "123456", "654321", "121212",
        "123123", "012345", "987654", "12345678", "87654321", "00000000", "11111111"
    )

    fun validatePassword(
        password: String,
        accountEmail: String = "",
        isPreviouslyCompromised: (String) -> Boolean = { false }
    ): PasswordPolicyResult {
        if (password.length < MIN_PASSWORD_LENGTH) {
            return PasswordPolicyResult.Rejected("Use a passphrase of at least $MIN_PASSWORD_LENGTH characters.")
        }
        if (password.length > MAX_PASSWORD_LENGTH) {
            return PasswordPolicyResult.Rejected("Password must not exceed $MAX_PASSWORD_LENGTH characters.")
        }
        val normalized = password.trim().lowercase()
        if (normalized in COMMON_BREACHED_PASSWORDS) {
            return PasswordPolicyResult.Rejected("This password appears in common breach lists. Choose a unique passphrase.")
        }
        val localPart = accountEmail.trim().lowercase().substringBefore('@')
        if (localPart.length >= 4 && normalized.contains(localPart)) {
            return PasswordPolicyResult.Rejected("Avoid including your account name or email inside your password.")
        }
        if (password.toSet().size <= 2) {
            return PasswordPolicyResult.Rejected("Avoid repeating the same character across your password.")
        }
        if (isPreviouslyCompromised(password)) {
            return PasswordPolicyResult.Rejected("This password was previously compromised or reused. Choose a new passphrase.")
        }
        return PasswordPolicyResult.Valid
    }

    fun validateNewPin(pin: String): PasswordPolicyResult {
        val clean = pin.trim()
        if (clean.length !in 4..8 || !clean.all { it.isDigit() }) {
            return PasswordPolicyResult.Rejected("Enter a 4 to 8 digit numeric Admin PIN.")
        }
        if (clean in COMMON_WEAK_PINS || clean.toSet().size == 1 || isSequentialDigits(clean)) {
            return PasswordPolicyResult.Rejected("Avoid predictable PINs like 0000, 1111, or 1234.")
        }
        return PasswordPolicyResult.Valid
    }

    /**
     * Computes a k-anonymity SHA-1 prefix (first 5 hex characters) and suffix for safe
     * breached-password lookups (e.g., HIBP Pwned Passwords range API) without sending
     * the plaintext password or full hash over the network.
     */
    fun sha1KAnonymityParts(password: String): Pair<String, String> {
        val digest = MessageDigest.getInstance("SHA-1").digest(password.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02X".format(it) }
        return hex.take(5) to hex.substring(5)
    }

    private fun isSequentialDigits(digits: String): Boolean {
        if (digits.length < 4) return false
        var asc = true
        var desc = true
        for (i in 1 until digits.length) {
            val diff = digits[i] - digits[i - 1]
            if (diff != 1) asc = false
            if (diff != -1) desc = false
        }
        return asc || desc
    }
}

sealed interface LockoutCheckResult {
    data class Allowed(val requiresAdditionalVerification: Boolean, val recentFailures: Int) : LockoutCheckResult
    data class LockedOut(
        val retryAfterMs: Long,
        val failureCount: Int,
        val requiresAdditionalVerification: Boolean,
        val reason: String
    ) : LockoutCheckResult
}

/**
 * Dual-bucket (account + source/IP) authentication rate limiter with progressive
 * temporary cooldowns and suspicious-activity verification signaling.
 */
class AccountLockoutGuard(
    private val maxAccountAttemptsPerWindow: Int = 5,
    private val maxSourceAttemptsPerWindow: Int = 15,
    private val windowMs: Long = 5 * 60_000L,
    private val verificationThreshold: Int = 3,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val accountLimiter = SlidingWindowRateLimiter(maxAccountAttemptsPerWindow, windowMs, clockMs)
    private val sourceLimiter = SlidingWindowRateLimiter(maxSourceAttemptsPerWindow, windowMs, clockMs)
    private val failuresByAccount = ConcurrentHashMap<String, Int>()
    private val lockoutUntilByAccount = ConcurrentHashMap<String, Long>()

    fun checkAllowed(accountKey: String, sourceKey: String = "device"): LockoutCheckResult {
        val now = clockMs()
        val acct = normalize(accountKey)
        val lockedUntil = lockoutUntilByAccount[acct] ?: 0L
        val failures = failuresByAccount[acct] ?: 0
        if (lockedUntil > now) {
            val retryAfter = lockedUntil - now
            val secs = (retryAfter + 999L) / 1000L
            return LockoutCheckResult.LockedOut(
                retryAfterMs = retryAfter,
                failureCount = failures,
                requiresAdditionalVerification = true,
                reason = "Temporarily locked after repeated failed attempts. Try again in ${secs}s."
            )
        }
        val sourceRate = sourceLimiter.checkAndRecord("src:${normalize(sourceKey)}")
        if (sourceRate is RateLimitDecision.Throttled) {
            return LockoutCheckResult.LockedOut(
                retryAfterMs = sourceRate.retryAfterMs,
                failureCount = failures,
                requiresAdditionalVerification = true,
                reason = "Too many authentication requests from this source. ${sourceRate.reason}"
            )
        }
        return LockoutCheckResult.Allowed(
            requiresAdditionalVerification = failures >= verificationThreshold,
            recentFailures = failures
        )
    }

    fun recordFailure(accountKey: String): LockoutCheckResult.LockedOut? {
        val acct = normalize(accountKey)
        val nextCount = failuresByAccount.compute(acct) { _, prev -> (prev ?: 0) + 1 } ?: 1
        accountLimiter.checkAndRecord("acct:$acct")
        val cooldownMs = when {
            nextCount >= 10 -> 30 * 60_000L
            nextCount >= 8 -> 15 * 60_000L
            nextCount >= maxAccountAttemptsPerWindow -> 5 * 60_000L
            else -> 0L
        }
        if (cooldownMs > 0L) {
            val until = clockMs() + cooldownMs
            lockoutUntilByAccount[acct] = until
            val mins = (cooldownMs + 59_999L) / 60_000L
            return LockoutCheckResult.LockedOut(
                retryAfterMs = cooldownMs,
                failureCount = nextCount,
                requiresAdditionalVerification = true,
                reason = "Account temporarily locked for $mins minute(s) after $nextCount failed attempts."
            )
        }
        return null
    }

    fun recordSuccess(accountKey: String, sourceKey: String = "device") {
        val acct = normalize(accountKey)
        failuresByAccount.remove(acct)
        lockoutUntilByAccount.remove(acct)
        accountLimiter.reset("acct:$acct")
        sourceLimiter.reset("src:${normalize(sourceKey)}")
    }

    private fun normalize(raw: String): String = raw.trim().lowercase().ifEmpty { "default" }
}

data class AuthSessionRecord(
    val sessionId: String,
    val familyId: String,
    val userId: String,
    val role: String,
    val refreshTokenHash: String,
    val createdAtMs: Long,
    val lastActivityMs: Long,
    val accessExpiresAtMs: Long,
    val absoluteExpiresAtMs: Long,
    val isInvalidated: Boolean = false
)

data class IssuedSessionTokens(
    val sessionId: String,
    val familyId: String,
    val refreshToken: String,
    val accessExpiresAtMs: Long,
    val absoluteExpiresAtMs: Long
)

sealed interface RefreshRotationResult {
    data class Rotated(val tokens: IssuedSessionTokens) : RefreshRotationResult
    data class Rejected(val reason: String, val replayDetected: Boolean = false) : RefreshRotationResult
}

/**
 * Manages cryptographically random session IDs, inactivity & absolute timeouts,
 * session ID rotation on login/privilege change, refresh-token rotation with replay
 * detection, and immediate invalidation on logout, password change, or suspicious activity.
 */
class AuthSessionManager(
    private val auditTrail: SecurityAuditTrail = SecurityAuditTrail(),
    private val accessTtlMs: Long = 15 * 60_000L,
    private val inactivityTimeoutMs: Long = 15 * 60_000L,
    private val absoluteLifetimeMs: Long = 8 * 60 * 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val sessionsById = ConcurrentHashMap<String, AuthSessionRecord>()
    private val consumedRefreshHashesByFamily = ConcurrentHashMap<String, MutableSet<String>>()

    fun createSession(userId: String, role: String): IssuedSessionTokens {
        val now = clockMs()
        val sessionId = randomToken(32)
        val familyId = randomToken(16)
        val refreshToken = randomToken(32)
        val record = AuthSessionRecord(
            sessionId = sessionId,
            familyId = familyId,
            userId = userId.trim(),
            role = role.trim().lowercase(),
            refreshTokenHash = sha256Hex(refreshToken),
            createdAtMs = now,
            lastActivityMs = now,
            accessExpiresAtMs = now + accessTtlMs,
            absoluteExpiresAtMs = now + absoluteLifetimeMs
        )
        sessionsById[sessionId] = record
        consumedRefreshHashesByFamily.getOrPut(familyId) { ConcurrentHashMap.newKeySet() }
        auditTrail.record(userId, userId, "session_created", SecurityAuditOutcome.ALLOWED, "New 256-bit session issued for role '${record.role}'.")
        return IssuedSessionTokens(sessionId, familyId, refreshToken, record.accessExpiresAtMs, record.absoluteExpiresAtMs)
    }

    /**
     * Rotates the session ID and refresh token on privilege/role changes to block session fixation.
     */
    fun rotateSessionForPrivilegeChange(oldSessionId: String, newRole: String): IssuedSessionTokens? {
        val existing = sessionsById[oldSessionId] ?: return null
        val now = clockMs()
        if (!isSessionValid(oldSessionId, now)) return null
        sessionsById[oldSessionId] = existing.copy(isInvalidated = true)
        consumedRefreshHashesByFamily.getOrPut(existing.familyId) { ConcurrentHashMap.newKeySet() }
            .add(existing.refreshTokenHash)
        val newSessionId = randomToken(32)
        val newRefresh = randomToken(32)
        val rotated = existing.copy(
            sessionId = newSessionId,
            role = newRole.trim().lowercase(),
            refreshTokenHash = sha256Hex(newRefresh),
            lastActivityMs = now,
            accessExpiresAtMs = (now + accessTtlMs).coerceAtMost(existing.absoluteExpiresAtMs),
            isInvalidated = false
        )
        sessionsById[newSessionId] = rotated
        auditTrail.record(existing.userId, existing.userId, "session_rotated", SecurityAuditOutcome.ALLOWED, "Session ID rotated after privilege change to '${rotated.role}'.")
        return IssuedSessionTokens(newSessionId, rotated.familyId, newRefresh, rotated.accessExpiresAtMs, rotated.absoluteExpiresAtMs)
    }

    /**
     * Controlled refresh-token rotation with replay detection.
     * Reusing an already-rotated refresh token invalidates the entire session family immediately.
     */
    fun rotateRefreshToken(sessionId: String, presentedRefreshToken: String): RefreshRotationResult {
        val existing = sessionsById[sessionId]
            ?: return RefreshRotationResult.Rejected("Session not found.")
        val now = clockMs()
        val presentedHash = sha256Hex(presentedRefreshToken)
        val consumedSet = consumedRefreshHashesByFamily.getOrPut(existing.familyId) { ConcurrentHashMap.newKeySet() }

        if (presentedHash in consumedSet) {
            invalidateSessionFamily(existing.familyId, "Refresh token replay detected")
            auditTrail.record(existing.userId, existing.userId, "token_replay_detected", SecurityAuditOutcome.ALERT, "Replayed refresh token invalidated entire session family.")
            return RefreshRotationResult.Rejected("Session invalidated due to suspicious token reuse.", replayDetected = true)
        }
        if (existing.isInvalidated || now >= existing.absoluteExpiresAtMs || (now - existing.lastActivityMs) > inactivityTimeoutMs) {
            sessionsById[sessionId] = existing.copy(isInvalidated = true)
            return RefreshRotationResult.Rejected("Session expired or invalidated. Please sign in again.")
        }
        if (!MessageDigest.isEqual(presentedHash.toByteArray(Charsets.UTF_8), existing.refreshTokenHash.toByteArray(Charsets.UTF_8))) {
            auditTrail.record(existing.userId, existing.userId, "invalid_refresh_token", SecurityAuditOutcome.DENIED, "Presented refresh token did not match active session.")
            return RefreshRotationResult.Rejected("Invalid refresh token.")
        }

        consumedSet.add(existing.refreshTokenHash)
        sessionsById[sessionId] = existing.copy(isInvalidated = true)
        val newSessionId = randomToken(32)
        val newRefresh = randomToken(32)
        val nextRecord = existing.copy(
            sessionId = newSessionId,
            refreshTokenHash = sha256Hex(newRefresh),
            lastActivityMs = now,
            accessExpiresAtMs = (now + accessTtlMs).coerceAtMost(existing.absoluteExpiresAtMs),
            isInvalidated = false
        )
        sessionsById[newSessionId] = nextRecord
        return RefreshRotationResult.Rotated(
            IssuedSessionTokens(newSessionId, nextRecord.familyId, newRefresh, nextRecord.accessExpiresAtMs, nextRecord.absoluteExpiresAtMs)
        )
    }

    fun isSessionValid(sessionId: String, nowMs: Long = clockMs()): Boolean {
        val record = sessionsById[sessionId] ?: return false
        if (record.isInvalidated) return false
        if (nowMs >= record.absoluteExpiresAtMs) return false
        if (nowMs >= record.accessExpiresAtMs) return false
        if ((nowMs - record.lastActivityMs) > inactivityTimeoutMs) return false
        return true
    }

    fun touchActivity(sessionId: String): Boolean {
        val now = clockMs()
        val record = sessionsById[sessionId] ?: return false
        if (!isSessionValid(sessionId, now)) return false
        sessionsById[sessionId] = record.copy(lastActivityMs = now)
        return true
    }

    fun invalidateSession(sessionId: String, reason: String = "User logged out") {
        val existing = sessionsById[sessionId] ?: return
        sessionsById[sessionId] = existing.copy(isInvalidated = true)
        auditTrail.record(existing.userId, existing.userId, "session_invalidated", SecurityAuditOutcome.ENDED, reason)
    }

    fun invalidateAllSessionsForUser(userId: String, reason: String = "Password changed or security event") {
        val clean = userId.trim()
        var count = 0
        sessionsById.forEach { (id, rec) ->
            if (rec.userId == clean && !rec.isInvalidated) {
                sessionsById[id] = rec.copy(isInvalidated = true)
                count++
            }
        }
        auditTrail.record(clean, clean, "sessions_revoked_all", SecurityAuditOutcome.REVOKED, "$reason ($count session(s) invalidated).")
    }

    private fun invalidateSessionFamily(familyId: String, reason: String) {
        sessionsById.forEach { (id, rec) ->
            if (rec.familyId == familyId && !rec.isInvalidated) {
                sessionsById[id] = rec.copy(isInvalidated = true)
            }
        }
    }

    private fun randomToken(byteLength: Int): String {
        val bytes = ByteArray(byteLength)
        random.nextBytes(bytes)
        return encoder.encodeToString(bytes)
    }

    private fun sha256Hex(raw: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
