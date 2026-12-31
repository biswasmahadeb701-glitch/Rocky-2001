package com.example

import com.example.security.*
import com.example.website.PasswordHasher
import com.example.website.TotpManager
import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

class AuthSessionAndAccountProtectionTest {

    @Test
    fun sessionManager_handlesTimeoutsRotationReplayAndRevocation() {
        var now = 1_000_000L
        val alerts = mutableListOf<SecurityAuditEntry>()
        val trail = SecurityAuditTrail(onSecurityAlert = { alerts += it })
        val manager = AuthSessionManager(
            auditTrail = trail,
            accessTtlMs = 15 * 60_000L,
            inactivityTimeoutMs = 10 * 60_000L,
            absoluteLifetimeMs = 60 * 60_000L,
            clockMs = { now }
        )

        val initial = manager.createSession("owner@example.com", "user")
        assertTrue(initial.sessionId.length >= 40)
        assertTrue(manager.isSessionValid(initial.sessionId))

        // Session ID rotates on privilege escalation / role change
        val escalated = manager.rotateSessionForPrivilegeChange(initial.sessionId, "owner")
        assertNotNull(escalated)
        assertFalse(manager.isSessionValid(initial.sessionId))
        assertTrue(manager.isSessionValid(escalated!!.sessionId))
        assertNotEquals(initial.sessionId, escalated.sessionId)

        // Refresh token rotates cleanly once
        val rotated = manager.rotateRefreshToken(escalated.sessionId, escalated.refreshToken)
        assertTrue(rotated is RefreshRotationResult.Rotated)
        val rotatedTokens = (rotated as RefreshRotationResult.Rotated).tokens
        assertFalse(manager.isSessionValid(escalated.sessionId))
        assertTrue(manager.isSessionValid(rotatedTokens.sessionId))

        // Replaying the consumed refresh token invalidates the entire session family and raises an ALERT
        val replay = manager.rotateRefreshToken(rotatedTokens.sessionId, escalated.refreshToken)
        assertTrue(replay is RefreshRotationResult.Rejected)
        assertTrue((replay as RefreshRotationResult.Rejected).replayDetected)
        assertFalse(manager.isSessionValid(rotatedTokens.sessionId))
        assertTrue(alerts.any { it.outcome == SecurityAuditOutcome.ALERT && it.action == "token_replay_detected" })

        // Inactivity timeout invalidates session
        val s2 = manager.createSession("user@example.com", "user")
        now += 11 * 60_000L
        assertFalse(manager.isSessionValid(s2.sessionId))

        // Password change / global logout invalidates all active sessions for user
        val s3 = manager.createSession("alice@example.com", "user")
        val s4 = manager.createSession("alice@example.com", "user")
        manager.invalidateAllSessionsForUser("alice@example.com", "Password changed")
        assertFalse(manager.isSessionValid(s3.sessionId))
        assertFalse(manager.isSessionValid(s4.sessionId))
    }

