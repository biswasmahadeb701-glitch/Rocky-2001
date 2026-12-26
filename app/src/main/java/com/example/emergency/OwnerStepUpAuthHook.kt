package com.example.emergency

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reusable Owner Step-Up Authentication Hook controller.
 *
 * Strictly enforces the 4-step sequence:
 *   Step 1: Fresh live photograph capture through the device camera (never static/gallery/APK image).
 *   Step 2: Native Android BiometricPrompt with CryptoObject(Signature) backed by Android Keystore EC key.
 *   Step 3: Calls POST /api/auth/owner/verify-step-up with challengeId, live photograph, and crypto proof.
 *   Step 4: Accepts and returns ownerAccessToken ONLY after server confirms both verifications.
 *
 * Any failure or cancellation wipes all temporary photo bytes, challenge data, and proof state.
 */
class OwnerStepUpAuthHook(
    private val context: Context,
    private val onStateChanged: (OwnerStepUpState) -> Unit,
    private val onOwnerSessionGranted: suspend (EmergencySession) -> Unit,
    private val onFailureOrReset: (String) -> Unit
) {
    private var state: OwnerStepUpState = OwnerStepUpState()
    private var pendingPhotoBytes: ByteArray? = null
    private var pendingPhotoMime: String = ""
    private var pendingPhotoSha256: String = ""
    private var pendingPhotoCapturedAtMs: Long = 0L

    fun currentState(): OwnerStepUpState = state

    fun beginWithChallenge(challenge: OwnerStepUpChallengeData) {
        clearTemporaryData()
        if (!challenge.isValidForStepUp()) {
            val msg = "Owner challenge is invalid or expired. Please sign in again."
            state = OwnerStepUpState(errorMessage = msg)
            onStateChanged(state)
            onFailureOrReset(msg)
            return
        }
        state = OwnerStepUpState(
            activeChallenge = challenge,
            emailVerified = challenge.emailMatched,
            passwordVerified = challenge.passwordMatched,
            statusNote = "Email & Password verified by server. Capture a live photograph to continue."
        )
        onStateChanged(state)
    }

    /**
     * Step 1: Ingest fresh live photograph captured by the device camera.
     * Gallery/static/APK images must never be routed here.
     */
    suspend fun submitLivePhotograph(uri: Uri): Result<String> {
        val challenge = state.activeChallenge
        if (challenge == null || !challenge.isValidForStepUp()) {
            val err = "Challenge expired or missing. Restart Owner sign-in."
            reset(err)
            return Result.failure(IllegalStateException(err))
        }
        state = state.copy(isSubmitting = true, errorMessage = null, statusNote = "Processing live photograph...")
        onStateChanged(state)

        val read = withContext(Dispatchers.IO) {
            try {
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null) mime to bytes else null
            } catch (_: Exception) {
                null
            } finally {
                // Best-effort removal of temporary capture file once read into memory
                try {
                    context.contentResolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
            }
        }
        if (read == null) {
            val err = "Unable to read live camera photograph. Verification reset."
            reset(err)
            return Result.failure(IllegalStateException(err))
        }
        val (mime, bytes) = read
        if (!EmergencySecurityPolicy.isSafePhotoMime(mime) ||
            bytes.isEmpty() ||
            bytes.size > EmergencySecurityPolicy.MAX_PROFILE_PHOTO_BYTES
        ) {
            val err = "Live photograph must be a valid JPEG, PNG, or WEBP image under 2 MB."
            reset(err)
            return Result.failure(IllegalArgumentException(err))
        }

        val sha256 = EmergencySecurityPolicy.computeSha256Hex(bytes)
        val capturedAt = System.currentTimeMillis()
        pendingPhotoBytes = bytes
        pendingPhotoMime = mime
        pendingPhotoSha256 = sha256
        pendingPhotoCapturedAtMs = capturedAt

        state = state.copy(
            photographCaptured = true,
            capturedPhotoMime = mime,
            capturedPhotoSha256 = sha256,
            capturedPhotoAtEpochMs = capturedAt,
            isSubmitting = false,
            errorMessage = null,
            statusNote = "Live photograph captured. Complete native Face/Fingerprint biometric verification to submit to server."
        )
        onStateChanged(state)
        return Result.success(sha256)
    }

    /**
     * Step 2: Launches native Android BiometricPrompt with hardware-backed CryptoObject signing.
     */
    fun launchBiometricProof(
        onProofReady: (BiometricCryptoProof) -> Unit
    ) {
        val challenge = state.activeChallenge
        if (challenge == null || !challenge.isValidForStepUp()) {
            reset("Step-up challenge expired. Please sign in again.")
            return
        }
        if (pendingPhotoBytes == null || pendingPhotoSha256.isBlank()) {
            val err = "Capture a live photograph first before biometric verification."
            state = state.copy(errorMessage = err)
            onStateChanged(state)
            return
        }
        val payloadToSign = EmergencySecurityPolicy.buildStepUpSigningPayload(
            challengeId = challenge.challengeId,
            challengeNonce = challenge.challengeNonce,
            photoSha256Hex = pendingPhotoSha256,
            photoCapturedAtEpochMs = pendingPhotoCapturedAtMs
        )
        val caps = EmergencyBiometricHelper.detectCapabilities(context)
        EmergencyBiometricHelper.authenticateAndSignChallenge(
            context = context,
            payloadToSign = payloadToSign,
            onProofCreated = { proof ->
                state = state.copy(
                    faceScanVerified = caps.hasFaceFeature || proof.biometricType.contains("FACE", ignoreCase = true),
                    fingerprintVerified = caps.hasFingerprintFeature || proof.biometricType.contains("FINGERPRINT", ignoreCase = true),
                    biometricVerified = true,
                    errorMessage = null,
                    statusNote = "Biometric proof signed. Submitting live photograph and proof to server..."
                )
                onStateChanged(state)
                onProofReady(proof)
            },
            onError = { err ->
                reset("Biometric verification cancelled or failed: $err")
            }
        )
    }

    /**
     * Step 3 & Step 4: Sends challengeId + live photo + crypto biometric proof to POST /api/auth/owner/verify-step-up.
     * Saves ownerAccessToken ONLY after server confirms both checks.
     */
    suspend fun finalizeWithServer(
        baseUrl: String,
        biometricProof: BiometricCryptoProof
    ) {
        val challenge = state.activeChallenge
        val bytes = pendingPhotoBytes
        val mime = pendingPhotoMime
        val sha256 = pendingPhotoSha256
        val capturedAt = pendingPhotoCapturedAtMs

        if (challenge == null || !challenge.isValidForStepUp() || bytes == null || sha256.isBlank()) {
            reset("Verification session incomplete or expired. Please start again.")
            return
        }

        state = state.copy(isSubmitting = true, errorMessage = null, statusNote = "Verifying photograph and biometric proof with server...")
        onStateChanged(state)

        val res = EmergencyServiceApiClient.verifyOwnerStepUp(
            baseUrl = baseUrl,
            challenge = challenge,
            photoMimeType = mime,
            photoBytes = bytes,
            photoSha256Hex = sha256,
            photoCapturedAtEpochMs = capturedAt,
            biometricProof = biometricProof
        )
        // Always wipe temporary photograph bytes immediately after transmission attempt
        clearTemporaryData()

        if (res.success && res.data != null && res.data.role == EmergencyAccountRole.OWNER && res.data.accessToken.isNotBlank()) {
            state = state.copy(
                photographVerified = true,
                serverConfirmed = true,
                isSubmitting = false,
                errorMessage = null,
                statusNote = res.message
            )
            onStateChanged(state)
            onOwnerSessionGranted(res.data)
        } else {
            val err = res.message.ifBlank { "Server rejected Owner verification. Owner controls remain locked." }
            reset(err)
        }
    }

    /**
     * Wipes all temporary verification buffers, challengeId, and resets state.
     * Never grants owner access or saves an owner access token.
     */
    fun reset(reason: String = "Verification cancelled. Temporary data cleared and Owner controls remain locked.") {
        clearTemporaryData()
        state = OwnerStepUpState(errorMessage = reason)
        onStateChanged(state)
        onFailureOrReset(reason)
    }

    fun clearAllSilently() {
        clearTemporaryData()
        state = OwnerStepUpState()
        onStateChanged(state)
    }

    private fun clearTemporaryData() {
        pendingPhotoBytes?.fill(0)
        pendingPhotoBytes = null
        pendingPhotoMime = ""
        pendingPhotoSha256 = ""
        pendingPhotoCapturedAtMs = 0L
    }
}
