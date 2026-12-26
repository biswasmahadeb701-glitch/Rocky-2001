package com.example.emergency

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.ContextCompat
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

data class BiometricCapabilities(
    val isStrongBiometricAvailable: Boolean,
    val hasFingerprintFeature: Boolean,
    val hasFaceFeature: Boolean
)

/**
 * Hardware-backed Android Keystore EC P-256 signer bound to BiometricPrompt.CryptoObject.
 * The private key never leaves the Keystore and requires fresh strong biometric auth on every sign.
 * Public key (X.509 SPKI Base64) + SHA-256 signature are sent to POST /api/auth/owner/verify-step-up
 * so the backend can cryptographically verify the challenge proof.
 */
object DeviceBoundBiometricSigner {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "subhom_owner_step_up_ec_key_v1"

    private fun getOrCreateKeyPair(): Pair<PrivateKey, ByteArray> {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existingEntry = try {
            ks.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
        } catch (_: Exception) {
            null
        }
        if (existingEntry != null) {
            return existingEntry.privateKey to existingEntry.certificate.publicKey.encoded
        }
        return generateFreshKeyPair(ks)
    }

    private fun generateFreshKeyPair(ks: KeyStore): Pair<PrivateKey, ByteArray> {
        if (ks.containsAlias(KEY_ALIAS)) {
            ks.deleteEntry(KEY_ALIAS)
        }
        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER)
        val specBuilder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        )
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            specBuilder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            specBuilder.setUserAuthenticationValidityDurationSeconds(-1)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            specBuilder.setInvalidatedByBiometricEnrollment(true)
        }

        kpg.initialize(specBuilder.build())
        val kp = kpg.generateKeyPair()
        return kp.private to kp.public.encoded
    }

    fun prepareSignature(): Result<Triple<Signature, String, String>> = runCatching {
        val (privateKey, spkiBytes) = getOrCreateKeyPair()
        val sig = Signature.getInstance("SHA256withECDSA")
        try {
            sig.initSign(privateKey)
        } catch (_: KeyPermanentlyInvalidatedException) {
            // Biometric enrollment changed -> rotate key cleanly and let server reject unrecognized key until re-enrolled
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val (freshPriv, freshSpki) = generateFreshKeyPair(ks)
            val freshSig = Signature.getInstance("SHA256withECDSA")
            freshSig.initSign(freshPriv)
            val keyId = EmergencySecurityPolicy.computeSha256Hex(freshSpki).take(24)
            return@runCatching Triple(freshSig, keyId, Base64.encodeToString(freshSpki, Base64.NO_WRAP))
        }
        val keyId = EmergencySecurityPolicy.computeSha256Hex(spkiBytes).take(24)
        Triple(sig, keyId, Base64.encodeToString(spkiBytes, Base64.NO_WRAP))
    }
}

/**
 * Native Android BiometricPrompt helper (no extra dependency needed).
 * - For owner step-up: uses CryptoObject(Signature) backed by a device-bound Keystore key so the
 *   resulting ECDSA signature can be cryptographically verified by the backend.
 * - Zero simulation or local bypasses.
 */
object EmergencyBiometricHelper {

