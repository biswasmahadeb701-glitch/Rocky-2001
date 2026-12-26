package com.example

import com.example.emergency.*
import org.junit.Assert.*
import org.junit.Test

class EmergencyServiceUnitTest {

    @Test
    fun roleParsing_failsClosedToPublicUser() {
        assertEquals(EmergencyAccountRole.OWNER, EmergencyAccountRole.fromServerCode("owner"))
        assertEquals(EmergencyAccountRole.OWNER, EmergencyAccountRole.fromServerCode(" OWNER "))
        assertEquals(EmergencyAccountRole.PUBLIC_USER, EmergencyAccountRole.fromServerCode("admin"))
        assertEquals(EmergencyAccountRole.PUBLIC_USER, EmergencyAccountRole.fromServerCode("super_admin"))
        assertEquals(EmergencyAccountRole.PUBLIC_USER, EmergencyAccountRole.fromServerCode(null))
        assertEquals(EmergencyAccountRole.PUBLIC_USER, EmergencyAccountRole.fromServerCode(""))
    }

    @Test
    fun authValidator_enforcesThreePrimaryFieldsAndPasswordRules() {
        assertTrue(
            EmergencyAuthValidator.validateAuthForm("", "a@b.com", "Pass1234", true) is EmergencyValidationResult.Invalid
        )
        assertTrue(
            EmergencyAuthValidator.validateAuthForm("My Biz", "bad-email", "Pass1234", true) is EmergencyValidationResult.Invalid
        )
        assertTrue(
            EmergencyAuthValidator.validateAuthForm("My Biz", "a@b.com", "short1", true) is EmergencyValidationResult.Invalid
        )
        assertTrue(
            EmergencyAuthValidator.validateAuthForm("My Biz", "a@b.com", "onlyletters", true) is EmergencyValidationResult.Invalid
        )
        assertTrue(
            EmergencyAuthValidator.validateAuthForm("Subhom Bazaar", "owner@example.com", "Secure123", true) is EmergencyValidationResult.Valid
        )
        assertTrue(
            EmergencyAuthValidator.validateAuthForm("Subhom Bazaar", "owner@example.com", "pass", false) is EmergencyValidationResult.Valid
        )
    }

    @Test
    fun biometricUnlock_neverGrantsOwnerAccessWithoutServerVerification() {
        val future = System.currentTimeMillis() + 60_000L
        assertTrue(
            EmergencySecurityPolicy.canAttemptBiometricUnlock(
                biometricEnabled = true,
                hasStoredEncryptedToken = true,
                tokenRevoked = false,
                expiresAtEpochMs = future
            )
        )
        assertFalse(
            EmergencySecurityPolicy.canAttemptBiometricUnlock(
                biometricEnabled = true,
                hasStoredEncryptedToken = true,
                tokenRevoked = true,
                expiresAtEpochMs = future
            )
        )
        assertFalse(
            EmergencySecurityPolicy.canAttemptBiometricUnlock(
                biometricEnabled = true,
                hasStoredEncryptedToken = true,
                tokenRevoked = false,
                expiresAtEpochMs = System.currentTimeMillis() - 1000L
            )
        )

        val unverifiedSession = EmergencySession(
            userId = "u1",
            email = "owner@example.com",
            role = EmergencyAccountRole.OWNER,
            permissions = setOf(EmergencyOwnerPermission.TRANSFER_OWNERSHIP),
            accessToken = "tok",
            expiresAtEpochMs = future,
            serverVerifiedAtEpochMs = 0L // Not verified by server
        )
        assertFalse(unverifiedSession.isVerifiedOwner())
        assertFalse(unverifiedSession.hasOwnerPermission(EmergencyOwnerPermission.TRANSFER_OWNERSHIP))

        val publicSession = unverifiedSession.copy(
            role = EmergencyAccountRole.PUBLIC_USER,
            serverVerifiedAtEpochMs = System.currentTimeMillis()
        )
        assertFalse(publicSession.isVerifiedOwner())
        assertTrue(
            EmergencySecurityPolicy.extractPermissionsForVerifiedRole(
                EmergencyAccountRole.PUBLIC_USER,
                listOf("transfer_ownership", "manage_website_updates")
            ).isEmpty()
        )
    }

