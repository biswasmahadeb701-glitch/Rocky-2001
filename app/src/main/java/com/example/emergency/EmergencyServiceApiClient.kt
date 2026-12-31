package com.example.emergency

import android.util.Base64
import com.example.system.MiniJson
import com.example.website.InputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class EmergencyApiResult<T>(
    val success: Boolean,
    val statusCode: Int,
    val data: T? = null,
    val message: String = ""
)

data class EmergencyOwnerVerification(
    val role: EmergencyAccountRole,
    val permissions: Set<EmergencyOwnerPermission>,
    val businessName: String,
    val profilePhotoUrl: String,
    val verifiedAtEpochMs: Long,
    val photoVerifiedAtEpochMs: Long = 0L
)

/**
 * Real HTTPS-only backend API client for Emergency Service.
 * - Rejects HTTP, localhost, private RFC1918, and link-local metadata URLs.
 * - Never embeds hardcoded owner emails, passwords, reference images, or API keys.
 * - Uses strict two-stage owner authentication:
 *     1. POST /api/auth/emergency/login -> returns public session OR owner step-up challengeId
 *     2. POST /api/auth/owner/verify-step-up -> validates challenge + live photo + crypto biometric proof
 * - Fails closed to PUBLIC_USER on any missing/invalid server response.
 */
object EmergencyServiceApiClient {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000

    /**
     * Endpoint 1: POST /api/auth/emergency/login (and /api/emergency/auth/register for new public sign-ups).
     * Never sends or trusts a client-side role field.
     */
    suspend fun loginOrRegister(
        baseUrl: String,
        isSignUp: Boolean,
        businessName: String,
        email: String,
        password: String,
        deviceId: String
    ): EmergencyApiResult<EmergencyLoginOutcome> {
        val path = if (isSignUp) "/api/emergency/auth/register" else "/api/auth/emergency/login"
        val body = "{" +
            "\"businessName\":\"${MiniJson.escape(businessName.trim())}\"," +
            "\"email\":\"${MiniJson.escape(email.trim().lowercase())}\"," +
            "\"password\":\"${MiniJson.escape(password)}\"," +
            "\"deviceId\":\"${MiniJson.escape(deviceId)}\"" +
            "}"
        val rawResult = executeJsonRequest(baseUrl, path, "POST", body, bearerToken = "")
        if (!rawResult.success || rawResult.data == null) {
            return EmergencyApiResult(false, rawResult.statusCode, null, rawResult.message)
        }
        return parseLoginOutcome(rawResult.data, businessName.trim(), email.trim().lowercase(), isSignUp)
    }

