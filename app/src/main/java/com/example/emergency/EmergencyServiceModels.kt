package com.example.emergency

import java.security.MessageDigest

enum class EmergencyAccountRole(val serverCode: String, val displayLabel: String) {
    PUBLIC_USER("public", "Public User"),
    OWNER("owner", "Verified Owner");

    companion object {
        /**
         * Fail-closed RBAC parser: only an exact server-verified "owner" value grants Owner role.
         * Everything else ("public", "public_user", null, unknown) strictly defaults to PUBLIC_USER.
         */
        fun fromServerCode(raw: String?): EmergencyAccountRole =
            if (raw?.trim().equals("owner", ignoreCase = true)) OWNER else PUBLIC_USER
    }
}

enum class EmergencyOwnerPermission(val code: String, val label: String) {
    MANAGE_BUSINESS_SETTINGS("manage_business_settings", "Manage Business Settings"),
    MANAGE_COMMISSIONS_DELIVERY("manage_commissions_delivery", "Commissions & Delivery Charges"),
    MANAGE_HOSTING_DOMAIN("manage_hosting_domain", "Hosting & Domain Alerts"),
    MANAGE_WEBSITE_UPDATES("manage_website_updates", "Website Updates & Sync"),
    TRANSFER_OWNERSHIP("transfer_ownership", "Business Ownership Transfer"),
    MANAGE_BACKUPS("manage_backups", "Cloud Backup & Recovery");

    companion object {
        fun fromCodes(codes: Collection<String>): Set<EmergencyOwnerPermission> {
            val normalized = codes.map { it.trim().lowercase() }.toSet()
            return entries.filter { it.code in normalized }.toSet()
        }
    }
}

/**
 * Dual operating mode model for Emergency & Owner Management:
 * - OWNER_ORIGINAL: Full administrative control & private dashboard (only after ALL verifications + server token).
 * - PUBLIC_DUPLICATE: Authorized public features & emergency options only (fail-closed default).
 */
enum class EmergencyOperatingMode(
    val code: String,
    val displayLabel: String,
    val description: String
) {
    OWNER_ORIGINAL(
        code = "owner_original",
        displayLabel = "Original Mode (Owner Mode)",
        description = "Full administrative control, private dashboard, restricted tools, and main system configuration."
    ),
    PUBLIC_DUPLICATE(
        code = "public_duplicate",
        displayLabel = "Duplicate Mode (Public Mode)",
        description = "Authorized public features and emergency options only. Private settings and data remain hidden."
    );
}

/**
 * Short-lived server challenge issued by POST /api/auth/emergency/login when
 * the server confirms email & password belong to the Owner account.
 * No owner access token exists until POST /api/auth/owner/verify-step-up succeeds.
 */