    @Test
    fun ownershipTransfer_preservesImmutableDomainAndIsolatesPhotoKeys() {
        val lockedDomain = EmergencySecurityPolicy.enforceImmutableDomain(
            existingDomain = "mahadebrajlakshibiswassubhom.com",
            requestedDomain = "https://attacker-domain.example"
        )
        assertEquals("mahadebrajlakshibiswassubhom.com", lockedDomain)

        assertTrue(
            EmergencyAuthValidator.validateOwnershipTransfer(
                currentOwnerEmail = "owner@example.com",
                newOwnerEmail = "owner@example.com",
                confirmText = "TRANSFER"
            ) is EmergencyValidationResult.Invalid
        )
        assertTrue(
            EmergencyAuthValidator.validateOwnershipTransfer(
                currentOwnerEmail = "owner@example.com",
                newOwnerEmail = "newowner@example.com",
                confirmText = "YES"
            ) is EmergencyValidationResult.Invalid
        )
        assertTrue(
            EmergencyAuthValidator.validateOwnershipTransfer(
                currentOwnerEmail = "owner@example.com",
                newOwnerEmail = "newowner@example.com",
                confirmText = "TRANSFER"
            ) is EmergencyValidationResult.Valid
        )

        val keyA = EmergencySecurityPolicy.computeAccountKey("alice@example.com")
        val keyB = EmergencySecurityPolicy.computeAccountKey("bob@example.com")
        assertNotEquals(keyA, keyB)
        assertEquals(keyA, EmergencySecurityPolicy.computeAccountKey(" ALICE@EXAMPLE.COM "))
    }

    @Test
    fun multiFactorOwnerVerification_requiresAllFactorsAndFailsClosed() {
        val now = System.currentTimeMillis()
        val future = now + 60_000L
        val allPerms = setOf(
            EmergencyOwnerPermission.MANAGE_WEBSITE_UPDATES,
            EmergencyOwnerPermission.TRANSFER_OWNERSHIP
        )

        val fullyVerifiedOwner = EmergencySession(
            userId = "owner-1",
            businessName = "Subhom Bazaar",
            email = "owner@example.com",
            role = EmergencyAccountRole.OWNER,
            permissions = allPerms,
            profilePhotoUrl = "https://example.com/owner.jpg",
            accessToken = "valid-token",
            expiresAtEpochMs = future,
            tokenRevoked = false,
            serverVerifiedAtEpochMs = now,
            lockedByBiometric = false,
            ownerPhotoVerifiedAtEpochMs = now,
            ownerBiometricVerifiedAtEpochMs = now
        )

        // All 3 factors + active server-verified OWNER session => allowed
        assertTrue(fullyVerifiedOwner.isFullyVerifiedOwner(now))
        assertTrue(fullyVerifiedOwner.hasFullOwnerPermission(EmergencyOwnerPermission.MANAGE_WEBSITE_UPDATES, now))
        assertTrue(fullyVerifiedOwner.hasFullOwnerPermission(EmergencyOwnerPermission.TRANSFER_OWNERSHIP, now))

        // PUBLIC_USER with photo + biometric timestamps set => STILL blocked
        val publicWithProofs = fullyVerifiedOwner.copy(role = EmergencyAccountRole.PUBLIC_USER)
        assertFalse(publicWithProofs.isFullyVerifiedOwner(now))
        assertFalse(publicWithProofs.hasFullOwnerPermission(EmergencyOwnerPermission.MANAGE_WEBSITE_UPDATES, now))

        // OWNER missing photograph verification or photo URL => blocked
        assertFalse(fullyVerifiedOwner.copy(ownerPhotoVerifiedAtEpochMs = 0L).isFullyVerifiedOwner(now))
        assertFalse(fullyVerifiedOwner.copy(profilePhotoUrl = "").isFullyVerifiedOwner(now))

        // OWNER missing biometric verification => blocked
        assertFalse(fullyVerifiedOwner.copy(ownerBiometricVerifiedAtEpochMs = 0L).isFullyVerifiedOwner(now))

        // OWNER missing server credential verification => blocked
        assertFalse(fullyVerifiedOwner.copy(serverVerifiedAtEpochMs = 0L).isFullyVerifiedOwner(now))

        // Revoked, expired, or locked session => fails closed even with all timestamps set
        assertFalse(fullyVerifiedOwner.copy(tokenRevoked = true).isFullyVerifiedOwner(now))
        assertFalse(fullyVerifiedOwner.copy(expiresAtEpochMs = now - 1000L).isFullyVerifiedOwner(now))
        assertFalse(fullyVerifiedOwner.copy(lockedByBiometric = true).isFullyVerifiedOwner(now))
    }