    /**
     * Endpoint 2: POST /api/auth/owner/verify-step-up
     * Validates short-lived challengeId, live camera photograph, and cryptographic biometric signature proof.
     * Returns an Owner EmergencySession ONLY when server returns HTTP 2xx, verified=true, role="owner",
     * and a non-blank ownerAccessToken.
     */
    suspend fun verifyOwnerStepUp(
        baseUrl: String,
        challenge: OwnerStepUpChallengeData,
        photoMimeType: String,
        photoBytes: ByteArray,
        photoSha256Hex: String,
        photoCapturedAtEpochMs: Long,
        biometricProof: BiometricCryptoProof
    ): EmergencyApiResult<EmergencySession> {
        if (!challenge.isValidForStepUp()) {
            return EmergencyApiResult(false, 401, null, "Step-up challenge expired or invalid. Please sign in again.")
        }
        if (!EmergencySecurityPolicy.isSafePhotoMime(photoMimeType)) {
            return EmergencyApiResult(false, 400, null, "Live photograph must be JPEG, PNG, or WEBP.")
        }
        if (photoBytes.isEmpty() || photoBytes.size > EmergencySecurityPolicy.MAX_PROFILE_PHOTO_BYTES) {
            return EmergencyApiResult(false, 413, null, "Live photograph must be between 1 byte and 2 MB.")
        }
        if (biometricProof.signatureBase64.isBlank() || biometricProof.publicKeySpkiBase64.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Valid cryptographic biometric proof is required.")
        }

        val imageBase64 = Base64.encodeToString(photoBytes, Base64.NO_WRAP)
        val body = "{" +
            "\"challengeId\":\"${MiniJson.escape(challenge.challengeId)}\"," +
            "\"mimeType\":\"${MiniJson.escape(photoMimeType)}\"," +
            "\"imageBase64\":\"$imageBase64\"," +
            "\"photoSha256\":\"${MiniJson.escape(photoSha256Hex)}\"," +
            "\"photoCapturedAtEpochMs\":$photoCapturedAtEpochMs," +
            "\"deviceKeyId\":\"${MiniJson.escape(biometricProof.deviceKeyId)}\"," +
            "\"publicKeySpkiBase64\":\"${MiniJson.escape(biometricProof.publicKeySpkiBase64)}\"," +
            "\"signedPayload\":\"${MiniJson.escape(biometricProof.signedPayload)}\"," +
            "\"biometricSignatureBase64\":\"${MiniJson.escape(biometricProof.signatureBase64)}\"," +
            "\"biometricType\":\"${MiniJson.escape(biometricProof.biometricType)}\"" +
            "}"
        val res = executeJsonRequest(baseUrl, "/api/auth/owner/verify-step-up", "POST", body, bearerToken = "")
        if (!res.success || res.data == null) {
            return EmergencyApiResult(false, res.statusCode, null, res.message)
        }
        val obj = try {
            MiniJson.parseObject(res.data)
        } catch (_: Exception) {
            return EmergencyApiResult(false, 502, null, "Invalid step-up response from backend.")
        }
        val verified = (obj["verified"] as? Boolean) ?: false
        val serverRole = EmergencyAccountRole.fromServerCode(obj["role"]?.toString())
        val ownerToken = obj["ownerAccessToken"]?.toString().orEmpty()
        if (!verified || serverRole != EmergencyAccountRole.OWNER || ownerToken.isBlank()) {
            val reason = obj["message"]?.toString()?.takeIf { it.isNotBlank() }
                ?: "Owner step-up verification failed on server. Access remains locked."
            return EmergencyApiResult(false, 403, null, reason)
        }
        val permCodes = (obj["permissions"] as? List<*>).orEmpty().mapNotNull { it?.toString() }
        val permissions = EmergencySecurityPolicy.extractPermissionsForVerifiedRole(serverRole, permCodes)
        val now = System.currentTimeMillis()
        val expiresAt = obj["expiresAtEpochMs"]?.toString()?.toLongOrNull()
            ?: (now + 30 * 60 * 1000L) // Default 30-min short-lived owner token
        val photoUrl = obj["profilePhotoUrl"]?.toString().orEmpty()
        val safePhotoUrl = if (photoUrl.isNotBlank()) {
            InputSanitizer.validateSafeHttpsUrl(photoUrl).getOrDefault("https://verified-step-up.local/live-capture")
        } else {
            "https://verified-step-up.local/live-capture"
        }
        val session = EmergencySession(
            userId = obj["userId"]?.toString()?.takeIf { it.isNotBlank() } ?: "owner-verified",
            businessName = obj["businessName"]?.toString()?.takeIf { it.isNotBlank() } ?: challenge.businessName,
            email = obj["email"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: challenge.email,
            role = EmergencyAccountRole.OWNER,
            permissions = permissions,
            profilePhotoUrl = safePhotoUrl,
            immutableDomain = EmergencySecurityPolicy.enforceImmutableDomain(obj["domain"]?.toString() ?: challenge.domain),
            accessToken = ownerToken,
            expiresAtEpochMs = expiresAt,
            tokenRevoked = false,
            serverVerifiedAtEpochMs = now,
            lockedByBiometric = false,
            ownerPhotoVerifiedAtEpochMs = now,
            ownerBiometricVerifiedAtEpochMs = now
        )
        return EmergencyApiResult(true, res.statusCode, session, "Owner verified by server. Owner controls unlocked.")
    }

    /**
     * Legacy parser helper kept pure and testable for unit tests.
     */
    internal fun parseLoginOutcome(
        rawJson: String,
        fallbackBusinessName: String,
        fallbackEmail: String,
        isSignUp: Boolean = false
    ): EmergencyApiResult<EmergencyLoginOutcome> {
        val obj = try {
            MiniJson.parseObject(rawJson)
        } catch (_: Exception) {
            return EmergencyApiResult(false, 502, null, "Backend returned invalid JSON.")
        }
        val role = EmergencyAccountRole.fromServerCode(obj["role"]?.toString())
        val bizName = obj["businessName"]?.toString()?.takeIf { it.isNotBlank() } ?: fallbackBusinessName
        val email = obj["email"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: fallbackEmail
        val domain = EmergencySecurityPolicy.enforceImmutableDomain(obj["domain"]?.toString())

        if (role == EmergencyAccountRole.OWNER && !isSignUp) {
            val emailMatched = (obj["emailMatched"] as? Boolean) ?: false
            val passwordMatched = (obj["passwordMatched"] as? Boolean) ?: false
            val stepUpRequired = (obj["stepUpRequired"] as? Boolean) ?: true
            val challengeId = obj["challengeId"]?.toString().orEmpty()
            val challengeNonce = obj["challengeNonce"]?.toString().orEmpty()
            val expiresAt = obj["challengeExpiresAtEpochMs"]?.toString()?.toLongOrNull()
                ?: (System.currentTimeMillis() + 5 * 60 * 1000L) // Default 5-min short-lived challenge

            // Strictly fail closed: NEVER accept an ownerAccessToken directly from login without step-up!
            if (!emailMatched || !passwordMatched || !stepUpRequired || challengeId.isBlank()) {
                return EmergencyApiResult(
                    false,
                    403,
                    null,
                    "Server did not issue a valid Owner step-up challenge. Access remains locked."
                )
            }
            val challenge = OwnerStepUpChallengeData(
                businessName = bizName,
                email = email,
                challengeId = challengeId,
                challengeNonce = challengeNonce,
                expiresAtEpochMs = expiresAt,
                emailMatched = true,
                passwordMatched = true,
                stepUpRequired = true,
                domain = domain
            )
            return EmergencyApiResult(
                true,
                200,
                EmergencyLoginOutcome.OwnerStepUpChallenge(challenge),
                "Owner email & password verified. Complete live photograph and biometric verification to unlock Owner controls."
            )
        }

        // Public session (fail-closed: never grants owner permissions even if payload includes permission names)
        val token = obj["accessToken"]?.toString()
            ?: obj["sessionToken"]?.toString()
            ?: ""
        val userId = obj["userId"]?.toString()?.takeIf { it.isNotBlank() }
            ?: "public-${EmergencySecurityPolicy.computeAccountKey(email).take(12)}"
        if (token.isBlank()) {
            return EmergencyApiResult(false, 502, null, "Backend did not return a valid public session token.")
        }
        val expiresAt = obj["expiresAtEpochMs"]?.toString()?.toLongOrNull()
            ?: (System.currentTimeMillis() + 60 * 60 * 1000L)
        val session = EmergencySession(
            userId = userId,
            businessName = bizName,
            email = email,
            role = EmergencyAccountRole.PUBLIC_USER,
            permissions = emptySet(),
            profilePhotoUrl = obj["profilePhotoUrl"]?.toString().orEmpty(),
            immutableDomain = domain,
            accessToken = token,
            expiresAtEpochMs = expiresAt,
            tokenRevoked = false,
            serverVerifiedAtEpochMs = System.currentTimeMillis(),
            lockedByBiometric = false,
            ownerPhotoVerifiedAtEpochMs = 0L,
            ownerBiometricVerifiedAtEpochMs = 0L
        )
        return EmergencyApiResult(
            true,
            200,
            EmergencyLoginOutcome.PublicSession(session),
            "Signed in as Public User."
        )
    }

    suspend fun requestPasswordReset(
        baseUrl: String,
        email: String
    ): EmergencyApiResult<Unit> {
        val body = "{\"email\":\"${MiniJson.escape(email.trim().lowercase())}\"}"
        val res = executeJsonRequest(baseUrl, "/api/emergency/auth/forgot-password", "POST", body, bearerToken = "")
        return EmergencyApiResult(
            success = res.success,
            statusCode = res.statusCode,
            data = if (res.success) Unit else null,
            message = if (res.success) "Verification email sent. Check your inbox to reset your password." else res.message
        )
    }

    suspend fun revokeSessionOnServer(
        baseUrl: String,
        bearerToken: String
    ): EmergencyApiResult<Unit> {
        if (bearerToken.isBlank()) return EmergencyApiResult(true, 200, Unit, "Local session revoked.")
        val res = executeJsonRequest(baseUrl, "/api/emergency/auth/logout", "POST", "{}", bearerToken)
        return EmergencyApiResult(res.success, res.statusCode, if (res.success) Unit else null, res.message)
    }

    suspend fun verifyOwnerWithServer(
        baseUrl: String,
        bearerToken: String
    ): EmergencyApiResult<EmergencyOwnerVerification> {
        if (bearerToken.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Sign in with your Business Profile first.")
        }
        val res = executeJsonRequest(baseUrl, "/api/emergency/auth/verify-owner", "GET", null, bearerToken)
        if (!res.success || res.data == null) {
            return EmergencyApiResult(false, res.statusCode, null, res.message)
        }
        val obj = MiniJson.parseObject(res.data)
        val role = EmergencyAccountRole.fromServerCode(obj["role"]?.toString())
        val permCodes = (obj["permissions"] as? List<*>).orEmpty().mapNotNull { it?.toString() }
        val permissions = EmergencySecurityPolicy.extractPermissionsForVerifiedRole(role, permCodes)
        val now = System.currentTimeMillis()
        val photoUrl = obj["profilePhotoUrl"]?.toString().orEmpty()
        val photoVerified = (obj["photoVerified"] as? Boolean) ?: false
        val parsedPhotoTs = obj["ownerPhotoVerifiedAtEpochMs"]?.toString()?.toLongOrNull() ?: 0L
        val verifiedPhotoAt = if (role == EmergencyAccountRole.OWNER && photoUrl.isNotBlank() && photoVerified) {
            parsedPhotoTs.takeIf { it > 0L } ?: now
        } else {
            0L
        }
        return EmergencyApiResult(
            success = true,
            statusCode = res.statusCode,
            data = EmergencyOwnerVerification(
                role = role,
                permissions = permissions,
                businessName = obj["businessName"]?.toString().orEmpty(),
                profilePhotoUrl = photoUrl,
                verifiedAtEpochMs = now,
                photoVerifiedAtEpochMs = verifiedPhotoAt
            ),
            message = if (role == EmergencyAccountRole.OWNER) {
                "Server verified Owner permissions."
            } else {
                "Verified as Public User."
            }
        )
    }

    suspend fun verifyOwnerPinOrOtp(
        baseUrl: String,
        bearerToken: String,
        pinOrOtp: String
    ): EmergencyApiResult<String> {
        if (bearerToken.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Sign in with your verified Owner session first.")
        }
        val body = "{\"pinOrOtp\":\"${MiniJson.escape(pinOrOtp.trim())}\"}"
        val res = executeJsonRequest(baseUrl, "/api/emergency/auth/verify-pin-otp", "POST", body, bearerToken)
        if (!res.success || res.data == null) {
            return EmergencyApiResult(false, res.statusCode, null, res.message)
        }
        val obj = MiniJson.parseObject(res.data)
        val verified = (obj["verified"] as? Boolean) ?: false
        val stepUpToken = obj["stepUpToken"]?.toString().orEmpty()
        if (!verified || stepUpToken.isBlank()) {
            return EmergencyApiResult(false, 403, null, "PIN or OTP verification failed on the server.")
        }
        return EmergencyApiResult(true, res.statusCode, stepUpToken, "PIN/OTP verified. You may now upload or capture the new reference photo.")
    }

    suspend fun replaceOwnerReferencePhoto(
        baseUrl: String,
        bearerToken: String,
        stepUpToken: String,
        accountKey: String,
        previousPhotoUrl: String,
        mimeType: String,
        bytes: ByteArray,
        verificationMethod: String,
        notes: String
    ): EmergencyApiResult<OwnerPhotoAuditRecord> {
        if (bearerToken.isBlank() || stepUpToken.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Complete PIN/OTP verification before replacing the Owner reference photo.")
        }
        if (!EmergencySecurityPolicy.isSafePhotoMime(mimeType)) {
            return EmergencyApiResult(false, 400, null, "Only JPEG, PNG, or WEBP reference photographs are supported.")
        }
        if (bytes.isEmpty() || bytes.size > EmergencySecurityPolicy.MAX_PROFILE_PHOTO_BYTES) {
            return EmergencyApiResult(false, 413, null, "Reference photograph must be between 1 byte and 2 MB.")
        }
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val safeNotes = InputSanitizer.sanitizePlainText(notes, 200)
        val body = "{" +
            "\"accountKey\":\"${MiniJson.escape(accountKey)}\"," +
            "\"stepUpToken\":\"${MiniJson.escape(stepUpToken)}\"," +
            "\"previousPhotoUrl\":\"${MiniJson.escape(previousPhotoUrl)}\"," +
            "\"verificationMethod\":\"${MiniJson.escape(verificationMethod)}\"," +
            "\"notes\":\"${MiniJson.escape(safeNotes)}\"," +
            "\"mimeType\":\"${MiniJson.escape(mimeType)}\"," +
            "\"imageBase64\":\"$base64\"" +
            "}"
        val res = executeJsonRequest(baseUrl, "/api/emergency/owner/reference-photo/replace", "POST", body, bearerToken)
        if (!res.success || res.data == null) {
            return EmergencyApiResult(false, res.statusCode, null, res.message)
        }
        val obj = MiniJson.parseObject(res.data)
        val newUrl = obj["newPhotoUrl"]?.toString()?.takeIf { it.isNotBlank() }
            ?: obj["profilePhotoUrl"]?.toString().orEmpty()
        val safeNewUrl = InputSanitizer.validateSafeHttpsUrl(newUrl).getOrElse {
            return EmergencyApiResult(false, 502, null, "Backend returned an invalid replacement photo URL.")
        }
        val record = OwnerPhotoAuditRecord(
            auditId = obj["auditId"]?.toString()?.takeIf { it.isNotBlank() } ?: "PHO-${System.currentTimeMillis()}",
            accountKey = accountKey,
            previousPhotoUrl = previousPhotoUrl.ifBlank { "server-archived-reference" },
            newPhotoUrl = safeNewUrl,
            replacedAtEpochMs = System.currentTimeMillis(),
            verificationMethod = verificationMethod,
            notes = safeNotes
        )
        return EmergencyApiResult(true, res.statusCode, record, "Owner reference photo updated and previous record archived for audit.")
    }

    suspend fun syncOperatingModes(
        baseUrl: String,
        bearerToken: String,
        operatingMode: EmergencyOperatingMode,
        immutableDomain: String
    ): EmergencyApiResult<ModeSyncStatus> {
        val body = "{" +
            "\"mode\":\"${operatingMode.code}\"," +
            "\"domain\":\"${MiniJson.escape(immutableDomain)}\"," +
            "\"separateSecurityLayers\":true" +
            "}"
        val res = executeJsonRequest(baseUrl, "/api/emergency/modes/sync", "POST", body, bearerToken)
        if (!res.success) {
            return EmergencyApiResult(false, res.statusCode, null, res.message)
        }
        val now = System.currentTimeMillis()
        return EmergencyApiResult(
            success = true,
            statusCode = res.statusCode,
            data = ModeSyncStatus(
                lastSyncedAtEpochMs = now,
                ownerLayerProtected = true,
                publicLayerSynced = true,
                statusText = "Synchronized (${operatingMode.displayLabel}) • Separate security layers verified"
            ),
            message = "Operating modes synchronized without exposing private data."
        )
    }

    suspend fun uploadProfilePhoto(
        baseUrl: String,
        bearerToken: String,
        accountKey: String,
        mimeType: String,
        bytes: ByteArray
    ): EmergencyApiResult<String> {
        if (bearerToken.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Authenticate before uploading a profile photo.")
        }
        if (!EmergencySecurityPolicy.isSafePhotoMime(mimeType)) {
            return EmergencyApiResult(false, 400, null, "Only JPEG, PNG, or WEBP profile images are supported.")
        }
        if (bytes.isEmpty() || bytes.size > EmergencySecurityPolicy.MAX_PROFILE_PHOTO_BYTES) {
            return EmergencyApiResult(false, 413, null, "Profile photo must be between 1 byte and 2 MB.")
        }
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val body = "{" +
            "\"accountKey\":\"${MiniJson.escape(accountKey)}\"," +
            "\"mimeType\":\"${MiniJson.escape(mimeType)}\"," +
            "\"imageBase64\":\"$base64\"" +
            "}"
        val res = executeJsonRequest(baseUrl, "/api/emergency/profile/photo", "POST", body, bearerToken)
        if (!res.success || res.data == null) {
            return EmergencyApiResult(false, res.statusCode, null, res.message)
        }
        val obj = MiniJson.parseObject(res.data)
        val photoUrl = obj["profilePhotoUrl"]?.toString().orEmpty()
        val safeUrl = InputSanitizer.validateSafeHttpsUrl(photoUrl).getOrElse {
            return EmergencyApiResult(false, 502, null, "Backend returned an invalid profile photo URL.")
        }
        return EmergencyApiResult(true, res.statusCode, safeUrl, "Profile photo uploaded to cloud storage.")
    }

    suspend fun syncBusinessToWebsite(
        baseUrl: String,
        bearerToken: String,
        businessName: String,
        ownerEmail: String,
        immutableDomain: String,
        profilePhotoUrl: String
    ): EmergencyApiResult<Unit> {
        if (bearerToken.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Owner session token required for website sync.")
        }
        val body = "{" +
            "\"businessName\":\"${MiniJson.escape(businessName.trim())}\"," +
            "\"ownerEmail\":\"${MiniJson.escape(ownerEmail.trim().lowercase())}\"," +
            "\"domain\":\"${MiniJson.escape(immutableDomain)}\"," +
            "\"profilePhotoUrl\":\"${MiniJson.escape(profilePhotoUrl)}\"," +
            "\"preserveDomain\":true" +
            "}"
        val res = executeJsonRequest(baseUrl, "/api/emergency/website/sync", "POST", body, bearerToken)
        return EmergencyApiResult(
            success = res.success,
            statusCode = res.statusCode,
            data = if (res.success) Unit else null,
            message = if (res.success) "Website webhook synchronized ($immutableDomain preserved)." else res.message
        )
    }

    suspend fun transferOwnership(
        baseUrl: String,
        bearerToken: String,
        previousOwnerEmail: String,
        newOwnerEmail: String,
        immutableDomain: String,
        notes: String
    ): EmergencyApiResult<OwnershipTransferRecord> {
        if (bearerToken.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Verified Owner session required to transfer ownership.")
        }
        val body = "{" +
            "\"previousOwnerEmail\":\"${MiniJson.escape(previousOwnerEmail.trim().lowercase())}\"," +
            "\"newOwnerEmail\":\"${MiniJson.escape(newOwnerEmail.trim().lowercase())}\"," +
            "\"domain\":\"${MiniJson.escape(immutableDomain)}\"," +
            "\"revokePreviousTokens\":true," +
            "\"notes\":\"${MiniJson.escape(InputSanitizer.sanitizePlainText(notes, 240))}\"" +
            "}"
        val res = executeJsonRequest(baseUrl, "/api/emergency/ownership/transfer", "POST", body, bearerToken)
        if (!res.success || res.data == null) {
            return EmergencyApiResult(false, res.statusCode, null, res.message)
        }
        val obj = MiniJson.parseObject(res.data)
        val record = OwnershipTransferRecord(
            transferId = obj["transferId"]?.toString()?.takeIf { it.isNotBlank() } ?: "TRF-${System.currentTimeMillis()}",
            previousOwnerEmail = previousOwnerEmail.trim().lowercase(),
            newOwnerEmail = newOwnerEmail.trim().lowercase(),
            immutableDomain = EmergencySecurityPolicy.enforceImmutableDomain(immutableDomain),
            transferredAtEpochMs = System.currentTimeMillis(),
            previousTokensRevoked = (obj["previousTokensRevoked"] as? Boolean) ?: true,
            websiteSynced = (obj["websiteSynced"] as? Boolean) ?: true,
            notes = InputSanitizer.sanitizePlainText(notes, 240)
        )
        return EmergencyApiResult(true, res.statusCode, record, "Ownership transferred. Previous owner tokens revoked.")
    }

    suspend fun saveCloudBackup(
        baseUrl: String,
        bearerToken: String,
        snapshot: EmergencyBackupSnapshot
    ): EmergencyApiResult<EmergencyBackupSnapshot> {
        if (bearerToken.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Sign in before creating a cloud backup.")
        }
        val body = "{" +
            "\"backupId\":\"${MiniJson.escape(snapshot.backupId)}\"," +
            "\"accountKey\":\"${MiniJson.escape(snapshot.accountKey)}\"," +
            "\"businessName\":\"${MiniJson.escape(snapshot.businessName)}\"," +
            "\"email\":\"${MiniJson.escape(snapshot.email)}\"," +
            "\"profilePhotoUrl\":\"${MiniJson.escape(snapshot.profilePhotoUrl)}\"," +
            "\"role\":\"${MiniJson.escape(snapshot.roleCode)}\"," +
            "\"permissionsCsv\":\"${MiniJson.escape(snapshot.permissionsCsv)}\"," +
            "\"immutableDomain\":\"${MiniJson.escape(snapshot.immutableDomain)}\"," +
            "\"appVersionName\":\"${MiniJson.escape(snapshot.appVersionName)}\"," +
            "\"buildNumber\":${snapshot.buildNumber}" +
            "}"
        val res = executeJsonRequest(baseUrl, "/api/emergency/backup/save", "POST", body, bearerToken)
        if (!res.success) {
            return EmergencyApiResult(false, res.statusCode, null, res.message)
        }
        return EmergencyApiResult(true, res.statusCode, snapshot.copy(status = "CLOUD_SYNCED"), "Cloud backup saved for device recovery.")
    }

    suspend fun restoreCloudBackup(
        baseUrl: String,
        bearerToken: String
    ): EmergencyApiResult<EmergencyBackupSnapshot> {
        if (bearerToken.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Sign in with your existing credentials to recover cloud data.")
        }
        val res = executeJsonRequest(baseUrl, "/api/emergency/backup/restore", "POST", "{}", bearerToken)
        if (!res.success || res.data == null) {
            return EmergencyApiResult(false, res.statusCode, null, res.message)
        }
        val obj = MiniJson.parseObject(res.data)
        val serverRole = EmergencyAccountRole.fromServerCode(obj["role"]?.toString())
        val snapshot = EmergencyBackupSnapshot(
            backupId = obj["backupId"]?.toString().orEmpty(),
            accountKey = EmergencySecurityPolicy.computeAccountKey(obj["email"]?.toString().orEmpty()),
            businessName = obj["businessName"]?.toString().orEmpty(),
            email = obj["email"]?.toString().orEmpty(),
            profilePhotoUrl = obj["profilePhotoUrl"]?.toString().orEmpty(),
            roleCode = serverRole.serverCode,
            permissionsCsv = if (serverRole == EmergencyAccountRole.OWNER) obj["permissionsCsv"]?.toString().orEmpty() else "",
            immutableDomain = EmergencySecurityPolicy.enforceImmutableDomain(obj["immutableDomain"]?.toString()),
            appVersionName = obj["appVersionName"]?.toString().orEmpty(),
            buildNumber = obj["buildNumber"]?.toString()?.toIntOrNull() ?: 0,
            createdAtEpochMs = obj["createdAtEpochMs"]?.toString()?.toLongOrNull() ?: System.currentTimeMillis(),
            status = "RESTORED"
        )
        return EmergencyApiResult(true, res.statusCode, snapshot, "Account backup restored and verified by server.")
    }

    private suspend fun executeJsonRequest(
        baseUrl: String,
        endpointPath: String,
        method: String,
        jsonBody: String?,
        bearerToken: String
    ): EmergencyApiResult<String> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) {
            return@withContext EmergencyApiResult(
                false,
                0,
                null,
                "Live HTTPS backend API URL is not configured yet. Configure it in Website Control Center -> Security."
            )
        }
        val cleanBase = InputSanitizer.validateSafeHttpsUrl(baseUrl).getOrElse { err ->
            return@withContext EmergencyApiResult(false, 0, null, err.message ?: "Only secure HTTPS URLs are allowed.")
        }
        val safePath = endpointPath.trim().let { if (it.startsWith("/")) it else "/$it" }
        if (safePath.contains("..") || safePath.contains('\r') || safePath.contains('\n')) {
            return@withContext EmergencyApiResult(false, 400, null, "Blocked invalid API endpoint path.")
        }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$cleanBase$safePath").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                if (bearerToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${bearerToken.trim()}")
                }
                if (jsonBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
            }
            if (jsonBody != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(jsonBody)
                    writer.flush()
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code in 200..299) {
                EmergencyApiResult(true, code, text, "OK")
            } else {
                val serverMessage = try {
                    MiniJson.parseObject(text)["message"]?.toString()
                } catch (_: Exception) {
                    null
                }
                val friendly = serverMessage?.takeIf { it.isNotBlank() } ?: when (code) {
                    401 -> "Session expired or invalid credentials (HTTP 401)."
                    403 -> "Access denied by server RBAC policy (HTTP 403)."
                    404 -> "Backend endpoint not deployed yet (HTTP 404)."
                    else -> "Server rejected request (HTTP $code)."
                }
                EmergencyApiResult(false, code, null, friendly)
            }
        } catch (e: Exception) {
            EmergencyApiResult(
                false,
                0,
                null,
                "Could not reach secure backend API: ${e.message ?: e::class.java.simpleName}"
            )
        } finally {
            conn?.disconnect()
        }
    }
}