    @Test
    fun passwordHasher_usesStrongSaltedPbkdf2WithBoundsAndLegacyUpgrade() {
        val h1 = PasswordHasher.hashPassword("CorrectHorseBatteryStaple99")
        val h2 = PasswordHasher.hashPassword("CorrectHorseBatteryStaple99")
        assertTrue(h1.startsWith("pbkdf2\$210000\$"))
        assertNotEquals("Unique salt must yield distinct hashes", h1, h2)
        assertTrue(PasswordHasher.verifyPassword("CorrectHorseBatteryStaple99", h1))
        assertFalse(PasswordHasher.verifyPassword("WrongPassphrase99", h1))
        assertFalse(PasswordHasher.needsRehash(h1))

        // Legacy SHA-256 hash still verifies for smooth migration, and flags needsRehash = true
        val legacyHex = MessageDigest.getInstance("SHA-256")
            .digest("subhom_admin:847291".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        assertTrue(PasswordHasher.verifyPin("847291", legacyHex))
        assertTrue(PasswordHasher.needsRehash(legacyHex))

        // Tampered excessive iteration count is rejected safely
        assertFalse(PasswordHasher.verifySecret("test", "pbkdf2\$99999999\$AAAA\$BBBB"))
        assertFalse(PasswordHasher.verifySecret("test", "pbkdf2\$10\$AAAA\$BBBB"))
    }

    @Test
    fun passwordPolicyValidator_blocksWeakCommonBreachedAndComputesKAnonymityPrefix() {
        assertTrue(PasswordPolicyValidator.validatePassword("password123") is PasswordPolicyResult.Rejected)
        assertTrue(PasswordPolicyValidator.validatePassword("short") is PasswordPolicyResult.Rejected)
        assertTrue(PasswordPolicyValidator.validatePassword("aaaaaaaaaaaa") is PasswordPolicyResult.Rejected)
        assertTrue(PasswordPolicyValidator.validatePassword("myrahulsecret123", accountEmail = "rahul@example.com") is PasswordPolicyResult.Rejected)
        assertTrue(PasswordPolicyValidator.validatePassword("unique-passphrase-2026", isPreviouslyCompromised = { true }) is PasswordPolicyResult.Rejected)
        assertTrue(PasswordPolicyValidator.validatePassword("river lantern cedar maple") is PasswordPolicyResult.Valid)

        assertTrue(PasswordPolicyValidator.validateNewPin("1234") is PasswordPolicyResult.Rejected)
        assertTrue(PasswordPolicyValidator.validateNewPin("000000") is PasswordPolicyResult.Rejected)
        assertTrue(PasswordPolicyValidator.validateNewPin("987654") is PasswordPolicyResult.Rejected)
        assertTrue(PasswordPolicyValidator.validateNewPin("583920") is PasswordPolicyResult.Valid)

        val (prefix, suffix) = PasswordPolicyValidator.sha1KAnonymityParts("password")
        assertEquals(5, prefix.length)
        assertEquals(35, suffix.length)
        assertEquals("5BAA6", prefix)
    }

    @Test
    fun accountLockoutGuard_enforcesCooldownsStepUpAndRecovery() {
        var now = 10_000L
        val guard = AccountLockoutGuard(
            maxAccountAttemptsPerWindow = 5,
            maxSourceAttemptsPerWindow = 20,
            windowMs = 5 * 60_000L,
            verificationThreshold = 3,
            clockMs = { now }
        )

        repeat(3) { guard.recordFailure("owner@example.com") }
        val mid = guard.checkAllowed("owner@example.com", "ip-1")
        assertTrue(mid is LockoutCheckResult.Allowed)
        assertTrue((mid as LockoutCheckResult.Allowed).requiresAdditionalVerification)

        guard.recordFailure("owner@example.com")
        val lock = guard.recordFailure("owner@example.com")
        assertNotNull(lock)
        assertTrue(guard.checkAllowed("owner@example.com", "ip-1") is LockoutCheckResult.LockedOut)

        // Advances past 5-min cooldown -> user can try again
        now += 5 * 60_000L + 1L
        assertTrue(guard.checkAllowed("owner@example.com", "ip-1") is LockoutCheckResult.Allowed)

        guard.recordSuccess("owner@example.com", "ip-1")
        val clean = guard.checkAllowed("owner@example.com", "ip-1") as LockoutCheckResult.Allowed
        assertFalse(clean.requiresAdditionalVerification)
        assertEquals(0, clean.recentFailures)
    }

    @Test
    fun totpManager_blocksCodeReplayAndSupportsSingleUseRecoveryCodes() {
        val secret = TotpManager.generateSecretBase32()
        val epoch = 1_700_000_010L
        val code = TotpManager.generateCode(secret, epoch)

        val firstStep = TotpManager.verifyCodeWithStep(secret, code, lastAcceptedStep = Long.MIN_VALUE, epochSeconds = epoch)
        assertNotNull(firstStep)
        // Same code in same 30s window must be rejected on replay
        val replayed = TotpManager.verifyCodeWithStep(secret, code, lastAcceptedStep = firstStep!!, epochSeconds = epoch)
        assertNull(replayed)

        // Single-use recovery codes stored strictly as salted PBKDF2 hashes
        val recoveryCodes = TotpManager.generateRecoveryCodes(4)
        assertEquals(4, recoveryCodes.size)
        val hashes = recoveryCodes.map { PasswordHasher.hashSecret(TotpManager.normalizeRecoveryCode(it)) }

        val firstUse = TotpManager.consumeRecoveryCode(recoveryCodes[0], hashes)
        assertNotNull(firstUse)
        assertEquals(3, firstUse!!.second.size)

        // Reusing the same recovery code must fail
        val secondUse = TotpManager.consumeRecoveryCode(recoveryCodes[0], firstUse.second)
        assertNull(secondUse)
    }

    @Test
    fun logRedactorAndSecureCookiePolicy_maskSecretsAndEnforceFlags() {
        val raw = """Login failed: Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.secret {"password":"MySecret123","recoveryCode":"ABCD-EFGH"} token=ghp_1234567890abcdef123456 Cookie: subhom_session=xyz999"""
        val redacted = LogRedactor.redact(raw)
        assertFalse(redacted.contains("MySecret123"))
        assertFalse(redacted.contains("ABCD-EFGH"))
        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(redacted.contains("ghp_1234567890abcdef123456"))
        assertFalse(redacted.contains("xyz999"))
        assertTrue(redacted.contains("[REDACTED]"))

        val trail = SecurityAuditTrail()
        val entry = trail.record("u1", "u1", "auth_test", SecurityAuditOutcome.DENIED, raw)
        assertFalse(entry.details.contains("MySecret123"))

        val header = SecureCookiePolicy().toSetCookieHeader("opaqueSessionId123")
        assertTrue(header.contains("HttpOnly"))
        assertTrue(header.contains("Secure"))
        assertTrue(header.contains("SameSite=Strict"))
    }
}