    @Test
    fun operatingModes_andPinOtpValidator_enforceFailClosedPolicy() {
        val now = System.currentTimeMillis()
        val future = now + 60_000L

        val ownerSession = EmergencySession(
            userId = "owner-1",
            businessName = "Subhom Bazaar",
            email = "owner@example.com",
            role = EmergencyAccountRole.OWNER,
            permissions = setOf(EmergencyOwnerPermission.MANAGE_WEBSITE_UPDATES),
            profilePhotoUrl = "https://example.com/ref.png",
            accessToken = "tok",
            expiresAtEpochMs = future,
            serverVerifiedAtEpochMs = now,
            ownerPhotoVerifiedAtEpochMs = now,
            ownerBiometricVerifiedAtEpochMs = now
        )
        assertEquals(EmergencyOperatingMode.OWNER_ORIGINAL, ownerSession.resolveOperatingMode(now))

        // Missing reference photo or failed biometric switches automatically to PUBLIC_DUPLICATE
        assertEquals(
            EmergencyOperatingMode.PUBLIC_DUPLICATE,
            ownerSession.copy(ownerPhotoVerifiedAtEpochMs = 0L).resolveOperatingMode(now)
        )
        assertEquals(
            EmergencyOperatingMode.PUBLIC_DUPLICATE,
            ownerSession.copy(ownerBiometricVerifiedAtEpochMs = 0L).resolveOperatingMode(now)
        )
        assertEquals(
            EmergencyOperatingMode.PUBLIC_DUPLICATE,
            ownerSession.copy(role = EmergencyAccountRole.PUBLIC_USER).resolveOperatingMode(now)
        )
        assertEquals(
            EmergencyOperatingMode.PUBLIC_DUPLICATE,
            EmergencySession().resolveOperatingMode(now)
        )

        // PIN/OTP format validator (server performs actual secret verification)
        assertTrue(EmergencyAuthValidator.validatePinOrOtp("1234") is EmergencyValidationResult.Valid)
        assertTrue(EmergencyAuthValidator.validatePinOrOtp("987654") is EmergencyValidationResult.Valid)
        assertTrue(EmergencyAuthValidator.validatePinOrOtp("12") is EmergencyValidationResult.Invalid)
        assertTrue(EmergencyAuthValidator.validatePinOrOtp("12ab") is EmergencyValidationResult.Invalid)
        assertTrue(EmergencyAuthValidator.validatePinOrOtp("123456789") is EmergencyValidationResult.Invalid)
    }

    @Test
    fun loginOutcomeParser_enforcesTwoStageOwnerStepUpAndPublicFailClosed() {
        val now = System.currentTimeMillis()
        val future = now + 120_000L

        // Public login response with attacker-injected permissions => PUBLIC_USER with empty permissions
        val publicJson = """
            {"role":"public","userId":"pub-1","businessName":"Shop","email":"u@example.com",
             "accessToken":"pub-tok","expiresAtEpochMs":$future,
             "permissions":["transfer_ownership","manage_website_updates"]}
        """.trimIndent()
        val pubRes = EmergencyServiceApiClient.parseLoginOutcome(publicJson, "Shop", "u@example.com")
        assertTrue(pubRes.success)
        assertTrue(pubRes.data is EmergencyLoginOutcome.PublicSession)
        val pubSession = (pubRes.data as EmergencyLoginOutcome.PublicSession).session
        assertEquals(EmergencyAccountRole.PUBLIC_USER, pubSession.role)
        assertTrue(pubSession.permissions.isEmpty())
        assertFalse(pubSession.isVerifiedOwner())

        // Owner login payload missing stepUpRequired/challengeId => rejected (fail-closed)
        val unsafeOwnerJson = """
            {"role":"owner","emailMatched":true,"passwordMatched":true,"stepUpRequired":false,
             "ownerAccessToken":"should-be-ignored"}
        """.trimIndent()
        val unsafeRes = EmergencyServiceApiClient.parseLoginOutcome(unsafeOwnerJson, "Biz", "o@example.com")
        assertFalse(unsafeRes.success)
        assertNull(unsafeRes.data)

        // Valid Owner challenge response => returns OwnerStepUpChallenge (no owner token yet)
        val challengeJson = """
            {"role":"owner","businessName":"Subhom Bazaar","email":"o@example.com",
             "emailMatched":true,"passwordMatched":true,"stepUpRequired":true,
             "challengeId":"chl-123","challengeNonce":"nonce-abc",
             "challengeExpiresAtEpochMs":$future}
        """.trimIndent()
        val chlRes = EmergencyServiceApiClient.parseLoginOutcome(challengeJson, "Subhom Bazaar", "o@example.com")
        assertTrue(chlRes.success)
        assertTrue(chlRes.data is EmergencyLoginOutcome.OwnerStepUpChallenge)
        val challenge = (chlRes.data as EmergencyLoginOutcome.OwnerStepUpChallenge).challenge
        assertTrue(challenge.isValidForStepUp(now))
        assertFalse(challenge.isValidForStepUp(future + 1000L))
        assertFalse(challenge.copy(passwordMatched = false).isValidForStepUp(now))

        val payload = EmergencySecurityPolicy.buildStepUpSigningPayload("chl-123", "nonce-abc", "ABCDEF", now)
        assertEquals("chl-123|nonce-abc|abcdef|$now", payload)

        val dirtyStepUp = OwnerStepUpState(
            activeChallenge = challenge,
            emailVerified = true,
            passwordVerified = true,
            photographCaptured = true,
            biometricVerified = true
        )
        assertTrue(dirtyStepUp.isAwaitingStepUp)
        assertFalse(dirtyStepUp.hasAllRequiredChecks)

        val cleared = dirtyStepUp.cleared()
        assertFalse(cleared.isAwaitingStepUp)
        assertFalse(cleared.emailVerified)
        assertFalse(cleared.passwordVerified)
        assertFalse(cleared.photographCaptured)
        assertFalse(cleared.biometricVerified)
        assertFalse(cleared.serverConfirmed)
        assertNull(cleared.activeChallenge)
    }
}