data class OwnerStepUpChallengeData(
    val businessName: String,
    val email: String,
    val challengeId: String,
    val challengeNonce: String = "",
    val expiresAtEpochMs: Long = 0L,
    val emailMatched: Boolean = false,
    val passwordMatched: Boolean = false,
    val stepUpRequired: Boolean = true,
    val domain: String = EmergencySecurityPolicy.DEFAULT_DOMAIN
) {
    fun isValidForStepUp(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        emailMatched &&
            passwordMatched &&
            stepUpRequired &&
            challengeId.isNotBlank() &&
            (expiresAtEpochMs <= 0L || nowEpochMs < expiresAtEpochMs)
}

/**
 * Outcome returned by POST /api/auth/emergency/login.
 */
sealed interface EmergencyLoginOutcome {
    data class PublicSession(val session: EmergencySession) : EmergencyLoginOutcome
    data class OwnerStepUpChallenge(val challenge: OwnerStepUpChallengeData) : EmergencyLoginOutcome
}

/**
 * Cryptographic proof produced by Android Keystore EC P-256 key inside BiometricPrompt.CryptoObject.
 * The server verifies signatureBase64 against publicKeySpkiBase64 over signedPayload.
 */
data class BiometricCryptoProof(
    val deviceKeyId: String,
    val publicKeySpkiBase64: String,
    val signedPayload: String,
    val signatureBase64: String,
    val biometricType: String = "BIOMETRIC_STRONG"
)

data class OwnerStepUpState(
    val activeChallenge: OwnerStepUpChallengeData? = null,
    val emailVerified: Boolean = false,
    val passwordVerified: Boolean = false,
    val photographCaptured: Boolean = false,
    val photographVerified: Boolean = false,
    val faceScanVerified: Boolean = false,
    val fingerprintVerified: Boolean = false,
    val biometricVerified: Boolean = false,
    val serverConfirmed: Boolean = false,
    val capturedPhotoMime: String = "",
    val capturedPhotoSha256: String = "",
    val capturedPhotoAtEpochMs: Long = 0L,
    val isSubmitting: Boolean = false,
    val statusNote: String? = null,
    val errorMessage: String? = null
) {
    val isAwaitingStepUp: Boolean
        get() = activeChallenge != null && !serverConfirmed

    val hasAllRequiredChecks: Boolean
        get() = emailVerified &&
            passwordVerified &&
            photographVerified &&
            biometricVerified &&
            serverConfirmed

    fun cleared(): OwnerStepUpState = OwnerStepUpState()
}

data class OwnerPhotoAuditRecord(
    val auditId: String,
    val accountKey: String,
    val previousPhotoUrl: String,
    val newPhotoUrl: String,
    val replacedAtEpochMs: Long,
    val verificationMethod: String,
    val notes: String = ""
)

data class ModeSyncStatus(
    val lastSyncedAtEpochMs: Long = 0L,
    val ownerLayerProtected: Boolean = true,
    val publicLayerSynced: Boolean = true,
    val statusText: String = "Separate security layers active • Sync ready"
)

data class EmergencySession(
    val userId: String = "",
    val businessName: String = "",
    val email: String = "",
    val role: EmergencyAccountRole = EmergencyAccountRole.PUBLIC_USER,
    val permissions: Set<EmergencyOwnerPermission> = emptySet(),
    val profilePhotoUrl: String = "",
    val immutableDomain: String = EmergencySecurityPolicy.DEFAULT_DOMAIN,
    val accessToken: String = "",
    val expiresAtEpochMs: Long = 0L,
    val tokenRevoked: Boolean = false,
    val serverVerifiedAtEpochMs: Long = 0L,
    val lockedByBiometric: Boolean = false,
    val ownerPhotoVerifiedAtEpochMs: Long = 0L,
    val ownerBiometricVerifiedAtEpochMs: Long = 0L
) {
    val isAuthenticated: Boolean
        get() = userId.isNotBlank() && accessToken.isNotBlank() && !tokenRevoked

    fun isExpired(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        expiresAtEpochMs <= 0L || nowEpochMs >= expiresAtEpochMs

    fun isActiveSession(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        isAuthenticated && !isExpired(nowEpochMs) && !lockedByBiometric

    fun isCredentialsVerified(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        isActiveSession(nowEpochMs) && serverVerifiedAtEpochMs > 0L

    val isOwnerPhotoVerified: Boolean
        get() = ownerPhotoVerifiedAtEpochMs > 0L && profilePhotoUrl.isNotBlank()

    val isOwnerBiometricVerified: Boolean
        get() = ownerBiometricVerifiedAtEpochMs > 0L

    fun isVerifiedOwner(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        isCredentialsVerified(nowEpochMs) && role == EmergencyAccountRole.OWNER

    /**
     * Full Owner access gate for sensitive controls and ownership transfer.
     * Requires ALL factors simultaneously:
     * 1. Active, non-revoked, non-expired server-issued ownerAccessToken (OWNER role)
     * 2. Server-verified live photograph
     * 3. Hardware cryptographic biometric verification bound to the server challenge
     */
    fun isFullyVerifiedOwner(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        isVerifiedOwner(nowEpochMs) &&
            isOwnerPhotoVerified &&
            isOwnerBiometricVerified

    fun hasOwnerPermission(
        permission: EmergencyOwnerPermission,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean = isVerifiedOwner(nowEpochMs) && permissions.contains(permission)

    fun hasFullOwnerPermission(
        permission: EmergencyOwnerPermission,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean = isFullyVerifiedOwner(nowEpochMs) && permissions.contains(permission)

    fun resolveOperatingMode(nowEpochMs: Long = System.currentTimeMillis()): EmergencyOperatingMode =
        if (isFullyVerifiedOwner(nowEpochMs)) {
            EmergencyOperatingMode.OWNER_ORIGINAL
        } else {
            EmergencyOperatingMode.PUBLIC_DUPLICATE
        }

    val accountKey: String
        get() = EmergencySecurityPolicy.computeAccountKey(email)
}

data class OwnershipTransferRecord(
    val transferId: String,
    val previousOwnerEmail: String,
    val newOwnerEmail: String,
    val immutableDomain: String,
    val transferredAtEpochMs: Long,
    val previousTokensRevoked: Boolean,
    val websiteSynced: Boolean,
    val notes: String = ""
)

data class EmergencyBackupSnapshot(
    val backupId: String,
    val accountKey: String,
    val businessName: String,
    val email: String,
    val profilePhotoUrl: String,
    val roleCode: String,
    val permissionsCsv: String,
    val immutableDomain: String,
    val appVersionName: String,
    val buildNumber: Int,
    val createdAtEpochMs: Long,
    val status: String
)

sealed interface EmergencyValidationResult {
    data object Valid : EmergencyValidationResult
    data class Invalid(val message: String) : EmergencyValidationResult
}

object EmergencyAuthValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun validateAuthForm(
        businessName: String,
        email: String,
        password: String,
        isSignUp: Boolean
    ): EmergencyValidationResult {
        val cleanBiz = businessName.trim()
        val cleanEmail = email.trim()
        return when {
            cleanBiz.length < 2 ->
                EmergencyValidationResult.Invalid("Business Name is required (min 2 characters).")
            cleanBiz.length > 100 ->
                EmergencyValidationResult.Invalid("Business Name must be 100 characters or fewer.")
            cleanEmail.isEmpty() || !EMAIL_REGEX.matches(cleanEmail) ->
                EmergencyValidationResult.Invalid("Enter a valid Email Address.")
            password.isEmpty() ->
                EmergencyValidationResult.Invalid("Password is required.")
            isSignUp && password.length < 8 ->
                EmergencyValidationResult.Invalid("Password must be at least 8 characters for Sign Up.")
            isSignUp && (!password.any { it.isDigit() } || !password.any { it.isLetter() }) ->
                EmergencyValidationResult.Invalid("Use both letters and numbers in your Password.")
            else -> EmergencyValidationResult.Valid
        }
    }

    fun validateEmailOnly(email: String): EmergencyValidationResult {
        val cleanEmail = email.trim()
        return if (cleanEmail.isNotEmpty() && EMAIL_REGEX.matches(cleanEmail)) {
            EmergencyValidationResult.Valid
        } else {
            EmergencyValidationResult.Invalid("Enter a valid Email Address to receive a password reset link.")
        }
    }

    fun validateOwnershipTransfer(
        currentOwnerEmail: String,
        newOwnerEmail: String,
        confirmText: String
    ): EmergencyValidationResult {
        val current = currentOwnerEmail.trim().lowercase()
        val target = newOwnerEmail.trim().lowercase()
        return when {
            target.isEmpty() || !EMAIL_REGEX.matches(target) ->
                EmergencyValidationResult.Invalid("Enter a valid Email Address for the new verified owner.")
            target == current ->
                EmergencyValidationResult.Invalid("New owner email must be different from the current owner email.")
            !confirmText.trim().equals("TRANSFER", ignoreCase = true) ->
                EmergencyValidationResult.Invalid("Type TRANSFER to confirm revoking the previous owner's tokens.")
            else -> EmergencyValidationResult.Valid
        }
    }

    fun validatePinOrOtp(pinOrOtp: String): EmergencyValidationResult {
        val clean = pinOrOtp.trim()
        return when {
            clean.length < 4 || clean.length > 8 ->
                EmergencyValidationResult.Invalid("Enter a valid 4 to 8 digit PIN or OTP.")
            !clean.all { it.isDigit() } ->
                EmergencyValidationResult.Invalid("PIN or OTP must contain digits only.")
            else -> EmergencyValidationResult.Valid
        }
    }
}

object EmergencySecurityPolicy {
    const val DEFAULT_DOMAIN = "mahadebrajlakshibiswassubhom.com"
    const val MAX_PROFILE_PHOTO_BYTES = 2 * 1024 * 1024 // 2 MB upload cap

    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun buildStepUpSigningPayload(
        challengeId: String,
        challengeNonce: String,
        photoSha256Hex: String,
        photoCapturedAtEpochMs: Long
    ): String = "${challengeId.trim()}|${challengeNonce.trim()}|${photoSha256Hex.trim().lowercase()}|$photoCapturedAtEpochMs"

    fun computeAccountKey(email: String): String {
        val normalized = email.trim().lowercase()
        if (normalized.isEmpty()) return "anonymous"
        return computeSha256Hex(normalized.toByteArray(Charsets.UTF_8)).take(24)
    }

    fun enforceImmutableDomain(existingDomain: String?, requestedDomain: String? = null): String {
        val locked = existingDomain?.trim()?.lowercase()?.removePrefix("https://")?.removePrefix("http://")?.substringBefore("/").orEmpty()
        if (locked.isNotBlank()) return locked
        val candidate = requestedDomain?.trim()?.lowercase()?.removePrefix("https://")?.removePrefix("http://")?.substringBefore("/").orEmpty()
        return candidate.ifBlank { DEFAULT_DOMAIN }
    }

    fun isSafePhotoMime(mimeType: String?): Boolean {
        val clean = mimeType?.trim()?.lowercase().orEmpty()
        return clean == "image/jpeg" || clean == "image/jpg" || clean == "image/png" || clean == "image/webp"
    }

    fun canAttemptBiometricUnlock(
        biometricEnabled: Boolean,
        hasStoredEncryptedToken: Boolean,
        tokenRevoked: Boolean,
        expiresAtEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean =
        biometricEnabled &&
            hasStoredEncryptedToken &&
            !tokenRevoked &&
            expiresAtEpochMs > nowEpochMs

    fun extractPermissionsForVerifiedRole(
        role: EmergencyAccountRole,
        serverPermissionCodes: Collection<String>
    ): Set<EmergencyOwnerPermission> {
        if (role != EmergencyAccountRole.OWNER) return emptySet()
        return EmergencyOwnerPermission.fromCodes(serverPermissionCodes)
    }
}
