package com.example

import com.example.data.repository.ProductAccessDecision
import com.example.data.repository.ProductRbacPolicy
import com.example.security.*
import com.example.website.InputSanitizer
import com.example.website.PasswordHasher
import org.junit.Assert.*
import org.junit.Test

class SecurityAndAccessControlTest {

    @Test
    fun productRbac_featureFlagNeverBypassesRoleCheck() {
        // Customer MUST remain denied even when ownerAccessEnabled feature flag is true!
        val decision = ProductRbacPolicy.canMutateProductConfig(
            isLoggedIn = true,
            userRole = "customer",
            ownerAccessEnabled = true
        )
        assertTrue(decision is ProductAccessDecision.Denied)

        // Unauthenticated owner MUST remain denied even when feature flag is true!
        assertTrue(
            ProductRbacPolicy.canMutateProductConfig(
                isLoggedIn = false,
                userRole = "owner",
                ownerAccessEnabled = true
            ) is ProductAccessDecision.Denied
        )

        // Verified owner/admin remains allowed
        assertTrue(
            ProductRbacPolicy.canMutateProductConfig(
                isLoggedIn = true,
                userRole = "owner",
                ownerAccessEnabled = false
            ) is ProductAccessDecision.Allowed
        )
    }

    @Test
    fun roleAccessGuard_enforcesServerRoleAndImmediateRevocation() {
        val audit = SecurityAuditTrail()
        val regularUser = VerifiedAuthContext(uid = "u1", verifiedRole = "user", isAuthenticated = true, tokenIssuedAtMs = 1000L)
        val ownerUser = VerifiedAuthContext(uid = "o1", verifiedRole = "owner", isAuthenticated = true, tokenIssuedAtMs = 1000L)
        val revokedOwner = ownerUser.copy(revokedBeforeMs = 2000L) // token issued before revocation
        val disabledOwner = ownerUser.copy(isDisabled = true)

        assertTrue(RoleAccessGuard.requireOwnerOrAdmin(regularUser, "delete_product", audit) is AccessCheckResult.Denied)
        assertTrue(RoleAccessGuard.requireOwnerOrAdmin(revokedOwner, "delete_product", audit) is AccessCheckResult.Denied)
        assertTrue(RoleAccessGuard.requireOwnerOrAdmin(disabledOwner, "delete_product", audit) is AccessCheckResult.Denied)
        assertTrue(RoleAccessGuard.requireOwnerOrAdmin(ownerUser, "delete_product", audit) is AccessCheckResult.Granted)

        // Reject client-supplied role tampering
        assertTrue(RoleAccessGuard.rejectClientRoleTampering("user", "owner") is AccessCheckResult.Denied)
        assertTrue(RoleAccessGuard.rejectClientRoleTampering("customer", "admin") is AccessCheckResult.Denied)
        assertTrue(RoleAccessGuard.rejectClientRoleTampering("owner", "owner") is AccessCheckResult.Granted)

        // Audit trail captured every check
        assertEquals(4, audit.snapshot().size)
    }

    @Test
    fun slidingWindowRateLimiter_blocksBurstAndResetsAfterWindow() {
        var now = 1_000L
        val limiter = SlidingWindowRateLimiter(maxRequests = 3, windowMs = 10_000L, clockMs = { now })

        assertTrue(limiter.checkAndRecord("u1") is RateLimitDecision.Allowed)
        assertTrue(limiter.checkAndRecord("u1") is RateLimitDecision.Allowed)
        assertTrue(limiter.checkAndRecord("u1") is RateLimitDecision.Allowed)
        assertTrue(limiter.checkAndRecord("u1") is RateLimitDecision.Throttled)

        // Different key unaffected
        assertTrue(limiter.checkAndRecord("u2") is RateLimitDecision.Allowed)

        // After window expires, allowed again
        now += 10_001L
        assertTrue(limiter.checkAndRecord("u1") is RateLimitDecision.Allowed)
    }

    @Test
    fun remoteSessionController_requiresExplicitConsentScopesActionsAndRevokesImmediately() {
        var now = 100_000L
        val audit = SecurityAuditTrail()
        val ctrl = RemoteSessionSecurityController(auditTrail = audit, clockMs = { now })

        val regularUser = VerifiedAuthContext(uid = "alice", verifiedRole = "user", isAuthenticated = true, tokenIssuedAtMs = now)
        val otherUser = VerifiedAuthContext(uid = "bob", verifiedRole = "user", isAuthenticated = true, tokenIssuedAtMs = now)
        val owner = VerifiedAuthContext(uid = "owner", verifiedRole = "owner", isAuthenticated = true, tokenIssuedAtMs = now)

        // Regular user cannot request remote control
        assertTrue(
            ctrl.requestSession(regularUser, "bob", "Fake Support", "Read data", listOf("read_logs")).isFailure
        )

        // Owner request MUST start pending with consentGranted = false
        val session = ctrl.requestSession(
            requester = owner,
            targetUserId = "alice",
            controllerLabel = "Verified Store Support",
            purpose = "Diagnose sync issue",
            allowedActions = listOf("view_diagnostics"),
            durationMs = 60_000L
        ).getOrThrow()
        assertFalse(session.consentGranted)
        assertEquals(RemoteSessionStatus.PENDING_CONSENT, session.status)

        // Cannot perform any action BEFORE consent
        assertTrue(ctrl.canPerformRemoteAction(owner, session.sessionId, "view_diagnostics") is AccessCheckResult.Denied)

        // Neither controller nor unrelated user can self-grant consent
        assertTrue(ctrl.grantConsent(owner, session.sessionId).isFailure)
        assertTrue(ctrl.grantConsent(otherUser, session.sessionId).isFailure)

        // Target user explicitly grants consent
        val active = ctrl.grantConsent(regularUser, session.sessionId).getOrThrow()
        assertTrue(active.consentGranted)
        assertEquals(RemoteSessionStatus.ACTIVE, active.status)

        // Allowed action succeeds; out-of-scope action is DENIED
        assertTrue(ctrl.canPerformRemoteAction(owner, session.sessionId, "view_diagnostics") is AccessCheckResult.Granted)
        assertTrue(ctrl.canPerformRemoteAction(owner, session.sessionId, "delete_orders") is AccessCheckResult.Denied)

        // Target user revokes immediately -> further actions denied & cannot be re-activated
        val revoked = ctrl.revokeSession(regularUser, session.sessionId, "Done troubleshooting").getOrThrow()
        assertFalse(revoked.consentGranted)
        assertEquals(RemoteSessionStatus.REVOKED, revoked.status)
        assertTrue(ctrl.canPerformRemoteAction(owner, session.sessionId, "view_diagnostics") is AccessCheckResult.Denied)
        assertTrue(ctrl.grantConsent(regularUser, session.sessionId).isFailure)
    }

    @Test
    fun inputSanitizerAndPasswordHasher_blockUnsafeUrlsAndVerifyPbkdf2() {
        assertTrue(InputSanitizer.validateSafeHttpsUrl("http://example.com").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://127.0.0.1/api").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://169.254.169.254/latest").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://10.0.0.5/internal").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://localhost/admin").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://example.com/api").isSuccess)

        val hashed = PasswordHasher.hashPin("4829")
        assertTrue(hashed.startsWith("pbkdf2$"))
        assertTrue(PasswordHasher.verifyPin("4829", hashed))
        assertFalse(PasswordHasher.verifyPin("1234", hashed))
    }
}