    fun detectCapabilities(context: Context): BiometricCapabilities {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return BiometricCapabilities(false, false, false)
        }
        val pm = context.packageManager
        val hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        val hasFace = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (pm.hasSystemFeature(PackageManager.FEATURE_FACE) || pm.hasSystemFeature(PackageManager.FEATURE_IRIS))
        val strongOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val manager = context.getSystemService(BiometricManager::class.java)
            manager?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
                BiometricManager.BIOMETRIC_SUCCESS
        } else {
            hasFingerprint || hasFace
        }
        return BiometricCapabilities(
            isStrongBiometricAvailable = strongOk && (hasFingerprint || hasFace),
            hasFingerprintFeature = hasFingerprint,
            hasFaceFeature = hasFace
        )
    }

    fun isBiometricSupported(context: Context): Boolean =
        detectCapabilities(context).isStrongBiometricAvailable

    /**
     * Initiates hardware-backed BiometricPrompt with CryptoObject to sign the server challenge payload.
     */
    fun authenticateAndSignChallenge(
        context: Context,
        payloadToSign: String,
        title: String = "Owner Biometric Verification",
        subtitle: String = "Use Face or Fingerprint to cryptographically sign this server challenge",
        onProofCreated: (BiometricCryptoProof) -> Unit,
        onError: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError("Cryptographic biometric verification requires Android 9 (API 28) or higher.")
            return
        }
        val caps = detectCapabilities(context)
        if (!caps.isStrongBiometricAvailable) {
            onError("Enrolled Face or Fingerprint biometric hardware is required for Owner verification.")
            return
        }
        val prepared = DeviceBoundBiometricSigner.prepareSignature().getOrElse { err ->
            onError("Could not initialize device biometric key: ${err.message ?: err::class.java.simpleName}")
            return
        }
        val (signature, keyId, spkiBase64) = prepared
        val executor = ContextCompat.getMainExecutor(context)
        val cancellationSignal = CancellationSignal()
        val builder = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButton("Cancel", executor) { _, _ ->
                onError("Biometric verification cancelled.")
            }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        }

        val biometricLabel = when {
            caps.hasFaceFeature && caps.hasFingerprintFeature -> "FACE_AND_FINGERPRINT_STRONG"
            caps.hasFaceFeature -> "FACE_STRONG"
            caps.hasFingerprintFeature -> "FINGERPRINT_STRONG"
            else -> "BIOMETRIC_STRONG"
        }

        try {
            builder.build().authenticate(
                BiometricPrompt.CryptoObject(signature),
                cancellationSignal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        super.onAuthenticationSucceeded(result)
                        try {
                            val authedSig = result?.cryptoObject?.signature
                                ?: throw IllegalStateException("Biometric cryptographic object missing.")
                            authedSig.update(payloadToSign.toByteArray(Charsets.UTF_8))
                            val sigBytes = authedSig.sign()
                            val proof = BiometricCryptoProof(
                                deviceKeyId = keyId,
                                publicKeySpkiBase64 = spkiBase64,
                                signedPayload = payloadToSign,
                                signatureBase64 = Base64.encodeToString(sigBytes, Base64.NO_WRAP),
                                biometricType = biometricLabel
                            )
                            onProofCreated(proof)
                        } catch (e: Exception) {
                            onError("Cryptographic signing failed: ${e.message ?: e::class.java.simpleName}")
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        super.onAuthenticationError(errorCode, errString)
                        onError(errString?.toString() ?: "Biometric authentication failed.")
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        // Do not clear here if user can retry inside prompt; Android fires error on lockout/cancel
                    }
                }
            )
        } catch (e: Exception) {
            onError("Biometric prompt unavailable: ${e.message ?: e::class.java.simpleName}")
        }
    }

    /**
     * Local session unlock ONLY — never grants Owner permissions without backend verification.
     */
    fun authenticateToUnlockSession(
        context: Context,
        title: String = "Unlock Emergency Service",
        subtitle: String = "Use fingerprint or face to unlock your saved session (permissions re-verified online)",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError("Biometric unlock requires Android 9 (API 28) or higher.")
            return
        }
        val executor = ContextCompat.getMainExecutor(context)
        val cancellationSignal = CancellationSignal()
        val builder = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButton("Cancel", executor) { _, _ ->
                onError("Biometric unlock canceled.")
            }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        }

        try {
            builder.build().authenticate(
                cancellationSignal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        super.onAuthenticationSucceeded(result)
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        super.onAuthenticationError(errorCode, errString)
                        onError(errString?.toString() ?: "Biometric authentication failed.")
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        onError("Biometric not recognized. Try again.")
                    }
                }
            )
        } catch (e: Exception) {
            onError("Biometric prompt unavailable: ${e.message ?: e::class.java.simpleName}")
        }
    }
}
