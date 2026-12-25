package com.example.emergency

import java.security.MessageDigest

enum class EmergencyAccountRole(val serverCode: String, val displayLabel: String) {
    PUBLIC_USER("public_user", "Public User"),
    OWNER("owner", "Verified Owner");

    companion object {
        /**
         * Fail-closed RBAC parser: only an exact server-verified "owner" value grants Owner role.
         * Everything else strictly defaults to PUBLIC_USER.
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
 * - OWNER_ORIGINAL: Full administrative control & private dashboard (only after ALL verifications succeed).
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

    /**
     * Owner session check: active non-revoked non-expired session, unlocked state,
     * server-verified timestamp, and server-issued OWNER role.
     * Biometric unlock alone NEVER satisfies this check.
     */
    fun isVerifiedOwner(nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        isCredentialsVerified(nowEpochMs) &&
            role == EmergencyAccountRole.OWNER

    /**
     * Full Owner access gate for sensitive platform/website controls and ownership transfer.
     * Requires ALL factors simultaneously:
     * 1. Active, non-revoked, non-expired server-verified OWNER session (email & password)
     * 2. Server-verified owner photograph
     * 3. Hardware fingerprint / face / biometric verification on this device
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

    /**
     * Resolves active operating mode fail-closed:
     * returns OWNER_ORIGINAL only when email/password (server-verified OWNER role),
     * Owner photograph verification, AND hardware biometric verification are all valid.
     * Any missing/failed/expired/revoked check automatically switches to PUBLIC_DUPLICATE.
     */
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

    /**
     * Validates format of a PIN or OTP before submitting to the server for step-up verification.
     * No PIN or OTP values are ever hardcoded or checked locally.
     */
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
    const val OWNER_REFERENCE_IMAGE_NAME = "1000022437.png"
    const val APPROVED_OWNER_NAME = "Shubha Ranjan Goswami"

    fun computeAccountKey(email: String): String {
        val normalized = email.trim().lowercase()
        if (normalized.isEmpty()) return "anonymous"
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    /**
     * Preserves the original website domain during business updates or ownership transfers.
     */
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

    /**
     * Fail-closed biometric check: fingerprint may only unlock a previously authenticated,
     * non-expired, non-revoked session. It NEVER grants Owner privileges by itself.
     */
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
